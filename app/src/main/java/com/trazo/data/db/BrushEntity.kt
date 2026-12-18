package com.trazo.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.trazo.data.model.BrushConfig
import com.trazo.data.model.BrushNibShape
import com.trazo.data.model.ResponseCurve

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
    val sortOrder: Int = 0,
    val flow: Float = 1f,
    val pressureCurveName: String = ResponseCurve.LEGACY.name,
    val sizeCurveName: String = ResponseCurve.LEGACY.name,
    val opacityCurveName: String = ResponseCurve.LEGACY.name,
    val flowCurveName: String = ResponseCurve.LEGACY.name,
    val velocitySize: Float = 0f,
    val velocityOpacity: Float = 0f,
    val velocityFlow: Float = 0f,
    val velocitySpacing: Float = 0f,
    val stabilization: Float = 0f,
    val rotationJitter: Float = 0f,
    val wetMix: Float = 0f,
    val tipImageId: String = "",
    val grainImageId: String = ""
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
        isBuiltIn = isBuiltIn,
        flow = flow,
        pressureCurve = curve(pressureCurveName),
        sizeCurve = curve(sizeCurveName),
        opacityCurve = curve(opacityCurveName),
        flowCurve = curve(flowCurveName),
        velocitySize = velocitySize,
        velocityOpacity = velocityOpacity,
        velocityFlow = velocityFlow,
        velocitySpacing = velocitySpacing,
        stabilization = stabilization,
        rotationJitter = rotationJitter,
        wetMix = wetMix,
        tipImageId = tipImageId,
        grainImageId = grainImageId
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
            sortOrder = sortOrder,
            flow = config.flow,
            pressureCurveName = config.pressureCurve.name,
            sizeCurveName = config.sizeCurve.name,
            opacityCurveName = config.opacityCurve.name,
            flowCurveName = config.flowCurve.name,
            velocitySize = config.velocitySize,
            velocityOpacity = config.velocityOpacity,
            velocityFlow = config.velocityFlow,
            velocitySpacing = config.velocitySpacing,
            stabilization = config.stabilization,
            rotationJitter = config.rotationJitter,
            wetMix = config.wetMix,
            tipImageId = config.tipImageId,
            grainImageId = config.grainImageId
        )

        private fun curve(name: String): ResponseCurve =
            runCatching { ResponseCurve.valueOf(name) }.getOrDefault(ResponseCurve.LEGACY)
    }
}
