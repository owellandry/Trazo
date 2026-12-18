package com.trazo.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

/**
 * Procedural tips and grain. A file path is used when the artist picked an image;
 * the built-in ids stay stable across sessions so a stroke can repeat its texture.
 */
object BrushTipLibrary {
    const val TIP_ROUND = "tip_round"
    const val TIP_CHISEL = "tip_chisel"
    const val TIP_BRISTLE = "tip_bristle"
    const val GRAIN_PAPER = "grain_paper"
    const val GRAIN_CHARCOAL = "grain_charcoal"

    private val cache = HashMap<String, Bitmap>()

    fun bitmapFor(id: String?): Bitmap? {
        if (id.isNullOrBlank()) return null
        val file = File(id)
        if (file.isFile && file.length() > 0L) {
            return cache.getOrPut(id) {
                android.graphics.BitmapFactory.decodeFile(file.absolutePath)
                    ?: procedural(id)
                    ?: return null
            }
        }
        return cache.getOrPut(id) { procedural(id) ?: return null }
    }

    private fun procedural(id: String): Bitmap? {
        return when (id) {
            TIP_ROUND -> circle(alpha = 255)
            TIP_CHISEL -> chisel()
            TIP_BRISTLE -> bristles()
            GRAIN_PAPER -> grain(cell = 3, alpha = 150)
            GRAIN_CHARCOAL -> grain(cell = 5, alpha = 210)
            else -> null
        }
    }

    private fun circle(alpha: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        bitmap.density = Bitmap.DENSITY_NONE
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(alpha, 255, 255, 255) }
        Canvas(bitmap).drawCircle(24f, 24f, 20f, paint)
        return bitmap
    }

    private fun chisel(): Bitmap {
        val bitmap = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        bitmap.density = Bitmap.DENSITY_NONE
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        Canvas(bitmap).drawRoundRect(6f, 18f, 42f, 30f, 3f, 3f, paint)
        return bitmap
    }

    private fun bristles(): Bitmap {
        val bitmap = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        bitmap.density = Bitmap.DENSITY_NONE
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            strokeWidth = 1.4f
            strokeCap = Paint.Cap.ROUND
        }
        for (index in 0 until 7) {
            val x = 10f + index * 4.6f
            canvas.drawLine(x, 8f, x + sin(index.toFloat()) * 2f, 40f, paint)
        }
        return bitmap
    }

    private fun grain(cell: Int, alpha: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        bitmap.density = Bitmap.DENSITY_NONE
        val pixels = IntArray(48 * 48)
        var state = 0x1234ABCD
        for (index in pixels.indices) {
            state = state * 1664525 + 1013904223
            val on = (state ushr 24) % (cell + 2) == 0
            pixels[index] = if (on) Color.argb(alpha, 255, 255, 255) else Color.TRANSPARENT
        }
        bitmap.setPixels(pixels, 0, 48, 0, 0, 48, 48)
        return bitmap
    }

    fun rotationRadians(seed: Int): Float {
        val unit = ((seed * 1103515245 + 12345) ushr 16 and 0x7FFF) / 32767f
        return unit * (2f * PI.toFloat())
    }
}
