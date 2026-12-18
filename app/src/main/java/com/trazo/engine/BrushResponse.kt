package com.trazo.engine

import com.trazo.data.model.BrushConfig
import com.trazo.data.model.ResponseCurve
import com.trazo.data.model.StrokePoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sqrt

data class BrushDynamics(
    val sizeScale: Float = 1f,
    val opacityScale: Float = 1f,
    val flowScale: Float = 1f,
    val spacingScale: Float = 1f
) {
    companion object {
        val NEUTRAL = BrushDynamics()
    }
}

/**
 * Pressure, velocity, and stabilization shared by the renderer and the stylus sampler.
 * Renderer version 0 keeps the historical formulas. Version 4 and later read the brush curves.
 */
object BrushResponse {
    const val REFERENCE_SPEED_PX_PER_SEC = 1800f

    fun mapUnit(value: Float, curve: ResponseCurve): Float {
        val unit = value.coerceIn(0f, 1f)
        return when (curve) {
            ResponseCurve.LEGACY, ResponseCurve.LINEAR -> unit
            ResponseCurve.SOFT -> sqrt(unit)
            ResponseCurve.FIRM -> unit * unit
        }
    }

    fun sizeFactor(pressure: Float, sensitivity: Float, curve: ResponseCurve, rendererVersion: Int): Float {
        val shaped = mapUnit(pressure, if (rendererVersion >= 4) curve else ResponseCurve.LEGACY)
        val response = if (rendererVersion >= 4 && curve == ResponseCurve.LINEAR) {
            shaped
        } else {
            0.22f + 0.88f * shaped
        }
        val amount = sensitivity.coerceIn(0f, 1f)
        return ((1f - amount) + amount * response).coerceIn(0.05f, 1.5f)
    }

    fun opacityFactor(pressure: Float, sensitivity: Float, curve: ResponseCurve, rendererVersion: Int): Float {
        val shaped = mapUnit(pressure, if (rendererVersion >= 4) curve else ResponseCurve.LEGACY)
        val response = if (rendererVersion >= 4 && curve == ResponseCurve.LINEAR) {
            shaped
        } else {
            0.15f + 0.85f * shaped
        }
        val amount = sensitivity.coerceIn(0f, 1f)
        return ((1f - amount) + amount * response).coerceIn(0.02f, 1f)
    }

    fun dynamics(from: StrokePoint, to: StrokePoint, brush: BrushConfig, rendererVersion: Int): BrushDynamics {
        if (rendererVersion < 4) return BrushDynamics.NEUTRAL
        if (from.timeNs <= 0L || to.timeNs <= from.timeNs) return BrushDynamics.NEUTRAL
        val seconds = (to.timeNs - from.timeNs) / 1_000_000_000f
        if (seconds <= 0.0001f) return BrushDynamics.NEUTRAL
        val speed = hypot(to.x - from.x, to.y - from.y) / seconds
        val fast = (speed / REFERENCE_SPEED_PX_PER_SEC).coerceIn(0f, 1f)
        return BrushDynamics(
            sizeScale = (1f - brush.velocitySize.coerceIn(0f, 1f) * fast * 0.7f).coerceIn(0.28f, 1f),
            opacityScale = (1f - brush.velocityOpacity.coerceIn(0f, 1f) * fast * 0.75f).coerceIn(0.2f, 1f),
            flowScale = (1f - brush.velocityFlow.coerceIn(0f, 1f) * fast * 0.8f).coerceIn(0.15f, 1f),
            spacingScale = (1f + brush.velocitySpacing.coerceIn(0f, 1f) * fast * 1.4f).coerceIn(1f, 2.6f)
        )
    }

    /**
     * Pulls a sample toward the previous point on straight movement and leaves it alone
     * when the gesture turns, so a corner is not rounded away.
     */
    fun stabilize(previous: List<StrokePoint>, raw: StrokePoint, amount: Float): StrokePoint {
        if (amount <= 0.001f || previous.isEmpty()) return raw
        val last = previous.last()
        val turn = if (previous.size >= 2) {
            val before = previous[previous.size - 2]
            val incoming = atan2(last.y - before.y, last.x - before.x)
            val outgoing = atan2(raw.y - last.y, raw.x - last.x)
            var delta = abs(outgoing - incoming)
            if (delta > PI.toFloat()) delta = (2f * PI.toFloat()) - delta
            (delta / PI.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val keep = (amount.coerceIn(0f, 1f) * (1f - turn)).coerceIn(0f, 0.85f)
        if (keep <= 0.001f) return raw
        return raw.copy(
            x = last.x * keep + raw.x * (1f - keep),
            y = last.y * keep + raw.y * (1f - keep)
        )
    }

    fun shapePressure(raw: Float, gamma: Float, gain: Float): Float {
        val curved = raw.coerceIn(0f, 1f).pow(gamma.coerceIn(0.35f, 2.5f))
        return (curved * gain.coerceIn(0.4f, 1.8f)).coerceIn(0f, 1f)
    }

    fun mixWet(inkArgb: Int, underArgb: Int, amount: Float): Int {
        val underAlpha = underArgb ushr 24
        if (underAlpha == 0 || amount <= 0.001f) return inkArgb
        val blend = (amount.coerceIn(0f, 1f) * (underAlpha / 255f)).coerceIn(0f, 1f)
        val keep = 1f - blend
        val red = ((inkArgb shr 16 and 0xFF) * keep + (underArgb shr 16 and 0xFF) * blend).toInt().coerceIn(0, 255)
        val green = ((inkArgb shr 8 and 0xFF) * keep + (underArgb shr 8 and 0xFF) * blend).toInt().coerceIn(0, 255)
        val blue = ((inkArgb and 0xFF) * keep + (underArgb and 0xFF) * blend).toInt().coerceIn(0, 255)
        val alpha = inkArgb ushr 24
        return (alpha shl 24) or (red shl 16) or (green shl 8) or blue
    }
}
