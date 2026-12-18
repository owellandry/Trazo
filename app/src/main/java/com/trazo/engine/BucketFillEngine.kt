package com.trazo.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.trazo.data.model.DrawingLayer
import com.trazo.data.model.DrawingStroke
import java.io.File
import java.util.ArrayDeque
import java.util.BitSet
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Which pixels the flood fill is allowed to see.
 * The line coverage used to tuck the mask under the stroke is always taken from the
 * original line, before it is composited on the paper color.
 */
enum class FillReferenceMode {
    VISIBLE_LAYERS,
    CURRENT_LAYER,
    DESTINATION_LAYER
}

/**
 * Flood-fills a document-resolution reference and paints a separate coverage mask.
 * The flooded region and the antialiased contour band stay apart: recoloring an existing
 * fill rewrites RGB and keeps the alpha that was already stored.
 */
object BucketFillEngine {
    const val COLOR_TOLERANCE = 66
    const val ALPHA_TOLERANCE = 24
    private const val FILL_EDGE_OVERLAP_PIXELS = 2
    private const val CONTOUR_ALPHA = 8
    private const val OPAQUE_CORE = 250
    private const val MAX_STACK_ENTRIES = 4_000_000
    private const val STROKE_COVERAGE_PERCENT = 90
    private const val RECOLOR_COVERAGE_PERCENT = 50

    class FillResult(
        val region: BitSet,
        val coverage: BitSet,
        val width: Int,
        val height: Int,
        private val pixelsPerDocumentPixel: Float,
        val seedArgb: Int
    ) {
        fun contains(canvasX: Float, canvasY: Float): Boolean {
            val cx = DocumentCoordinates.toPixel(canvasX, pixelsPerDocumentPixel, width)
            val cy = DocumentCoordinates.toPixel(canvasY, pixelsPerDocumentPixel, height)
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

    fun selectReferenceLayers(
        layers: List<DrawingLayer>,
        mode: FillReferenceMode,
        activeLayerId: String,
        targetLayerId: String
    ): List<DrawingLayer> {
        return when (mode) {
            FillReferenceMode.VISIBLE_LAYERS -> layers.filter { it.isVisible }
            FillReferenceMode.CURRENT_LAYER -> layers.filter { layer ->
                layer.isVisible && (layer.id == activeLayerId || layer.sourceMetadata["targetLayerId"] == activeLayerId)
            }
            FillReferenceMode.DESTINATION_LAYER -> layers.filter { layer ->
                layer.isVisible && (layer.id == targetLayerId || layer.sourceMetadata["targetLayerId"] == targetLayerId)
            }
        }
    }

    /**
     * Puts the fill layer directly under the drawing layer it belongs to.
     * An existing fill layer keeps its place in the stack.
     */
    fun placeFillLayer(
        layers: List<DrawingLayer>,
        targetLayerId: String,
        fillLayer: DrawingLayer,
        existingFillId: String?
    ): List<DrawingLayer> {
        if (existingFillId != null) {
            return layers.map { layer -> if (layer.id == existingFillId) fillLayer else layer }
        }
        val targetIndex = layers.indexOfFirst { it.id == targetLayerId }
        if (targetIndex < 0) return layers + fillLayer
        return layers.toMutableList().apply { add(targetIndex, fillLayer) }
    }

    fun findStrokesInRegion(
        strokes: List<DrawingStroke>,
        eligibleLayerIds: Set<String>,
        fill: FillResult
    ): Set<String> {
        if ((fill.seedArgb ushr 24) <= ALPHA_TOLERANCE) return emptySet()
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
        fillColorArgb: Int,
        lineCoverage: Bitmap? = null
    ): Bitmap? {
        val fill = createFill(reference, referenceScale, canvasX, canvasY, fillColorArgb, lineCoverage) ?: return null
        return bitmapFromCoverage(fill.coverage, fill.width, fill.height, fillColorArgb)
    }

    fun createFill(
        reference: Bitmap,
        referenceScale: Float,
        canvasX: Float,
        canvasY: Float,
        fillColorArgb: Int,
        lineCoverage: Bitmap? = null
    ): FillResult? {
        if (Color.alpha(fillColorArgb) == 0 ||
            reference.isRecycled || reference.width <= 0 || reference.height <= 0 ||
            !referenceScale.isFinite() || referenceScale <= 0f
        ) return null

        val width = reference.width
        val height = reference.height
        val pixelCount = width.toLong() * height.toLong()
        if (pixelCount > Int.MAX_VALUE) throw IllegalArgumentException("El lienzo es demasiado grande para rellenarlo")
        val pixels = IntArray(pixelCount.toInt())
        reference.getPixels(pixels, 0, width, 0, 0, width, height)

        val rawX = DocumentCoordinates.toPixel(canvasX, referenceScale, width)
        val rawY = DocumentCoordinates.toPixel(canvasY, referenceScale, height)
        val snapped = snapToOpaquePixel(pixels, width, height, rawX, rawY)
        val startX = snapped.first
        val startY = snapped.second
        val seed = pixels[startY * width + startX]
        val region = floodRegion(pixels, width, height, startX, startY, seed)
        if (region.isEmpty) return null

        val linePixels = lineCoveragePixels(lineCoverage, width, height)
        val band = if (linePixels != null) {
            antialiasedContourBand(region, linePixels, width, height, FILL_EDGE_OVERLAP_PIXELS)
        } else {
            BitSet()
        }
        val coverage = region.clone() as BitSet
        coverage.or(band)
        return FillResult(region, coverage, width, height, referenceScale, seed)
    }

    /**
     * Recolor keeps every alpha value already in the mask. A new region paints [FillResult.coverage],
     * which is the flooded area plus the contour band taken from the line coverage.
     */
    fun composeFillBitmap(
        existingPath: String?,
        fill: FillResult,
        fillColorArgb: Int
    ): Bitmap {
        val existing = loadExisting(existingPath, fill.width, fill.height)
        return try {
            if (existing != null && shouldRecolor(existing, fill.region)) {
                recolorPreservingAlpha(existing, fill.region, fill.coverage, fillColorArgb)
            } else {
                val added = bitmapFromCoverage(fill.coverage, fill.width, fill.height, fillColorArgb)
                try {
                    mergeFillMasks(existing, added)
                } finally {
                    if (!added.isRecycled) added.recycle()
                }
            }
        } finally {
            existing?.takeIf { !it.isRecycled }?.recycle()
        }
    }

    fun mergeFillMasks(existingPath: String?, addedMask: Bitmap): Bitmap {
        val existing = if (existingPath.isNullOrBlank()) {
            null
        } else {
            loadExisting(existingPath, addedMask.width, addedMask.height)
        }
        return try {
            mergeFillMasks(existing, addedMask)
        } finally {
            existing?.takeIf { !it.isRecycled }?.recycle()
        }
    }

    private fun mergeFillMasks(existing: Bitmap?, addedMask: Bitmap): Bitmap {
        val merged = Bitmap.createBitmap(addedMask.width, addedMask.height, Bitmap.Config.ARGB_8888)
        merged.density = Bitmap.DENSITY_NONE
        val canvas = Canvas(merged)
        if (existing != null && !existing.isRecycled) {
            canvas.drawBitmap(
                existing,
                Rect(0, 0, existing.width, existing.height),
                RectF(0f, 0f, addedMask.width.toFloat(), addedMask.height.toFloat()),
                null
            )
        }
        canvas.drawBitmap(addedMask, 0f, 0f, null)
        return merged
    }

    private fun shouldRecolor(existing: Bitmap, region: BitSet): Boolean {
        val width = existing.width
        val pixels = IntArray(width * existing.height)
        existing.getPixels(pixels, 0, width, 0, 0, width, existing.height)
        var counted = 0
        var filled = 0
        var index = region.nextSetBit(0)
        val limit = pixels.size
        while (index >= 0 && index < limit) {
            counted++
            if ((pixels[index] ushr 24) > 0) filled++
            index = region.nextSetBit(index + 1)
        }
        return counted > 0 && filled * 100 >= counted * RECOLOR_COVERAGE_PERCENT
    }

    private fun recolorPreservingAlpha(
        existing: Bitmap,
        region: BitSet,
        coverage: BitSet,
        fillColorArgb: Int
    ): Bitmap {
        val width = existing.width
        val height = existing.height
        val pixels = IntArray(width * height)
        existing.getPixels(pixels, 0, width, 0, 0, width, height)
        val replacementRgb = fillColorArgb and 0x00FFFFFF
        val fringe = coverage.clone() as BitSet
        fringe.andNot(region)
        for (source in listOf(region, fringe)) {
            var index = source.nextSetBit(0)
            while (index >= 0 && index < pixels.size) {
                val pixel = pixels[index]
                if ((pixel ushr 24) > 0) {
                    pixels[index] = (pixel and -0x1000000) or replacementRgb
                }
                index = source.nextSetBit(index + 1)
            }
        }
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        output.density = Bitmap.DENSITY_NONE
        output.setPixels(pixels, 0, width, 0, 0, width, height)
        return output
    }

    private fun loadExisting(path: String?, width: Int, height: Int): Bitmap? {
        if (path.isNullOrBlank()) return null
        val decoded = BitmapFactory.decodeFile(
            File(path).absolutePath,
            BitmapFactory.Options().apply { inMutable = true }
        ) ?: return null
        decoded.density = Bitmap.DENSITY_NONE
        if (decoded.width == width && decoded.height == height) return decoded
        return try {
            Bitmap.createScaledBitmap(decoded, width, height, false).also { scaled ->
                scaled.density = Bitmap.DENSITY_NONE
            }
        } finally {
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    private fun lineCoveragePixels(lineCoverage: Bitmap?, width: Int, height: Int): IntArray? {
        if (lineCoverage == null || lineCoverage.isRecycled) return null
        if (lineCoverage.width != width || lineCoverage.height != height) return null
        val pixels = IntArray(width * height)
        lineCoverage.getPixels(pixels, 0, width, 0, 0, width, height)
        return pixels
    }

    private fun bitmapFromCoverage(coverage: BitSet, width: Int, height: Int, color: Int): Bitmap {
        val pixels = IntArray(width * height)
        val limit = pixels.size
        var index = coverage.nextSetBit(0)
        while (index >= 0 && index < limit) {
            pixels[index] = color
            index = coverage.nextSetBit(index + 1)
        }
        val mask = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        mask.density = Bitmap.DENSITY_NONE
        mask.setPixels(pixels, 0, width, 0, 0, width, height)
        return mask
    }

    /**
     * Pixels of the original line that touch the flooded region, up to [radius] document pixels.
     * The walk stops at the opaque core, so the band tucks under the stroke and does not cross it.
     */
    private fun antialiasedContourBand(
        region: BitSet,
        linePixels: IntArray,
        width: Int,
        height: Int,
        radius: Int
    ): BitSet {
        val band = BitSet(width * height)
        if (radius <= 0) return band
        val queued = BitSet(width * height)
        val queue = ArrayDeque<Long>(256)

        fun enqueue(index: Int, distance: Int) {
            if (index !in linePixels.indices || region.get(index) || queued.get(index)) return
            if ((linePixels[index] ushr 24) < CONTOUR_ALPHA) return
            queued.set(index)
            queue.addLast((distance.toLong() shl 32) or (index.toLong() and 0xFFFFFFFFL))
        }

        var index = region.nextSetBit(0)
        val limit = width * height
        while (index >= 0 && index < limit) {
            val x = index % width
            val y = index / width
            for (dy in -1..1) {
                val ny = y + dy
                if (ny !in 0 until height) continue
                for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = x + dx
                    if (nx !in 0 until width) continue
                    enqueue(ny * width + nx, 1)
                }
            }
            index = region.nextSetBit(index + 1)
        }

        while (queue.isNotEmpty()) {
            val packed = queue.removeFirst()
            val distance = (packed ushr 32).toInt()
            val current = packed.toInt()
            band.set(current)
            val alpha = linePixels[current] ushr 24
            if (alpha >= OPAQUE_CORE || distance >= radius) continue
            val x = current % width
            val y = current / width
            for (dy in -1..1) {
                val ny = y + dy
                if (ny !in 0 until height) continue
                for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = x + dx
                    if (nx !in 0 until width) continue
                    enqueue(ny * width + nx, distance + 1)
                }
            }
        }
        return band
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
}
