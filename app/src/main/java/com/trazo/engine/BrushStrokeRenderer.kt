package com.trazo.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import com.trazo.data.model.BrushConfig
import com.trazo.data.model.BrushNibShape
import com.trazo.data.model.CanvasProjectData
import com.trazo.data.model.DrawingStroke
import com.trazo.data.model.StrokePoint
import java.io.File
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Continues a stroke that is already partly stamped, so live drawing only paints new points.
 */
class StrokeRenderCursor {
    var segmentIndex: Int = 0
    var leftoverDist: Float = 0f
    var stampCounter: Int = 0
    var drewSingleDot: Boolean = false
    var ribbonX: Float = Float.NaN
    var ribbonY: Float = Float.NaN
    var ribbonRadius: Float = 0f

    fun reset() {
        segmentIndex = 0
        leftoverDist = 0f
        stampCounter = 0
        drewSingleDot = false
        ribbonX = Float.NaN
        ribbonY = Float.NaN
        ribbonRadius = 0f
    }
}

/**
 * Resolution-independent pro brush renderer.
 * Renders both imported raster layers (e.g. Sony Sketch .sktz layers) and vector strokes
 * identically across working preview buffers, gallery thumbnails, timelapse playback/MP4,
 * brush test pad, and full 4K transparent PNG exports.
 *
 * Uses true continuous tapered-capsule geometry for hard/medium round pens & erasers,
 * continuous filament lines for oil bristles & graphite cores, smooth multi-stop Gaussian
 * stamps with exact non-quantized alpha for soft/airbrush tools, and radius-adaptive
 * stepping so strokes never break into separate circles ("circulitos") at any pressure,
 * taper, opacity, or speed.
 */
private class StrokeRenderContext(
    val version: Int,
    val seed: Int,
    val destination: Bitmap?,
    val destinationScale: Float
)

data class FillRenderInputs(
    val reference: Bitmap,
    val lineCoverage: Bitmap
) {
    fun recycle() {
        if (!reference.isRecycled) reference.recycle()
        if (lineCoverage !== reference && !lineCoverage.isRecycled) lineCoverage.recycle()
    }
}

object BrushStrokeRenderer {
    const val RENDERER_VERSION = 4

    fun seedFromId(id: String): Int {
        val raw = id.hashCode()
        return if (raw == 0) 1 else raw
    }

    private val renderContext = ThreadLocal<StrokeRenderContext>()
    private val dynamicsLocal = ThreadLocal<BrushDynamics>()
    private val rasterPaintUnfilteredLocal = ThreadLocal<Paint>()

    private val clearXfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    private val dstOutXfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    private val rasterPaintLocal = ThreadLocal<Paint>()
    private val strokePaintLocal = ThreadLocal<Paint>()
    private val linePaintLocal = ThreadLocal<Paint>()
    private val stampPaintLocal = ThreadLocal<Paint>()
    private val layerAlphaPaintLocal = ThreadLocal<Paint>()
    private val ribbonPathLocal = ThreadLocal<Path>()
    private val stampRectLocal = ThreadLocal<RectF>()
    private val ovalRectLocal = ThreadLocal<RectF>()
    private val boundsRectLocal = ThreadLocal<RectF>()
    private val rgbFilterLocal = ThreadLocal<HashMap<Int, PorterDuffColorFilter>>()
    private val layerBlendModes: Map<String, PorterDuffXfermode> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        mapOf(
            "multiply" to PorterDuffXfermode(PorterDuff.Mode.MULTIPLY),
            "screen" to PorterDuffXfermode(PorterDuff.Mode.SCREEN),
            "overlay" to PorterDuffXfermode(PorterDuff.Mode.OVERLAY),
            "darken" to PorterDuffXfermode(PorterDuff.Mode.DARKEN),
            "lighten" to PorterDuffXfermode(PorterDuff.Mode.LIGHTEN),
            "add" to PorterDuffXfermode(PorterDuff.Mode.ADD)
        )
    }

    private val softStamp by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { createSmoothRadialStamp(hardness = 0.28f) }
    private val mediumStamp by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { createSmoothRadialStamp(hardness = 0.62f) }
    private val airStamp by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { createGaussianAirStamp() }

    // Imported layer pixels are native allocations on modern Android. Keep the cache bounded
    // relative to the app heap, with a cap large enough for one 4K ARGB layer.
    private val rasterLayerCacheKb = (Runtime.getRuntime().maxMemory() / 4L / 1024L)
        .toInt()
        .coerceIn(8 * 1024, 64 * 1024)
    private val rasterLayerCache = object : LruCache<String, Bitmap>(rasterLayerCacheKb) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }
    private val rasterTransparencyCache = LruCache<String, Boolean>(128)

    fun evictRasterCache() {
        rasterLayerCache.evictAll()
        rasterTransparencyCache.evictAll()
    }

    private fun loadRasterBitmap(path: String, targetW: Int, targetH: Int): Bitmap? {
        synchronized(rasterLayerCache) {
            val file = File(path)
            if (!file.exists() || file.length() == 0L) return null
            val maxDim = max(targetW, targetH).coerceIn(256, 4096)
            val bucket = when {
                maxDim <= 512 -> 512
                maxDim <= 1024 -> 1024
                maxDim <= 2048 -> 2048
                else -> 4096
            }
            val cacheKey = "${path}_$bucket"
            rasterLayerCache.get(cacheKey)?.let { cached ->
                if (!cached.isRecycled) return cached
            }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while ((bounds.outWidth / (sampleSize * 2)) >= bucket && (bounds.outHeight / (sampleSize * 2)) >= bucket) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = runCatching { BitmapFactory.decodeFile(path, decodeOpts) }.getOrNull() ?: return null
            rasterLayerCache.put(cacheKey, decoded)
            return decoded
        }
    }

    private fun rasterHasTransparency(path: String, targetW: Int, targetH: Int): Boolean {
        val file = File(path)
        if (!file.exists() || file.length() == 0L) return false
        val bitmap = loadRasterBitmap(path, targetW, targetH) ?: return false
        val cacheKey = "${file.absolutePath}:${file.length()}:${file.lastModified()}:${bitmap.width}x${bitmap.height}"
        synchronized(rasterTransparencyCache) {
            rasterTransparencyCache.get(cacheKey)?.let { return it }
        }

        val row = IntArray(bitmap.width)
        var hasTransparency = false
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
            if (row.any { (it ushr 24) < 255 }) {
                hasTransparency = true
                break
            }
        }
        synchronized(rasterTransparencyCache) {
            rasterTransparencyCache.put(cacheKey, hasTransparency)
        }
        return hasTransparency
    }

    /**
     * Renders an entire project (respecting raster layers, stroke layers, layer opacity,
     * visibility, and alpha transparency) onto [targetCanvas] scaled from native coordinates by [scale].
     */
    fun renderProject(
        targetCanvas: Canvas,
        project: CanvasProjectData,
        scale: Float,
        maxStrokes: Int = project.strokes.size,
        lastStrokePointFraction: Float = 1f,
        forceTransparentBackground: Boolean = false,
        maxVisibleRasterLayers: Int = project.layers.size,
        destination: Bitmap? = null
    ) {
        targetCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)

        if (!forceTransparentBackground && !project.isTransparentBackground) {
            targetCanvas.drawColor(project.backgroundColorArgb)
        }

        val effectiveCount = maxStrokes.coerceIn(0, project.strokes.size)
        val strokesByLayer = HashMap<String, MutableList<Pair<DrawingStroke, Float>>>()
        if (effectiveCount > 0) {
            val strokesToDraw = project.strokes.subList(0, effectiveCount)
            strokesToDraw.forEachIndexed { index, stroke ->
                val fraction = if (index == effectiveCount - 1) lastStrokePointFraction.coerceIn(0f, 1f) else 1f
                strokesByLayer.getOrPut(stroke.layerId) { ArrayList() }.add(stroke to fraction)
            }
        }

        val widthF = project.widthPx * scale
        val heightF = project.heightPx * scale
        val targetW = max(1, widthF.toInt())
        val targetH = max(1, heightF.toInt())
        val fullCanvasRect = RectF(0f, 0f, widthF, heightF)
        val layerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        var drawnRasterLayers = 0

        for (layer in project.layers) {
            if (!layer.isVisible || layer.opacity <= 0.005f) continue
            val rasterPath = layer.rasterImagePath
            val hasRaster = !rasterPath.isNullOrBlank()
            val layerStrokes = strokesByLayer[layer.id]
            val shouldDrawRaster = hasRaster && drawnRasterLayers < maxVisibleRasterLayers
            if (hasRaster) drawnRasterLayers++
            if (!shouldDrawRaster && layerStrokes.isNullOrEmpty()) continue

            val layerAlpha = (layer.opacity.coerceIn(0f, 1f) * 255f).toInt()
            val blendXfermode = layerBlendModes[layer.blendMode.trim().lowercase(Locale.US)]
            val hasEraserStroke = layerStrokes?.any { it.first.isEraser || it.first.brush.isEraser } == true
            val needsLayerBuffer = layerAlpha < 255 || blendXfermode != null || hasEraserStroke
            layerPaint.alpha = layerAlpha
            layerPaint.xfermode = blendXfermode
            // Fully opaque normal layers without eraser marks can render directly. This avoids
            // allocating a full-canvas saveLayer for every imported layer, including during erases.
            val saveCount = if (needsLayerBuffer) {
                targetCanvas.saveLayer(0f, 0f, widthF, heightF, layerPaint)
            } else {
                targetCanvas.save()
            }
            try {
                if (shouldDrawRaster) {
                    val bmp = loadRasterBitmap(requireNotNull(rasterPath), targetW, targetH)
                    if (bmp != null && !bmp.isRecycled) {
                        val srcRect = Rect(0, 0, bmp.width, bmp.height)
                        val transform = layer.rasterTransform
                        if (transform == null) {
                            targetCanvas.drawBitmap(bmp, srcRect, fullCanvasRect, rasterPaintFor(bmp, fullCanvasRect))
                        } else {
                            val nativeW = transform.widthPx.takeIf { it > 0 } ?: bmp.width
                            val nativeH = transform.heightPx.takeIf { it > 0 } ?: bmp.height
                            val layerScale = transform.scale.takeIf { it.isFinite() && it > 0f }?.coerceAtMost(100f) ?: 1f
                            val left = transform.x * scale
                            val top = transform.y * scale
                            val right = left + nativeW * layerScale * scale
                            val bottom = top + nativeH * layerScale * scale
                            val layerRect = RectF(left, top, right, bottom)
                            val rotateSave = targetCanvas.save()
                            try {
                                if (transform.rotationDeg.isFinite() && transform.rotationDeg % 360f != 0f) {
                                    targetCanvas.rotate(
                                        transform.rotationDeg,
                                        layerRect.centerX(),
                                        layerRect.centerY()
                                    )
                                }
                                targetCanvas.drawBitmap(bmp, srcRect, layerRect, rasterPaintFor(bmp, layerRect))
                            } finally {
                                targetCanvas.restoreToCount(rotateSave)
                            }
                        }
                    }
                }
                if (layerStrokes != null) {
                    for ((stroke, fraction) in layerStrokes) {
                        renderStroke(
                            canvas = targetCanvas,
                            stroke = stroke,
                            scale = scale,
                            pointFraction = fraction,
                            destination = destination,
                            destinationScale = scale
                        )
                    }
                }
            } finally {
                targetCanvas.restoreToCount(saveCount)
            }
        }
    }

    /**
     * Renders a single stroke (or partial stroke for live drawing / timelapse) onto [canvas].
     */
    fun renderFillInputs(
        project: CanvasProjectData,
        mode: FillReferenceMode,
        activeLayerId: String,
        targetLayerId: String
    ): FillRenderInputs {
        val selected = BucketFillEngine.selectReferenceLayers(
            layers = project.layers,
            mode = mode,
            activeLayerId = activeLayerId,
            targetLayerId = targetLayerId
        )
        val selectedIds = selected.mapTo(HashSet()) { it.id }
        val reference = createDocumentBitmap(project.widthPx, project.heightPx)
        renderProject(
            targetCanvas = Canvas(reference),
            project = project.copy(
                layers = selected,
                strokes = project.strokes.filter { it.layerId in selectedIds }
            ),
            scale = 1f,
            destination = reference
        )
        val lineLayers = selected.filter { layer ->
            if (layer.sourceType == "bucket_fill") return@filter false
            val rasterPath = layer.rasterImagePath?.takeIf { it.isNotBlank() }
            rasterPath == null || rasterHasTransparency(rasterPath, project.widthPx, project.heightPx)
        }.map { it.copy(opacity = 1f) }
        val lineIds = lineLayers.mapTo(HashSet()) { it.id }
        val coverage = createDocumentBitmap(project.widthPx, project.heightPx)
        renderProject(
            targetCanvas = Canvas(coverage),
            project = project.copy(
                backgroundColorArgb = 0,
                layers = lineLayers,
                // Keep eraser strokes in this render: they remove pixels from the source line
                // coverage just as they do from the visible layer.
                strokes = project.strokes.filter { it.layerId in lineIds }
            ),
            scale = 1f,
            forceTransparentBackground = true,
            destination = coverage
        )
        return FillRenderInputs(reference, coverage)
    }

    fun renderStroke(
        canvas: Canvas,
        stroke: DrawingStroke,
        scale: Float = 1f,
        pointFraction: Float = 1f,
        cursor: StrokeRenderCursor? = null,
        destination: Bitmap? = null,
        destinationScale: Float = scale
    ) {
        val previousContext = renderContext.get()
        val previousDynamics = dynamicsLocal.get()
        renderContext.set(
            StrokeRenderContext(
                version = stroke.rendererVersion,
                seed = stroke.textureSeed,
                destination = destination,
                destinationScale = destinationScale
            )
        )
        dynamicsLocal.set(BrushDynamics.NEUTRAL)
        try {
            renderStrokeBody(canvas, stroke, scale, pointFraction, cursor, destination, destinationScale)
        } finally {
            if (previousContext == null) renderContext.remove() else renderContext.set(previousContext)
            if (previousDynamics == null) dynamicsLocal.remove() else dynamicsLocal.set(previousDynamics)
        }
    }

    private fun renderStrokeBody(
        canvas: Canvas,
        stroke: DrawingStroke,
        scale: Float,
        pointFraction: Float,
        cursor: StrokeRenderCursor?,
        destination: Bitmap?,
        destinationScale: Float
    ) {
        if (scale != 1f) {
            val saveCount = canvas.save()
            canvas.scale(scale, scale)
            try {
                renderStrokeBody(
                    canvas = canvas,
                    stroke = stroke,
                    scale = 1f,
                    pointFraction = pointFraction,
                    cursor = cursor,
                    destination = destination,
                    destinationScale = destinationScale
                )
            } finally {
                canvas.restoreToCount(saveCount)
            }
            return
        }

        val rawPoints = stroke.points
        if (rawPoints.isEmpty()) return

        val activeCount = if (cursor != null || pointFraction >= 0.999f) {
            rawPoints.size
        } else {
            max(1, (rawPoints.size * pointFraction).toInt())
        }
        val pts = if (activeCount == rawPoints.size) rawPoints else rawPoints.subList(0, activeCount)
        if (pts.isEmpty()) return

        val brush = stroke.brush
        val isEraser = stroke.isEraser || brush.isEraser
        val baseR = (brush.baseSizePx * 0.5f * scale).coerceAtLeast(0.6f)
        val firstPoint = rawPoints.first()
        val coordinateSeed = 31 * (firstPoint.x * 4f).roundToInt() + (firstPoint.y * 4f).roundToInt()
        val storedSeed = renderContext.get()?.seed ?: 0
        val strokeSeed = if (storedSeed != 0) storedSeed else 31 * coordinateSeed + stroke.timestampMs.hashCode()

        // Fast, razor-continuous tapered capsule ribbon for hard/medium ROUND pens & erasers
        if ((isEraser || (brush.nibShape == BrushNibShape.ROUND && brush.hardness >= 0.70f)) &&
            brush.scatter <= 0.01f
        ) {
            renderContinuousRoundRibbon(
                canvas = canvas,
                pts = pts,
                brush = brush,
                colorArgb = stroke.colorArgb,
                isEraser = isEraser,
                scale = scale,
                baseR = baseR,
                cursor = cursor
            )
            return
        }

        // Continuous filament bristle streaks for Oil Bristle brushes
        if (!isEraser && brush.nibShape == BrushNibShape.BRISTLE) {
            renderContinuousBristleStroke(
                canvas = canvas,
                pts = pts,
                brush = brush,
                colorArgb = stroke.colorArgb,
                scale = scale,
                baseR = baseR,
                strokeSeed = strokeSeed
            )
            if (cursor != null) {
                cursor.segmentIndex = max(0, pts.size - 1)
                cursor.drewSingleDot = true
            }
            return
        }

        // Seamless uniform-alpha isolation for semi-transparent FLAT_CHISEL ribbons so overlapping
        // calligraphy ovals never show dark rings along the stroke.
        val isolateAlphaLayer = !isEraser &&
            brush.nibShape == BrushNibShape.FLAT_CHISEL &&
            (brush.opacity < 0.995f || brush.pressureOpacitySensitivity > 0.05f)

        var savedLayerCount = -1
        val effectiveBrushOpacity: Float
        if (isolateAlphaLayer) {
            val avgPressure = computeAveragePressure(pts)
            val layerVersion = renderContext.get()?.version ?: 0
            val opFromP = BrushResponse.opacityFactor(
                pressure = avgPressure,
                sensitivity = brush.pressureOpacitySensitivity,
                curve = brush.opacityCurve,
                rendererVersion = layerVersion
            )
            val layerFlow = if (layerVersion >= 4) brush.flow.coerceIn(0.05f, 1f) else 1f
            val layerAlpha = (brush.opacity * opFromP * layerFlow).coerceIn(0.02f, 1.0f)
            val bounds = computeStrokeBounds(pts, scale, pad = baseR * 2.4f + 8f)
            val lp = obtainLayerAlphaPaint((layerAlpha * 255f).toInt().coerceIn(2, 255))
            savedLayerCount = canvas.saveLayer(bounds, lp)
            effectiveBrushOpacity = 1f
        } else {
            effectiveBrushOpacity = brush.opacity
        }

        try {
            renderAdaptiveContinuousStamps(
                canvas = canvas,
                pts = pts,
                brush = brush,
                colorArgb = stroke.colorArgb,
                isEraser = isEraser,
                scale = scale,
                baseR = baseR,
                strokeSeed = strokeSeed,
                overrideOpaqueFill = isolateAlphaLayer,
                effectiveOpacity = effectiveBrushOpacity,
                cursor = cursor
            )
        } finally {
            if (savedLayerCount >= 0) {
                canvas.restoreToCount(savedLayerCount)
            }
        }
    }

    /**
     * Renders a true continuous variable-width ribbon composed of exact external-tangent
     * trapezoids + round joints along a quadratic-smoothed spline.
     * Eliminates discrete circle beads ("circulitos") and semi-transparent self-overlap rings
     * at every brush size, pressure, taper, and drawing speed.
     */
    private fun renderContinuousRoundRibbon(
        canvas: Canvas,
        pts: List<StrokePoint>,
        brush: BrushConfig,
        colorArgb: Int,
        isEraser: Boolean,
        scale: Float,
        baseR: Float,
        cursor: StrokeRenderCursor?
    ) {
        val paint = obtainStrokePaint()
        paint.shader = null
        paint.colorFilter = null

        val r = Color.red(colorArgb)
        val g = Color.green(colorArgb)
        val b = Color.blue(colorArgb)

        val rendererVersion = renderContext.get()?.version ?: 0
        val velocity = averageDynamics(pts, brush, rendererVersion)
        val avgPressure = if (cursor != null && brush.pressureOpacitySensitivity <= 0.001f) {
            1f
        } else {
            computeAveragePressure(pts)
        }
        val opFromP = BrushResponse.opacityFactor(
            pressure = avgPressure,
            sensitivity = brush.pressureOpacitySensitivity,
            curve = brush.opacityCurve,
            rendererVersion = rendererVersion
        )
        val flow = if (rendererVersion >= 4) {
            brush.flow.coerceIn(0.05f, 1f) * velocity.flowScale
        } else {
            1f
        }
        val strokeOpacity = (brush.opacity * opFromP * flow * velocity.opacityScale).coerceIn(0.02f, 1.0f)
        val strokeAlpha = (strokeOpacity * 255f).toInt().coerceIn(2, 255)
        // A uniform translucent layer shifts the ink against the checkerboard
        // (for example #353333 reads as #333232). Opaque brushes keep their exact color.
        // Version 4's pressure curve and flow can lower strokeAlpha even when the
        // configured brush opacity is 100%; composite that response once for the whole ribbon.
        val useAlphaLayer = !isEraser && strokeAlpha < 254 &&
            (rendererVersion >= 4 || brush.opacity < 0.995f)
        var savedLayer = -1
        if (isEraser) {
            if (strokeAlpha < 254) {
                val bounds = computeStrokeBounds(pts, scale, pad = baseR * 2.4f + 8f)
                savedLayer = canvas.saveLayer(bounds, obtainEraserLayerPaint(strokeAlpha))
                paint.xfermode = null
                paint.color = Color.BLACK
                paint.alpha = 255
            } else {
                paint.xfermode = clearXfermode
                paint.color = Color.BLACK
                paint.alpha = 255
            }
        } else {
            paint.xfermode = null
            if (useAlphaLayer) {
                val bounds = computeStrokeBounds(pts, scale, pad = baseR * 2.4f + 8f)
                savedLayer = canvas.saveLayer(bounds, obtainLayerAlphaPaint(strokeAlpha))
                paint.color = Color.argb(255, r, g, b)
            } else {
                paint.color = Color.argb(255, r, g, b)
            }
        }

        try {
            if (cursor != null) {
                renderIncrementalRoundRibbon(
                    canvas = canvas,
                    path = ribbonPathLocal.get() ?: Path().also { ribbonPathLocal.set(it) },
                    paint = paint,
                    pts = pts,
                    brush = brush,
                    scale = scale,
                    baseR = baseR,
                    cursor = cursor
                )
                return
            }

            if (pts.size == 1) {
                val p = pts[0]
                val rad = computeStampRadius(baseR, brush, p.pressure, p.tilt, taperFactor = 1f)
                canvas.drawCircle(p.x * scale, p.y * scale, rad, paint)
                return
            }

            val path = ribbonPathLocal.get() ?: Path().also { ribbonPathLocal.set(it) }
            val totalSegments = pts.size - 1
            val smoothFactor = brush.smoothing.coerceIn(0f, 0.95f)

            val first = pts[0]
            var prevX = first.x * scale
            var prevY = first.y * scale
            var prevR = computeStampRadius(
                baseR = baseR,
                brush = brush,
                pressure = first.pressure,
                tilt = first.tilt,
                taperFactor = computeTaper(0f, brush.taper)
            )
            canvas.drawCircle(prevX, prevY, prevR, paint)

            for (i in 0 until totalSegments) {
                val p0 = pts[i]
                val p1 = pts[i + 1]
                val prev = if (i > 0) pts[i - 1] else p0
                val next = if (i + 2 < pts.size) pts[i + 2] else p1

                val x0 = p0.x * scale
                val y0 = p0.y * scale
                val x1 = p1.x * scale
                val y1 = p1.y * scale
                val segDist = hypot(x1 - x0, y1 - y0)
                if (segDist < 0.01f) continue

                val ctrlX = ((x0 + x1) * 0.5f) + ((x0 - prev.x * scale) - (next.x * scale - x1)) * (0.12f * smoothFactor)
                val ctrlY = ((y0 + y1) * 0.5f) + ((y0 - prev.y * scale) - (next.y * scale - y1)) * (0.12f * smoothFactor)

                // Subdivide curve segments smoothly so fast sweeping strokes have silky curvature
                val targetSubLen = max(2.0f, min(8.0f, baseR * 0.45f))
                val steps = ceil((segDist / targetSubLen).toDouble()).toInt().coerceIn(1, 24)

                for (s in 1..steps) {
                    val t = s.toFloat() / steps.toFloat()
                    val invT = 1f - t
                    val sx = (invT * invT * x0) + (2f * invT * t * ctrlX) + (t * t * x1)
                    val sy = (invT * invT * y0) + (2f * invT * t * ctrlY) + (t * t * y1)
                    val interpPressure = p0.pressure + (p1.pressure - p0.pressure) * t
                    val interpTilt = p0.tilt + (p1.tilt - p0.tilt) * t
                    val globalProgress = (i + t) / totalSegments.toFloat()
                    noteDynamics(p0, p1, brush)
                    val sr = computeStampRadius(
                        baseR = baseR,
                        brush = brush,
                        pressure = interpPressure,
                        tilt = interpTilt,
                        taperFactor = computeTaper(globalProgress, brush.taper)
                    )

                    drawTaperedCapsule(canvas, path, paint, prevX, prevY, prevR, sx, sy, sr)
                    prevX = sx
                    prevY = sy
                    prevR = sr
                }
            }
        } finally {
            if (savedLayer >= 0) {
                canvas.restoreToCount(savedLayer)
            }
            paint.xfermode = null
        }
    }

    /**
     * Appends only spline segments whose following sample is known, keeping the in-progress
     * round stroke on a raster preview instead of rebuilding all its geometry on every frame.
     * The final committed stroke still uses renderContinuousRoundRibbon above.
     */
    private fun renderIncrementalRoundRibbon(
        canvas: Canvas,
        path: Path,
        paint: Paint,
        pts: List<StrokePoint>,
        brush: BrushConfig,
        scale: Float,
        baseR: Float,
        cursor: StrokeRenderCursor
    ) {
        if (pts.isEmpty()) return
        if (!cursor.drewSingleDot) {
            val first = pts.first()
            val radius = computeStampRadius(
                baseR = baseR,
                brush = brush,
                pressure = first.pressure,
                tilt = first.tilt,
                taperFactor = computeTaper(0f, brush.taper)
            )
            cursor.ribbonX = first.x * scale
            cursor.ribbonY = first.y * scale
            cursor.ribbonRadius = radius
            canvas.drawCircle(cursor.ribbonX, cursor.ribbonY, radius, paint)
            cursor.drewSingleDot = true
        }

        val totalSegments = pts.size - 1
        var index = cursor.segmentIndex.coerceIn(0, totalSegments)
        val lastStableSegment = totalSegments - 1
        val smoothFactor = brush.smoothing.coerceIn(0f, 0.95f)

        while (index < lastStableSegment) {
            val p0 = pts[index]
            val p1 = pts[index + 1]
            val prev = if (index > 0) pts[index - 1] else p0
            val next = pts[index + 2]
            val x0 = p0.x * scale
            val y0 = p0.y * scale
            val x1 = p1.x * scale
            val y1 = p1.y * scale
            val segDist = hypot(x1 - x0, y1 - y0)
            val ctrlX = ((x0 + x1) * 0.5f) +
                ((x0 - prev.x * scale) - (next.x * scale - x1)) * (0.12f * smoothFactor)
            val ctrlY = ((y0 + y1) * 0.5f) +
                ((y0 - prev.y * scale) - (next.y * scale - y1)) * (0.12f * smoothFactor)

            if (segDist >= 0.01f) {
                val targetSubLen = max(2.0f, min(8.0f, baseR * 0.45f))
                val steps = ceil((segDist / targetSubLen).toDouble()).toInt().coerceIn(1, 24)
                var previousX = if (cursor.ribbonX.isNaN()) x0 else cursor.ribbonX
                var previousY = if (cursor.ribbonY.isNaN()) y0 else cursor.ribbonY
                var previousRadius = if (cursor.ribbonX.isNaN()) {
                    computeStampRadius(baseR, brush, p0.pressure, p0.tilt, computeTaper(0f, brush.taper))
                } else cursor.ribbonRadius

                for (step in 1..steps) {
                    val t = step.toFloat() / steps.toFloat()
                    val invT = 1f - t
                    val x = (invT * invT * x0) + (2f * invT * t * ctrlX) + (t * t * x1)
                    val y = (invT * invT * y0) + (2f * invT * t * ctrlY) + (t * t * y1)
                    val pressure = p0.pressure + (p1.pressure - p0.pressure) * t
                    val tilt = p0.tilt + (p1.tilt - p0.tilt) * t
                    val progress = (index + t) / max(1, totalSegments).toFloat()
                    noteDynamics(p0, p1, brush)
                    val radius = computeStampRadius(baseR, brush, pressure, tilt, computeTaper(progress, brush.taper))
                    drawTaperedCapsule(canvas, path, paint, previousX, previousY, previousRadius, x, y, radius)
                    previousX = x
                    previousY = y
                    previousRadius = radius
                }
                cursor.ribbonX = previousX
                cursor.ribbonY = previousY
                cursor.ribbonRadius = previousRadius
            } else {
                cursor.ribbonX = x1
                cursor.ribbonY = y1
                cursor.ribbonRadius = computeStampRadius(baseR, brush, p1.pressure, p1.tilt, 1f)
            }
            index++
        }
        cursor.segmentIndex = index
    }

    /**
     * Draws an exact external-tangent trapezoid connecting circle (x0, y0, r0) and (x1, y1, r1),
     * capped with circle (x1, y1, r1) so the joint into the next segment is seamless.
     */
    private fun drawTaperedCapsule(
        canvas: Canvas,
        path: Path,
        paint: Paint,
        x0: Float,
        y0: Float,
        r0: Float,
        x1: Float,
        y1: Float,
        r1: Float
    ) {
        val dx = x1 - x0
        val dy = y1 - y0
        val dist = hypot(dx, dy)
        if (dist <= 0.01f) {
            if (r1 > r0) canvas.drawCircle(x1, y1, r1, paint)
            return
        }
        if (dist <= abs(r1 - r0) + 0.02f) {
            if (r1 >= r0) canvas.drawCircle(x1, y1, r1, paint)
            return
        }

        val ux = dx / dist
        val uy = dy / dist
        val px = -uy
        val py = ux

        val sinTheta = ((r0 - r1) / dist).coerceIn(-0.999f, 0.999f)
        val cosTheta = sqrt(max(0f, 1f - sinTheta * sinTheta))

        val nxL = ux * sinTheta + px * cosTheta
        val nyL = uy * sinTheta + py * cosTheta
        val nxR = ux * sinTheta - px * cosTheta
        val nyR = uy * sinTheta - py * cosTheta

        path.rewind()
        path.moveTo(x0 + nxL * r0, y0 + nyL * r0)
        path.lineTo(x1 + nxL * r1, y1 + nyL * r1)
        path.lineTo(x1 + nxR * r1, y1 + nyR * r1)
        path.lineTo(x0 + nxR * r0, y0 + nyR * r0)
        path.close()

        canvas.drawPath(path, paint)
        canvas.drawCircle(x1, y1, r1, paint)
    }

    /**
     * Renders continuous multi-filament oil paint bristles by connecting each filament's
     * positions with round-capped line segments instead of stamping disconnected circles.
     */
    private fun renderContinuousBristleStroke(
        canvas: Canvas,
        pts: List<StrokePoint>,
        brush: BrushConfig,
        colorArgb: Int,
        scale: Float,
        baseR: Float,
        strokeSeed: Int
    ) {
        val linePaint = obtainLinePaint()
        linePaint.shader = null
        linePaint.colorFilter = null
        linePaint.xfermode = null

        val r = Color.red(colorArgb)
        val g = Color.green(colorArgb)
        val b = Color.blue(colorArgb)
        val bristleCount = 7
        val rendererVersion = renderContext.get()?.version ?: 0
        val configuredFlow = if (rendererVersion >= 4) brush.flow.coerceIn(0.05f, 1f) else 1f
        val configuredFilamentSpread = (0.85f + brush.spacing.coerceIn(0.05f, 1f) * 0.6f)

        if (pts.size == 1) {
            val p = pts[0]
            val rad = computeStampRadius(baseR, brush, p.pressure, p.tilt, 1f)
            val fillPaint = obtainStrokePaint()
            fillPaint.xfermode = null
            fillPaint.shader = null
            val alpha = (computeStampAlpha(brush, p.pressure) * configuredFlow).toInt().coerceIn(2, 255)
            val cx = p.x * scale
            val cy = p.y * scale
            for (k in 0 until bristleCount) {
                val normPos = (k / (bristleCount - 1f)) * 2f - 1f
                val bx = cx + normPos * rad * configuredFilamentSpread
                val br = max(0.8f, rad * (0.20f + 0.12f * (1f - abs(normPos))))
                fillPaint.color = Color.argb((alpha * 0.8f).toInt().coerceIn(4, 255), r, g, b)
                canvas.drawCircle(bx, cy, br, fillPaint)
            }
            return
        }

        val prevBx = FloatArray(bristleCount)
        val prevBy = FloatArray(bristleCount)
        var hasPrev = false

        val totalSegments = pts.size - 1
        val smoothFactor = brush.smoothing.coerceIn(0f, 0.95f)
        val nibAngleRad = Math.toRadians(brush.nibAngleDeg.toDouble()).toFloat() * 0.3f

        // Per-filament deterministic opacity & jitter for consistent oil streaks along the stroke
        val bristleAlphaMult = FloatArray(bristleCount) { k ->
            0.55f + 0.45f * hashFloat(strokeSeed + k * 71)
        }
        val bristleOffsetJitter = FloatArray(bristleCount) { k ->
            (hashFloat(strokeSeed + k * 131) - 0.5f) * 0.22f
        }

        for (i in 0 until totalSegments) {
            val p0 = pts[i]
            val p1 = pts[i + 1]
            val prev = if (i > 0) pts[i - 1] else p0
            val next = if (i + 2 < pts.size) pts[i + 2] else p1

            val x0 = p0.x * scale
            val y0 = p0.y * scale
            val x1 = p1.x * scale
            val y1 = p1.y * scale
            val segDist = hypot(x1 - x0, y1 - y0)
            if (segDist < 0.01f) continue

            noteDynamics(p0, p1, brush)
            val travelAngle = atan2(y1 - y0, x1 - x0)
            val version = rendererVersion
            val jitter = if (version >= 4 && brush.rotationJitter > 0.01f) {
                BrushTipLibrary.rotationRadians(strokeSeed + i * 17) * brush.rotationJitter
            } else {
                0f
            }
            val baseAngle = travelAngle + nibAngleRad + jitter
            val perpX = -sin(baseAngle)
            val perpY = cos(baseAngle)

            val ctrlX = ((x0 + x1) * 0.5f) + ((x0 - prev.x * scale) - (next.x * scale - x1)) * (0.12f * smoothFactor)
            val ctrlY = ((y0 + y1) * 0.5f) + ((y0 - prev.y * scale) - (next.y * scale - y1)) * (0.12f * smoothFactor)

            val subLen = max(2.5f, baseR * 0.4f)
            val steps = ceil((segDist / subLen).toDouble()).toInt().coerceIn(1, 16)

            for (s in 0..steps) {
                if (s == 0 && hasPrev) continue
                val t = s.toFloat() / steps.toFloat()
                val invT = 1f - t
                val sx = (invT * invT * x0) + (2f * invT * t * ctrlX) + (t * t * x1)
                val sy = (invT * invT * y0) + (2f * invT * t * ctrlY) + (t * t * y1)
                val interpPressure = p0.pressure + (p1.pressure - p0.pressure) * t
                val interpTilt = p0.tilt + (p1.tilt - p0.tilt) * t
                val globalProgress = (i + t) / totalSegments.toFloat()
                val rad = computeStampRadius(baseR, brush, interpPressure, interpTilt, computeTaper(globalProgress, brush.taper))
                val velocityFlow = if (version >= 4) dynamicsLocal.get()?.flowScale ?: 1f else 1f
                val baseAlpha = (
                    computeStampAlpha(brush, interpPressure) * configuredFlow * velocityFlow
                    ).toInt().coerceIn(2, 255)
                val velocitySpacing = dynamicsLocal.get()?.spacingScale ?: 1f
                val filamentSpread = configuredFilamentSpread *
                    (1f + (velocitySpacing - 1f).coerceIn(0f, 1.6f) * 0.25f)

                for (k in 0 until bristleCount) {
                    val normPos = (k / (bristleCount - 1f)) * 2f - 1f
                    val offset = (normPos + bristleOffsetJitter[k]) * rad * filamentSpread
                    val bx = sx + perpX * offset
                    val by = sy + perpY * offset
                    if (hasPrev) {
                        val bristleWidth = max(1.4f, rad * 2f * (0.22f + 0.13f * (1f - abs(normPos))))
                        val alpha = (baseAlpha * bristleAlphaMult[k]).toInt().coerceIn(4, 255)
                        linePaint.strokeWidth = bristleWidth
                        linePaint.color = Color.argb(alpha, r, g, b)
                        canvas.drawLine(prevBx[k], prevBy[k], bx, by, linePaint)
                    }
                    prevBx[k] = bx
                    prevBy[k] = by
                }
                hasPrev = true
            }
        }
    }

    /**
     * Radius-adaptive continuous stamp renderer for Soft Round, Airbrush/Watercolor,
     * Calligraphy Chisel, Textured Graphite Pencil, and Charcoal Spray.
     * Dynamically scales step distance to the ACTUAL current stamp radius (never leaving
     * gaps when pressure/taper narrows the tip!) and connects graphite cores continuously.
     */
    private fun renderAdaptiveContinuousStamps(
        canvas: Canvas,
        pts: List<StrokePoint>,
        brush: BrushConfig,
        colorArgb: Int,
        isEraser: Boolean,
        scale: Float,
        baseR: Float,
        strokeSeed: Int,
        overrideOpaqueFill: Boolean,
        effectiveOpacity: Float,
        cursor: StrokeRenderCursor?
    ) {
        val paint = obtainStrokePaint()
        paint.shader = null
        paint.colorFilter = null
        paint.alpha = 255
        if (isEraser) {
            paint.xfermode = clearXfermode
            paint.color = Color.BLACK
        } else {
            paint.xfermode = null
            paint.color = colorArgb
        }

        val linePaint = obtainLinePaint()
        linePaint.shader = null
        linePaint.colorFilter = null
        linePaint.xfermode = null

        val maxConfiguredStepPx = max(0.6f, brush.baseSizePx * brush.spacing.coerceIn(0.05f, 1.0f) * scale)

        // Single dot tap
        if (pts.size == 1) {
            if (cursor != null && cursor.drewSingleDot) return
            val p = pts[0]
            drawNibStamp(
                canvas = canvas,
                paint = paint,
                brush = brush,
                colorArgb = colorArgb,
                isEraser = isEraser,
                cx = p.x * scale,
                cy = p.y * scale,
                baseRadius = baseR,
                pressure = p.pressure,
                tilt = p.tilt,
                orientation = p.orientation,
                travelAngleRad = 0f,
                taperFactor = 1f,
                stampSeed = strokeSeed,
                overrideOpaqueFill = overrideOpaqueFill,
                effectiveOpacity = effectiveOpacity,
                flowScale = 1f
            )
            if (cursor != null) {
                cursor.drewSingleDot = true
                cursor.segmentIndex = 0
            }
            return
        }

        val totalSegments = pts.size - 1
        var stampCounter = cursor?.stampCounter ?: 0
        var leftoverDist = cursor?.leftoverDist ?: 0f
        var i = (cursor?.segmentIndex ?: 0).coerceIn(0, totalSegments)
        val smoothFactor = brush.smoothing.coerceIn(0f, 0.95f)
        val r = Color.red(colorArgb)
        val g = Color.green(colorArgb)
        val b = Color.blue(colorArgb)

        var prevCoreX = Float.NaN
        var prevCoreY = Float.NaN

        while (i < totalSegments) {
            val p0 = pts[i]
            val p1 = pts[i + 1]
            val prev = if (i > 0) pts[i - 1] else p0
            val next = if (i + 2 < pts.size) pts[i + 2] else p1

            val x0 = p0.x * scale
            val y0 = p0.y * scale
            val x1 = p1.x * scale
            val y1 = p1.y * scale

            val segDist = hypot(x1 - x0, y1 - y0)
            if (segDist < 0.01f) {
                i++
                continue
            }

            val travelAngle = atan2(y1 - y0, x1 - x0)
            val ctrlX = ((x0 + x1) * 0.5f) + ((x0 - prev.x * scale) - (next.x * scale - x1)) * (0.12f * smoothFactor)
            val ctrlY = ((y0 + y1) * 0.5f) + ((y0 - prev.y * scale) - (next.y * scale - y1)) * (0.12f * smoothFactor)

            var distAlong = leftoverDist
            while (distAlong <= segDist) {
                val t = (distAlong / segDist).coerceIn(0f, 1f)
                val invT = 1f - t
                val sx = (invT * invT * x0) + (2f * invT * t * ctrlX) + (t * t * x1)
                val sy = (invT * invT * y0) + (2f * invT * t * ctrlY) + (t * t * y1)

                val interpPressure = p0.pressure + (p1.pressure - p0.pressure) * t
                val interpTilt = p0.tilt + (p1.tilt - p0.tilt) * t
                val interpOrient = p0.orientation + (p1.orientation - p0.orientation) * t
                val globalProgress = (i + t) / totalSegments.toFloat()
                val taperFactor = computeTaper(globalProgress, brush.taper)
                noteDynamics(p0, p1, brush)

                val currentRadius = computeStampRadius(baseR, brush, interpPressure, interpTilt, taperFactor)

                // Normalize airbrush/soft flow slightly when adaptive stepping is denser than nominal
                val spacingScale = dynamicsLocal.get()?.spacingScale ?: 1f
                val adaptiveStep = computeAdaptiveStepPx(brush, currentRadius, maxConfiguredStepPx) * spacingScale
                val rendererVersion = renderContext.get()?.version ?: 0
                val responseFlow = if (rendererVersion >= 4) {
                    val curveScale = if (brush.flowCurve == com.trazo.data.model.ResponseCurve.LEGACY) {
                        1f
                    } else {
                        BrushResponse.mapUnit(interpPressure, brush.flowCurve)
                    }
                    brush.flow.coerceIn(0.05f, 1f) * (dynamicsLocal.get()?.flowScale ?: 1f) * curveScale
                } else {
                    1f
                }
                val flowScale = if (brush.nibShape == BrushNibShape.AIRBRUSH_SOFT ||
                    (brush.nibShape == BrushNibShape.ROUND && brush.hardness < 0.70f)
                ) {
                    (adaptiveStep / max(0.65f, currentRadius * 0.34f)).coerceIn(0.24f, 1.0f) * responseFlow
                } else {
                    responseFlow
                }

                // Draw continuous graphite pencil core line so pencil feels organic and never dotted
                if (!isEraser && brush.nibShape == BrushNibShape.TEXTURED_GRAIN) {
                    if (!prevCoreX.isNaN()) {
                        val coreAlpha = (computeStampAlpha(brush, interpPressure) * 0.42f).toInt().coerceIn(4, 255)
                        linePaint.strokeWidth = max(1.0f, currentRadius * 1.45f)
                        linePaint.color = Color.argb(coreAlpha, r, g, b)
                        canvas.drawLine(prevCoreX, prevCoreY, sx, sy, linePaint)
                    }
                    prevCoreX = sx
                    prevCoreY = sy
                }

                drawNibStamp(
                    canvas = canvas,
                    paint = paint,
                    brush = brush,
                    colorArgb = colorArgb,
                    isEraser = isEraser,
                    cx = sx,
                    cy = sy,
                    baseRadius = baseR,
                    pressure = interpPressure,
                    tilt = interpTilt,
                    orientation = interpOrient,
                    travelAngleRad = travelAngle,
                    taperFactor = taperFactor,
                    stampSeed = strokeSeed xor (stampCounter * 7919),
                    overrideOpaqueFill = overrideOpaqueFill,
                    effectiveOpacity = effectiveOpacity,
                    flowScale = flowScale
                )

                stampCounter++
                distAlong += adaptiveStep
            }
            leftoverDist = max(0f, distAlong - segDist)
            i++
        }
        if (cursor != null) {
            cursor.segmentIndex = i
            cursor.leftoverDist = leftoverDist
            cursor.stampCounter = stampCounter
            cursor.drewSingleDot = true
        }
    }

    private fun computeAdaptiveStepPx(
        brush: BrushConfig,
        currentRadius: Float,
        maxConfiguredStepPx: Float
    ): Float {
        return when (brush.nibShape) {
            BrushNibShape.FLAT_CHISEL -> {
                val minor = max(0.9f, currentRadius * (0.28f + 0.25f * (1f - brush.hardness)))
                min(maxConfiguredStepPx, max(0.45f, minor * 0.42f))
            }
            BrushNibShape.AIRBRUSH_SOFT -> {
                min(maxConfiguredStepPx, max(0.65f, currentRadius * 0.14f))
            }
            BrushNibShape.ROUND -> {
                min(maxConfiguredStepPx, max(0.50f, currentRadius * 0.14f))
            }
            BrushNibShape.TEXTURED_GRAIN -> {
                min(maxConfiguredStepPx, max(0.75f, currentRadius * 0.30f))
            }
            BrushNibShape.SPRAY_SCATTER -> {
                min(maxConfiguredStepPx, max(0.9f, currentRadius * 0.38f))
            }
            BrushNibShape.BRISTLE -> {
                min(maxConfiguredStepPx, max(0.7f, currentRadius * 0.25f))
            }
            BrushNibShape.SMUDGE -> {
                min(maxConfiguredStepPx, max(0.65f, currentRadius * 0.14f))
            }
        }
    }

    private fun noteDynamics(from: StrokePoint, to: StrokePoint, brush: BrushConfig) {
        dynamicsLocal.set(
            BrushResponse.dynamics(
                from = from,
                to = to,
                brush = brush,
                rendererVersion = renderContext.get()?.version ?: 0
            )
        )
    }

    private fun averageDynamics(
        points: List<StrokePoint>,
        brush: BrushConfig,
        rendererVersion: Int
    ): BrushDynamics {
        if (rendererVersion < 4 || points.size < 2) return BrushDynamics.NEUTRAL
        var totalDistance = 0f
        var opacity = 0f
        var flow = 0f
        for (index in 0 until points.lastIndex) {
            val from = points[index]
            val to = points[index + 1]
            val distance = hypot(to.x - from.x, to.y - from.y)
            if (distance <= 0.001f) continue
            val dynamics = BrushResponse.dynamics(from, to, brush, rendererVersion)
            totalDistance += distance
            opacity += dynamics.opacityScale * distance
            flow += dynamics.flowScale * distance
        }
        if (totalDistance <= 0.001f) return BrushDynamics.NEUTRAL
        return BrushDynamics(
            opacityScale = opacity / totalDistance,
            flowScale = flow / totalDistance
        )
    }

    private fun computeStampRadius(
        baseR: Float,
        brush: BrushConfig,
        pressure: Float,
        tilt: Float,
        taperFactor: Float
    ): Float {
        val version = renderContext.get()?.version ?: 0
        val sizeFromPressure = BrushResponse.sizeFactor(
            pressure = pressure,
            sensitivity = brush.pressureSizeSensitivity,
            curve = brush.sizeCurve,
            rendererVersion = version
        )
        val tiltNorm = (tilt / (PI.toFloat() * 0.5f)).coerceIn(0f, 1f)
        val tiltExpansion = 1f + (tiltNorm * brush.tiltSensitivity * 1.15f)
        val velocity = if (version >= 4) dynamicsLocal.get()?.sizeScale ?: 1f else 1f
        return (baseR * sizeFromPressure * taperFactor * tiltExpansion * velocity).coerceAtLeast(0.5f)
    }

    private fun computeStampAlpha(brush: BrushConfig, pressure: Float): Int {
        val version = renderContext.get()?.version ?: 0
        val opFromPressure = BrushResponse.opacityFactor(
            pressure = pressure,
            sensitivity = brush.pressureOpacitySensitivity,
            curve = brush.opacityCurve,
            rendererVersion = version
        )
        val velocity = if (version >= 4) dynamicsLocal.get()?.opacityScale ?: 1f else 1f
        // Flow is applied once, by the ribbon alpha or by the stamp flowScale.
        val finalOpacity = (brush.opacity * opFromPressure * velocity).coerceIn(0.02f, 1.0f)
        return (finalOpacity * 255f).toInt().coerceIn(2, 255)
    }

    private fun computeAveragePressure(pts: List<StrokePoint>): Float {
        if (pts.isEmpty()) return 0.72f
        val step = max(1, pts.size / 16)
        var sum = 0f
        var count = 0
        var idx = 0
        while (idx < pts.size) {
            sum += pts[idx].pressure.coerceIn(0.05f, 1.0f)
            count++
            idx += step
        }
        return if (count > 0) sum / count else 0.72f
    }

    private fun computeStrokeBounds(pts: List<StrokePoint>, scale: Float, pad: Float): RectF {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (p in pts) {
            val x = p.x * scale
            val y = p.y * scale
            if (x < minX) minX = x
            if (y < minY) minY = y
            if (x > maxX) maxX = x
            if (y > maxY) maxY = y
        }
        val rect = boundsRectLocal.get() ?: RectF().also { boundsRectLocal.set(it) }
        rect.set(minX - pad, minY - pad, maxX + pad, maxY + pad)
        return rect
    }

    private fun computeTaper(progress: Float, taperStrength: Float): Float {
        if (taperStrength <= 0.01f) return 1f
        val zone = 0.16f * taperStrength
        val edge = min(progress, 1f - progress)
        if (edge >= zone) return 1f
        val norm = (edge / zone).coerceIn(0f, 1f)
        return 0.22f + 0.78f * norm
    }

    private fun drawNibStamp(
        canvas: Canvas,
        paint: Paint,
        brush: BrushConfig,
        colorArgb: Int,
        isEraser: Boolean,
        cx: Float,
        cy: Float,
        baseRadius: Float,
        pressure: Float,
        tilt: Float,
        orientation: Float,
        travelAngleRad: Float,
        taperFactor: Float,
        stampSeed: Int,
        overrideOpaqueFill: Boolean,
        effectiveOpacity: Float,
        flowScale: Float
    ) {
        val version = renderContext.get()?.version ?: 0
        val radius = computeStampRadius(baseRadius, brush, pressure, tilt, taperFactor)
        val opFromPressure = if (overrideOpaqueFill) {
            1f
        } else {
            BrushResponse.opacityFactor(
                pressure = pressure,
                sensitivity = brush.pressureOpacitySensitivity,
                curve = brush.opacityCurve,
                rendererVersion = version
            )
        }
        val velocityOpacity = if (version >= 4 && !overrideOpaqueFill) dynamicsLocal.get()?.opacityScale ?: 1f else 1f
        val finalOpacity = if (overrideOpaqueFill) {
            1f
        } else {
            (effectiveOpacity * opFromPressure * velocityOpacity).coerceIn(0.02f, 1.0f)
        }
        val paintColor = pickupColor(brush, colorArgb, cx, cy)
        if (!isEraser && brush.nibShape == BrushNibShape.SMUDGE && Color.alpha(paintColor) == 0) return

        // Deterministic scatter offset
        val scatterOffset = if (brush.scatter > 0.01f) radius * brush.scatter * 1.4f else 0f
        val drawX = cx + (hashFloat(stampSeed) * 2f - 1f) * scatterOffset
        val drawY = cy + (hashFloat(stampSeed * 31 + 17) * 2f - 1f) * scatterOffset

        val r = Color.red(paintColor)
        val g = Color.green(paintColor)
        val b = Color.blue(paintColor)
        val baseAlpha = (finalOpacity * 255f).toInt().coerceIn(2, 255)
        paint.alpha = 255

        if (isEraser) {
            paint.shader = null
            paint.alpha = baseAlpha
            canvas.drawCircle(drawX, drawY, radius, paint)
            return
        }

        when (brush.nibShape) {
            BrushNibShape.ROUND -> {
                if (brush.hardness < 0.70f && radius > 2.0f) {
                    val softAlpha = (baseAlpha * 0.75f * flowScale).toInt().coerceIn(2, 255)
                    val stamp = if (brush.hardness < 0.40f) softStamp else mediumStamp
                    drawTintedStamp(canvas, stamp, drawX, drawY, radius * 1.08f, r, g, b, softAlpha)
                } else {
                    paint.shader = null
                    paint.color = Color.argb(baseAlpha, r, g, b)
                    val tip = if (version >= 4) BrushTipLibrary.bitmapFor(brush.tipImageId) else null
                    if (tip != null) {
                        drawTintedStamp(canvas, tip, drawX, drawY, radius, r, g, b, baseAlpha)
                    } else {
                        drawOrientedNib(canvas, paint, brush, drawX, drawY, radius, tilt, orientation, stampSeed, version) {
                            canvas.drawCircle(0f, 0f, radius, paint)
                        }
                    }
                }
            }

            BrushNibShape.FLAT_CHISEL -> {
                paint.shader = null
                paint.color = Color.argb(baseAlpha, r, g, b)
                val angleDeg = brush.nibAngleDeg + Math.toDegrees(orientation.toDouble()).toFloat() * brush.tiltSensitivity * 0.35f
                val oval = ovalRectLocal.get() ?: RectF().also { ovalRectLocal.set(it) }
                val major = radius * 1.35f
                val minor = max(1.0f, radius * (0.28f + 0.25f * (1f - brush.hardness)))
                oval.set(-major, -minor, major, minor)
                canvas.save()
                canvas.translate(drawX, drawY)
                canvas.rotate(angleDeg)
                canvas.drawOval(oval, paint)
                canvas.restore()
            }

            BrushNibShape.AIRBRUSH_SOFT -> {
                val flowAlpha = (baseAlpha * 0.36f * flowScale).toInt().coerceIn(1, 255)
                drawTintedStamp(
                    canvas = canvas,
                    stamp = airStamp,
                    cx = drawX,
                    cy = drawY,
                    radius = max(1.5f, radius * 1.30f),
                    r = r,
                    g = g,
                    b = b,
                    alpha = flowAlpha
                )
            }

            BrushNibShape.TEXTURED_GRAIN -> {
                paint.shader = null
                // Continuous core line is already drawn along the path; overlay crisp graphite grain
                val grainCount = (5 + (radius * 0.65f).toInt()).coerceIn(5, 16)
                val grainAlpha = (baseAlpha * 0.70f).toInt().coerceIn(4, 255)
                paint.color = Color.argb(grainAlpha, r, g, b)
                for (k in 0 until grainCount) {
                    val s = stampSeed + k * 997
                    val ang = hashFloat(s) * 2f * PI.toFloat()
                    val dist = hashFloat(s + 13) * radius
                    val dotR = max(0.55f, radius * (0.10f + hashFloat(s + 29) * 0.16f))
                    canvas.drawCircle(drawX + cos(ang) * dist, drawY + sin(ang) * dist, dotR, paint)
                }
            }

            BrushNibShape.BRISTLE -> {
                // Handled by renderContinuousBristleStroke
                paint.shader = null
                paint.color = Color.argb(baseAlpha, r, g, b)
                canvas.drawCircle(drawX, drawY, radius, paint)
            }

            BrushNibShape.SPRAY_SCATTER -> {
                paint.shader = null
                val particleCount = (6 + (radius * 0.8f).toInt()).coerceIn(6, 20)
                for (k in 0 until particleCount) {
                    val s = stampSeed + k * 577
                    val ang = hashFloat(s) * 2f * PI.toFloat()
                    val radial = hashFloat(s + 19) * hashFloat(s + 37) * radius * 1.45f
                    val pSize = max(0.7f, radius * (0.09f + hashFloat(s + 53) * 0.22f))
                    val pAlpha = (baseAlpha * (0.35f + 0.65f * hashFloat(s + 79))).toInt().coerceIn(4, 255)
                    paint.color = Color.argb(pAlpha, r, g, b)
                    canvas.drawCircle(drawX + cos(ang) * radial, drawY + sin(ang) * radial, pSize, paint)
                }
            }

            BrushNibShape.SMUDGE -> {
                val flowAlpha = (baseAlpha * 0.55f * flowScale).toInt().coerceIn(1, 255)
                drawTintedStamp(
                    canvas = canvas,
                    stamp = softStamp,
                    cx = drawX,
                    cy = drawY,
                    radius = max(1.5f, radius * 1.15f),
                    r = r,
                    g = g,
                    b = b,
                    alpha = flowAlpha
                )
            }
        }
        if (version >= RENDERER_VERSION && brush.grainImageId.isNotBlank() && brush.nibShape != BrushNibShape.SMUDGE) {
            val grain = BrushTipLibrary.bitmapFor(brush.grainImageId)
            if (grain != null) {
                drawTintedStamp(
                    canvas = canvas,
                    stamp = grain,
                    cx = drawX,
                    cy = drawY,
                    radius = radius,
                    r = r,
                    g = g,
                    b = b,
                    alpha = (baseAlpha * 0.4f).toInt().coerceIn(2, 255)
                )
            }
        }
    }

    /**
     * Generates a lightweight ARGB_8888 thumbnail bitmap (max 512px) for fast, low-RAM gallery scrolling.
     */
    fun renderThumbnail(project: CanvasProjectData, maxDimension: Int = 512): Bitmap {
        val longest = max(project.widthPx, project.heightPx).coerceAtLeast(1)
        val scale = (maxDimension.toFloat() / longest.toFloat()).coerceAtMost(1f)
        val w = max(1, (project.widthPx * scale).toInt())
        val h = max(1, (project.heightPx * scale).toInt())

        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bitmap.density = Bitmap.DENSITY_NONE
        val canvas = Canvas(bitmap)
        renderProject(canvas, project, scale, destination = bitmap)
        return bitmap
    }

    private fun createDocumentBitmap(width: Int, height: Int): Bitmap {
        return Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888).also {
            it.density = Bitmap.DENSITY_NONE
        }
    }

    private fun pickupColor(brush: BrushConfig, colorArgb: Int, x: Float, y: Float): Int {
        val context = renderContext.get() ?: return colorArgb
        if (context.version < RENDERER_VERSION) return colorArgb
        val destination = context.destination
        if (destination == null || destination.isRecycled) return colorArgb
        val px = DocumentCoordinates.toPixel(x, context.destinationScale, destination.width)
        val py = DocumentCoordinates.toPixel(y, context.destinationScale, destination.height)
        val under = destination.getPixel(px, py)
        if (brush.nibShape == BrushNibShape.SMUDGE) {
            return if ((under ushr 24) == 0) Color.TRANSPARENT else under
        }
        if (brush.wetMix > 0.01f) return BrushResponse.mixWet(colorArgb, under, brush.wetMix)
        return colorArgb
    }

    private fun drawOrientedNib(
        canvas: Canvas,
        paint: Paint,
        brush: BrushConfig,
        x: Float,
        y: Float,
        radius: Float,
        tilt: Float,
        orientation: Float,
        stampSeed: Int,
        version: Int,
        draw: () -> Unit
    ) {
        if (version < RENDERER_VERSION || (brush.tiltSensitivity <= 0.01f && brush.rotationJitter <= 0.01f)) {
            canvas.drawCircle(x, y, radius, paint)
            return
        }
        val tiltNorm = (tilt / (PI.toFloat() * 0.5f)).coerceIn(0f, 1f)
        val stretch = 1f + tiltNorm * brush.tiltSensitivity * 0.45f
        val jitter = if (brush.rotationJitter > 0.01f) {
            BrushTipLibrary.rotationRadians(stampSeed) * brush.rotationJitter
        } else {
            0f
        }
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(Math.toDegrees((orientation + jitter).toDouble()).toFloat())
        canvas.scale(stretch, 1f)
        try {
            draw()
        } finally {
            canvas.restore()
        }
    }

    private fun rasterPaintFor(source: Bitmap, destination: RectF): Paint {
        val oneToOne = abs(source.width - destination.width()) < 1.5f &&
            abs(source.height - destination.height()) < 1.5f
        return if (oneToOne) rasterPaintUnfiltered() else rasterPaint()
    }

    private fun rasterPaintUnfiltered(): Paint {
        return rasterPaintUnfilteredLocal.get() ?: Paint(Paint.ANTI_ALIAS_FLAG).also {
            rasterPaintUnfilteredLocal.set(it)
        }
    }

    private fun rasterPaint(): Paint {
        return rasterPaintLocal.get() ?: Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).also {
            rasterPaintLocal.set(it)
        }
    }

    private fun obtainStrokePaint(): Paint {
        return strokePaintLocal.get() ?: Paint(Paint.ANTI_ALIAS_FLAG).also {
            it.style = Paint.Style.FILL
            strokePaintLocal.set(it)
        }
    }

    private fun obtainLinePaint(): Paint {
        return linePaintLocal.get() ?: Paint(Paint.ANTI_ALIAS_FLAG).also {
            it.style = Paint.Style.STROKE
            it.strokeCap = Paint.Cap.ROUND
            it.strokeJoin = Paint.Join.ROUND
            linePaintLocal.set(it)
        }
    }

    private fun obtainLayerAlphaPaint(alpha: Int): Paint {
        val p = layerAlphaPaintLocal.get() ?: Paint(Paint.ANTI_ALIAS_FLAG).also {
            layerAlphaPaintLocal.set(it)
        }
        p.alpha = alpha.coerceIn(0, 255)
        p.xfermode = null
        return p
    }

    private fun obtainEraserLayerPaint(alpha: Int): Paint = obtainLayerAlphaPaint(alpha).apply {
        xfermode = dstOutXfermode
    }

    /**
     * Smooth 12-stop feathered radial disc (zero harsh inner circle ring).
     */
    private fun createSmoothRadialStamp(hardness: Float): Bitmap {
        val size = 128
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val radius = size * 0.5f
        val stopsCount = 12
        val colors = IntArray(stopsCount)
        val stops = FloatArray(stopsCount)
        val h = hardness.coerceIn(0.05f, 0.92f)
        for (i in 0 until stopsCount) {
            val t = i.toFloat() / (stopsCount - 1f)
            stops[i] = t
            val alphaF = if (t <= h) {
                1f
            } else {
                val u = ((t - h) / (1f - h)).coerceIn(0f, 1f)
                // Quintic smoothstep falloff to 0 for butter-smooth feathered blending
                val s = 1f - (u * u * u * (u * (u * 6f - 15f) + 10f))
                s.coerceIn(0f, 1f)
            }
            colors[i] = Color.argb((alphaF * 255f).toInt().coerceIn(0, 255), 255, 255, 255)
        }
        paint.shader = RadialGradient(radius, radius, radius, colors, stops, Shader.TileMode.CLAMP)
        canvas.drawCircle(radius, radius, radius, paint)
        bitmap.density = Bitmap.DENSITY_NONE
        return bitmap
    }

    /**
     * Pure Gaussian bell radial stamp for Airbrush & Watercolor wash — blends smoothly with
     * zero visible circular edge or inner ring.
     */
    private fun createGaussianAirStamp(): Bitmap {
        val size = 128
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val radius = size * 0.5f
        val stopsCount = 14
        val colors = IntArray(stopsCount)
        val stops = FloatArray(stopsCount)
        val edgeVal = exp(-4.5)
        for (i in 0 until stopsCount) {
            val t = i.toFloat() / (stopsCount - 1f)
            stops[i] = t
            val raw = exp(-4.5 * t * t)
            val norm = ((raw - edgeVal) / (1.0 - edgeVal)).toFloat().coerceIn(0f, 1f)
            colors[i] = Color.argb((norm * 255f).toInt().coerceIn(0, 255), 255, 255, 255)
        }
        paint.shader = RadialGradient(radius, radius, radius, colors, stops, Shader.TileMode.CLAMP)
        canvas.drawCircle(radius, radius, radius, paint)
        bitmap.density = Bitmap.DENSITY_NONE
        return bitmap
    }

    /**
     * Draws a tinted radial stamp using an exact RGB-only ColorFilter and continuous Paint.alpha
     * (no quantized alpha steps, so low-opacity airbrush & watercolor never band or vanish).
     */
    private fun drawTintedStamp(
        canvas: Canvas,
        stamp: Bitmap,
        cx: Float,
        cy: Float,
        radius: Float,
        r: Int,
        g: Int,
        b: Int,
        alpha: Int
    ) {
        val paint = stampPaintLocal.get() ?: Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).also {
            stampPaintLocal.set(it)
        }
        paint.colorFilter = rgbFilterFor(r, g, b)
        paint.alpha = alpha.coerceIn(1, 255)
        val rect = stampRectLocal.get() ?: RectF().also { stampRectLocal.set(it) }
        rect.set(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawBitmap(stamp, null, rect, paint)
    }

    private fun rgbFilterFor(r: Int, g: Int, b: Int): PorterDuffColorFilter {
        val rgbKey = Color.rgb(r, g, b)
        val map = rgbFilterLocal.get() ?: HashMap<Int, PorterDuffColorFilter>(32).also { rgbFilterLocal.set(it) }
        if (map.size > 48) map.clear()
        return map.getOrPut(rgbKey) { PorterDuffColorFilter(rgbKey, PorterDuff.Mode.SRC_IN) }
    }

    private fun hashFloat(seed: Int): Float {
        var x = seed
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        return ((x and 0x7FFFFFFF) % 10000) / 10000f
    }
}
