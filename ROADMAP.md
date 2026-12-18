# Roadmap de calidad de Trazo

**Estado de implementación:** las funciones principales ya están en el código y el roadmap registra que `:app:testDebugUnitTest` pasa. La revisión estática deja pendientes la comparación real con Ink, los fixtures visuales y algunos casos de relleno y dinámica de pincel. `:ink-probe` debe conservarse en Git para que el proyecto también configure en un clon limpio.  
**Prioridad del proyecto:** calidad visual del dibujo y del relleno primero; optimización de memoria después.

## Objetivo

Conseguir que los trazos y rellenos se vean limpios a escala normal, al ampliar el lienzo y en los PNG exportados. Se conservarán los trazos editables como fuente del documento y se rasterizarán las capas a resolución completa para componer, mostrar y exportar la obra. Este plan no propone convertir todo el lienzo a SVG.

## Principios de implementación

- Separar la **región detectada**, la **máscara de pintura** y la **cobertura del contorno antialias**.
- Mantener la pintura de relleno debajo de la línea que la delimita.
- Mantener por separado el recoloreado de máscaras existentes para no engrosar el contorno al rellenar la misma zona otra vez.
- Conservar la lectura de proyectos existentes al cambiar el formato de trazos.
- Comparar la misma obra en lienzo, galería, timelapse y exportación.
- No usar el límite actual de 2048 px como criterio de calidad; optimizar recursos después de validar el resultado visual.

## Fases

### Fase 0 — Establecer una línea base visual

**Tareas**

- [x] Reparar las pruebas que llaman a una firma antigua de `CompactStrokeStorage.loadProject`.
- [x] Crear dibujos sintéticos de referencia: línea blanca sobre marrón, línea negra sobre transparencia, curvas diagonales, bordes suaves y regiones con pequeñas aperturas.
- [ ] Añadir capturas y exportaciones de referencia guardadas para 2048×2048 y 4096×4096; hoy las escenas se generan dentro de las pruebas.
- [x] Definir pruebas de relleno por píxeles.
- [ ] Añadir comparación visual contra imágenes de referencia, no solo entre dos renderizados del mismo proyecto.

**Criterio de salida**

Las pruebas pueden detectar huecos interiores, filtraciones fuera de la línea, cambios de grosor y diferencias entre la vista previa y el PNG.

### Fase 1 — Eliminar las costuras del relleno

**Tareas**

- [x] Separar la región que encuentra el flood fill de la cobertura que se escribe en la máscara.
- [x] Dejar de usar `tapWasOpaque` para decidir si un relleno nuevo debe extenderse bajo el borde.
- [x] Calcular una franja de cobertura antialias desde la capa de línea o desde la geometría de sus trazos, antes de componerla con el color de fondo.
- [x] Extender el relleno una franja corta, inicialmente de 1–2 píxeles del documento, limitada al borde para que no se filtre al exterior.
- [x] Mantener el recoloreado de rellenos existentes con su alfa original; aplicar esa ruta cuando se esté recoloreando, no por el alfa del píxel tocado.
- [x] Excluir las capas raster totalmente opacas de `lineCoverage`, conservar raster con transparencia y aplicar los trazos borrador al calcular la cobertura.
- [ ] Añadir fixtures de integración para raster opaco, raster con alfa y contornos borrados. Esta revisión corrigió el origen de cobertura, pero no añadió ni ejecutó pruebas.
- [x] Verificar que la máscara se componga debajo de la línea visible y en la posición correcta de la pila de capas.
- [x] Revisar el comportamiento de la tolerancia de color y alfa sin cambiarla hasta tener casos de prueba que revelen el efecto.

**Esquema de la separación**

```kotlin
val newCoverage = region.clone() as BitSet
newCoverage.or(antialiasedContourBand) // Sale de la línea original sin componer

val output = existingFill
    ?.let { recolorPreservingAlpha(it, region, color) }
    ?: makeFillBitmap(newCoverage, color)
```

`antialiasedContourBand` requiere una implementación que use la cobertura de la línea; no debe derivarse solo del alfa de la imagen aplanada.

**Criterios de salida**

- No quedan píxeles transparentes entre relleno y contorno en las pruebas.
- El color no se escapa visiblemente fuera de la línea.
- Rellenar de nuevo y cambiar el color no aumenta el grosor de la línea.
- El resultado coincide entre lienzo y exportación.

### Fase 2 — Mantener el relleno a resolución del documento

**Tareas**

- [x] Eliminar `FILL_WORK_EDGE = 2048` como límite de calidad del relleno.
- [x] Generar la región y la máscara a la resolución nativa del documento.
- [x] Mantener una conversión única y consistente entre coordenadas del lienzo y coordenadas de bitmap.
- [x] Probar rellenos en lienzos de 2048×2048 y 4096×4096, con líneas finas, curvas y diagonales.
- [x] Definir el modo de referencia de manera explícita: capas visibles, capa actual y capa de destino.

**Criterio de salida**

Los bordes del relleno conservan el mismo acabado en vista previa y en exportaciones de alta resolución, sin depender del zoom al tocar.

### Fase 3 — Evaluar el pipeline de trazos de Android

**Tareas**

- [x] Crear un módulo aislado que compila un `StrokeInput` sintético de stylus.
- [ ] Capturar y renderizar trazos reales del S-Pen con Ink en la tableta.
- [ ] Comparar en la tableta los mismos trazos en curso, antialias, presión, inclinación, latencia, exportación y compatibilidad con el modelo de capas actual. La tabla actual es una comparación estática de capacidades.
- [ ] Confirmar la decisión de integrar Ink o conservar el motor propio después de esa medición en dispositivo.
- [x] Mantener el formato de archivo y la experiencia actual mientras se evalúa el prototipo.

**Decisión**

Decisión provisional: se conserva el motor propio (`KEEP_OWN_ENGINE`) mientras se hace una comparación en dispositivo. Jetpack Ink 1.0 cubre posición, tiempo, presión, tilt y orientación, pero exige minSdk 26 y no sustituye el journal, las capas ni el relleno. El módulo `:ink-probe` construye un `StrokeInput` de stylus; por sí solo no mide latencia ni compara el renderizado. La app no depende de ese módulo y sigue en minSdk 24.

**Criterio de salida**

Hay una comparación visual y funcional reproducible antes de adoptar otra dependencia o cambiar el motor principal.

### Fase 4 — Enriquecer las muestras y la respuesta del lápiz

**Tareas**

- [x] Añadir tiempo monotónico por muestra a `StrokePoint`, incluyendo el historial de `MotionEvent`.
- [x] Guardar la versión 4 del formato compacto y conservar lectura de las versiones anteriores.
- [x] Añadir un identificador de versión del renderizador y una semilla por trazo para repetir texturas y dispersión de forma estable.
- [x] Crear curvas configurables para presión y para tamaño, opacidad y flujo.
- [x] Usar la velocidad para modificar tamaño, opacidad, flujo o separación cuando el pincel lo solicite.
- [x] Usar inclinación y orientación para controlar punta, ángulo y expansión del pincel.
- [x] Ofrecer estabilización ajustable sin borrar cambios intencionales del gesto.
- [x] Añadir calibración de presión persistida en la instalación actual.
- [ ] Guardar la calibración por dispositivo de entrada si Trazo debe alternar entre varios lápices/tabletas.

**Criterio de salida**

Al cerrar y volver a abrir una obra, cada trazo mantiene el mismo aspecto; los pinceles reaccionan de forma consistente al ritmo y presión del S-Pen.

### Fase 5 — Construir pinceles expresivos

**Tareas**

- [x] Añadir puntas configurables por imagen y fuentes de grano/textura.
- [x] Hacer configurables el espaciado, jitter, rotación, taper y respuesta al tilt.
- [x] Crear y ajustar familias de pinceles: tinta técnica, monolínea, grafito, carbón, cerdas, aerógrafo y acuarela.
- [x] Mejorar el panel de prueba del Brush Studio para mostrar presión ligera/fuerte, inclinación y cambios de velocidad.
- [x] Añadir mezcla húmeda y difuminado después de estabilizar los pinceles base.
- [x] Versionar los parámetros y el renderizador para conservar el aspecto de dibujos antiguos.
- [x] Aplicar respuesta de velocidad a tamaño, opacidad y flujo en cintas redondas y cerdas; aplicar separación a las cerdas y ocultar ese control en la cinta redonda continua.
- [ ] Comparar visualmente esas respuestas con trazos de referencia y calibrar los valores en la tableta.

**Criterio de salida**

Cada familia de pincel tiene un propósito visual reconocible, no presenta huecos entre marcas y reproduce la misma textura en vista previa, reapertura y exportación.

### Fase 6 — Igualar calidad entre todas las salidas

**Tareas**

- [x] Usar la misma lógica de renderizado para lienzo, miniaturas, timelapse y PNG.
- [ ] Comparar antialias, rotación, zoom, interpolación de capas raster y composición alfa con fixtures reproducibles.
- [ ] Añadir comparaciones visuales de referencia al 100%, 400% y 1000% de zoom; hoy la prueba de escala verifica píxeles interiores a 4× y 10×.
- [ ] Probar PNG y timelapse en fondos transparentes y opacos, con pinceles y rellenos mezclados.
- [x] Explorar gestión de perfiles de color después de consolidar el renderizado básico.

**Criterio de salida**

La imagen no cambia de forma inesperada al pasar del lienzo a una miniatura, timelapse o PNG.

## Referencias técnicas

- [Android `BlendMode.SRC_OVER`](https://developer.android.com/reference/android/graphics/BlendMode#SRC_OVER): composición alfa que explica por qué un borde sobre una capa opaca puede resultar opaco en la imagen combinada.
- [Android `Paint`](https://developer.android.com/reference/android/graphics/Paint): diferencia entre antialias de geometría y filtrado de bitmaps escalados.
- [Android Ink API — módulos para Views](https://developer.android.com/develop/ui/views/touch-and-input/stylus-input/ink-api-modules): `StrokeInputBatch` incluye posición, tiempo y datos opcionales de presión, inclinación y orientación; `ViewStrokeRenderer` ofrece renderizado para vistas.
- [Android — buenas prácticas de coroutines](https://developer.android.com/kotlin/coroutines/coroutines-best-practices): ejecución main-safe e inyección de dispatchers para pruebas controladas.
- [Kotlin `roundToInt`](https://kotlinlang.org/api/latest/jvm/stdlib/kotlin.math/round-to-int.html) y [`coerceIn`](https://kotlinlang.org/api/latest/jvm/stdlib/kotlin/coerce-in.html): conversión y límites para mapear coordenadas de forma coherente.

## Fuera de alcance por ahora

La optimización de memoria y el ajuste fino del rendimiento no bloquean las fases de calidad visual. Se abordarán después de validar los resultados y establecer los criterios de salida anteriores.
