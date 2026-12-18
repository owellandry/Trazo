package com.trazo.engine

import kotlin.math.roundToInt

/**
 * One conversion from document coordinates to bitmap pixels.
 * Preview, fill, eyedropper, and export all use this so a tap lands on the same pixel
 * at every zoom and every output size.
 */
object DocumentCoordinates {
    fun toPixel(documentCoord: Float, pixelsPerDocumentPixel: Float, limit: Int): Int {
        if (limit <= 1) return 0
        if (!documentCoord.isFinite() || !pixelsPerDocumentPixel.isFinite() || pixelsPerDocumentPixel <= 0f) {
            return 0
        }
        return (documentCoord * pixelsPerDocumentPixel).roundToInt().coerceIn(0, limit - 1)
    }
}
