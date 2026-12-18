package com.trazo.engine.ink

/**
 * Written decision for roadmap phase 3, after comparing Jetpack Ink with Trazo's stroke model.
 *
 * Ink 1.0 (`androidx.ink`) can capture position, elapsed time, pressure, tilt, and orientation
 * through `StrokeInput` / `StrokeInputBatch`, and it can draw an in-progress stroke with very
 * low latency. It requires minSdk 26. Trazo stays on minSdk 24 and already stores those same
 * channels on [com.trazo.data.model.StrokePoint] as of format version 4.
 *
 * What Ink does not replace here:
 * - The compact journal and the readable older versions.
 * - Layer stack, bucket-fill masks under the line, and PNG / timelapse / thumbnail sharing one renderer.
 * - Brush families that stamp grain, bristles, scatter, taper, and wet mix.
 *
 * Decision: keep Trazo's renderer as the document engine. The isolated probe in `:ink-probe`
 * only builds a stylus StrokeInput so the API can be compiled and compared.
 * That module is not an app dependency, so the shipping app stays on minSdk 24 and keeps its file format.
 * Revisit Ink only for live capture if an on-device pass shows a latency gap the current sampler cannot close.
 */
object InkEngineEvaluation {
    const val DECISION = "KEEP_OWN_ENGINE"
    const val INK_VERSION_COMPARED = "1.0.0"
    const val INK_MIN_SDK = 26

    data class Row(val capability: String, val trazo: String, val ink: String)

    fun comparison(): List<Row> = listOf(
        Row("Posición", "StrokePoint.x/y en coordenadas del documento", "StrokeInput x/y"),
        Row("Tiempo monotónico", "StrokePoint.timeNs desde MotionEvent", "elapsedTimeMillis en el batch"),
        Row("Presión, tilt, orientación", "Guardados por muestra y en el formato v4", "Campos opcionales de StrokeInput"),
        Row("Trazos en curso", "BrushStrokeRenderer sobre el lienzo", "InProgressStrokesView, menor latencia"),
        Row("Antialias y exportación", "El mismo renderProject para lienzo, miniatura, timelapse y PNG", "CanvasStrokeRenderer aparte del documento"),
        Row("Capas y relleno", "Máscara de relleno debajo de la línea", "No forma parte del modelo de Ink"),
        Row("Pinceles", "Familias propias, grano, cerdas, mezcla húmeda", "BrushFamily de Ink, otro catálogo"),
        Row("Archivo", "Journal compacto, lectura de v1–v4", "Codificación de StrokeInputBatch"),
        Row("minSdk", "24", "26")
    )
}
