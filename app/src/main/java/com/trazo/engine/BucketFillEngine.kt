package com.trazo.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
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
    private const val FILL_EDGE_OVERLAP_PIXELS = 1
    private const val MAX_STACK_ENTRIES = 4_000_000

    fun createFillBitmap(
        reference: Bitmap,
        referenceScale: Float,
        canvasX: Float,
        canvasY: Float,
        fillColorArgb: Int
    ): Bitmap? {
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

        val startX = (canvasX * referenceScale).roundToInt().coerceIn(0, width - 1)
        val startY = (canvasY * referenceScale).roundToInt().coerceIn(0, height - 1)
        val seed = pixels[startY * width + startX]
        val visited = floodRegion(pixels, width, height, startX, startY, seed)
        if (visited.isEmpty) return null
        val expanded = expandFillMask(visited, width, height, FILL_EDGE_OVERLAP_PIXELS)

        for (index in pixels.indices) {
            pixels[index] = if (expanded.get(index)) fillColorArgb else Color.TRANSPARENT
        }

        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { mask ->
            mask.density = Bitmap.DENSITY_NONE
            mask.setPixels(pixels, 0, width, 0, 0, width, height)
        }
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
        var stack = IntArray(min(max(1024, width * 2), maxEntries))
        var stackSize = 0
        val visited = BitSet(pixels.size)

        fun matches(x: Int, y: Int): Boolean {
            val index = y * width + x
            if (visited.get(index)) return false
            val pixel = pixels[index]
            val seedAlpha = Color.alpha(seedArgb)
            val pixelAlpha = Color.alpha(pixel)
            if (abs(pixelAlpha - seedAlpha) > ALPHA_TOLERANCE) return false
            // Fully transparent and nearly transparent pixels have no meaningful RGB value.
            // Comparing their alpha keeps antialiased edges soft while separating opaque ink.
            if (max(pixelAlpha, seedAlpha) <= ALPHA_TOLERANCE) return true
            val difference = abs(Color.red(pixel) - Color.red(seedArgb)) +
                abs(Color.green(pixel) - Color.green(seedArgb)) +
                abs(Color.blue(pixel) - Color.blue(seedArgb))
            return difference <= COLOR_TOLERANCE
        }

        fun push(x: Int, y: Int) {
            if (stackSize + 2 > stack.size) {
                if (stack.size >= maxEntries) {
                    throw IllegalStateException("La zona es demasiado compleja para rellenarla de una vez")
                }
                stack = stack.copyOf(min(maxEntries, stack.size * 2))
            }
            stack[stackSize++] = x
            stack[stackSize++] = y
        }

        push(startX, startY)
        while (stackSize > 0) {
            val y = stack[--stackSize]
            val x = stack[--stackSize]
            if (!matches(x, y)) continue

            var left = x
            while (left > 0 && matches(left - 1, y)) left--
            var right = x
            while (right < width - 1 && matches(right + 1, y)) right++

            for (fillX in left..right) {
                val index = y * width + fillX
                visited.set(index)
            }

            val adjacentLeft = max(0, left - 1)
            val adjacentRight = min(width - 1, right + 1)
            for (adjacentY in intArrayOf(y - 1, y + 1)) {
                if (adjacentY !in 0 until height) continue
                var scanX = adjacentLeft
                while (scanX <= adjacentRight) {
                    if (matches(scanX, adjacentY)) {
                        push(scanX, adjacentY)
                        do {
                            scanX++
                        } while (scanX <= adjacentRight && matches(scanX, adjacentY))
                    } else {
                        scanX++
                    }
                }
            }
        }
        return visited
    }

    /**
     * Extends the mask beneath the antialiased contour. The fill is rendered below the
     * drawing layer, so this small overlap closes transparent hairline seams without
     * changing the visible outline.
     */
    private fun expandFillMask(region: BitSet, width: Int, height: Int, radius: Int): BitSet {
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
        return expanded
    }
}
