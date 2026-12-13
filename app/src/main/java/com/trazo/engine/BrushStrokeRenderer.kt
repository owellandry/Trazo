package com.trazo.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
import com.trazo.data.model.DrawingLayer
import com.trazo.data.model.DrawingStroke
import com.trazo.data.model.StrokePoint
import java.io.File
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Resolution-independent pro brush renderer.
 * Renders both imported raster layers (e.g. Sony Sketch .sktz layers) and vector strokes
 * identically across working preview buffers, gallery thumbnails, timelapse playback/MP4,
 * brush test pad, and full 4K transparent PNG exports.
 */
/**
 * Continues a stroke that is already partly stamped, so live drawing only paints new points.
 */
class StrokeRenderCursor {
    var segmentIndex: Int = 0
    var leftoverDist: Float = 0f
    var stampCounter: Int = 0
    var drewSingleDot: Boolean = false

    fun reset() {
        segmentIndex = 0
        leftoverDist = 0f
        stampCounter = 0
        drewSingleDot = false
    }
}

object BrushStrokeRenderer {

    private val clearXfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    private val rasterPaintLocal = ThreadLocal<Paint>()
    private val strokePaintLocal = ThreadLocal<Paint>()
    private val stampPaintLocal = ThreadLocal<Paint>()
    private val stampRectLocal = ThreadLocal<RectF>()
    private val filterLocal = ThreadLocal<HashMap<Int, PorterDuffColorFilter>>()

    private val softStamp by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { radialStamp(coreStop = 0.40f, midAlpha = 0.58f) }
    private val mediumStamp by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { radialStamp(coreStop = 0.66f, midAlpha = 0.78f) }
    private val airStamp by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { radialStamp(coreStop = 0.20f, midAlpha = 0.32f) }

    // Bounded 28 MB LRU cache for imported raster layer bitmaps so 4K layers never trigger OOM
    private val rasterLayerCache = object : LruCache<String, Bitmap>(28 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }

    fun evictRasterCache() {
        rasterLayerCache.evictAll()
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

    /**
     * Renders an entire project (respecting raster layers, stroke layers, layer opacity,
     * visibility, and alpha transparency) onto [targetCanvas] scaled from native coordinates by [scale].
     *
     * @param maxStrokes Optional stroke count cap (used by Timelapse playback & MP4 export)
     * @param lastStrokePointFraction Optional 0f..1f fraction of points for the final stroke
     * @param forceTransparentBackground If true, skips drawing the paper background color (pure alpha PNG export)
     * @param maxVisibleRasterLayers Optional cap for progressive layer reveal in Timelapse on imported artworks
     */
    fun renderProject(
        targetCanvas: Canvas,
        project: CanvasProjectData,
        scale: Float,
        maxStrokes: Int = project.strokes.size,
        lastStrokePointFraction: Float = 1f,
        forceTransparentBackground: Boolean = false,
        maxVisibleRasterLayers: Int = project.layers.size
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
        val destRect = RectF(0f, 0f, widthF, heightF)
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

            layerPaint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255f).toInt()
            val saveCount = targetCanvas.saveLayer(0f, 0f, widthF, heightF, layerPaint)
            try {
                if (shouldDrawRaster && rasterPath != null) {
                    val bmp = loadRasterBitmap(rasterPath, targetW, targetH)
                    if (bmp != null && !bmp.isRecycled) {
                        val srcRect = Rect(0, 0, bmp.width, bmp.height)
                        targetCanvas.drawBitmap(bmp, srcRect, destRect, rasterPaint())
                    }
                }
                if (layerStrokes != null) {
                    for ((stroke, fraction) in layerStrokes) {
                        renderStroke(
                            canvas = targetCanvas,
                            stroke = stroke,
                            scale = scale,
                            pointFraction = fraction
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
    fun renderStroke(
        canvas: Canvas,
        stroke: DrawingStroke,
        scale: Float = 1f,
        pointFraction: Float = 1f,
        cursor: StrokeRenderCursor? = null
    ) {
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
        val paint = obtainStrokePaint()
        paint.shader = null
        paint.colorFilter = null
        paint.alpha = 255
        if (stroke.isEraser || brush.isEraser) {
            paint.xfermode = clearXfermode
            paint.color = Color.BLACK
        } else {
            paint.xfermode = null
            paint.color = stroke.colorArgb
        }

        val baseR = (brush.baseSizePx * 0.5f * scale).coerceAtLeast(0.6f)
        val stepPx = max(0.8f, brush.baseSizePx * brush.spacing.coerceIn(0.05f, 1.0f) * scale)
        val strokeSeed = stroke.id.hashCode()
        val isEraser = stroke.isEraser || brush.isEraser

        // Single dot tap
        if (pts.size == 1) {
            if (cursor != null && cursor.drewSingleDot) return
            val p = pts[0]
            drawNibStamp(
                canvas = canvas,
                paint = paint,
                brush = brush,
                colorArgb = stroke.colorArgb,
                isEraser = isEraser,
                cx = p.x * scale,
                cy = p.y * scale,
                baseRadius = baseR,
                pressure = p.pressure,
                tilt = p.tilt,
                orientation = p.orientation,
                travelAngleRad = 0f,
                taperFactor = 1f,
                stampSeed = strokeSeed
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

        while (i < totalSegments) {
            val p0 = pts[i]
            val p1 = pts[i + 1]
            // Midpoint quadratic smoothing for silky organic curves
            val prev = if (i > 0) pts[i - 1] else p0
            val next = if (i + 2 < pts.size) pts[i + 2] else p1

            val x0 = p0.x * scale
            val y0 = p0.y * scale
            val x1 = p1.x * scale
            val y1 = p1.y * scale

            val segDist = hypot(x1 - x0, y1 - y0)
            if (segDist < 0.01f) {
                leftoverDist = 0f
                i++
                continue
            }

            val travelAngle = atan2(y1 - y0, x1 - x0)
            val smoothFactor = brush.smoothing.coerceIn(0f, 0.95f)

            // Control point derived from neighboring tangent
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

                // Smooth taper at stroke start and end
                val globalProgress = (i + t) / totalSegments.toFloat()
                val taperFactor = computeTaper(globalProgress, brush.taper)

                drawNibStamp(
                    canvas = canvas,
                    paint = paint,
                    brush = brush,
                    colorArgb = stroke.colorArgb,
                    isEraser = stroke.isEraser || brush.isEraser,
                    cx = sx,
                    cy = sy,
                    baseRadius = baseR,
                    pressure = interpPressure,
                    tilt = interpTilt,
                    orientation = interpOrient,
                    travelAngleRad = travelAngle,
                    taperFactor = taperFactor,
                    stampSeed = strokeSeed xor (stampCounter * 7919)
                )

                stampCounter++
                distAlong += stepPx
            }
            leftoverDist = distAlong - segDist
            i++
        }
        if (cursor != null) {
            cursor.segmentIndex = i
            cursor.leftoverDist = leftoverDist
            cursor.stampCounter = stampCounter
            cursor.drewSingleDot = true
        }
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
        stampSeed: Int
    ) {
        val pNorm = pressure.coerceIn(0.05f, 1.0f)
        val sizeFromPressure = (1f - brush.pressureSizeSensitivity) + brush.pressureSizeSensitivity * (0.22f + 0.88f * pNorm)
        val tiltNorm = (tilt / (PI.toFloat() * 0.5f)).coerceIn(0f, 1f)
        val tiltExpansion = 1f + (tiltNorm * brush.tiltSensitivity * 1.15f)

        val radius = (baseRadius * sizeFromPressure * taperFactor * tiltExpansion).coerceAtLeast(0.5f)

        val opFromPressure = (1f - brush.pressureOpacitySensitivity) + brush.pressureOpacitySensitivity * (0.15f + 0.85f * pNorm)
        val finalOpacity = (brush.opacity * opFromPressure).coerceIn(0.02f, 1.0f)

        // Deterministic scatter offset
        val scatterOffset = if (brush.scatter > 0.01f) radius * brush.scatter * 1.4f else 0f
        val drawX = cx + (hashFloat(stampSeed) * 2f - 1f) * scatterOffset
        val drawY = cy + (hashFloat(stampSeed * 31 + 17) * 2f - 1f) * scatterOffset

        val r = Color.red(colorArgb)
        val g = Color.green(colorArgb)
        val b = Color.blue(colorArgb)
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
                if (!isEraser && brush.hardness < 0.82f && radius > 2.5f) {
                    val softAlpha = (baseAlpha * 0.85f).toInt().coerceIn(2, 255)
                    val stamp = if (brush.hardness < 0.45f) softStamp else mediumStamp
                    drawTintedStamp(canvas, stamp, drawX, drawY, radius, Color.argb(softAlpha, r, g, b))
                } else {
                    paint.shader = null
                    paint.color = Color.argb(baseAlpha, r, g, b)
                    canvas.drawCircle(drawX, drawY, radius, paint)
                }
            }

            BrushNibShape.FLAT_CHISEL -> {
                paint.shader = null
                paint.color = Color.argb(baseAlpha, r, g, b)
                val angleDeg = brush.nibAngleDeg + Math.toDegrees(orientation.toDouble()).toFloat() * brush.tiltSensitivity * 0.35f
                canvas.save()
                canvas.translate(drawX, drawY)
                canvas.rotate(angleDeg)
                val major = radius * 1.35f
                val minor = max(1.0f, radius * (0.28f + 0.25f * (1f - brush.hardness)))
                canvas.drawOval(RectF(-major, -minor, major, minor), paint)
                canvas.restore()
            }

            BrushNibShape.AIRBRUSH_SOFT -> {
                val flowAlpha = (baseAlpha * 0.45f).toInt().coerceIn(2, 255)
                drawTintedStamp(
                    canvas = canvas,
                    stamp = airStamp,
                    cx = drawX,
                    cy = drawY,
                    radius = max(1.5f, radius * 1.25f),
                    colorArgb = Color.argb(flowAlpha, r, g, b)
                )
            }

            BrushNibShape.TEXTURED_GRAIN -> {
                paint.shader = null
                // Soft pencil core + deterministic graphite grain speckles
                val coreAlpha = (baseAlpha * 0.36f).toInt().coerceIn(2, 255)
                paint.color = Color.argb(coreAlpha, r, g, b)
                canvas.drawCircle(drawX, drawY, radius * 0.85f, paint)

                val grainCount = (4 + (radius * 0.65f).toInt()).coerceIn(4, 14)
                val grainAlpha = (baseAlpha * 0.75f).toInt().coerceIn(4, 255)
                paint.color = Color.argb(grainAlpha, r, g, b)
                for (k in 0 until grainCount) {
                    val s = stampSeed + k * 997
                    val ang = hashFloat(s) * 2f * PI.toFloat()
                    val dist = hashFloat(s + 13) * radius
                    val dotR = max(0.6f, radius * (0.12f + hashFloat(s + 29) * 0.18f))
                    canvas.drawCircle(drawX + cos(ang) * dist, drawY + sin(ang) * dist, dotR, paint)
                }
            }

            BrushNibShape.BRISTLE -> {
                paint.shader = null
                val bristleCount = 7
                val baseAngle = travelAngleRad + Math.toRadians(brush.nibAngleDeg.toDouble()).toFloat() * 0.3f
                val perpX = -sin(baseAngle)
                val perpY = cos(baseAngle)

                for (k in 0 until bristleCount) {
                    val normPos = (k / (bristleCount - 1f)) * 2f - 1f // -1..1
                    val jitter = (hashFloat(stampSeed + k * 131) - 0.5f) * 0.22f
                    val offset = (normPos + jitter) * radius * 0.9f
                    val bx = drawX + perpX * offset
                    val by = drawY + perpY * offset
                    val bristleR = max(0.8f, radius * (0.20f + 0.12f * (1f - kotlin.math.abs(normPos))))
                    val bristleAlpha = (baseAlpha * (0.55f + 0.45f * hashFloat(stampSeed + k * 71))).toInt().coerceIn(4, 255)
                    paint.color = Color.argb(bristleAlpha, r, g, b)
                    canvas.drawCircle(bx, by, bristleR, paint)
                }
            }

            BrushNibShape.SPRAY_SCATTER -> {
                paint.shader = null
                val particleCount = (6 + (radius * 0.8f).toInt()).coerceIn(6, 20)
                for (k in 0 until particleCount) {
                    val s = stampSeed + k * 577
                    val ang = hashFloat(s) * 2f * PI.toFloat()
                    // Cluster more densely near center
                    val radial = hashFloat(s + 19) * hashFloat(s + 37) * radius * 1.45f
                    val pSize = max(0.7f, radius * (0.09f + hashFloat(s + 53) * 0.22f))
                    val pAlpha = (baseAlpha * (0.35f + 0.65f * hashFloat(s + 79))).toInt().coerceIn(4, 255)
                    paint.color = Color.argb(pAlpha, r, g, b)
                    canvas.drawCircle(drawX + cos(ang) * radial, drawY + sin(ang) * radial, pSize, paint)
                }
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
        val canvas = Canvas(bitmap)
        renderProject(canvas, project, scale)
        return bitmap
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

    private fun radialStamp(coreStop: Float, midAlpha: Float): Bitmap {
        val size = 128
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val radius = size * 0.5f
        val mid = (255f * midAlpha).toInt().coerceIn(0, 255)
        paint.shader = RadialGradient(
            radius,
            radius,
            radius,
            intArrayOf(Color.WHITE, Color.argb(mid, 255, 255, 255), Color.TRANSPARENT),
            floatArrayOf(0f, coreStop.coerceIn(0.05f, 0.9f), 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(radius, radius, radius, paint)
        bitmap.density = Bitmap.DENSITY_NONE
        return bitmap
    }

    private fun drawTintedStamp(
        canvas: Canvas,
        stamp: Bitmap,
        cx: Float,
        cy: Float,
        radius: Float,
        colorArgb: Int
    ) {
        val paint = stampPaintLocal.get() ?: Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).also {
            stampPaintLocal.set(it)
        }
        paint.colorFilter = filterFor(colorArgb)
        val rect = stampRectLocal.get() ?: RectF().also { stampRectLocal.set(it) }
        rect.set(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawBitmap(stamp, null, rect, paint)
    }

    private fun filterFor(color: Int): PorterDuffColorFilter {
        val steppedAlpha = ((Color.alpha(color) / 16) * 16).coerceIn(0, 255)
        val key = Color.argb(steppedAlpha, Color.red(color), Color.green(color), Color.blue(color))
        val map = filterLocal.get() ?: HashMap<Int, PorterDuffColorFilter>(32).also { filterLocal.set(it) }
        if (map.size > 48) map.clear()
        return map.getOrPut(key) { PorterDuffColorFilter(key, PorterDuff.Mode.SRC_IN) }
    }

    private fun hashFloat(seed: Int): Float {
        var x = seed
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        return ((x and 0x7FFFFFFF) % 10000) / 10000f
    }
}
