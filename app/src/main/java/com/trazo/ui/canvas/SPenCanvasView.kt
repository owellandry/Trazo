package com.trazo.ui.canvas

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.SparseArray
import android.view.MotionEvent
import android.view.View
import com.trazo.data.model.BrushConfig
import com.trazo.data.model.CanvasProjectData
import com.trazo.data.model.DrawingStroke
import com.trazo.data.model.StrokePoint
import com.trazo.engine.BrushStrokeRenderer
import com.trazo.engine.MemoryBudgetManager
import com.trazo.engine.StrokeRenderCursor
import com.trazo.engine.WorkingBufferSpec
import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class StylusTelemetry(
    val isStylusDetected: Boolean = false,
    val isHovering: Boolean = false,
    val pressure: Float = 0f,
    val tiltDeg: Int = 0,
    val zoomPercent: Int = 100,
    val rotationDeg: Int = 0,
    val isFlippedHorizontal: Boolean = false
)

data class CanvasGestureSettings(
    val freeRotationEnabled: Boolean = true,
    val twoFingerTapUndo: Boolean = true,
    val threeFingerTapRedo: Boolean = true,
    val fourFingerTapFullscreen: Boolean = true,
    val longPressEyedropper: Boolean = true
)

/**
 * Hardware-accelerated native Android Canvas View with:
 * - Full 360° omnidirectional Free Rotation + Pinch Zoom + Pan + Horizontal Mirror Flip
 * - Procreate / ibisPaint Multi-Touch Gestures:
 *     * 2-finger tap -> Undo
 *     * 3-finger tap -> Redo
 *     * 4-finger tap -> Toggle Fullscreen Focus Mode
 *     * 2-finger pinch + twist + drag -> Zoom, Rotate & Pan (even in Solo S-Pen mode)
 *     * Long-press stationary -> Live Eyedropper Loupe sampling exact canvas pixel color
 * - Dedicated Samsung S-Pen / Stylus hardware support (4096 pressure, tilt, orientation,
 *   120Hz/240Hz batched history, side-button eraser, hover cursor, palm rejection)
 * - Memory-budgeted offscreen committed buffer with strict Bitmap recycling to prevent OOM
 */
class SPenCanvasView(context: Context) : View(context) {

    private data class SharpStrokeOverlay(
        val stroke: DrawingStroke,
        val bounds: RectF
    )

    private data class RasterRenderPlan(
        val project: CanvasProjectData,
        val overlayIdsToRemove: Set<String>
    )

    var activeBrush: BrushConfig? = null
    var activeColorArgb: Int = Color.BLACK
    var activeLayerId: String = ""
    var stylusOnlyMode: Boolean = false
    var isEraserOverride: Boolean = false
    var gestureSettings: CanvasGestureSettings = CanvasGestureSettings()

    var onStrokeCommitted: ((DrawingStroke) -> Unit)? = null
    var onTelemetryChanged: ((StylusTelemetry) -> Unit)? = null
    var onTwoFingerTapUndo: (() -> Unit)? = null
    var onThreeFingerTapRedo: (() -> Unit)? = null
    var onFourFingerTapFullscreen: (() -> Unit)? = null
    var onEyedropperColorPicked: ((Int) -> Unit)? = null

    private var currentProject: CanvasProjectData? = null
    private var bufferSpec: WorkingBufferSpec? = null
    private var committedBitmap: Bitmap? = null
    private var committedCanvas: Canvas? = null
    private var lastRenderedRevision: Int = -1
    private var bakedStrokeCount: Int = 0
    private val bakedAheadIds = HashSet<String>()
    private val pendingBake = ArrayList<DrawingStroke>()
    private var renderGeneration: Int = 0
    private var fullRenderInFlight: Boolean = false
    private var queuedProject: CanvasProjectData? = null
    private var queuedRevision: Int = -1
    private var renderThread: HandlerThread? = null
    private var renderHandler: Handler? = null
    // Recent opaque top-layer strokes stay vector-backed so releasing the stylus does not
    // replace the screen-resolution live stroke with a visibly enlarged low-resolution bitmap.
    private val sharpStrokeOverlays = ArrayList<SharpStrokeOverlay>()
    private val sharpStrokeOverlayIds = HashSet<String>()

    // Full 2D Matrix Viewport Transform:
    // canvas center -> screen (viewCenterX, viewCenterY), scaled, optionally flipped H, rotated 360°
    private var viewScale = 1f
    private var viewCenterX = 0f
    private var viewCenterY = 0f
    private var viewRotationDeg = 0f
    private var isFlippedHorizontal = false
    private var hasInitializedViewport = false

    private val canvasToScreenMatrix = Matrix()
    private val screenToCanvasMatrix = Matrix()
    private val tempPoint = FloatArray(2)
    private val bitmapSrc = Rect()
    private val bitmapDst = RectF()
    private val visibleCanvasBounds = RectF()
    private val visibleCanvasCorners = FloatArray(8)

    // Active stroke state
    private var isDrawingStroke = false
    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var strokeDownTimeMs = 0L
    private var strokeDownScreenX = 0f
    private var strokeDownScreenY = 0f
    private val activePoints = ArrayList<StrokePoint>(256)
    private var activeStrokeBrush: BrushConfig? = null
    private var activeStrokeIsEraser = false
    private var activeStrokeId = ""
    private var liveEraserPreviewBitmap: Bitmap? = null
    private var liveEraserPreviewCanvas: Canvas? = null
    private var liveEraserPreviewScale = 1f
    private val liveEraserPreviewCursor = StrokeRenderCursor()
    private val liveEraserPreviewPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 140 }
    private val liveEraserPreviewBounds = RectF()

    // Multi-touch transform & tap gesture detector state
    private var isTransforming = false
    private var prevSpan = 0f
    private var prevFocusX = 0f
    private var prevFocusY = 0f
    private var prevAngleRad = 0f
    private var gestureStartTimeMs = 0L
    private var maxPointersInGesture = 0
    private var gestureMovedBeyondTap = false
    private val pointerDownPositions = SparseArray<Pair<Float, Float>>()

    // Long-press Eyedropper loupe state
    private val uiHandler = Handler(Looper.getMainLooper())
    private var isEyedropperActive = false
    private var eyedropperScreenX = 0f
    private var eyedropperScreenY = 0f
    private var eyedropperSampledColor = Color.WHITE
    private val longPressEyedropperRunnable = Runnable {
        if (isDrawingStroke && !isTransforming && gestureSettings.longPressEyedropper && activePoints.size <= 3) {
            cancelActiveStroke()
            isEyedropperActive = true
            eyedropperScreenX = strokeDownScreenX
            eyedropperScreenY = strokeDownScreenY
            eyedropperSampledColor = sampleColorAtScreen(eyedropperScreenX, eyedropperScreenY)
            invalidate()
        }
    }

    // S-Pen Hover preview state
    private var hoverCanvasX = -1f
    private var hoverCanvasY = -1f
    private var isHovering = false
    private var stylusSeen = false
    private var lastPressure = 0f
    private var lastTiltDeg = 0

    private val tapMoveSlopPx: Float = 26f * resources.displayMetrics.density
    private val eyedropperSlopPx: Float = 14f * resources.displayMetrics.density

    // Reusable paints
    private val checkerPaint = Paint().apply {
        isAntiAlias = false
        shader = createCheckerShader()
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = Color.argb(120, 140, 150, 175)
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(90, 0, 0, 0)
    }
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val hoverRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f
        color = Color.parseColor("#36D1DC")
    }
    private val hoverInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f
        color = Color.argb(200, 255, 255, 255)
    }
    private val bgFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val loupeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val loupeRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    fun updateProject(project: CanvasProjectData, revision: Int) {
        val sizeChanged = currentProject?.widthPx != project.widthPx || currentProject?.heightPx != project.heightPx
        val previous = currentProject
        currentProject = project

        if (sizeChanged || committedBitmap == null || committedBitmap?.isRecycled == true) {
            allocateWorkingBuffer(project.widthPx, project.heightPx)
            if (width > 0 && height > 0) {
                fitCanvasToView()
            } else {
                hasInitializedViewport = false
            }
            lastRenderedRevision = -1
            bakedStrokeCount = 0
            bakedAheadIds.clear()
        }

        if (previous == null && sharpStrokeOverlays.isEmpty()) {
            seedRecentSharpOverlays(project)
        }

        if (revision == lastRenderedRevision) return

        if (fullRenderInFlight) {
            queuedProject = project
            queuedRevision = revision
            return
        }

        if (previous != null && isAppendOnly(previous, project)) {
            if (appendNewStrokes(project, revision)) {
                lastRenderedRevision = revision
                invalidate()
            }
            return
        }

        requestFullRender(project, revision)
    }

    fun resetViewport() {
        viewRotationDeg = 0f
        isFlippedHorizontal = false
        fitCanvasToView()
        invalidate()
    }

    fun resetRotationOnly() {
        viewRotationDeg = 0f
        rebuildTransformMatrices()
        emitTelemetry(force = true)
        invalidate()
    }

    fun rotateByDegrees(deltaDeg: Float) {
        viewRotationDeg = normalizeDegrees(viewRotationDeg + deltaDeg)
        rebuildTransformMatrices()
        emitTelemetry(force = true)
        invalidate()
    }

    fun toggleFlipHorizontal() {
        isFlippedHorizontal = !isFlippedHorizontal
        rebuildTransformMatrices()
        emitTelemetry(force = true)
        invalidate()
    }

    fun releaseBitmaps() {
        uiHandler.removeCallbacks(longPressEyedropperRunnable)
        renderGeneration++
        fullRenderInFlight = false
        queuedProject = null
        clearLiveEraserPreview()
        committedCanvas = null
        committedBitmap?.let { if (!it.isRecycled) it.recycle() }
        committedBitmap = null
        bakedStrokeCount = 0
        bakedAheadIds.clear()
        pendingBake.clear()
        lastRenderedRevision = -1
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            vignettePaint.shader = android.graphics.RadialGradient(
                w * 0.5f,
                h * 0.48f,
                max(w, h) * 0.78f,
                Color.parseColor("#1A1C22"),
                Color.parseColor("#0C0D10"),
                Shader.TileMode.CLAMP
            )
            if (!hasInitializedViewport && currentProject != null) {
                fitCanvasToView()
            } else if (oldw > 0 && oldh > 0) {
                // Keep canvas centered proportionally on orientation/window resize
                viewCenterX += (w - oldw) * 0.5f
                viewCenterY += (h - oldh) * 0.5f
                rebuildTransformMatrices()
            }
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        renderGeneration++
        val thread = renderThread
        renderThread = null
        renderHandler = null
        thread?.quitSafely()
        releaseBitmaps()
    }

    private fun allocateWorkingBuffer(nativeW: Int, nativeH: Int) {
        releaseBitmaps()
        val spec = MemoryBudgetManager.computeWorkingBuffer(nativeW, nativeH)
        bufferSpec = spec
        val bmp = Bitmap.createBitmap(spec.bufferWidth, spec.bufferHeight, Bitmap.Config.ARGB_8888)
        bmp.density = Bitmap.DENSITY_NONE
        committedBitmap = bmp
        committedCanvas = Canvas(bmp)
    }

    private fun isAppendOnly(previous: CanvasProjectData, project: CanvasProjectData): Boolean {
        if (previous.widthPx != project.widthPx || previous.heightPx != project.heightPx) return false
        if (previous.backgroundColorArgb != project.backgroundColorArgb) return false
        if (previous.layers.size != project.layers.size) return false
        for (index in previous.layers.indices) {
            val before = previous.layers[index]
            val after = project.layers[index]
            if (before.id != after.id || before.isVisible != after.isVisible ||
                before.opacity != after.opacity || before.rasterImagePath != after.rasterImagePath ||
                before.rasterTransform != after.rasterTransform || before.blendMode != after.blendMode ||
                before.effectsEnabled != after.effectsEnabled || before.hue != after.hue ||
                before.saturation != after.saturation || before.brightness != after.brightness
            ) {
                return false
            }
        }
        if (project.strokes.size < previous.strokes.size || project.strokes.size < bakedStrokeCount) return false
        for (index in previous.strokes.indices) {
            if (previous.strokes[index].id != project.strokes[index].id) return false
        }
        return true
    }

    /**
     * @return false when the append had to fall back to a full rebuild (eraser).
     */
    private fun appendNewStrokes(project: CanvasProjectData, revision: Int): Boolean {
        val canvas = committedCanvas ?: return false
        val scale = bufferSpec?.scaleFromNative ?: return false
        var index = bakedStrokeCount.coerceAtLeast(0)
        while (index < project.strokes.size) {
            val stroke = project.strokes[index]
            if (stroke.id in bakedAheadIds || stroke.id in sharpStrokeOverlayIds) {
                index++
                continue
            }
            val isEraser = stroke.isEraser || stroke.brush.isEraser
            if (isEraser && (!canApplyEraserIncrementally(project, stroke) || hasSharpOverlayForLayer(stroke.layerId))) {
                bakedAheadIds.clear()
                requestFullRender(project, revision)
                return false
            }
            if (!isEraser && !strokeBakesOnFlattenedTop(stroke.layerId)) {
                bakedAheadIds.clear()
                requestFullRender(project, revision)
                return false
            }
            if (!isEraser && shouldUseSharpOverlay(stroke, project)) {
                addSharpStrokeOverlay(stroke)
                index++
                continue
            }
            BrushStrokeRenderer.renderStroke(canvas, stroke, scale = scale)
            if (isEraser) pendingBake.removeAll { it.id == stroke.id }
            index++
        }
        bakedStrokeCount = project.strokes.size
        bakedAheadIds.clear()
        return true
    }

    private fun requestFullRender(project: CanvasProjectData, revision: Int) {
        val spec = bufferSpec ?: return
        val canvas = committedCanvas
        val renderPlan = buildRasterRenderPlan(project)
        val hasEraserStrokes = project.strokes.any { it.isEraser || it.brush.isEraser }
        val heavy = project.strokes.size > 60 || project.hasRasterLayers || hasEraserStrokes
        if (!heavy && canvas != null) {
            BrushStrokeRenderer.renderProject(
                targetCanvas = canvas,
                project = renderPlan.project,
                scale = spec.scaleFromNative,
                forceTransparentBackground = true
            )
            removeSharpStrokeOverlays(renderPlan.overlayIdsToRemove)
            bakedStrokeCount = project.strokes.size
            bakedAheadIds.clear()
            absorbPendingCoveredBy(project)
            lastRenderedRevision = revision
            flushPendingBake()
            invalidate()
            return
        }

        val generation = ++renderGeneration
        fullRenderInFlight = true
        val widthPx = spec.bufferWidth
        val heightPx = spec.bufferHeight
        val scale = spec.scaleFromNative
        ensureRenderThread().post {
            val rendered = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
            rendered.density = Bitmap.DENSITY_NONE
            BrushStrokeRenderer.renderProject(
                targetCanvas = Canvas(rendered),
                project = renderPlan.project,
                scale = scale,
                forceTransparentBackground = true
            )
            post {
                if (generation != renderGeneration) {
                    rendered.recycle()
                    return@post
                }
                val previousBitmap = committedBitmap
                committedBitmap = rendered
                committedCanvas = Canvas(rendered)
                if (previousBitmap != null && previousBitmap !== rendered && !previousBitmap.isRecycled) {
                    previousBitmap.recycle()
                }
                removeSharpStrokeOverlays(renderPlan.overlayIdsToRemove)
                bakedStrokeCount = project.strokes.size
                bakedAheadIds.clear()
                absorbPendingCoveredBy(project)
                fullRenderInFlight = false
                lastRenderedRevision = revision

                if (!flushPendingBake()) {
                    val latest = queuedProject
                    val latestRevision = queuedRevision
                    queuedProject = null
                    if (latest != null) {
                        requestFullRender(latest, latestRevision)
                    }
                    invalidate()
                    return@post
                }

                val deferred = queuedProject
                val deferredRevision = queuedRevision
                queuedProject = null
                if (deferred != null && deferredRevision != revision) {
                    currentProject = deferred
                    if (isAppendOnly(project, deferred)) {
                        if (!appendNewStrokes(deferred, deferredRevision)) {
                            invalidate()
                            return@post
                        }
                        lastRenderedRevision = deferredRevision
                    } else {
                        requestFullRender(deferred, deferredRevision)
                        invalidate()
                        return@post
                    }
                }
                invalidate()
            }
        }
        invalidate()
    }

    private fun absorbPendingCoveredBy(project: CanvasProjectData) {
        if (pendingBake.isEmpty()) return
        val covered = HashSet<String>(project.strokes.size)
        for (stroke in project.strokes) covered.add(stroke.id)
        pendingBake.removeAll { it.id in covered }
    }

    private fun flushPendingBake(): Boolean {
        if (pendingBake.isEmpty()) return true
        val canvas = committedCanvas ?: return true
        val scale = bufferSpec?.scaleFromNative ?: return true
        val project = currentProject
        for (stroke in pendingBake) {
            val isEraser = stroke.isEraser || stroke.brush.isEraser
            if (isEraser && (
                    project == null || !canApplyEraserIncrementally(project, stroke) ||
                        hasSharpOverlayForLayer(stroke.layerId)
                    )
            ) {
                return false
            }
            if (!isEraser && !strokeBakesOnFlattenedTop(stroke.layerId)) {
                return false
            }
            if (!isEraser && shouldUseSharpOverlay(stroke, project)) {
                addSharpStrokeOverlay(stroke)
                bakedAheadIds.add(stroke.id)
                continue
            }
            BrushStrokeRenderer.renderStroke(canvas, stroke, scale = scale)
            bakedAheadIds.add(stroke.id)
        }
        pendingBake.clear()
        return true
    }

    private fun strokeBakesOnFlattenedTop(
        layerId: String,
        project: CanvasProjectData? = currentProject
    ): Boolean {
        project ?: return false
        val top = project.layers.lastOrNull { it.isVisible && it.opacity > 0.005f } ?: return false
        return layerId == top.id && top.opacity >= 0.999999f && top.blendMode.equals("normal", ignoreCase = true)
    }

    private fun shouldUseSharpOverlay(stroke: DrawingStroke, project: CanvasProjectData?): Boolean {
        if (stroke.isEraser || stroke.brush.isEraser || !strokeBakesOnFlattenedTop(stroke.layerId, project)) return false
        val scaleFromNative = bufferSpec?.scaleFromNative ?: 1f
        return viewScale > scaleFromNative * 1.01f || hasSharpOverlayForLayer(stroke.layerId)
    }

    private fun addSharpStrokeOverlay(stroke: DrawingStroke) {
        if (stroke.points.isEmpty() || !sharpStrokeOverlayIds.add(stroke.id)) return
        var left = Float.POSITIVE_INFINITY
        var top = Float.POSITIVE_INFINITY
        var right = Float.NEGATIVE_INFINITY
        var bottom = Float.NEGATIVE_INFINITY
        stroke.points.forEach { point ->
            left = min(left, point.x)
            top = min(top, point.y)
            right = max(right, point.x)
            bottom = max(bottom, point.y)
        }
        val pad = max(4f, stroke.brush.baseSizePx * 2.5f)
        sharpStrokeOverlays.add(
            SharpStrokeOverlay(
                stroke = stroke,
                bounds = RectF(left - pad, top - pad, right + pad, bottom + pad)
            )
        )
    }

    private fun hasSharpOverlayForLayer(layerId: String): Boolean =
        sharpStrokeOverlays.any { it.stroke.layerId == layerId }

    private fun removeSharpStrokeOverlays(ids: Set<String>) {
        if (ids.isEmpty()) return
        sharpStrokeOverlays.removeAll { it.stroke.id in ids }
        sharpStrokeOverlayIds.removeAll(ids)
    }

    private fun buildRasterRenderPlan(project: CanvasProjectData): RasterRenderPlan {
        val projectStrokeIds = project.strokes.asSequence().map { it.id }.toHashSet()
        val overlayIdsToRemove = LinkedHashSet<String>()
        val overlayIdsToExclude = HashSet<String>()
        val staleIds = HashSet<String>()

        sharpStrokeOverlays.forEach { overlay ->
            val stroke = overlay.stroke
            if (stroke.id !in projectStrokeIds) {
                staleIds.add(stroke.id)
            } else {
                val index = project.strokes.indexOfFirst { it.id == stroke.id }
                val hasLaterLayerEraser = index >= 0 && project.strokes
                    .asSequence()
                    .drop(index + 1)
                    .any { later ->
                        later.layerId == stroke.layerId && (later.isEraser || later.brush.isEraser)
                    }
                if (strokeBakesOnFlattenedTop(stroke.layerId, project) && !hasLaterLayerEraser) {
                    overlayIdsToExclude.add(stroke.id)
                } else {
                    overlayIdsToRemove.add(stroke.id)
                }
            }
        }

        removeSharpStrokeOverlays(staleIds)
        val rasterProject = if (overlayIdsToExclude.isEmpty()) {
            project
        } else {
            project.copy(strokes = project.strokes.filterNot { it.id in overlayIdsToExclude })
        }
        return RasterRenderPlan(rasterProject, overlayIdsToRemove)
    }

    private fun seedRecentSharpOverlays(project: CanvasProjectData) {
        val top = project.layers.lastOrNull { it.isVisible && it.opacity > 0.005f } ?: return
        if (top.opacity < 0.999999f || !top.blendMode.equals("normal", ignoreCase = true)) return
        val topStrokes = project.strokes.filter { it.layerId == top.id }
        val lastEraserIndex = topStrokes.indexOfLast { it.isEraser || it.brush.isEraser }
        topStrokes.drop(lastEraserIndex + 1).asReversed().take(24).asReversed()
            .forEach(::addSharpStrokeOverlay)
    }

    /** Clearing the flattened buffer is exact only when one visible layer contributes pixels. */
    private fun canApplyEraserIncrementally(project: CanvasProjectData, stroke: DrawingStroke): Boolean {
        val onlyVisibleLayer = project.layers
            .asSequence()
            .filter { it.isVisible && it.opacity > 0.005f }
            .singleOrNull() ?: return false
        return stroke.layerId == onlyVisibleLayer.id
    }

    private fun prepareLiveEraserPreview() {
        clearLiveEraserPreview()
        val brush = activeStrokeBrush ?: return
        if (!activeStrokeIsEraser || brush.nibShape == com.trazo.data.model.BrushNibShape.BRISTLE ||
            width <= 0 || height <= 0
        ) return

        // Keep the transient preview bounded on large tablets; the committed render stays full quality.
        liveEraserPreviewScale = min(1f, 1600f / max(width, height).toFloat())
        val bitmapWidth = max(1, (width * liveEraserPreviewScale).roundToInt())
        val bitmapHeight = max(1, (height * liveEraserPreviewScale).roundToInt())
        val bitmap = runCatching {
            Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)
        }.getOrNull() ?: return
        bitmap.density = Bitmap.DENSITY_NONE
        val previewCanvas = Canvas(bitmap)
        previewCanvas.scale(liveEraserPreviewScale, liveEraserPreviewScale)
        previewCanvas.concat(canvasToScreenMatrix)
        currentProject?.let { project ->
            previewCanvas.clipRect(0f, 0f, project.widthPx.toFloat(), project.heightPx.toFloat())
        }
        liveEraserPreviewBitmap = bitmap
        liveEraserPreviewCanvas = previewCanvas
        liveEraserPreviewCursor.reset()
    }

    private fun updateLiveEraserPreview() {
        val canvas = liveEraserPreviewCanvas ?: return
        val brush = activeStrokeBrush ?: return
        if (activePoints.isEmpty()) return

        // The preview is a solid cyan mask with opacity applied once when composited, avoiding
        // repeated alpha buildup where incremental round-ribbon segments meet.
        val previewBrush = brush.copy(
            isEraser = false,
            opacity = 1f,
            pressureOpacitySensitivity = 0f,
            taper = 0f
        )
        val previewStroke = DrawingStroke(
            id = activeStrokeId,
            layerId = activeLayerId,
            brush = previewBrush,
            colorArgb = Color.rgb(54, 209, 220),
            isEraser = false,
            points = activePoints
        )
        BrushStrokeRenderer.renderStroke(
            canvas = canvas,
            stroke = previewStroke,
            scale = 1f,
            cursor = liveEraserPreviewCursor
        )
    }

    private fun clearLiveEraserPreview() {
        liveEraserPreviewBitmap?.let { if (!it.isRecycled) it.recycle() }
        liveEraserPreviewBitmap = null
        liveEraserPreviewCanvas = null
        liveEraserPreviewCursor.reset()
        liveEraserPreviewScale = 1f
    }

    private fun ensureRenderThread(): Handler {
        renderHandler?.let { return it }
        val thread = HandlerThread("trazo-stroke-render")
        thread.start()
        val handler = Handler(thread.looper)
        renderThread = thread
        renderHandler = handler
        return handler
    }

    private fun fitCanvasToView() {
        val project = currentProject ?: return
        if (width <= 0 || height <= 0) return
        val paddingX = width * 0.14f
        val paddingY = height * 0.22f
        val availW = max(64f, width - paddingX)
        val availH = max(64f, height - paddingY)
        viewScale = min(availW / project.widthPx.toFloat(), availH / project.heightPx.toFloat())
        viewCenterX = width * 0.5f
        viewCenterY = height * 0.5f
        hasInitializedViewport = true
        rebuildTransformMatrices()
        emitTelemetry(force = true)
    }

    private fun rebuildTransformMatrices() {
        val project = currentProject ?: return
        canvasToScreenMatrix.reset()
        canvasToScreenMatrix.postTranslate(-project.widthPx * 0.5f, -project.heightPx * 0.5f)
        canvasToScreenMatrix.postScale(if (isFlippedHorizontal) -viewScale else viewScale, viewScale)
        canvasToScreenMatrix.postRotate(viewRotationDeg)
        canvasToScreenMatrix.postTranslate(viewCenterX, viewCenterY)
        canvasToScreenMatrix.invert(screenToCanvasMatrix)
    }

    private fun screenToCanvas(sx: Float, sy: Float): Pair<Float, Float> {
        tempPoint[0] = sx
        tempPoint[1] = sy
        screenToCanvasMatrix.mapPoints(tempPoint)
        return tempPoint[0] to tempPoint[1]
    }

    private fun sampleColorAtScreen(sx: Float, sy: Float): Int {
        val project = currentProject ?: return activeColorArgb
        val spec = bufferSpec ?: return activeColorArgb
        val bmp = committedBitmap
        val (cx, cy) = screenToCanvas(sx, sy)
        val bx = (cx * spec.scaleFromNative).roundToInt()
        val by = (cy * spec.scaleFromNative).roundToInt()

        var pixel = if (bmp != null && !bmp.isRecycled && bx in 0 until bmp.width && by in 0 until bmp.height) {
            bmp.getPixel(bx, by)
        } else {
            Color.TRANSPARENT
        }
        if (sharpStrokeOverlays.any { it.bounds.contains(cx, cy) }) {
            pixel = sampleSharpOverlaysOverPixel(cx, cy, pixel, project)
        }

        val alpha = Color.alpha(pixel)
        if (alpha >= 250) return Color.rgb(Color.red(pixel), Color.green(pixel), Color.blue(pixel))

        val baseBg = if (project.isTransparentBackground) Color.parseColor("#1D2028") else project.backgroundColorArgb
        if (alpha <= 2) return Color.rgb(Color.red(baseBg), Color.green(baseBg), Color.blue(baseBg))

        val f = alpha / 255f
        val r = (Color.red(pixel) * f + Color.red(baseBg) * (1f - f)).roundToInt().coerceIn(0, 255)
        val g = (Color.green(pixel) * f + Color.green(baseBg) * (1f - f)).roundToInt().coerceIn(0, 255)
        val b = (Color.blue(pixel) * f + Color.blue(baseBg) * (1f - f)).roundToInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun sampleSharpOverlaysOverPixel(
        canvasX: Float,
        canvasY: Float,
        basePixel: Int,
        project: CanvasProjectData
    ): Int {
        val topLayerId = project.layers.lastOrNull { it.isVisible && it.opacity > 0.005f }?.id ?: return basePixel
        val sampleBitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        sampleBitmap.density = Bitmap.DENSITY_NONE
        return try {
            sampleBitmap.setPixel(0, 0, basePixel)
            val sampleCanvas = Canvas(sampleBitmap)
            sampleCanvas.translate(0.5f - canvasX, 0.5f - canvasY)
            sharpStrokeOverlays.forEach { overlay ->
                if (overlay.stroke.layerId == topLayerId && overlay.bounds.contains(canvasX, canvasY)) {
                    BrushStrokeRenderer.renderStroke(sampleCanvas, overlay.stroke, scale = 1f)
                }
            }
            sampleBitmap.getPixel(0, 0)
        } finally {
            sampleBitmap.recycle()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val project = currentProject ?: return
        val bmp = committedBitmap
        val spec = bufferSpec ?: return

        // Dark studio drafting-desk vignette
        if (width > 0 && height > 0) {
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), vignettePaint)
        }

        canvas.save()
        canvas.concat(canvasToScreenMatrix)

        val canvasRect = RectF(0f, 0f, project.widthPx.toFloat(), project.heightPx.toFloat())

        // Multi-layered realistic ambient elevation shadow under rotated/scaled sheet
        val s1 = 18f / viewScale
        val s2 = 8f / viewScale
        shadowPaint.color = Color.argb(46, 0, 0, 0)
        canvas.drawRect(-s1 * 0.5f, s1 * 0.4f, project.widthPx + s1 * 0.5f, project.heightPx + s1 * 1.1f, shadowPaint)
        shadowPaint.color = Color.argb(95, 0, 0, 0)
        canvas.drawRect(-s2 * 0.25f, s2 * 0.25f, project.widthPx + s2 * 0.25f, project.heightPx + s2 * 0.7f, shadowPaint)

        // Checkerboard for alpha transparency visibility
        canvas.drawRect(canvasRect, checkerPaint)

        // Optional opaque paper color
        if (!project.isTransparentBackground) {
            bgFillPaint.color = project.backgroundColorArgb
            canvas.drawRect(canvasRect, bgFillPaint)
        }

        // Clip drawing strictly to canvas bounds
        canvas.save()
        canvas.clipRect(canvasRect)

        // The working buffer is displayed with one scale on both axes so round nibs stay round.
        if (bmp != null && !bmp.isRecycled) {
            val invScale = 1f / spec.scaleFromNative
            bitmapDst.set(0f, 0f, bmp.width * invScale, bmp.height * invScale)
            bitmapSrc.set(0, 0, bmp.width, bmp.height)
            canvas.drawBitmap(bmp, bitmapSrc, bitmapDst, bitmapPaint)
        }

        val topVisibleLayer = project.layers.lastOrNull { it.isVisible && it.opacity > 0.005f }
        if (topVisibleLayer != null && topVisibleLayer.opacity >= 0.999999f &&
            topVisibleLayer.blendMode.equals("normal", ignoreCase = true) && sharpStrokeOverlays.isNotEmpty()
        ) {
            updateVisibleCanvasBounds()
            sharpStrokeOverlays.forEach { overlay ->
                val bounds = overlay.bounds
                if (overlay.stroke.layerId == topVisibleLayer.id &&
                    bounds.right >= visibleCanvasBounds.left && bounds.left <= visibleCanvasBounds.right &&
                    bounds.bottom >= visibleCanvasBounds.top && bounds.top <= visibleCanvasBounds.bottom
                ) {
                    BrushStrokeRenderer.renderStroke(canvas, overlay.stroke, scale = 1f)
                }
            }
        }

        if (isDrawingStroke && activePoints.isNotEmpty()) {
            if (liveEraserPreviewBitmap == null) {
                val brush = activeStrokeBrush ?: activeBrush
                if (brush != null) {
                    val liveStroke = if (activeStrokeIsEraser) {
                        DrawingStroke(
                            id = activeStrokeId,
                            layerId = activeLayerId,
                            brush = brush.copy(isEraser = false, opacity = 0.45f),
                            colorArgb = Color.argb(140, 54, 209, 220),
                            isEraser = false,
                            points = activePoints
                        )
                    } else {
                        DrawingStroke(
                            id = activeStrokeId,
                            layerId = activeLayerId,
                            brush = brush,
                            colorArgb = activeColorArgb,
                            isEraser = false,
                            points = activePoints
                        )
                    }
                    BrushStrokeRenderer.renderStroke(canvas = canvas, stroke = liveStroke, scale = 1f)
                }
            }
        }

        canvas.restore()

        liveEraserPreviewBitmap?.takeIf { !it.isRecycled }?.let { preview ->
            liveEraserPreviewBounds.set(0f, 0f, width.toFloat(), height.toFloat())
            canvas.drawBitmap(preview, null, liveEraserPreviewBounds, liveEraserPreviewPaint)
        }

        // Crisp border frame
        borderPaint.strokeWidth = max(1f, 1.5f / viewScale)
        canvas.drawRect(canvasRect, borderPaint)

        // S-Pen hover cursor ring preview
        if (isHovering && hoverCanvasX >= 0f && hoverCanvasY >= 0f) {
            val r = ((activeBrush?.baseSizePx ?: 16f) * 0.5f).coerceAtLeast(3f / viewScale)
            hoverRingPaint.strokeWidth = 2.2f / viewScale
            hoverInnerPaint.strokeWidth = 1.2f / viewScale
            canvas.drawCircle(hoverCanvasX, hoverCanvasY, r, hoverRingPaint)
            canvas.drawCircle(hoverCanvasX, hoverCanvasY, max(1f / viewScale, r - 1.5f / viewScale), hoverInnerPaint)
        }

        canvas.restore()

        // Procreate-Style Floating Eyedropper Loupe Ring (drawn in screen coordinates above finger)
        if (isEyedropperActive) {
            val density = resources.displayMetrics.density
            val loupeRadius = 38f * density
            val loupeCenterX = eyedropperScreenX.coerceIn(loupeRadius + 16f, (width - loupeRadius - 16f).coerceAtLeast(loupeRadius))
            val loupeCenterY = (eyedropperScreenY - 76f * density).coerceAtLeast(loupeRadius + 24f)

            // Outer dark shadow halo
            loupeRingPaint.color = Color.argb(140, 0, 0, 0)
            loupeRingPaint.strokeWidth = 15f * density
            canvas.drawCircle(loupeCenterX, loupeCenterY, loupeRadius, loupeRingPaint)

            // Upper half = New Sampled Color, Lower half = Previous Color (classic studio comparison ring)
            val arcRect = RectF(
                loupeCenterX - loupeRadius,
                loupeCenterY - loupeRadius,
                loupeCenterX + loupeRadius,
                loupeCenterY + loupeRadius
            )
            loupeRingPaint.strokeWidth = 10f * density
            loupeRingPaint.color = eyedropperSampledColor
            canvas.drawArc(arcRect, 180f, 180f, false, loupeRingPaint)
            loupeRingPaint.color = activeColorArgb
            canvas.drawArc(arcRect, 0f, 180f, false, loupeRingPaint)

            // Inner specular white hairline
            loupeRingPaint.color = Color.WHITE
            loupeRingPaint.strokeWidth = 1.8f * density
            canvas.drawCircle(loupeCenterX, loupeCenterY, loupeRadius + 5.5f * density, loupeRingPaint)
            canvas.drawCircle(loupeCenterX, loupeCenterY, loupeRadius - 5.5f * density, loupeRingPaint)

            // Precision crosshair dot at exact sampled touch point
            loupeFillPaint.color = eyedropperSampledColor
            canvas.drawCircle(eyedropperScreenX, eyedropperScreenY, 6f * density, loupeFillPaint)
            loupeRingPaint.color = Color.WHITE
            loupeRingPaint.strokeWidth = 1.6f * density
            canvas.drawCircle(eyedropperScreenX, eyedropperScreenY, 6f * density, loupeRingPaint)
        }
    }

    private fun updateVisibleCanvasBounds() {
        visibleCanvasCorners[0] = 0f
        visibleCanvasCorners[1] = 0f
        visibleCanvasCorners[2] = width.toFloat()
        visibleCanvasCorners[3] = 0f
        visibleCanvasCorners[4] = width.toFloat()
        visibleCanvasCorners[5] = height.toFloat()
        visibleCanvasCorners[6] = 0f
        visibleCanvasCorners[7] = height.toFloat()
        screenToCanvasMatrix.mapPoints(visibleCanvasCorners)
        var left = Float.POSITIVE_INFINITY
        var top = Float.POSITIVE_INFINITY
        var right = Float.NEGATIVE_INFINITY
        var bottom = Float.NEGATIVE_INFINITY
        for (index in 0 until 8 step 2) {
            left = min(left, visibleCanvasCorners[index])
            top = min(top, visibleCanvasCorners[index + 1])
            right = max(right, visibleCanvasCorners[index])
            bottom = max(bottom, visibleCanvasCorners[index + 1])
        }
        visibleCanvasBounds.set(left, top, right, bottom)
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        val tool = event.getToolType(0)
        if (tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER) {
            stylusSeen = true
            when (event.actionMasked) {
                MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                    val (cx, cy) = screenToCanvas(event.x, event.y)
                    hoverCanvasX = cx
                    hoverCanvasY = cy
                    isHovering = true
                    lastTiltDeg = Math.toDegrees(event.getAxisValue(MotionEvent.AXIS_TILT).toDouble()).toInt()
                    emitTelemetry()
                    invalidate()
                }
                MotionEvent.ACTION_HOVER_EXIT -> {
                    isHovering = false
                    emitTelemetry()
                    invalidate()
                }
            }
            return true
        }
        return super.onHoverEvent(event)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val pointerCount = event.pointerCount
        val nowMs = SystemClock.uptimeMillis()

        // Track multi-finger tap metadata across the whole gesture lifecycle
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                gestureStartTimeMs = nowMs
                maxPointersInGesture = 1
                gestureMovedBeyondTap = false
                pointerDownPositions.clear()
                pointerDownPositions.put(event.getPointerId(0), event.x to event.y)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                uiHandler.removeCallbacks(longPressEyedropperRunnable)
                isEyedropperActive = false
                maxPointersInGesture = max(maxPointersInGesture, pointerCount)
                val pIdx = event.actionIndex
                pointerDownPositions.put(event.getPointerId(pIdx), event.getX(pIdx) to event.getY(pIdx))
            }
            MotionEvent.ACTION_MOVE -> {
                if (!gestureMovedBeyondTap && maxPointersInGesture >= 2) {
                    for (i in 0 until pointerCount) {
                        val downPos = pointerDownPositions.get(event.getPointerId(i))
                        if (downPos != null) {
                            val dist = hypot(event.getX(i) - downPos.first, event.getY(i) - downPos.second)
                            if (dist > tapMoveSlopPx) {
                                gestureMovedBeyondTap = true
                                break
                            }
                        }
                    }
                }
            }
        }

        // Active Eyedropper Loupe drag mode
        if (isEyedropperActive) {
            when (action) {
                MotionEvent.ACTION_MOVE -> {
                    eyedropperScreenX = event.x
                    eyedropperScreenY = event.y
                    eyedropperSampledColor = sampleColorAtScreen(event.x, event.y)
                    invalidate()
                }
                MotionEvent.ACTION_UP -> {
                    eyedropperSampledColor = sampleColorAtScreen(event.x, event.y)
                    isEyedropperActive = false
                    onEyedropperColorPicked?.invoke(eyedropperSampledColor)
                    invalidate()
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
                MotionEvent.ACTION_CANCEL -> {
                    isEyedropperActive = false
                    invalidate()
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            return true
        }

        // Multi-touch (2+ fingers): Pinch Zoom + 360° Free Rotation + Pan + 2/3/4-Finger Tap Detection
        if (pointerCount >= 2) {
            uiHandler.removeCallbacks(longPressEyedropperRunnable)
            if (isDrawingStroke) {
                // Cancel accidental initial dot when landing multiple fingers for Undo/Redo/Transform
                val elapsed = nowMs - strokeDownTimeMs
                if (activePoints.size <= 5 || elapsed < 140L) {
                    cancelActiveStroke()
                } else {
                    commitActiveStroke()
                }
            }
            if (pointerCount == 2) {
                handleTwoFingerTransform(event)
            } else {
                isTransforming = true
            }
            return true
        }

        // Final lift after a multi-finger gesture -> evaluate 2-finger Undo / 3-finger Redo / 4-finger Fullscreen!
        if (isTransforming || maxPointersInGesture >= 2) {
            if (action == MotionEvent.ACTION_UP) {
                val duration = nowMs - gestureStartTimeMs
                if (!gestureMovedBeyondTap && duration <= 330L) {
                    when {
                        maxPointersInGesture == 2 && gestureSettings.twoFingerTapUndo -> {
                            onTwoFingerTapUndo?.invoke()
                        }
                        maxPointersInGesture == 3 && gestureSettings.threeFingerTapRedo -> {
                            onThreeFingerTapRedo?.invoke()
                        }
                        maxPointersInGesture >= 4 && gestureSettings.fourFingerTapFullscreen -> {
                            onFourFingerTapFullscreen?.invoke()
                        }
                    }
                }
                isTransforming = false
                maxPointersInGesture = 0
                emitTelemetry(force = true)
                parent?.requestDisallowInterceptTouchEvent(false)
            } else if (action == MotionEvent.ACTION_CANCEL) {
                isTransforming = false
                maxPointersInGesture = 0
                parent?.requestDisallowInterceptTouchEvent(false)
            }
            return true
        }

        val toolType = event.getToolType(0)
        val isStylus = toolType == MotionEvent.TOOL_TYPE_STYLUS || toolType == MotionEvent.TOOL_TYPE_ERASER
        if (isStylus) {
            stylusSeen = true
        }

        // Palm Rejection: in Solo S-Pen mode, ignore single-finger drawing (2/3/4-finger gestures still worked above!)
        if (stylusOnlyMode && !isStylus) {
            return true
        }

        when (action) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val brush = activeBrush ?: return false
                isHovering = false
                isDrawingStroke = true
                activePointerId = event.getPointerId(0)
                strokeDownTimeMs = nowMs
                strokeDownScreenX = event.x
                strokeDownScreenY = event.y
                activeStrokeId = UUID.randomUUID().toString()
                activeStrokeBrush = brush

                val stylusEraserActive = toolType == MotionEvent.TOOL_TYPE_ERASER ||
                    (event.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
                activeStrokeIsEraser = isEraserOverride || brush.isEraser || stylusEraserActive

                activePoints.clear()
                appendPointerSample(event, 0, isStylus)
                if (activeStrokeIsEraser) {
                    prepareLiveEraserPreview()
                    updateLiveEraserPreview()
                }

                if (gestureSettings.longPressEyedropper && !activeStrokeIsEraser) {
                    uiHandler.removeCallbacks(longPressEyedropperRunnable)
                    uiHandler.postDelayed(longPressEyedropperRunnable, 420L)
                }
                invalidate()
            }

            MotionEvent.ACTION_MOVE -> {
                if (!isDrawingStroke) return true
                val idx = event.findPointerIndex(activePointerId)
                if (idx < 0) return true

                val moveDist = hypot(event.getX(idx) - strokeDownScreenX, event.getY(idx) - strokeDownScreenY)
                if (moveDist > eyedropperSlopPx) {
                    uiHandler.removeCallbacks(longPressEyedropperRunnable)
                }

                // Read high-frequency 120Hz/240Hz batched stylus history first!
                val historySize = event.historySize
                var addedPoint = false
                for (h in 0 until historySize) {
                    val (hx, hy) = screenToCanvas(event.getHistoricalX(idx, h), event.getHistoricalY(idx, h))
                    val hPressure = normalizePressure(event.getHistoricalPressure(idx, h), isStylus)
                    val hTilt = if (isStylus) event.getHistoricalAxisValue(MotionEvent.AXIS_TILT, idx, h) else 0f
                    val hOrient = if (isStylus) event.getHistoricalAxisValue(MotionEvent.AXIS_ORIENTATION, idx, h) else 0f
                    if (appendIfMoved(StrokePoint(hx, hy, hPressure, hTilt, hOrient))) addedPoint = true
                }
                if (appendPointerSample(event, idx, isStylus)) addedPoint = true
                if (addedPoint) {
                    updateLiveEraserPreview()
                    invalidate()
                }
            }

            MotionEvent.ACTION_UP -> {
                uiHandler.removeCallbacks(longPressEyedropperRunnable)
                if (isDrawingStroke) {
                    val idx = event.findPointerIndex(activePointerId)
                    if (idx >= 0) appendPointerSample(event, idx, isStylus)
                    commitActiveStroke()
                }
                parent?.requestDisallowInterceptTouchEvent(false)
            }

            MotionEvent.ACTION_CANCEL -> {
                uiHandler.removeCallbacks(longPressEyedropperRunnable)
                cancelActiveStroke()
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }

    private fun handleTwoFingerTransform(event: MotionEvent) {
        val x0 = event.getX(0)
        val y0 = event.getY(0)
        val x1 = event.getX(1)
        val y1 = event.getY(1)
        val focusX = (x0 + x1) * 0.5f
        val focusY = (y0 + y1) * 0.5f
        val span = max(10f, hypot(x1 - x0, y1 - y0))
        val angleRad = atan2(y1 - y0, x1 - x0)

        if (!isTransforming || event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
            isTransforming = true
            prevSpan = span
            prevFocusX = focusX
            prevFocusY = focusY
            prevAngleRad = angleRad
            return
        }

        if (event.actionMasked == MotionEvent.ACTION_MOVE) {
            // Only start transforming once fingers clearly move past tap slop
            if (!gestureMovedBeyondTap) {
                val spanDelta = abs(span - prevSpan)
                val focusDelta = hypot(focusX - prevFocusX, focusY - prevFocusY)
                val angleDeltaDeg = abs(wrapDeltaDegrees(Math.toDegrees((angleRad - prevAngleRad).toDouble()).toFloat()))
                if (spanDelta < 10f && focusDelta < 10f && angleDeltaDeg < 4f) {
                    return
                }
                gestureMovedBeyondTap = true
            }

            val factor = (span / max(10f, prevSpan)).coerceIn(0.84f, 1.20f)
            val oldScale = viewScale
            val newScale = (viewScale * factor).coerceIn(0.12f, 10.0f)
            val actualFactor = newScale / oldScale

            val rawDeltaDeg = if (gestureSettings.freeRotationEnabled) {
                wrapDeltaDegrees(Math.toDegrees((angleRad - prevAngleRad).toDouble()).toFloat())
            } else {
                0f
            }
            val deltaRad = Math.toRadians(rawDeltaDeg.toDouble()).toFloat()

            // Transform canvas center relative to focal point: Scale -> Rotate -> Translate to new focus
            val vx = (viewCenterX - prevFocusX) * actualFactor
            val vy = (viewCenterY - prevFocusY) * actualFactor
            val cosA = cos(deltaRad)
            val sinA = sin(deltaRad)
            val rvx = vx * cosA - vy * sinA
            val rvy = vx * sinA + vy * cosA

            viewCenterX = focusX + rvx
            viewCenterY = focusY + rvy
            viewScale = newScale
            viewRotationDeg = normalizeDegrees(viewRotationDeg + rawDeltaDeg)

            prevSpan = span
            prevFocusX = focusX
            prevFocusY = focusY
            prevAngleRad = angleRad

            rebuildTransformMatrices()
            emitTelemetry()
            invalidate()
        }
    }

    private fun wrapDeltaDegrees(deg: Float): Float {
        var d = deg
        while (d > 180f) d -= 360f
        while (d < -180f) d += 360f
        return d
    }

    private fun normalizeDegrees(deg: Float): Float {
        var d = deg % 360f
        if (d < 0f) d += 360f
        return d
    }

    private fun appendPointerSample(event: MotionEvent, pointerIndex: Int, isStylus: Boolean): Boolean {
        val (cx, cy) = screenToCanvas(event.getX(pointerIndex), event.getY(pointerIndex))
        val pressure = normalizePressure(event.getPressure(pointerIndex), isStylus)
        val tilt = if (isStylus) event.getAxisValue(MotionEvent.AXIS_TILT, pointerIndex) else 0f
        val orient = if (isStylus) event.getAxisValue(MotionEvent.AXIS_ORIENTATION, pointerIndex) else 0f

        lastPressure = pressure
        lastTiltDeg = Math.toDegrees(tilt.toDouble()).toInt()
        val added = appendIfMoved(StrokePoint(cx, cy, pressure, tilt, orient))
        emitTelemetry()
        return added
    }

    private fun normalizePressure(raw: Float, isStylus: Boolean): Float {
        if (isStylus) {
            return raw.coerceIn(0.04f, 1.0f)
        }
        return if (raw <= 0.01f || raw >= 0.99f) 0.72f else raw.coerceIn(0.25f, 1.0f)
    }

    private fun appendIfMoved(pt: StrokePoint): Boolean {
        val prev = activePoints.lastOrNull()
        if (prev == null || hypot(pt.x - prev.x, pt.y - prev.y) >= 0.6f) {
            activePoints.add(pt)
            return true
        }
        return false
    }

    private fun commitActiveStroke() {
        val brush = activeStrokeBrush ?: activeBrush
        if (brush != null && activePoints.isNotEmpty()) {
            val committed = DrawingStroke(
                id = activeStrokeId,
                layerId = activeLayerId,
                brush = brush,
                colorArgb = activeColorArgb,
                isEraser = activeStrokeIsEraser,
                points = ArrayList(activePoints),
                timestampMs = System.currentTimeMillis()
            )
            val canvas = committedCanvas
            val canBake = !activeStrokeIsEraser && strokeBakesOnFlattenedTop(committed.layerId)
            val scale = bufferSpec?.scaleFromNative ?: 1f
            if (canBake && shouldUseSharpOverlay(committed, currentProject)) {
                addSharpStrokeOverlay(committed)
                bakedAheadIds.add(committed.id)
            } else if (canBake && canvas != null && !fullRenderInFlight) {
                BrushStrokeRenderer.renderStroke(canvas, committed, scale = scale)
                bakedAheadIds.add(committed.id)
            } else {
                pendingBake.add(committed)
            }
            onStrokeCommitted?.invoke(committed)
        }
        isDrawingStroke = false
        activePointerId = MotionEvent.INVALID_POINTER_ID
        activePoints.clear()
        clearLiveEraserPreview()
        lastPressure = 0f
        emitTelemetry(force = true)
        invalidate()
    }

    private fun cancelActiveStroke() {
        isDrawingStroke = false
        activePointerId = MotionEvent.INVALID_POINTER_ID
        activePoints.clear()
        clearLiveEraserPreview()
        lastPressure = 0f
        invalidate()
    }

    private var lastTelemetryMs = 0L

    private fun emitTelemetry(force: Boolean = false) {
        val now = SystemClock.uptimeMillis()
        if (!force && now - lastTelemetryMs < 120L) return
        lastTelemetryMs = now
        val zoomPct = (viewScale * 100f).toInt().coerceIn(10, 1000)
        val rotInt = viewRotationDeg.roundToInt() % 360
        onTelemetryChanged?.invoke(
            StylusTelemetry(
                isStylusDetected = stylusSeen,
                isHovering = isHovering,
                pressure = lastPressure,
                tiltDeg = lastTiltDeg,
                zoomPercent = zoomPct,
                rotationDeg = if (rotInt < 0) rotInt + 360 else rotInt,
                isFlippedHorizontal = isFlippedHorizontal
            )
        )
    }

    private fun createCheckerShader(): BitmapShader {
        val tile = 32
        val bmp = Bitmap.createBitmap(tile * 2, tile * 2, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val light = Paint().apply { color = Color.parseColor("#252831") }
        val dark = Paint().apply { color = Color.parseColor("#1B1E26") }
        c.drawRect(0f, 0f, tile.toFloat(), tile.toFloat(), light)
        c.drawRect(tile.toFloat(), tile.toFloat(), (tile * 2).toFloat(), (tile * 2).toFloat(), light)
        c.drawRect(tile.toFloat(), 0f, (tile * 2).toFloat(), tile.toFloat(), dark)
        c.drawRect(0f, tile.toFloat(), tile.toFloat(), (tile * 2).toFloat(), dark)
        return BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }
}
