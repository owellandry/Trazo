package com.trazo

import com.trazo.data.model.BuiltInBrushes
import com.trazo.data.model.CanvasProjectData
import com.trazo.data.model.DrawingLayer
import com.trazo.data.model.DrawingStroke
import com.trazo.data.model.ResponseCurve
import com.trazo.data.model.StrokePoint
import com.trazo.data.storage.CompactStrokeStorage
import com.trazo.engine.MemoryBudgetManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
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

            tempFile.delete()
            val savedBytes = CompactStrokeStorage.saveProject(tempFile, project)
            assertTrue("Expected ultra-compact GZIP file under 25 KB, got $savedBytes bytes", savedBytes in 100..25_000)

            val loaded = CompactStrokeStorage.loadProject(tempFile)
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
    fun version4RoundTripKeepsTimeSeedAndBrushResponse() {
        val tempFile = File.createTempFile("trazo_v4", ".trazo.gz")
        try {
            val brush = BuiltInBrushes.defaults.first { it.id == "builtin_watercolor" }
            val layer = DrawingLayer(id = "layer-v4", name = "Agua")
            val stroke = DrawingStroke(
                layerId = layer.id,
                brush = brush,
                colorArgb = 0xFF3366AA.toInt(),
                points = listOf(
                    StrokePoint(10f, 20f, pressure = 0.2f, tilt = 0.1f, orientation = 0.3f, timeNs = 1_000_000L),
                    StrokePoint(18.25f, 30f, pressure = 0.9f, tilt = 0.4f, orientation = -0.2f, timeNs = 12_000_000L)
                ),
                timestampMs = 99L,
                rendererVersion = 4,
                textureSeed = 4242
            )
            val project = CanvasProjectData(
                widthPx = 640,
                heightPx = 480,
                backgroundColorArgb = 0,
                layers = listOf(layer),
                strokes = listOf(stroke)
            )
            tempFile.delete()
            CompactStrokeStorage.saveProject(tempFile, project)
            val loaded = CompactStrokeStorage.loadProject(tempFile).strokes.single()
            assertEquals(4, loaded.rendererVersion)
            assertEquals(4242, loaded.textureSeed)
            assertEquals(1_000_000L, loaded.points[0].timeNs)
            assertEquals(12_000_000L, loaded.points[1].timeNs)
            assertEquals(18.25f, loaded.points[1].x, 0.3f)
            assertEquals(brush.flow, loaded.brush.flow, 0.02f)
            assertEquals(ResponseCurve.SOFT, loaded.brush.flowCurve)
            assertEquals(brush.wetMix, loaded.brush.wetMix, 0.02f)
            assertEquals(brush.velocityFlow, loaded.brush.velocityFlow, 0.02f)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun version3FileKeepsLegacyStrokeDefaults() {
        val tempFile = File.createTempFile("trazo_v3", ".trazo.gz")
        try {
            DataOutputStream(GZIPOutputStream(FileOutputStream(tempFile))).use { out ->
                out.writeInt(0x54525A31)
                out.writeShort(3)
                out.writeInt(128)
                out.writeInt(96)
                out.writeInt(0xFFFFFFFF.toInt())
                out.writeShort(1)
                out.writeUTF("layer-v3")
                out.writeUTF("Capa")
                out.writeBoolean(true)
                out.writeByte(255)
                out.writeUTF("")
                out.writeUTF("")
                out.writeBoolean(false)
                out.writeUTF("normal")
                out.writeBoolean(false)
                out.writeBoolean(false)
                out.writeBoolean(false)
                out.writeFloat(0f)
                out.writeFloat(0f)
                out.writeFloat(0f)
                out.writeShort(0)
                out.writeShort(1)
                out.writeUTF("brush-v3")
                out.writeUTF("Pincel")
                out.writeByte(0)
                out.writeFloat(12f)
                out.writeByte(255)
                out.writeByte(200)
                out.writeByte(40)
                out.writeByte(180)
                out.writeByte(20)
                out.writeByte(0)
                out.writeByte(40)
                out.writeByte(0)
                out.writeByte(30)
                out.writeShort(0)
                out.writeBoolean(false)
                out.writeInt(1)
                out.writeShort(0)
                out.writeShort(0)
                out.writeInt(0xFF112233.toInt())
                out.writeBoolean(false)
                out.writeLong(42L)
                out.writeInt(1)
                out.writeInt(40)
                out.writeInt(80)
                out.writeByte(128)
                out.writeByte(0)
                out.writeByte(128)
                out.writeShort(0)
            }
            val loaded = CompactStrokeStorage.loadProject(tempFile)
            assertEquals(128, loaded.widthPx)
            assertEquals(96, loaded.heightPx)
            val stroke = loaded.strokes.single()
            assertEquals(0, stroke.rendererVersion)
            assertEquals(0, stroke.textureSeed)
            assertEquals(42L, stroke.timestampMs)
            assertEquals(0L, stroke.points.single().timeNs)
            assertEquals(10f, stroke.points.single().x, 0.01f)
            assertEquals(20f, stroke.points.single().y, 0.01f)
            assertEquals(1f, stroke.brush.flow, 0.001f)
            assertEquals(ResponseCurve.LEGACY, stroke.brush.sizeCurve)
            assertEquals("", stroke.brush.tipImageId)
            assertEquals("", stroke.brush.grainImageId)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun memoryBudgetManagerCaps4kWorkingBufferSafely() {
        val spec = MemoryBudgetManager.computeWorkingBuffer(4096, 4096)
        assertTrue(spec.bufferWidth in 256..4096)
        assertTrue(spec.bufferHeight in 256..4096)
        assertTrue(spec.scaleFromNative in 0.25f..1f)
        assertTrue(spec.estimatedBufferMb <= 72.5f)
        assertTrue(spec.estimatedBufferMb <= spec.nativeUncompressedMb + 0.05f)
    }
}
