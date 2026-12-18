package com.trazo.data.model

enum class BrushNibShape(val labelEs: String, val descriptionEs: String) {
    ROUND("Redondo", "Trazo limpio y preciso de bordes controlados"),
    FLAT_CHISEL("Bisel caligráfico", "Punta plana angular sensible a inclinación"),
    AIRBRUSH_SOFT("Aerógrafo suave", "Degradado radial difuminado de flujo progresivo"),
    TEXTURED_GRAIN("Grano grafito", "Textura orgánica de lápiz y papel"),
    BRISTLE("Cerdas óleo", "Múltiples filamentos con acabado pictórico"),
    SPRAY_SCATTER("Carboncillo / Spray", "Partículas dispersas de borde rugoso"),
    SMUDGE("Difuminado", "Arrastra el color que ya está en la capa")
}

/** How a 0..1 stylus channel is shaped before size, opacity, or flow. LEGACY matches files from before version 4. */
enum class ResponseCurve {
    LEGACY,
    LINEAR,
    SOFT,
    FIRM
}

data class BrushConfig(
    val id: String,
    val name: String,
    val category: String,
    val nibShape: BrushNibShape,
    val baseSizePx: Float,
    val opacity: Float,                 // 0.05f .. 1.0f
    val hardness: Float,                // 0.0f .. 1.0f
    val spacing: Float,                 // 0.05f .. 1.0f (fraction of brush size)
    val pressureSizeSensitivity: Float, // 0.0f .. 1.0f
    val pressureOpacitySensitivity: Float, // 0.0f .. 1.0f
    val tiltSensitivity: Float,         // 0.0f .. 1.0f
    val smoothing: Float,               // 0.0f .. 0.95f
    val scatter: Float,                 // 0.0f .. 1.0f
    val taper: Float,                   // 0.0f .. 1.0f
    val nibAngleDeg: Float,             // 0f .. 180f
    val isEraser: Boolean = false,
    val isBuiltIn: Boolean = false,
    val flow: Float = 1f,
    val pressureCurve: ResponseCurve = ResponseCurve.LEGACY,
    val sizeCurve: ResponseCurve = ResponseCurve.LEGACY,
    val opacityCurve: ResponseCurve = ResponseCurve.LEGACY,
    val flowCurve: ResponseCurve = ResponseCurve.LEGACY,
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
    fun hasUntouchedResponse(): Boolean =
        flow == 1f &&
            pressureCurve == ResponseCurve.LEGACY &&
            sizeCurve == ResponseCurve.LEGACY &&
            opacityCurve == ResponseCurve.LEGACY &&
            flowCurve == ResponseCurve.LEGACY &&
            velocitySize == 0f &&
            velocityOpacity == 0f &&
            velocityFlow == 0f &&
            velocitySpacing == 0f &&
            stabilization == 0f &&
            rotationJitter == 0f &&
            wetMix == 0f &&
            tipImageId.isEmpty() &&
            grainImageId.isEmpty()

    fun withResponseFrom(preset: BrushConfig): BrushConfig = copy(
        flow = preset.flow,
        pressureCurve = preset.pressureCurve,
        sizeCurve = preset.sizeCurve,
        opacityCurve = preset.opacityCurve,
        flowCurve = preset.flowCurve,
        velocitySize = preset.velocitySize,
        velocityOpacity = preset.velocityOpacity,
        velocityFlow = preset.velocityFlow,
        velocitySpacing = preset.velocitySpacing,
        stabilization = preset.stabilization,
        rotationJitter = preset.rotationJitter,
        wetMix = preset.wetMix,
        tipImageId = preset.tipImageId,
        grainImageId = preset.grainImageId
    )
}

object BuiltInBrushes {
    val defaults: List<BrushConfig> = listOf(
        BrushConfig(
            id = "builtin_ink_pen",
            name = "Pluma Técnica",
            category = "Tinta",
            nibShape = BrushNibShape.ROUND,
            baseSizePx = 14f,
            opacity = 1.0f,
            hardness = 0.95f,
            spacing = 0.12f,
            pressureSizeSensitivity = 0.85f,
            pressureOpacitySensitivity = 0.1f,
            tiltSensitivity = 0.15f,
            smoothing = 0.55f,
            scatter = 0.0f,
            taper = 0.7f,
            nibAngleDeg = 0f,
            isEraser = false,
            isBuiltIn = true,
            sizeCurve = ResponseCurve.FIRM,
            stabilization = 0.18f,
            tipImageId = "tip_round"
        ),
        BrushConfig(
            id = "builtin_graphite",
            name = "Lápiz Grafito",
            category = "Boceto",
            nibShape = BrushNibShape.TEXTURED_GRAIN,
            baseSizePx = 18f,
            opacity = 0.78f,
            hardness = 0.6f,
            spacing = 0.18f,
            pressureSizeSensitivity = 0.45f,
            pressureOpacitySensitivity = 0.75f,
            tiltSensitivity = 0.85f,
            smoothing = 0.25f,
            scatter = 0.18f,
            taper = 0.4f,
            nibAngleDeg = 25f,
            isEraser = false,
            isBuiltIn = true,
            sizeCurve = ResponseCurve.SOFT,
            velocityOpacity = 0.4f,
            stabilization = 0.12f,
            grainImageId = "grain_paper"
        ),
        BrushConfig(
            id = "builtin_calligraphy",
            name = "Caligrafía Bisel",
            category = "Tinta",
            nibShape = BrushNibShape.FLAT_CHISEL,
            baseSizePx = 32f,
            opacity = 0.96f,
            hardness = 0.9f,
            spacing = 0.08f,
            pressureSizeSensitivity = 0.55f,
            pressureOpacitySensitivity = 0.15f,
            tiltSensitivity = 0.8f,
            smoothing = 0.65f,
            scatter = 0.0f,
            taper = 0.5f,
            nibAngleDeg = 35f,
            isEraser = false,
            isBuiltIn = true
        ),
        BrushConfig(
            id = "builtin_watercolor",
            name = "Acuarela Suave",
            category = "Pintura",
            nibShape = BrushNibShape.AIRBRUSH_SOFT,
            baseSizePx = 56f,
            opacity = 0.34f,
            hardness = 0.25f,
            spacing = 0.16f,
            pressureSizeSensitivity = 0.6f,
            pressureOpacitySensitivity = 0.7f,
            tiltSensitivity = 0.4f,
            smoothing = 0.45f,
            scatter = 0.06f,
            taper = 0.35f,
            nibAngleDeg = 0f,
            isEraser = false,
            isBuiltIn = true,
            flow = 0.42f,
            flowCurve = ResponseCurve.SOFT,
            velocityFlow = 0.2f,
            wetMix = 0.45f
        ),
        BrushConfig(
            id = "builtin_oil_bristle",
            name = "Pincel Óleo",
            category = "Pintura",
            nibShape = BrushNibShape.BRISTLE,
            baseSizePx = 44f,
            opacity = 0.88f,
            hardness = 0.72f,
            spacing = 0.14f,
            pressureSizeSensitivity = 0.65f,
            pressureOpacitySensitivity = 0.35f,
            tiltSensitivity = 0.6f,
            smoothing = 0.38f,
            scatter = 0.12f,
            taper = 0.3f,
            nibAngleDeg = 18f,
            isEraser = false,
            isBuiltIn = true,
            rotationJitter = 0.18f,
            tipImageId = "tip_bristle"
        ),
        BrushConfig(
            id = "builtin_airbrush",
            name = "Aerógrafo",
            category = "Sombreado",
            nibShape = BrushNibShape.AIRBRUSH_SOFT,
            baseSizePx = 88f,
            opacity = 0.28f,
            hardness = 0.05f,
            spacing = 0.2f,
            pressureSizeSensitivity = 0.3f,
            pressureOpacitySensitivity = 0.85f,
            tiltSensitivity = 0.25f,
            smoothing = 0.3f,
            scatter = 0.04f,
            taper = 0.2f,
            nibAngleDeg = 0f,
            isEraser = false,
            isBuiltIn = true,
            flow = 0.55f,
            flowCurve = ResponseCurve.SOFT,
            velocityFlow = 0.45f
        ),
        BrushConfig(
            id = "builtin_charcoal",
            name = "Carboncillo",
            category = "Boceto",
            nibShape = BrushNibShape.SPRAY_SCATTER,
            baseSizePx = 38f,
            opacity = 0.72f,
            hardness = 0.45f,
            spacing = 0.24f,
            pressureSizeSensitivity = 0.5f,
            pressureOpacitySensitivity = 0.65f,
            tiltSensitivity = 0.9f,
            smoothing = 0.18f,
            scatter = 0.42f,
            taper = 0.25f,
            nibAngleDeg = 12f,
            isEraser = false,
            isBuiltIn = true,
            velocitySize = 0.3f,
            stabilization = 0.08f,
            rotationJitter = 0.2f,
            grainImageId = "grain_charcoal"
        ),
        BrushConfig(
            id = "builtin_monoline",
            name = "Pluma Monolínea",
            category = "Tinta",
            nibShape = BrushNibShape.ROUND,
            baseSizePx = 10f,
            opacity = 1.0f,
            hardness = 1.0f,
            spacing = 0.14f,
            pressureSizeSensitivity = 0.06f,
            pressureOpacitySensitivity = 0.0f,
            tiltSensitivity = 0.0f,
            smoothing = 0.7f,
            scatter = 0.0f,
            taper = 0.0f,
            nibAngleDeg = 0f,
            isEraser = false,
            isBuiltIn = true,
            pressureCurve = ResponseCurve.LINEAR,
            sizeCurve = ResponseCurve.LINEAR,
            opacityCurve = ResponseCurve.LINEAR,
            stabilization = 0.35f
        ),
        BrushConfig(
            id = "builtin_fountain_pen",
            name = "Pluma Fuente",
            category = "Tinta",
            nibShape = BrushNibShape.ROUND,
            baseSizePx = 18f,
            opacity = 1.0f,
            hardness = 0.96f,
            spacing = 0.12f,
            pressureSizeSensitivity = 0.82f,
            pressureOpacitySensitivity = 0.18f,
            tiltSensitivity = 0.16f,
            smoothing = 0.58f,
            scatter = 0.0f,
            taper = 0.5f,
            nibAngleDeg = 0f,
            isEraser = false,
            isBuiltIn = true
        ),
        BrushConfig(
            id = "builtin_marker",
            name = "Marcador",
            category = "Tinta",
            nibShape = BrushNibShape.ROUND,
            baseSizePx = 30f,
            opacity = 0.56f,
            hardness = 0.82f,
            spacing = 0.12f,
            pressureSizeSensitivity = 0.12f,
            pressureOpacitySensitivity = 0.08f,
            tiltSensitivity = 0.0f,
            smoothing = 0.62f,
            scatter = 0.0f,
            taper = 0.03f,
            nibAngleDeg = 0f,
            isEraser = false,
            isBuiltIn = true
        ),
        BrushConfig(
            id = "builtin_highlighter",
            name = "Resaltador",
            category = "Tinta",
            nibShape = BrushNibShape.FLAT_CHISEL,
            baseSizePx = 42f,
            opacity = 0.34f,
            hardness = 0.72f,
            spacing = 0.12f,
            pressureSizeSensitivity = 0.14f,
            pressureOpacitySensitivity = 0.12f,
            tiltSensitivity = 0.74f,
            smoothing = 0.42f,
            scatter = 0.0f,
            taper = 0.02f,
            nibAngleDeg = 28f,
            isEraser = false,
            isBuiltIn = true
        ),
        BrushConfig(
            id = "builtin_graphite_hb",
            name = "Lápiz HB",
            category = "Boceto",
            nibShape = BrushNibShape.TEXTURED_GRAIN,
            baseSizePx = 16f,
            opacity = 0.68f,
            hardness = 0.66f,
            spacing = 0.2f,
            pressureSizeSensitivity = 0.5f,
            pressureOpacitySensitivity = 0.55f,
            tiltSensitivity = 0.68f,
            smoothing = 0.28f,
            scatter = 0.1f,
            taper = 0.25f,
            nibAngleDeg = 18f,
            isEraser = false,
            isBuiltIn = true
        ),
        BrushConfig(
            id = "builtin_soft_round",
            name = "Pincel Redondo Suave",
            category = "Pintura",
            nibShape = BrushNibShape.ROUND,
            baseSizePx = 36f,
            opacity = 0.62f,
            hardness = 0.38f,
            spacing = 0.2f,
            pressureSizeSensitivity = 0.48f,
            pressureOpacitySensitivity = 0.38f,
            tiltSensitivity = 0.12f,
            smoothing = 0.46f,
            scatter = 0.0f,
            taper = 0.18f,
            nibAngleDeg = 0f,
            isEraser = false,
            isBuiltIn = true
        ),
        BrushConfig(
            id = "builtin_oil_detail",
            name = "Óleo de Detalle",
            category = "Pintura",
            nibShape = BrushNibShape.BRISTLE,
            baseSizePx = 24f,
            opacity = 0.9f,
            hardness = 0.8f,
            spacing = 0.18f,
            pressureSizeSensitivity = 0.56f,
            pressureOpacitySensitivity = 0.22f,
            tiltSensitivity = 0.52f,
            smoothing = 0.44f,
            scatter = 0.04f,
            taper = 0.2f,
            nibAngleDeg = 18f,
            isEraser = false,
            isBuiltIn = true
        ),
        BrushConfig(
            id = "builtin_eraser",
            name = "Borrador Alpha",
            category = "Utilidad",
            nibShape = BrushNibShape.ROUND,
            baseSizePx = 42f,
            opacity = 1.0f,
            hardness = 0.75f,
            spacing = 0.12f,
            pressureSizeSensitivity = 0.5f,
            pressureOpacitySensitivity = 0.2f,
            tiltSensitivity = 0.1f,
            smoothing = 0.3f,
            scatter = 0.0f,
            taper = 0.15f,
            nibAngleDeg = 0f,
            isEraser = true,
            isBuiltIn = true
        )
    )
}
