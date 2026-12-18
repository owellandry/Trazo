package com.trazo.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.trazo.data.model.DrawingStroke
import java.io.File
import java.util.BitSet
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Creates a transparent raster layer for a contiguous region in the rendered document.
 * Original alpha is retained while detecting boundaries so white strokes on a transparent
 * canvas cannot become indistinguishable from the white matte used to display transparency.
 */
object BucketFillEngine {
    private const val COLOR_TOLERANCE = 66
    private const val ALPHA_TOLERANCE = 24
    private const val FILL_EDGE_OVERLAP_PIXELS = 2
    private const val CONTOUR_ALPHA = 8
    private const val FILL_WORK_EDGE = 2048
    private const val MAX_STACK_ENTRIES = 4_000_000
    private const val STROKE_COVERAGE_PERCENT = 90

    /** Flooded pixels plus the source color, used to recolor vector ink under a filled area. */
    class FillResult(
        val mask: Bitmap,
        internal val region: BitSet,
        internal val width: Int,
        internal val height: Int,
        private val pixelScale: Float,
        val seedArgb: Int,
        val tapWasOpaque: Boolean
    ) {
        fun contains(canvasX: Float, canvasY: Float): Boolean {
            val cx = (canvasX * pixelScale).roundToInt()
            val cy = (canvasY * pixelScale).roundToInt()
            for (dy in -1..1) {
                val y = cy + dy
                if (y !in 0 until height) continue
                for (dx in -1..1) {
                    val x = cx + dx
                    if (x in 0 until width && region.get(y * width + x)) return true
                }
            }
            return false
        }
    }

    /** Finds same-color strokes almost entirely covered by an already opaque flooded component. */
    fun findStrokesInRegion(
        strokes: List<DrawingStroke>,
        eligibleLayerIds: Set<String>,
        fill: FillResult
    ): Set<String> {
        if (!fill.tapWasOpaque) return emptySet()
        val ids = HashSet<String>()
        for (stroke in strokes) {
            if (stroke.layerId !in eligibleLayerIds || stroke.isEraser || stroke.brush.isEraser ||
                stroke.points.isEmpty() || !sameRgb(stroke.colorArgb, fill.seedArgb)
            ) continue

            var inside = 0
            for (point in stroke.points) if (fill.contains(point.x, point.y)) inside++
            if (inside * 100 >= stroke.points.size * STROKE_COVERAGE_PERCENT) ids.add(stroke.id)
        }
        return ids
    }

    private fun sameRgb(a: Int, b: Int): Boolean =
        (a and 0x00FFFFFF) == (b and 0x00FFFFFF)

    fun createFillBitmap(
        reference: Bitmap,
        referenceScale: Float,
        canvasX: Float,
        canvasY: Float,
        fillColorArgb: Int
    ): Bitmap? = createFill(reference, referenceScale, canvasX, canvasY, fillColorArgb)?.mask

    fun createFill(
        reference: Bitmap,
        referenceScale: Float,
        canvasX: Float,
        canvasY: Float,
        fillColorArgb: Int
    ): FillResult? {
        if (Color.alpha(fillColorArgb) == 0 ||
            reference.isRecycled || reference.width <= 0 || reference.height <= 0 ||
            !referenceScale.isFinite() || referenceScale <= 0f
        ) return null

        val width = reference.width
        val height = reference.height
        // Only shrink very large buffers. Filtering is off so the edge is not blurred
        // and then painted solid on the next fill.
        val longest = max(width, height)
        val workScale = if (longest > FILL_WORK_EDGE) FILL_WORK_EDGE.toFloat() / longest else 1f
        val work = if (workScale < 0.999f) {
            Bitmap.createScaledBitmap(
                reference,
                max(1, (width * workScale).roundToInt()),
                max(1, (height * workScale).roundToInt()),
                false
            )
        } else {
            null
        }
        val source = work ?: reference
        return try {
            fillSource(
                source,
                canvasX,
                canvasY,
                referenceScale * workScale,
                fillColorArgb
            )
        } finally {
            if (work != null && !work.isRecycled) work.recycle()
        }
    }

    private fun fillSource(
        source: Bitmap,
        canvasX: Float,
        canvasY: Float,
        pixelScale: Float,
        fillColorArgb: Int
    ): FillResult? {
        val width = source.width
        val height = source.height
        val pixelCount = width.toLong() * height.toLong()
        if (pixelCount > Int.MAX_VALUE) throw IllegalArgumentException("El lienzo es demasiado grande para rellenarlo")
        val pixels = IntArray(pixelCount.toInt())
        source.getPixels(pixels, 0, width, 0, 0, width, height)

        val rawX = (canvasX * pixelScale).roundToInt().coerceIn(0, width - 1)
        val rawY = (canvasY * pixelScale).roundToInt().coerceIn(0, height - 1)
        val tapWasOpaque = (pixels[rawY * width + rawX] ushr 24) > ALPHA_TOLERANCE
        val snapped = snapToOpaquePixel(pixels, width, height, rawX, rawY)
        val startX = snapped.first
        val startY = snapped.second
        val seed = pixels[startY * width + startX]
        val visited = floodRegion(pixels, width, height, startX, startY, seed)
        if (visited.isEmpty) return null
        // Always prepare new coverage beneath the edge. Whether the tap was opaque describes
        // the seed pixel; it does not tell us whether antialiased edge pixels stayed translucent
        // after being composited over opaque paint. Recoloring an existing fill uses `visited`
        // separately and preserves that mask's alpha in recolorExistingFillMask.
        val expanded = expandFillMask(visited, pixels, width, height, FILL_EDGE_OVERLAP_PIXELS, seed)

        for (index in pixels.indices) {
            pixels[index] = if (expanded.get(index)) fillColorArgb else Color.TRANSPARENT
        }

        val mask = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { mask ->
            mask.density = Bitmap.DENSITY_NONE
            mask.setPixels(pixels, 0, width, 0, 0, width, height)
        }
        return FillResult(mask, visited, width, height, pixelScale, seed, tapWasOpaque)
    }

    /**
     * Recolors pixels already present in a bucket-fill layer, preserving every alpha value
     * and the layer's exact footprint. This keeps repeated fills visually idempotent.
     */
    fun recolorExistingFillMask(
        existingPath: String?,
        fill: FillResult,
        fillColorArgb: Int
    ): Bitmap? {
        if (existingPath.isNullOrBlank() || !fill.tapWasOpaque) return null
        val decoded = BitmapFactory.decodeFile(
            File(existingPath).absolutePath,
            BitmapFactory.Options().apply { inMutable = true }
        ) ?: return null

        val working = if (decoded.width == fill.width && decoded.height == fill.height) {
            decoded
        } else {
            try {
                Bitmap.createScaledBitmap(decoded, fill.width, fill.height, true).also {
                    it.density = Bitmap.DENSITY_NONE
                }
            } finally {
                decoded.recycle()
            }
        }
        working.density = Bitmap.DENSITY_NONE

        val pixels = IntArray(fill.width * fill.height)
        working.getPixels(pixels, 0, fill.width, 0, 0, fill.width, fill.height)
        val replacementRgb = fillColorArgb and 0x00FFFFFF
        var matched = false
        var index = fill.region.nextSetBit(0)
        while (index >= 0) {
            val pixel = pixels[index]
            if ((pixel ushr 24) > 0 && sameRgb(pixel, fill.seedArgb)) {
                pixels[index] = (pixel and -0x1000000) or replacementRgb
                matched = true
            }
            index = fill.region.nextSetBit(index + 1)
        }
        if (!matched) {
            working.recycle()
            return null
        }
        working.setPixels(pixels, 0, fill.width, 0, 0, fill.width, fill.height)
        return working
    }

    fun mergeFillMasks(existingPath: String?, addedMask: Bitmap): Bitmap {
        if (!existingPath.isNullOrBlank()) {
            val existing = BitmapFactory.decodeFile(
                File(existingPath).absolutePath,
                BitmapFactory.Options().apply { inMutable = true }
            )
            if (existing != null && !existing.isRecycled) {
                if (existing.width == addedMask.width && existing.height == addedMask.height) {
                    existing.density = Bitmap.DENSITY_NONE
                    Canvas(existing).drawBitmap(addedMask, 0f, 0f, null)
                    return existing
                }
                val merged = Bitmap.createBitmap(addedMask.width, addedMask.height, Bitmap.Config.ARGB_8888)
                merged.density = Bitmap.DENSITY_NONE
                try {
                    val canvas = Canvas(merged)
                    canvas.drawBitmap(
                        existing,
                        Rect(0, 0, existing.width, existing.height),
                        RectF(0f, 0f, addedMask.width.toFloat(), addedMask.height.toFloat()),
                        Paint(Paint.FILTER_BITMAP_FLAG)
                    )
                    canvas.drawBitmap(addedMask, 0f, 0f, null)
                } finally {
                    existing.recycle()
                }
                return merged
            }
        }
        val merged = Bitmap.createBitmap(addedMask.width, addedMask.height, Bitmap.Config.ARGB_8888)
        merged.density = Bitmap.DENSITY_NONE
        val canvas = Canvas(merged)
        canvas.drawBitmap(addedMask, 0f, 0f, null)
        return merged
    }

    private fun floodRegion(
        pixels: IntArray,
        width: Int,
        height: Int,
        startX: Int,
        startY: Int,
        seedArgb: Int
    ): BitSet {
        val maxEntries = min(pixels.size, MAX_STACK_ENTRIES).coerceAtLeast(2)
        var stack = IntArray(min(max(1024, width), maxEntries))
        var stackSize = 0
        val words = LongArray((pixels.size + 63) ushr 6)
        val seedAlpha = seedArgb ushr 24
        val seedRed = seedArgb shr 16 and 0xFF
        val seedGreen = seedArgb shr 8 and 0xFF
        val seedBlue = seedArgb and 0xFF

        fun mark(index: Int) {
            words[index ushr 6] = words[index ushr 6] or (1L shl (index and 63))
        }

        fun openPixel(x: Int, y: Int): Boolean {
            val index = y * width + x
            if ((words[index ushr 6] and (1L shl (index and 63))) != 0L) return false
            val pixel = pixels[index]
            val pixelAlpha = pixel ushr 24
            val alphaGap = if (pixelAlpha > seedAlpha) pixelAlpha - seedAlpha else seedAlpha - pixelAlpha
            if (alphaGap > ALPHA_TOLERANCE) return false
            if (max(pixelAlpha, seedAlpha) <= ALPHA_TOLERANCE) return true
            val difference = abs((pixel shr 16 and 0xFF) - seedRed) +
                abs((pixel shr 8 and 0xFF) - seedGreen) +
                abs((pixel and 0xFF) - seedBlue)
            return difference <= COLOR_TOLERANCE
        }

        fun push(x: Int, y: Int) {
            if (stackSize >= stack.size) {
                if (stack.size >= maxEntries) {
                    throw IllegalStateException("La zona es demasiado compleja para rellenarla de una vez")
                }
                stack = stack.copyOf(min(maxEntries, stack.size * 2))
            }
            stack[stackSize++] = (y shl 16) or x
        }

        push(startX, startY)
        while (stackSize > 0) {
            val packed = stack[--stackSize]
            val y = packed ushr 16
            val x = packed and 0xFFFF
            if (!openPixel(x, y)) continue

            var left = x
            while (left > 0 && openPixel(left - 1, y)) left--
            var right = x
            while (right < width - 1 && openPixel(right + 1, y)) right++

            val row = y * width
            for (fillX in left..right) {
                mark(row + fillX)
            }

            val adjacentLeft = max(0, left - 1)
            val adjacentRight = min(width - 1, right + 1)
            if (y > 0) queueSpan(adjacentLeft, adjacentRight, y - 1, ::openPixel, ::push)
            if (y < height - 1) queueSpan(adjacentLeft, adjacentRight, y + 1, ::openPixel, ::push)
        }
        return BitSet.valueOf(words)
    }

    private inline fun queueSpan(
        left: Int,
        right: Int,
        y: Int,
        openPixel: (Int, Int) -> Boolean,
        push: (Int, Int) -> Unit
    ) {
        var scanX = left
        while (scanX <= right) {
            if (openPixel(scanX, y)) {
                push(scanX, y)
                do {
                    scanX++
                } while (scanX <= right && openPixel(scanX, y))
            } else {
                scanX++
            }
        }
    }

    /**
     * Extends the mask beneath the antialiased contour. The fill is rendered below the
     * drawing layer, so this small overlap closes transparent hairline seams without
     * changing the visible outline.
     */
    private fun expandFillMask(
        region: BitSet,
        pixels: IntArray,
        width: Int,
        height: Int,
        radius: Int,
        seedArgb: Int
    ): BitSet {
        if (radius <= 0) return region
        val expanded = region.clone() as BitSet
        var spanStart = region.nextSetBit(0)
        while (spanStart >= 0) {
            val y = spanStart / width
            val rowStart = y * width
            val rowEnd = (y + 1) * width
            val spanEndExclusive = min(region.nextClearBit(spanStart), rowEnd)
            val left = max(0, spanStart - rowStart - radius)
            val rightExclusive = min(width, spanEndExclusive - rowStart + radius)

            for (dy in -radius..radius) {
                val expandedY = y + dy
                if (expandedY !in 0 until height) continue
                val start = expandedY * width + left
                val end = expandedY * width + rightExclusive
                expanded.set(start, end)
            }
            spanStart = region.nextSetBit(spanEndExclusive)
        }

        // Keep the bleed only under visible contour pixels. This makes the fill cover the
        // whole antialiased stroke footprint without growing a colored halo into the paper.
        val added = expanded.clone() as BitSet
        added.andNot(region)
        var index = added.nextSetBit(0)
        while (index >= 0) {
            if (!isContourPixel(pixels[index], seedArgb)) expanded.clear(index)
            index = added.nextSetBit(index + 1)
        }
        return expanded
    }

    private fun isContourPixel(pixel: Int, seedArgb: Int): Boolean {
        val alpha = pixel ushr 24
        // Keep nonzero antialiased contour pixels even when they became fully opaque after
        // compositing over a filled background. The edge expansion is spatially limited, and
        // is rendered below the original linework so its antialias coverage remains visible.
        if (alpha < CONTOUR_ALPHA) return false
        return !sameInk(pixel, seedArgb)
    }

    private fun snapToOpaquePixel(
        pixels: IntArray,
        width: Int,
        height: Int,
        x: Int,
        y: Int
    ): Pair<Int, Int> {
        val origin = pixels[y * width + x]
        if ((origin ushr 24) >= 250) return x to y
        var bestX = x
        var bestY = y
        var bestAlpha = origin ushr 24
        val reach = 6
        for (dy in -reach..reach) {
            val sampleY = y + dy
            if (sampleY !in 0 until height) continue
            for (dx in -reach..reach) {
                val sampleX = x + dx
                if (sampleX !in 0 until width) continue
                val alpha = pixels[sampleY * width + sampleX] ushr 24
                if (alpha > bestAlpha) {
                    bestAlpha = alpha
                    bestX = sampleX
                    bestY = sampleY
                }
            }
        }
        return bestX to bestY
    }

    private fun sameInk(pixel: Int, other: Int): Boolean {
        val alphaGap = abs((pixel ushr 24) - (other ushr 24))
        if (alphaGap > ALPHA_TOLERANCE) return false
        val difference = abs((pixel shr 16 and 0xFF) - (other shr 16 and 0xFF)) +
            abs((pixel shr 8 and 0xFF) - (other shr 8 and 0xFF)) +
            abs((pixel and 0xFF) - (other and 0xFF))
        return difference <= COLOR_TOLERANCE
    }
}
