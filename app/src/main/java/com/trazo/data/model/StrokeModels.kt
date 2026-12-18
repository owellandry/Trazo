package com.trazo.data.model

import java.util.UUID

data class StrokePoint(
    val x: Float,
    val y: Float,
    val pressure: Float = 0.7f,      // 0f .. 1f (from S-Pen or fallback)
    val tilt: Float = 0f,            // 0f .. 1.57f radians
    val orientation: Float = 0f,     // -pi .. pi radians
    /** Monotonic nanoseconds from the motion event. 0 means the sample has no clock (older files). */
    val timeNs: Long = 0L
)

/** Transform and source bounds for an imported raster layer. */
data class RasterLayerTransform(
    val x: Float = 0f,
    val y: Float = 0f,
    val widthPx: Int = 0,
    val heightPx: Int = 0,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f
)

data class DrawingLayer(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val isVisible: Boolean = true,
    val opacity: Float = 1.0f,
    /**
     * Optional local PNG file path holding raster pixel data imported from
     * Sony Sketch (.sktz/.sketch) layers or external artwork images.
     * Rendered underneath any new strokes painted onto this layer.
     */
    val rasterImagePath: String? = null,
    val sourceType: String? = null,
    val rasterTransform: RasterLayerTransform? = null,
    val blendMode: String = "normal",
    val isLocked: Boolean = false,
    val isAlphaLocked: Boolean = false,
    val effectsEnabled: Boolean = false,
    val hue: Float = 0f,
    val saturation: Float = 0f,
    val brightness: Float = 0f,
    /** Original layer attributes retained for properties Trazo does not yet interpret. */
    val sourceMetadata: Map<String, String> = emptyMap()
)

data class DrawingStroke(
    val id: String = UUID.randomUUID().toString(),
    val layerId: String,
    val brush: BrushConfig,
    val colorArgb: Int,
    val isEraser: Boolean = brush.isEraser,
    val points: List<StrokePoint>,
    val timestampMs: Long = System.currentTimeMillis(),
    /** 0 reproduces the renderer from before format version 4. New strokes store the current version. */
    val rendererVersion: Int = 0,
    /** Stable texture seed. 0 falls back to the stroke geometry so older files keep their grain. */
    val textureSeed: Int = 0
)

data class CanvasProjectData(
    val widthPx: Int,
    val heightPx: Int,
    val backgroundColorArgb: Int, // 0x00000000 = transparent alpha background
    val layers: List<DrawingLayer>,
    val strokes: List<DrawingStroke>,
    /** Original archive settings retained for lossless imports and future format support. */
    val sourceMetadata: Map<String, String> = emptyMap()
) {
    val isTransparentBackground: Boolean
        get() = ((backgroundColorArgb ushr 24) and 0xFF) == 0

    val hasRasterLayers: Boolean
        get() = layers.any { !it.rasterImagePath.isNullOrBlank() }
}

data class CanvasPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val widthPx: Int,
    val heightPx: Int
)

object CanvasPresets {
    val all = listOf(
        CanvasPreset("sq_hd", "Cuadrado HD", "Redes & Personajes", 2048, 2048),
        CanvasPreset("portrait_pro", "Ilustración Pro", "Vertical 3:4", 2400, 3200),
        CanvasPreset("poster_xl", "Gran Formato", "Póster 3000×4000", 3000, 4000),
        CanvasPreset("cinema_4k", "4K Panorámico", "Escenario 16:9", 3840, 2160),
        CanvasPreset("ultra_sq", "Ultra 4K", "Máximo detalle", 4096, 4096),
        CanvasPreset("mobile_art", "Pantalla Móvil", "Vertical 9:16", 1440, 2560)
    )
}

enum class BackgroundChoice(val label: String, val argb: Int) {
    TRANSPARENT("Transparente", 0x00000000),
    WHITE("Blanco puro", 0xFFFFFFFF.toInt()),
    WARM_PAPER("Papel crema", 0xFFF7F2E7.toInt()),
    GRAPHITE("Grafito", 0xFF1F222A.toInt())
}
