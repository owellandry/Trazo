package com.trazo.engine

import android.content.Context

/**
 * Per-device pressure curve. Gamma 1 and gain 1 leave the S-Pen value unchanged.
 * The preferences file is the device record; the canvas gesture settings mirror it in the session.
 */
object PressureCalibration {
    private const val PREFS = "trazo_pressure"
    private const val KEY_GAMMA = "gamma"
    private const val KEY_GAIN = "gain"

    @Volatile var gamma: Float = 1f
        private set

    @Volatile var gain: Float = 1f
        private set

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        gamma = prefs.getFloat(KEY_GAMMA, 1f).coerceIn(0.35f, 2.5f)
        gain = prefs.getFloat(KEY_GAIN, 1f).coerceIn(0.4f, 1.8f)
    }

    fun save(context: Context, newGamma: Float, newGain: Float) {
        gamma = newGamma.coerceIn(0.35f, 2.5f)
        gain = newGain.coerceIn(0.4f, 1.8f)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_GAMMA, gamma)
            .putFloat(KEY_GAIN, gain)
            .apply()
    }
}
