package com.trazo.inkprobe

import androidx.ink.brush.InputToolType
import androidx.ink.strokes.StrokeInput

/**
 * Isolated Jetpack Ink 1.0 sample. The app module does not depend on this project,
 * so Trazo stays on minSdk 24 and keeps its own stroke file.
 * This builds one stylus sample the same way a live capture would: recycle the input
 * and call [StrokeInput.update], which carries position, time, pressure, tilt, and orientation.
 */
object InkLatencyProbe {
    fun stylusSample(
        x: Float,
        y: Float,
        elapsedTimeMillis: Long,
        pressure: Float,
        tiltRadians: Float,
        orientationRadians: Float
    ): StrokeInput {
        val input = StrokeInput()
        input.update(
            x = x,
            y = y,
            elapsedTimeMillis = elapsedTimeMillis,
            toolType = InputToolType.STYLUS,
            strokeUnitLengthCm = 0.01f,
            pressure = pressure,
            tiltRadians = tiltRadians,
            orientationRadians = orientationRadians
        )
        return input
    }
}
