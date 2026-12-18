package com.trazo.engine

/**
 * Trazo composites in sRGB, which is the color space of ARGB_8888 bitmaps on Android.
 * Canvas, thumbnails, timelapse, and PNG all go through [BrushStrokeRenderer.renderProject],
 * so they share that space. Display P3 conversion stays deferred until a caller needs it;
 * adding it earlier would make the same document shift between outputs.
 */
object ColorPipeline {
    const val COMPOSITING_SPACE = "sRGB"
    const val PROFILE_CONVERSION = "deferred"

    fun description(): String =
        "Composición en sRGB. La conversión a Display P3 queda pendiente a propósito."
}
