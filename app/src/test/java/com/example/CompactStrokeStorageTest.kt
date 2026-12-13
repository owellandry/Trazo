package com.example

import com.example.data.model.BuiltInBrushes
import com.example.data.model.CanvasProjectData
import com.example.data.model.DrawingLayer
import com.example.data.model.DrawingStroke
import com.example.data.model.StrokePoint
import com.example.data.storage.CompactStrokeStorage
import com.example.engine.MemoryBudgetManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CompactStrokeStorageTest {

    @Test
    fun roundTripLargeFormatProjectRemainsCompactAndExact() {
        val tempFile = File.createTempFile("trazo_test", ".trazo.gz")
        try {
            val layer1 = DrawingLayer(id = "layer-1", name = "Boceto", isVisible = true, opacity = 0.85f)
            val layer2 = DrawingLayer(id = "layer-2", name = "Tinta", isVisible = true, opacity = 1.0f)
            val brush = BuiltInBrushes.defaults.first()

            val strokes = (1..25).map { s ->
                val pts = (0..40).map { i ->
                    StrokePoint(
                        x = 100f + s * 40f + i * 12.25f,
                        y = 200f + i * 8.5f,
                        pressure = (0.2f + (i / 40f) * 0.8f),
                        tilt = 0.35f,
                        orientation = 0.5f
                    )
                }
                DrawingStroke(
                    layerId = if (s % 2 == 0) layer2.id else layer1.id,
                    brush = brush,
                    colorArgb = 0xFFF47B4E.toInt(),
                    isEraser = false,
                    points = pts,
                    timestampMs = 1700000000000L + s * 100L
                )
            }

            val project = CanvasProjectData(
                widthPx = 4096,
                heightPx = 4096,
                backgroundColorArgb = 0x00000000,
                layers = listOf(layer1, layer2),
                strokes = strokes
            )

            val savedBytes = CompactStrokeStorage.saveProject(tempFile, project)
            assertTrue("Expected ultra-compact GZIP file under 25 KB, got $savedBytes bytes", savedBytes in 100..25_000)

            val loaded = CompactStrokeStorage.loadProject(tempFile, 4096, 4096, 0x00000000)
            assertEquals(4096, loaded.widthPx)
            assertEquals(4096, loaded.heightPx)
            assertTrue(loaded.isTransparentBackground)
            assertEquals(2, loaded.layers.size)
            assertEquals(25, loaded.strokes.size)
            assertEquals(41, loaded.strokes.first().points.size)
            assertEquals(strokes.first().points.first().x, loaded.strokes.first().points.first().x, 0.3f)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun memoryBudgetManagerCaps4kWorkingBufferSafely() {
        val spec = MemoryBudgetManager.computeWorkingBuffer(4096, 4096)
        assertTrue(spec.bufferWidth <= 1800)
        assertTrue(spec.bufferHeight <= 1800)
        assertTrue(spec.isDownsampledForSafety)
        assertTrue(spec.estimatedBufferMb < spec.nativeUncompressedMb)
    }
}
