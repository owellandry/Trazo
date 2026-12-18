package com.trazo

import android.graphics.Bitmap
import com.trazo.engine.BucketFillEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FillQualityTest {
    @Test
    fun closedWhiteRingOnBrownFillsTheInteriorAndTucksUnderTheLine() {
        val scene = ringScene(size = 96, inner = 28f, outer = 34f, gap = false, paper = BROWN, stroke = WHITE)
        try {
            val fill = requireNotNull(
                BucketFillEngine.createFill(scene.reference, 1f, 48f, 48f, RED, scene.lines)
            )
            assertEquals(96, fill.width)
            assertEquals(96, fill.height)
            val census = census(fill.region, fill.coverage, 96, 47.5f, interior = 26f, outside = 36f, bandStart = 28.5f, bandEnd = 31f)
            assertEquals(0, census.holes)
            assertEquals(0, census.leaked)
            assertTrue(census.tucked > 0)
        } finally {
            scene.recycle()
        }
    }

    @Test
    fun closedBlackRingOnTransparencyDoesNotLeak() {
        val scene = ringScene(size = 96, inner = 28f, outer = 34f, gap = false, paper = 0, stroke = BLACK)
        try {
            val fill = requireNotNull(
                BucketFillEngine.createFill(scene.reference, 1f, 48f, 48f, RED, scene.lines)
            )
            val census = census(fill.region, fill.coverage, 96, 47.5f, interior = 26f, outside = 36f, bandStart = 28.5f, bandEnd = 31f)
            assertEquals(0, census.holes)
            assertEquals(0, census.leaked)
            assertTrue(census.tucked > 0)
        } finally {
            scene.recycle()
        }
    }

    @Test
    fun smallOpeningLeaksSoToleranceStaysUnchanged() {
        val scene = ringScene(size = 96, inner = 28f, outer = 34f, gap = true, paper = BROWN, stroke = WHITE)
        try {
            val fill = requireNotNull(
                BucketFillEngine.createFill(scene.reference, 1f, 48f, 48f, RED, scene.lines)
            )
            val census = census(fill.region, fill.coverage, 96, 47.5f, interior = 26f, outside = 40f, bandStart = 28.5f, bandEnd = 31f)
            assertTrue("Una apertura real debe filtrarse con la tolerancia actual", census.leaked > 0)
        } finally {
            scene.recycle()
        }
    }

    @Test
    fun softEdgeIsCoveredWithoutPaintingPastTheCore() {
        val size = 80
        val center = 39.5f
        val reference = bitmap(size, size) { x, y ->
            val d = hypot(x - center, y - center)
            when {
                d < 18f || d > 30f -> BROWN
                d < 21f -> whiteAlpha(60)
                d < 24f -> whiteAlpha(160)
                else -> WHITE
            }
        }
        val lines = bitmap(size, size) { x, y ->
            val d = hypot(x - center, y - center)
            when {
                d < 18f || d > 30f -> 0
                d < 21f -> whiteAlpha(60)
                d < 24f -> whiteAlpha(160)
                else -> WHITE
            }
        }
        try {
            val fill = requireNotNull(
                BucketFillEngine.createFill(reference, 1f, center, center, RED, lines)
            )
            val census = census(fill.region, fill.coverage, size, center, interior = 16f, outside = 32f, bandStart = 18.2f, bandEnd = 20.5f)
            assertEquals(0, census.holes)
            assertEquals(0, census.leaked)
            assertTrue(census.tucked > 0)
        } finally {
            reference.recycle()
            lines.recycle()
        }
    }

    @Test
    fun diagonalBarrierHoldsTheFillOnOneSide() {
        val size = 80
        val reference = bitmap(size, size) { x, y -> if (abs(x - y) <= 2) WHITE else BROWN }
        val lines = bitmap(size, size) { x, y -> if (abs(x - y) <= 2) WHITE else 0 }
        try {
            val fill = requireNotNull(
                BucketFillEngine.createFill(reference, 1f, 10f, 40f, RED, lines)
            )
            assertTrue(fill.region.get(40 * size + 10))
            assertFalse(fill.region.get(10 * size + 40))
            var tucked = false
            for (y in 0 until size) {
                for (x in 0 until size) {
                    val index = y * size + x
                    if (abs(x - y) <= 2 && fill.coverage.get(index) && !fill.region.get(index)) tucked = true
                }
            }
            assertTrue(tucked)
        } finally {
            reference.recycle()
            lines.recycle()
        }
    }

    @Test
    fun recolorKeepsTheOriginalAlphaCount() {
        val scene = ringScene(size = 96, inner = 28f, outer = 34f, gap = false, paper = BROWN, stroke = WHITE)
        val file = File.createTempFile("trazo_fill", ".png")
        try {
            val fill = requireNotNull(
                BucketFillEngine.createFill(scene.reference, 1f, 48f, 48f, RED, scene.lines)
            )
            val first = BucketFillEngine.composeFillBitmap(null, fill, RED)
            FileOutputStream(file).use { first.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val second = BucketFillEngine.composeFillBitmap(file.absolutePath, fill, BLUE)
            val before = pixelsOf(first)
            val after = pixelsOf(second)
            assertEquals(before.size, after.size)
            var opaque = 0
            for (index in before.indices) {
                val oldAlpha = before[index] ushr 24
                val newAlpha = after[index] ushr 24
                assertEquals(oldAlpha, newAlpha)
                if (newAlpha > 0) {
                    opaque++
                    assertEquals(BLUE and 0x00FFFFFF, after[index] and 0x00FFFFFF)
                }
            }
            assertTrue(opaque > 100)
            first.recycle()
            second.recycle()
        } finally {
            scene.recycle()
            file.delete()
        }
    }

    @Test
    fun maskWidthMatchesA2048Source() {
        assertWidth("2048", 2048)
    }

    @Test
    fun maskWidthMatchesA4096Source() {
        assertWidth("4096", 4096)
    }

    private fun assertWidth(label: String, width: Int) {
        val height = 8
        val reference = bitmap(width, height) { x, _ -> if (x in 2000..2006) WHITE else BROWN }
        val lines = bitmap(width, height) { x, _ -> if (x in 2000..2006) WHITE else 0 }
        try {
            val fill = requireNotNull(BucketFillEngine.createFill(reference, 1f, 20f, 4f, RED, lines))
            assertEquals(label, width, fill.width)
            assertEquals(height, fill.height)
            assertTrue(fill.region.get(4 * width + 10))
            assertFalse(fill.region.get(4 * width + (width - 20)))
            assertTrue(fill.coverage.get(4 * width + 2000))
            val mask = BucketFillEngine.composeFillBitmap(null, fill, RED)
            try {
                assertEquals(width, mask.width)
                assertEquals(Bitmap.DENSITY_NONE, mask.density)
            } finally {
                mask.recycle()
            }
        } finally {
            reference.recycle()
            lines.recycle()
        }
    }

    private data class Census(val holes: Int, val leaked: Int, val tucked: Int)

    private fun census(
        region: java.util.BitSet,
        coverage: java.util.BitSet,
        size: Int,
        center: Float,
        interior: Float,
        outside: Float,
        bandStart: Float,
        bandEnd: Float
    ): Census {
        var holes = 0
        var leaked = 0
        var tucked = 0
        for (y in 0 until size) {
            for (x in 0 until size) {
                val d = hypot(x - center, y - center)
                val index = y * size + x
                if (d < interior && !region.get(index)) holes++
                if (d > outside && coverage.get(index)) leaked++
                if (d in bandStart..bandEnd && coverage.get(index)) tucked++
            }
        }
        return Census(holes, leaked, tucked)
    }

    private class Scene(val reference: Bitmap, val lines: Bitmap) {
        fun recycle() {
            reference.recycle()
            lines.recycle()
        }
    }

    private fun ringScene(size: Int, inner: Float, outer: Float, gap: Boolean, paper: Int, stroke: Int): Scene {
        val center = (size - 1) / 2f
        fun color(x: Int, y: Int, lineOnly: Boolean): Int {
            val dx = x - center
            val dy = y - center
            val distance = hypot(dx, dy)
            val inRing = distance in inner..outer
            val inGap = gap && inRing && abs(atan2(dy, dx)) < 0.35f
            return when {
                inRing && !inGap -> stroke
                lineOnly -> 0
                else -> paper
            }
        }
        return Scene(
            reference = bitmap(size, size) { x, y -> color(x, y, lineOnly = false) },
            lines = bitmap(size, size) { x, y -> color(x, y, lineOnly = true) }
        )
    }

    private fun bitmap(width: Int, height: Int, paint: (Int, Int) -> Int): Bitmap {
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) pixels[row + x] = paint(x, y)
        }
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
            bitmap.density = Bitmap.DENSITY_NONE
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }

    private fun pixelsOf(bitmap: Bitmap): IntArray {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels
    }

    private fun whiteAlpha(alpha: Int): Int = (alpha shl 24) or 0x00FFFFFF

    private companion object {
        const val BROWN = 0xFF8B5A2B.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val BLACK = 0xFF000000.toInt()
        const val RED = 0xFFFF2244.toInt()
        const val BLUE = 0xFF2244FF.toInt()
    }
}
