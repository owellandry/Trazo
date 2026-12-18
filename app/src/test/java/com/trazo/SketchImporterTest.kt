package com.trazo

import com.trazo.data.model.CanvasProjectData
import com.trazo.data.model.DrawingLayer
import com.trazo.data.storage.CompactStrokeStorage
import com.trazo.data.storage.SketchImporter
import com.trazo.engine.TimelapseMp4Exporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SketchImporterTest {

    @Test
    fun naturalFileNameComparatorOrdersNumericLayersCorrectly() {
        val files = listOf(
            File("10.png"),
            File("2.png"),
            File("1.png"),
            File("layer_12.png"),
            File("layer_3.png")
        ).sortedWith(SketchImporter.NaturalFileNameComparator)

        assertEquals(
            listOf("1.png", "2.png", "10.png", "layer_3.png", "layer_12.png"),
            files.map { it.name }
        )
    }

    @Test
    fun compactStorageV2PreservesRasterLayerPathsAndVisibility() {
        val tempFile = File.createTempFile("trazo_v2_test", ".trazo.gz")
        try {
            val layer1 = DrawingLayer(
                id = "l1",
                name = "Fondo Sketch",
                isVisible = true,
                opacity = 0.75f,
                rasterImagePath = "/tmp/fake_layer_1.png"
            )
            val layer2 = DrawingLayer(
                id = "l2",
                name = "Tinta",
                isVisible = false,
                opacity = 0.5f,
                rasterImagePath = null
            )
            val project = CanvasProjectData(
                widthPx = 1080,
                heightPx = 1920,
                backgroundColorArgb = 0x00000000,
                layers = listOf(layer1, layer2),
                strokes = emptyList()
            )

            tempFile.delete()
            CompactStrokeStorage.saveProject(tempFile, project)
            val loaded = CompactStrokeStorage.loadProject(tempFile)

            assertEquals(1080, loaded.widthPx)
            assertEquals(1920, loaded.heightPx)
            assertEquals(2, loaded.layers.size)
            assertTrue(loaded.hasRasterLayers)
            assertEquals("/tmp/fake_layer_1.png", loaded.layers[0].rasterImagePath)
            assertEquals(0.75f, loaded.layers[0].opacity, 0.01f)
            assertEquals(null, loaded.layers[1].rasterImagePath)
            assertEquals(false, loaded.layers[1].isVisible)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun timelapseMp4AlignedDimensionsAreMultiplesOf16() {
        val (w720, h720) = TimelapseMp4Exporter.computeAlignedVideoSize(2048, 2732, 1280)
        assertEquals(0, w720 % 16)
        assertEquals(0, h720 % 16)
        assertTrue(h720 <= 1280)
        assertTrue(w720 < h720)

        val (w1080, h1080) = TimelapseMp4Exporter.computeAlignedVideoSize(3840, 2160, 1920)
        assertEquals(1920, w1080)
        assertEquals(1088, h1080)
        assertEquals(0, w1080 % 16)
        assertEquals(0, h1080 % 16)
    }
}
