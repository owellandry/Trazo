package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.BrushConfig
import com.example.data.model.BrushNibShape

@Entity(tableName = "brushes")
data class BrushEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String,
    val nibShapeName: String,
    val baseSizePx: Float,
    val opacity: Float,
    val hardness: Float,
    val spacing: Float,
    val pressureSizeSensitivity: Float,
    val pressureOpacitySensitivity: Float,
    val tiltSensitivity: Float,
    val smoothing: Float,
    val scatter: Float,
    val taper: Float,
    val nibAngleDeg: Float,
    val isEraser: Boolean,
    val isBuiltIn: Boolean,
    val sortOrder: Int = 0
) {
    fun toBrushConfig(): BrushConfig = BrushConfig(
        id = id,
        name = name,
        category = category,
        nibShape = runCatching { BrushNibShape.valueOf(nibShapeName) }.getOrDefault(BrushNibShape.ROUND),
        baseSizePx = baseSizePx,
        opacity = opacity,
        hardness = hardness,
        spacing = spacing,
        pressureSizeSensitivity = pressureSizeSensitivity,
        pressureOpacitySensitivity = pressureOpacitySensitivity,
        tiltSensitivity = tiltSensitivity,
        smoothing = smoothing,
        scatter = scatter,
        taper = taper,
        nibAngleDeg = nibAngleDeg,
        isEraser = isEraser,
        isBuiltIn = isBuiltIn
    )

    companion object {
        fun fromBrushConfig(config: BrushConfig, sortOrder: Int = 100): BrushEntity = BrushEntity(
            id = config.id,
            name = config.name,
            category = config.category,
            nibShapeName = config.nibShape.name,
            baseSizePx = config.baseSizePx,
            opacity = config.opacity,
            hardness = config.hardness,
            spacing = config.spacing,
            pressureSizeSensitivity = config.pressureSizeSensitivity,
            pressureOpacitySensitivity = config.pressureOpacitySensitivity,
            tiltSensitivity = config.tiltSensitivity,
            smoothing = config.smoothing,
            scatter = config.scatter,
            taper = config.taper,
            nibAngleDeg = config.nibAngleDeg,
            isEraser = config.isEraser,
            isBuiltIn = config.isBuiltIn,
            sortOrder = sortOrder
        )
    }
}
