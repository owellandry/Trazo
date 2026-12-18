package com.trazo

import android.graphics.Bitmap
import android.graphics.Canvas
import com.trazo.data.model.BuiltInBrushes
import com.trazo.data.model.CanvasProjectData
import com.trazo.data.model.DrawingLayer
import com.trazo.data.model.DrawingStroke
import com.trazo.data.model.StrokePoint
import com.trazo.engine.BrushStrokeRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RenderConsistencyTest {

    @Test
    fun sameProjectMatchesItselfAndItsThumbnail() {
        val project = solidStrokeProject(background = 0)
        val first = render(project, scale = 1f)
        val second = render(project, scale = 1f)
        val thumbnail = BrushStrokeRenderer.renderThumbnail(project, maxDimension = project.widthPx)
        try {
            assertEquals(first.width, second.width)
            assertPixelsEqual(first, second)
            assertPixelsEqual(first, thumbnail)
            assertEquals(Bitmap.DENSITY_NONE, thumbnail.density)
        } finally {
            first.recycle()
            second.recycle()
            thumbnail.recycle()
        }
    }

    @Test
    fun solidInteriorMatchesAtFourAndTenTimes() {
        val project = solidStrokeProject(background = 0)
        val color = 0xFF353333.toInt()
        val native = render(project, scale = 1f)
        val zoom4 = render(project, scale = 4f)
        val zoom10 = render(project, scale = 10f)
        try {
            val anchor = solidPixel(native, color) ?: error("El interior del trazo no quedó sólido")
            assertEquals(color, zoom4.getPixel(anchor.first * 4, anchor.second * 4))
            assertEquals(color, zoom10.getPixel(anchor.first * 10, anchor.second * 10))
        } finally {
            native.recycle()
            zoom4.recycle()
            zoom10.recycle()
        }
    }

    @Test
    fun strokeColorSurvivesTransparentAndOpaqueBackgrounds() {
        val color = 0xFF353333.toInt()
        val transparent = render(solidStrokeProject(background = 0), scale = 1f)
        val paper = render(solidStrokeProject(background = 0xFFF7F2E7.toInt()), scale = 1f)
        try {
            assertEquals(0, transparent.getPixel(1, 1))
            assertEquals(0xFFF7F2E7.toInt(), paper.getPixel(1, 1))
            val anchor = solidPixel(transparent, color) ?: error("El trazo no se pintó")
            assertEquals(color, paper.getPixel(anchor.first, anchor.second))
        } finally {
            transparent.recycle()
            paper.recycle()
        }
    }

    private fun solidPixel(bitmap: Bitmap, color: Int): Pair<Int, Int>? {
        val left = bitmap.width / 2 - 6
        val right = bitmap.width / 2 + 6
        val top = bitmap.height / 2 - 6
        val bottom = bitmap.height / 2 + 6
        for (y in top..bottom) {
            for (x in left..right) {
                if (bitmap.getPixel(x, y) == color) return x to y
            }
        }
        return null
    }

    private fun assertPixelsEqual(expected: Bitmap, actual: Bitmap) {
        assertEquals(expected.width, actual.width)
        assertEquals(expected.height, actual.height)
        val width = expected.width
        val height = expected.height
        val left = IntArray(width * height)
        val right = IntArray(width * height)
        expected.getPixels(left, 0, width, 0, 0, width, height)
        actual.getPixels(right, 0, width, 0, 0, width, height)
        for (index in left.indices) {
            assertEquals(left[index], right[index])
        }
        assertTrue(left.any { it != 0 })
    }

    private fun render(project: CanvasProjectData, scale: Float): Bitmap {
        val width = (project.widthPx * scale).toInt()
        val height = (project.heightPx * scale).toInt()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.density = Bitmap.DENSITY_NONE
        BrushStrokeRenderer.renderProject(
            targetCanvas = Canvas(bitmap),
            project = project,
            scale = scale,
            destination = bitmap
        )
        return bitmap
    }

    private fun solidStrokeProject(background: Int): CanvasProjectData {
        val layer = DrawingLayer(id = "ink", name = "Tinta")
        val brush = BuiltInBrushes.defaults.first { it.id == "builtin_ink_pen" }.copy(
            baseSizePx = 36f,
            opacity = 1f,
            hardness = 1f,
            scatter = 0f,
            smoothing = 0f,
            taper = 0f,
            tipImageId = "",
            pressureSizeSensitivity = 0f
        )
        val stroke = DrawingStroke(
            layerId = layer.id,
            brush = brush,
            colorArgb = 0xFF353333.toInt(),
            points = listOf(
                StrokePoint(24f, 32f, pressure = 1f),
                StrokePoint(40f, 32f, pressure = 1f)
            ),
            timestampMs = 1L,
            rendererVersion = 0,
            textureSeed = 7
        )
        return CanvasProjectData(
            widthPx = 64,
            heightPx = 64,
            backgroundColorArgb = background,
            layers = listOf(layer),
            strokes = listOf(stroke)
        )
    }
}
