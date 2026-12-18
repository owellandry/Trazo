package com.trazo.data.storage

import android.util.AtomicFile
import com.trazo.data.model.BrushConfig
import com.trazo.data.model.BrushNibShape
import com.trazo.data.model.ResponseCurve
import com.trazo.data.model.CanvasProjectData
import com.trazo.data.model.DrawingLayer
import com.trazo.data.model.DrawingStroke
import com.trazo.data.model.RasterLayerTransform
import com.trazo.data.model.StrokePoint
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.PI
import kotlin.math.roundToInt

/**
 * Ultra-compact binary + GZIP stroke journal (.trazo.gz).
 *
 * Instead of saving multi-megabyte raw bitmaps for 3000x4000 / 4096x4096 canvases,
 * every artwork is persisted as a deduplicated, quantized, GZIP-compressed stroke journal.
 * This keeps large-format artworks lightweight (~20–180 KB) while supporting exact
 * native high-resolution PNG export and full stroke-by-stroke timelapse playback.
 */
object CompactStrokeStorage {
    private const val MAGIC = 0x54525A31 // "TRZ1"
    private const val FORMAT_VERSION = 4

    fun saveProject(file: File, project: CanvasProjectData): Long {
        file.parentFile?.mkdirs()

        // Deduplicate brush configurations used across strokes
        val brushPalette = mutableListOf<BrushConfig>()
        val brushIndexByKey = HashMap<BrushKey, Int>()
        val strokeBrushIndices = IntArray(project.strokes.size)

        project.strokes.forEachIndexed { idx, stroke ->
            val key = BrushKey.from(stroke.brush)
            val existing = brushIndexByKey[key]
            if (existing != null) {
                strokeBrushIndices[idx] = existing
            } else {
                val newIdx = brushPalette.size
                brushPalette.add(stroke.brush)
                brushIndexByKey[key] = newIdx
                strokeBrushIndices[idx] = newIdx
            }
        }

        // Map layer IDs to short indices
        val layerIndexById = project.layers.withIndex().associate { (i, l) -> l.id to i }

        val atomicFile = AtomicFile(file)
        val fileStream = atomicFile.startWrite()
        try {
            val gzipStream = GZIPOutputStream(fileStream)
            val out = DataOutputStream(BufferedOutputStream(gzipStream, 16 * 1024))
            out.writeInt(MAGIC)
            out.writeShort(FORMAT_VERSION)
            out.writeInt(project.widthPx)
            out.writeInt(project.heightPx)
            out.writeInt(project.backgroundColorArgb)

            // Layers
            out.writeShort(project.layers.size)
            for (layer in project.layers) {
                out.writeUTF(layer.id)
                out.writeUTF(layer.name)
                out.writeBoolean(layer.isVisible)
                out.writeByte((layer.opacity.coerceIn(0f, 1f) * 255f).roundToInt())
                out.writeUTF(layer.rasterImagePath ?: "")
                out.writeUTF(layer.sourceType ?: "")
                out.writeBoolean(layer.rasterTransform != null)
                layer.rasterTransform?.let { transform ->
                    out.writeFloat(transform.x)
                    out.writeFloat(transform.y)
                    out.writeInt(transform.widthPx)
                    out.writeInt(transform.heightPx)
                    out.writeFloat(transform.scale)
                    out.writeFloat(transform.rotationDeg)
                }
                out.writeUTF(layer.blendMode)
                out.writeBoolean(layer.isLocked)
                out.writeBoolean(layer.isAlphaLocked)
                out.writeBoolean(layer.effectsEnabled)
                out.writeFloat(layer.hue)
                out.writeFloat(layer.saturation)
                out.writeFloat(layer.brightness)
                writeStringMap(out, layer.sourceMetadata)
            }

            // Brush palette
            out.writeShort(brushPalette.size)
            for (brush in brushPalette) {
                out.writeUTF(brush.id)
                out.writeUTF(brush.name)
                out.writeByte(brush.nibShape.ordinal)
                out.writeFloat(brush.baseSizePx)
                out.writeByte((brush.opacity.coerceIn(0f, 1f) * 255f).roundToInt())
                out.writeByte((brush.hardness.coerceIn(0f, 1f) * 255f).roundToInt())
                out.writeByte((brush.spacing.coerceIn(0.05f, 1f) * 255f).roundToInt())
                out.writeByte((brush.pressureSizeSensitivity.coerceIn(0f, 1f) * 255f).roundToInt())
                out.writeByte((brush.pressureOpacitySensitivity.coerceIn(0f, 1f) * 255f).roundToInt())
                out.writeByte((brush.tiltSensitivity.coerceIn(0f, 1f) * 255f).roundToInt())
                out.writeByte((brush.smoothing.coerceIn(0f, 1f) * 255f).roundToInt())
                out.writeByte((brush.scatter.coerceIn(0f, 1f) * 255f).roundToInt())
                out.writeByte((brush.taper.coerceIn(0f, 1f) * 255f).roundToInt())
                out.writeShort(brush.nibAngleDeg.roundToInt().coerceIn(0, 360))
                out.writeBoolean(brush.isEraser)
                out.writeByte((brush.flow.coerceIn(0f, 1f) * 255f).roundToInt())
                out.writeByte(brush.pressureCurve.ordinal)
                out.writeByte(brush.sizeCurve.ordinal)
                out.writeByte(brush.opacityCurve.ordinal)
                out.writeByte(brush.flowCurve.ordinal)
                out.writeByte((brush.velocitySize.coerceIn(0f, 1f) * 255f).roundToInt())
                out.writeByte((brush.velocityOpacity.coerceIn(0f, 1f) * 255f).roundToInt())
                out.writeByte((brush.velocityFlow.coerceIn(0f, 1f) * 255f).roundToInt())
                out.writeByte((brush.velocitySpacing.coerceIn(0f, 1f) * 255f).roundToInt())
                out.writeByte((brush.stabilization.coerceIn(0f, 1f) * 255f).roundToInt())
                out.writeByte((brush.rotationJitter.coerceIn(0f, 1f) * 255f).roundToInt())
                out.writeByte((brush.wetMix.coerceIn(0f, 1f) * 255f).roundToInt())
                out.writeUTF(brush.tipImageId.take(256))
                out.writeUTF(brush.grainImageId.take(256))
            }

            // Strokes with quantized compact point streams
            out.writeInt(project.strokes.size)
            project.strokes.forEachIndexed { idx, stroke ->
                val layerIdx = layerIndexById[stroke.layerId] ?: 0
                out.writeShort(layerIdx)
                out.writeShort(strokeBrushIndices[idx])
                out.writeInt(stroke.colorArgb)
                out.writeBoolean(stroke.isEraser)
                out.writeLong(stroke.timestampMs)
                out.writeShort(stroke.rendererVersion.coerceIn(0, 65535))
                out.writeInt(stroke.textureSeed)

                out.writeInt(stroke.points.size)
                // Store coordinates quantized to 1/4 pixel (0.25 px precision) for tight compression
                var prevQx = 0
                var prevQy = 0
                for (pt in stroke.points) {
                    val qx = (pt.x * 4f).roundToInt()
                    val qy = (pt.y * 4f).roundToInt()
                    val dx = qx - prevQx
                    val dy = qy - prevQy
                    // Delta-encoded 32-bit ints compress remarkably well with GZIP
                    out.writeInt(dx)
                    out.writeInt(dy)
                    prevQx = qx
                    prevQy = qy

                    val pByte = (pt.pressure.coerceIn(0f, 1f) * 255f).roundToInt()
                    val tByte = ((pt.tilt.coerceIn(0f, (PI / 2.0).toFloat()) / (PI / 2.0).toFloat()) * 255f).roundToInt()
                    val normOrient = ((pt.orientation + PI.toFloat()) / (2f * PI.toFloat())).coerceIn(0f, 1f)
                    val oByte = (normOrient * 255f).roundToInt()

                    out.writeByte(pByte)
                    out.writeByte(tByte)
                    out.writeByte(oByte)
                    out.writeLong(pt.timeNs)
                }
            }

            writeStringMap(out, project.sourceMetadata)
            out.flush()
            gzipStream.finish()
            atomicFile.finishWrite(fileStream)
        } catch (failure: Throwable) {
            try {
                atomicFile.failWrite(fileStream)
            } catch (cleanupFailure: Throwable) {
                failure.addSuppressed(cleanupFailure)
            }
            throw failure
        }
        return file.length()
    }

    fun loadProject(file: File): CanvasProjectData {
        return DataInputStream(
            BufferedInputStream(
                GZIPInputStream(AtomicFile(file).openRead()),
                16 * 1024
            )
        ).use { input ->
            val magic = input.readInt()
            if (magic != MAGIC) error("Unsupported format")
            val version = input.readUnsignedShort()
            if (version !in 1..FORMAT_VERSION) error("Unsupported format version: $version")
            val width = input.readInt()
            val height = input.readInt()
            val bgArgb = input.readInt()

            val layerCount = input.readUnsignedShort()
            val layers = ArrayList<DrawingLayer>(layerCount.coerceAtLeast(1))
            repeat(layerCount) {
                val id = input.readUTF()
                val name = input.readUTF()
                val visible = input.readBoolean()
                val opacity = input.readUnsignedByte() / 255f
                val rasterPath = if (version >= 2) input.readUTF().ifBlank { null } else null
                val sourceType: String?
                val rasterTransform: RasterLayerTransform?
                val blendMode: String
                val isLocked: Boolean
                val isAlphaLocked: Boolean
                val effectsEnabled: Boolean
                val hue: Float
                val saturation: Float
                val brightness: Float
                val sourceMetadata: Map<String, String>
                if (version >= 3) {
                    sourceType = input.readUTF().ifBlank { null }
                    rasterTransform = if (input.readBoolean()) {
                        RasterLayerTransform(
                            x = input.readFloat(),
                            y = input.readFloat(),
                            widthPx = input.readInt(),
                            heightPx = input.readInt(),
                            scale = input.readFloat(),
                            rotationDeg = input.readFloat()
                        )
                    } else null
                    blendMode = input.readUTF()
                    isLocked = input.readBoolean()
                    isAlphaLocked = input.readBoolean()
                    effectsEnabled = input.readBoolean()
                    hue = input.readFloat()
                    saturation = input.readFloat()
                    brightness = input.readFloat()
                    sourceMetadata = readStringMap(input)
                } else {
                    sourceType = null
                    rasterTransform = null
                    blendMode = "normal"
                    isLocked = false
                    isAlphaLocked = false
                    effectsEnabled = false
                    hue = 0f
                    saturation = 0f
                    brightness = 0f
                    sourceMetadata = emptyMap()
                }
                layers.add(
                    DrawingLayer(
                        id = id,
                        name = name,
                        isVisible = visible,
                        opacity = opacity,
                        rasterImagePath = rasterPath,
                        sourceType = sourceType,
                        rasterTransform = rasterTransform,
                        blendMode = blendMode,
                        isLocked = isLocked,
                        isAlphaLocked = isAlphaLocked,
                        effectsEnabled = effectsEnabled,
                        hue = hue,
                        saturation = saturation,
                        brightness = brightness,
                        sourceMetadata = sourceMetadata
                    )
                )
            }
            if (layers.isEmpty()) {
                layers.add(DrawingLayer(name = "Capa 1"))
            }

            val brushCount = input.readUnsignedShort()
            val brushPalette = ArrayList<BrushConfig>(brushCount)
            val nibValues = BrushNibShape.entries
            repeat(brushCount) {
                val id = input.readUTF()
                val name = input.readUTF()
                val nibOrd = input.readUnsignedByte().coerceIn(0, nibValues.lastIndex)
                val baseSize = input.readFloat()
                val opacity = input.readUnsignedByte() / 255f
                val hardness = input.readUnsignedByte() / 255f
                val spacing = (input.readUnsignedByte() / 255f).coerceAtLeast(0.05f)
                val pSize = input.readUnsignedByte() / 255f
                val pOp = input.readUnsignedByte() / 255f
                val tiltSens = input.readUnsignedByte() / 255f
                val smoothing = input.readUnsignedByte() / 255f
                val scatter = input.readUnsignedByte() / 255f
                val taper = input.readUnsignedByte() / 255f
                val angle = input.readUnsignedShort().toFloat()
                val isEraser = input.readBoolean()
                val flow: Float
                val pressureCurve: ResponseCurve
                val sizeCurve: ResponseCurve
                val opacityCurve: ResponseCurve
                val flowCurve: ResponseCurve
                val velocitySize: Float
                val velocityOpacity: Float
                val velocityFlow: Float
                val velocitySpacing: Float
                val stabilization: Float
                val rotationJitter: Float
                val wetMix: Float
                val tipImageId: String
                val grainImageId: String
                if (version >= 4) {
                    flow = input.readUnsignedByte() / 255f
                    pressureCurve = curveAt(input.readUnsignedByte())
                    sizeCurve = curveAt(input.readUnsignedByte())
                    opacityCurve = curveAt(input.readUnsignedByte())
                    flowCurve = curveAt(input.readUnsignedByte())
                    velocitySize = input.readUnsignedByte() / 255f
                    velocityOpacity = input.readUnsignedByte() / 255f
                    velocityFlow = input.readUnsignedByte() / 255f
                    velocitySpacing = input.readUnsignedByte() / 255f
                    stabilization = input.readUnsignedByte() / 255f
                    rotationJitter = input.readUnsignedByte() / 255f
                    wetMix = input.readUnsignedByte() / 255f
                    tipImageId = input.readUTF()
                    grainImageId = input.readUTF()
                } else {
                    flow = 1f
                    pressureCurve = ResponseCurve.LEGACY
                    sizeCurve = ResponseCurve.LEGACY
                    opacityCurve = ResponseCurve.LEGACY
                    flowCurve = ResponseCurve.LEGACY
                    velocitySize = 0f
                    velocityOpacity = 0f
                    velocityFlow = 0f
                    velocitySpacing = 0f
                    stabilization = 0f
                    rotationJitter = 0f
                    wetMix = 0f
                    tipImageId = ""
                    grainImageId = ""
                }
                brushPalette.add(
                    BrushConfig(
                        id = id,
                        name = name,
                        category = "Guardado",
                        nibShape = nibValues[nibOrd],
                        baseSizePx = baseSize,
                        opacity = opacity,
                        hardness = hardness,
                        spacing = spacing,
                        pressureSizeSensitivity = pSize,
                        pressureOpacitySensitivity = pOp,
                        tiltSensitivity = tiltSens,
                        smoothing = smoothing,
                        scatter = scatter,
                        taper = taper,
                        nibAngleDeg = angle,
                        isEraser = isEraser,
                        isBuiltIn = false,
                        flow = flow,
                        pressureCurve = pressureCurve,
                        sizeCurve = sizeCurve,
                        opacityCurve = opacityCurve,
                        flowCurve = flowCurve,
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
                )
            }

            val strokeCount = input.readInt()
            val strokes = ArrayList<DrawingStroke>(strokeCount)
            repeat(strokeCount) {
                val layerIdx = input.readUnsignedShort().coerceIn(0, layers.lastIndex)
                val brushIdx = input.readUnsignedShort().coerceIn(0, (brushPalette.size - 1).coerceAtLeast(0))
                val colorArgb = input.readInt()
                val isEraser = input.readBoolean()
                val timestamp = input.readLong()
                val rendererVersion = if (version >= 4) input.readUnsignedShort() else 0
                val textureSeed = if (version >= 4) input.readInt() else 0

                val ptCount = input.readInt()
                val pts = ArrayList<StrokePoint>(ptCount)
                var qx = 0
                var qy = 0
                repeat(ptCount) {
                    qx += input.readInt()
                    qy += input.readInt()
                    val pressure = input.readUnsignedByte() / 255f
                    val tilt = (input.readUnsignedByte() / 255f) * (PI / 2.0).toFloat()
                    val orient = ((input.readUnsignedByte() / 255f) * (2f * PI.toFloat())) - PI.toFloat()
                    val timeNs = if (version >= 4) input.readLong() else 0L
                    pts.add(
                        StrokePoint(
                            x = qx / 4f,
                            y = qy / 4f,
                            pressure = pressure,
                            tilt = tilt,
                            orientation = orient,
                            timeNs = timeNs
                        )
                    )
                }
                val brush = brushPalette.getOrNull(brushIdx) ?: com.trazo.data.model.BuiltInBrushes.defaults.first()
                strokes.add(
                    DrawingStroke(
                        id = UUID.randomUUID().toString(),
                        layerId = layers[layerIdx].id,
                        brush = brush,
                        colorArgb = colorArgb,
                        isEraser = isEraser,
                        points = pts,
                        timestampMs = timestamp,
                        rendererVersion = rendererVersion,
                        textureSeed = textureSeed
                    )
                )
            }

            val sourceMetadata = if (version >= 3) readStringMap(input) else emptyMap()

            CanvasProjectData(
                widthPx = width,
                heightPx = height,
                backgroundColorArgb = bgArgb,
                layers = layers,
                strokes = strokes,
                sourceMetadata = sourceMetadata
            )
        }
}

    private fun curveAt(ordinal: Int): ResponseCurve {
        val values = ResponseCurve.entries
        return values.getOrElse(ordinal) { ResponseCurve.LEGACY }
    }

    private fun writeStringMap(out: DataOutputStream, values: Map<String, String>) {
        val entries = values.entries.take(1024)
        out.writeShort(entries.size)
        entries.forEach { (key, value) ->
            out.writeUTF(key.take(4096))
            out.writeUTF(value.take(4096))
        }
    }

    private fun readStringMap(input: DataInputStream): Map<String, String> {
        val size = input.readUnsignedShort().coerceAtMost(1024)
        val values = LinkedHashMap<String, String>(size)
        repeat(size) { values[input.readUTF()] = input.readUTF() }
        return values
    }

    private data class BrushKey(
        val nib: BrushNibShape,
        val sizeQ: Int,
        val opQ: Int,
        val hardQ: Int,
        val spaceQ: Int,
        val pSizeQ: Int,
        val pOpQ: Int,
        val tiltQ: Int,
        val smoothQ: Int,
        val scatterQ: Int,
        val taperQ: Int,
        val angleQ: Int,
        val eraser: Boolean,
        val flowQ: Int,
        val pressureCurve: ResponseCurve,
        val sizeCurve: ResponseCurve,
        val opacityCurve: ResponseCurve,
        val flowCurve: ResponseCurve,
        val velocitySizeQ: Int,
        val velocityOpacityQ: Int,
        val velocityFlowQ: Int,
        val velocitySpacingQ: Int,
        val stabilizationQ: Int,
        val rotationQ: Int,
        val wetMixQ: Int,
        val tipImageId: String,
        val grainImageId: String
    ) {
        companion object {
            fun from(b: BrushConfig) = BrushKey(
                nib = b.nibShape,
                sizeQ = (b.baseSizePx * 10f).roundToInt(),
                opQ = (b.opacity * 255f).roundToInt(),
                hardQ = (b.hardness * 255f).roundToInt(),
                spaceQ = (b.spacing * 255f).roundToInt(),
                pSizeQ = (b.pressureSizeSensitivity * 255f).roundToInt(),
                pOpQ = (b.pressureOpacitySensitivity * 255f).roundToInt(),
                tiltQ = (b.tiltSensitivity * 255f).roundToInt(),
                smoothQ = (b.smoothing * 255f).roundToInt(),
                scatterQ = (b.scatter * 255f).roundToInt(),
                taperQ = (b.taper * 255f).roundToInt(),
                angleQ = b.nibAngleDeg.roundToInt(),
                eraser = b.isEraser,
                flowQ = (b.flow * 255f).roundToInt(),
                pressureCurve = b.pressureCurve,
                sizeCurve = b.sizeCurve,
                opacityCurve = b.opacityCurve,
                flowCurve = b.flowCurve,
                velocitySizeQ = (b.velocitySize * 255f).roundToInt(),
                velocityOpacityQ = (b.velocityOpacity * 255f).roundToInt(),
                velocityFlowQ = (b.velocityFlow * 255f).roundToInt(),
                velocitySpacingQ = (b.velocitySpacing * 255f).roundToInt(),
                stabilizationQ = (b.stabilization * 255f).roundToInt(),
                rotationQ = (b.rotationJitter * 255f).roundToInt(),
                wetMixQ = (b.wetMix * 255f).roundToInt(),
                tipImageId = b.tipImageId,
                grainImageId = b.grainImageId
            )
        }
    }
}
