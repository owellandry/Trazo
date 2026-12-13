package com.example.data.model

import java.util.UUID

data class StrokePoint(
    val x: Float,
    val y: Float,
    val pressure: Float = 0.7f,      // 0f .. 1f (from S-Pen or fallback)
    val tilt: Float = 0f,            // 0f .. 1.57f radians
    val orientation: Float = 0f      // -pi .. pi radians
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
    val rasterImagePath: String? = null
)

data class DrawingStroke(
    val id: String = UUID.randomUUID().toString(),
    val layerId: String,
    val brush: BrushConfig,
    val colorArgb: Int,
    val isEraser: Boolean = brush.isEraser,
    val points: List<StrokePoint>,
    val timestampMs: Long = System.currentTimeMillis()
)

data class CanvasProjectData(
    val widthPx: Int,
    val heightPx: Int,
    val backgroundColorArgb: Int, // 0x00000000 = transparent alpha background
    val layers: List<DrawingLayer>,
    val strokes: List<DrawingStroke>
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
