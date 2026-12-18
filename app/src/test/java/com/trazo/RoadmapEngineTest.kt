package com.trazo

import com.trazo.data.model.BrushConfig
import com.trazo.data.model.BrushNibShape
import com.trazo.data.model.DrawingLayer
import com.trazo.data.model.ResponseCurve
import com.trazo.data.model.StrokePoint
import com.trazo.engine.BrushResponse
import com.trazo.engine.ColorPipeline
import com.trazo.engine.DocumentCoordinates
import com.trazo.engine.FillReferenceMode
import com.trazo.engine.BucketFillEngine
import com.trazo.engine.ink.InkEngineEvaluation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoadmapEngineTest {

    @Test
    fun legacySizeAndOpacityKeepHistoricalFormulas() {
        val pressure = 0.5f
        val size = BrushResponse.sizeFactor(pressure, sensitivity = 1f, curve = ResponseCurve.FIRM, rendererVersion = 0)
        val opacity = BrushResponse.opacityFactor(pressure, sensitivity = 1f, curve = ResponseCurve.LINEAR, rendererVersion = 0)
        assertEquals(0.22f + 0.88f * pressure, size, 0.0001f)
        assertEquals(0.15f + 0.85f * pressure, opacity, 0.0001f)
    }

    @Test
    fun firmCurveOnlyAppliesFromRendererVersion4() {
        val legacy = BrushResponse.sizeFactor(0.5f, 1f, ResponseCurve.FIRM, rendererVersion = 0)
        val firm = BrushResponse.sizeFactor(0.5f, 1f, ResponseCurve.FIRM, rendererVersion = 4)
        val expected = 0.22f + 0.88f * (0.5f * 0.5f)
        assertEquals(expected, firm, 0.0001f)
        assertTrue(firm < legacy)
    }

    @Test
    fun velocityIsIgnoredOnLegacyStrokes() {
        val brush = brush(velocitySize = 1f, velocityOpacity = 1f, velocityFlow = 1f, velocitySpacing = 1f)
        val from = StrokePoint(0f, 0f, timeNs = 1_000_000_000L)
        val to = StrokePoint(1800f, 0f, timeNs = 2_000_000_000L)
        val dynamics = BrushResponse.dynamics(from, to, brush, rendererVersion = 0)
        assertEquals(1f, dynamics.sizeScale, 0.0001f)
        assertEquals(1f, dynamics.opacityScale, 0.0001f)
        assertEquals(1f, dynamics.flowScale, 0.0001f)
        assertEquals(1f, dynamics.spacingScale, 0.0001f)
    }

    @Test
    fun fastMovementShrinksSizeWhenTheBrushAsks() {
        val brush = brush(velocitySize = 1f)
        val from = StrokePoint(0f, 0f, timeNs = 1_000_000_000L)
        val to = StrokePoint(1800f, 0f, timeNs = 2_000_000_000L)
        val dynamics = BrushResponse.dynamics(from, to, brush, rendererVersion = 4)
        assertEquals(0.3f, dynamics.sizeScale, 0.0001f)
    }

    @Test
    fun stabilizerLeavesAReversalUntouchedAndSmoothsAStraightLine() {
        val start = StrokePoint(0f, 0f)
        val forward = StrokePoint(10f, 0f)
        val reversal = StrokePoint(0f, 0f)
        val kept = BrushResponse.stabilize(listOf(start, forward), reversal, amount = 1f)
        assertEquals(reversal.x, kept.x, 0.001f)
        assertEquals(reversal.y, kept.y, 0.001f)

        val ahead = StrokePoint(20f, 0f)
        val smoothed = BrushResponse.stabilize(listOf(start, forward), ahead, amount = 0.8f)
        assertEquals(12f, smoothed.x, 0.01f)
        assertEquals(0f, smoothed.y, 0.01f)
    }

    @Test
    fun pressureCalibrationIdentityLeavesTheSampleAlone() {
        assertEquals(0.5f, BrushResponse.shapePressure(0.5f, gamma = 1f, gain = 1f), 0.001f)
    }

    @Test
    fun documentPixelsUseOneRoundedConversion() {
        assertEquals(5, DocumentCoordinates.toPixel(4.6f, pixelsPerDocumentPixel = 1f, limit = 100))
        assertEquals(8, DocumentCoordinates.toPixel(2f, pixelsPerDocumentPixel = 4f, limit = 100))
        assertEquals(0, DocumentCoordinates.toPixel(-4f, pixelsPerDocumentPixel = 1f, limit = 100))
        assertEquals(99, DocumentCoordinates.toPixel(400f, pixelsPerDocumentPixel = 1f, limit = 100))
    }

    @Test
    fun colorToleranceStaysAtTheReviewedValues() {
        assertEquals(66, BucketFillEngine.COLOR_TOLERANCE)
        assertEquals(24, BucketFillEngine.ALPHA_TOLERANCE)
    }

    @Test
    fun fillReferenceModesSelectTheRequestedLayers() {
        val line = DrawingLayer(id = "line", name = "Línea")
        val other = DrawingLayer(id = "other", name = "Otra", isVisible = false)
        val fill = DrawingLayer(
            id = "fill",
            name = "Relleno",
            sourceType = "bucket_fill",
            sourceMetadata = mapOf("targetLayerId" to "line")
        )
        val layers = listOf(fill, line, other)
        val visible = BucketFillEngine.selectReferenceLayers(layers, FillReferenceMode.VISIBLE_LAYERS, "line", "line")
        assertEquals(listOf("fill", "line"), visible.map { it.id })
        val current = BucketFillEngine.selectReferenceLayers(layers, FillReferenceMode.CURRENT_LAYER, "line", "other")
        assertEquals(setOf("fill", "line"), current.map { it.id }.toSet())
        val destination = BucketFillEngine.selectReferenceLayers(layers, FillReferenceMode.DESTINATION_LAYER, "other", "line")
        assertEquals(setOf("fill", "line"), destination.map { it.id }.toSet())
    }

    @Test
    fun fillLayerSitsUnderItsTargetAndKeepsItsPlaceWhenRecolored() {
        val line = DrawingLayer(id = "line", name = "Línea")
        val other = DrawingLayer(id = "other", name = "Otra")
        val fill = DrawingLayer(id = "fill", name = "Relleno", sourceType = "bucket_fill")
        val placed = BucketFillEngine.placeFillLayer(listOf(line, other), "line", fill, existingFillId = null)
        assertEquals(listOf("fill", "line", "other"), placed.map { it.id })
        val updated = fill.copy(name = "Relleno 2")
        val replaced = BucketFillEngine.placeFillLayer(placed, "line", updated, existingFillId = "fill")
        assertEquals(listOf("fill", "line", "other"), replaced.map { it.id })
        assertEquals("Relleno 2", replaced.first().name)
    }

    @Test
    fun compositingStaysInSrgbUntilAProfileIsNeeded() {
        assertEquals("sRGB", ColorPipeline.COMPOSITING_SPACE)
        assertEquals("deferred", ColorPipeline.PROFILE_CONVERSION)
    }

    @Test
    fun inkDecisionKeepsTheCurrentEngineAndMinSdk() {
        assertEquals("KEEP_OWN_ENGINE", InkEngineEvaluation.DECISION)
        assertEquals("1.0.0", InkEngineEvaluation.INK_VERSION_COMPARED)
        assertEquals(26, InkEngineEvaluation.INK_MIN_SDK)
        val minSdk = InkEngineEvaluation.comparison().first { it.capability == "minSdk" }
        assertEquals("24", minSdk.trazo)
        assertEquals("26", minSdk.ink)
        assertTrue(InkEngineEvaluation.comparison().size >= 8)
    }

    private fun brush(
        velocitySize: Float = 0f,
        velocityOpacity: Float = 0f,
        velocityFlow: Float = 0f,
        velocitySpacing: Float = 0f
    ) = BrushConfig(
        id = "test",
        name = "Prueba",
        category = "Prueba",
        nibShape = BrushNibShape.ROUND,
        baseSizePx = 12f,
        opacity = 1f,
        hardness = 1f,
        spacing = 0.15f,
        pressureSizeSensitivity = 1f,
        pressureOpacitySensitivity = 1f,
        tiltSensitivity = 0f,
        smoothing = 0f,
        scatter = 0f,
        taper = 0f,
        nibAngleDeg = 0f,
        velocitySize = velocitySize,
        velocityOpacity = velocityOpacity,
        velocityFlow = velocityFlow,
        velocitySpacing = velocitySpacing
    )
}
