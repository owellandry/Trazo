package com.trazo.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Surface
import androidx.core.content.FileProvider
import com.trazo.data.model.CanvasProjectData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

enum class TimelapseVideoQuality(val label: String, val maxLongEdge: Int, val bitrateBps: Int) {
    HD_720P("720p HD", 1280, 4_500_000),
    FULL_HD_1080P("1080p Full HD", 1920, 8_500_000)
}

data class Mp4ExportProgress(
    val isExporting: Boolean = false,
    val progressFraction: Float = 0f,
    val statusText: String = "",
    val result: Mp4ExportResult? = null
)

data class Mp4ExportResult(
    val success: Boolean,
    val videoUri: Uri? = null,
    val shareUri: Uri? = null,
    val outputWidth: Int = 0,
    val outputHeight: Int = 0,
    val durationSec: Int = 0,
    val fileSizeBytes: Long = 0L,
    val errorMessage: String? = null
)

/**
 * Native Android hardware-accelerated H.264/MP4 Timelapse Video Exporter.
 * Uses MediaCodec (video/avc) + Surface input + MediaMuxer for zero-dependency,
 * Play-Policy-compliant MP4 video creation saved straight to Movies/TrazoStudio/.
 */
object TimelapseMp4Exporter {

    private const val MIME_AVC = MediaFormat.MIMETYPE_VIDEO_AVC
    private const val FPS = 30
    private const val I_FRAME_INTERVAL = 1
    private const val TIMEOUT_US = 10_000L

    suspend fun exportToGallery(
        context: Context,
        title: String,
        project: CanvasProjectData,
        quality: TimelapseVideoQuality = TimelapseVideoQuality.HD_720P,
        durationSeconds: Int = 15,
        onProgress: (Float, String) -> Unit
    ): Mp4ExportResult = withContext(Dispatchers.Default) {
        val shareDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = title.replace(Regex("[^a-zA-Z0-9_\\- ]"), "").trim().ifBlank { "Trazo_Timelapse" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "${safeName}_timelapse_${stamp}.mp4"
        val tempMp4 = File(shareDir, fileName)

        try {
            val (outW, outH) = computeAlignedVideoSize(project.widthPx, project.heightPx, quality.maxLongEdge)
            encodeProjectToMp4(
                outputFile = tempMp4,
                project = project,
                outW = outW,
                outH = outH,
                bitrateBps = quality.bitrateBps,
                durationSeconds = durationSeconds,
                onProgress = onProgress
            )

            onProgress(0.96f, "Guardando MP4 en la galería…")
            val savedUri = copyMp4ToMediaStore(context, tempMp4, fileName)
            val shareUri = runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tempMp4)
            }.getOrNull()

            val finalBytes = tempMp4.length()
            onProgress(1f, "Video MP4 listo")
            Mp4ExportResult(
                success = savedUri != null || shareUri != null,
                videoUri = savedUri ?: shareUri,
                shareUri = shareUri,
                outputWidth = outW,
                outputHeight = outH,
                durationSec = durationSeconds,
                fileSizeBytes = finalBytes,
                errorMessage = if (savedUri == null && shareUri == null) "No se pudo guardar el archivo MP4." else null
            )
        } catch (oom: OutOfMemoryError) {
            System.gc()
            tempMp4.delete()
            Mp4ExportResult(false, errorMessage = "Memoria insuficiente para 1080p. Intenta con 720p HD.")
        } catch (e: Exception) {
            tempMp4.delete()
            Mp4ExportResult(false, errorMessage = "Error al generar MP4: ${e.localizedMessage ?: "codec no disponible"}")
        }
    }

    /**
     * Rounds video dimensions to multiples of 16 (required by Android hardware H.264 encoders)
     * while faithfully preserving the artwork's aspect ratio.
     */
    internal fun computeAlignedVideoSize(srcW: Int, srcH: Int, maxLongEdge: Int): Pair<Int, Int> {
        val safeW = srcW.coerceAtLeast(64)
        val safeH = srcH.coerceAtLeast(64)
        val longest = max(safeW, safeH)
        val scale = (maxLongEdge.toFloat() / longest.toFloat()).coerceAtMost(1f)
        val rawW = (safeW * scale).roundToInt().coerceAtLeast(128)
        val rawH = (safeH * scale).roundToInt().coerceAtLeast(128)
        val alignedW = ((rawW + 8) / 16 * 16).coerceAtLeast(128)
        val alignedH = ((rawH + 8) / 16 * 16).coerceAtLeast(128)
        return alignedW to alignedH
    }

    private suspend fun encodeProjectToMp4(
        outputFile: File,
        project: CanvasProjectData,
        outW: Int,
        outH: Int,
        bitrateBps: Int,
        durationSeconds: Int,
        onProgress: (Float, String) -> Unit
    ) {
        val totalStrokes = project.strokes.size
        val rasterLayerCount = project.layers.count { !it.rasterImagePath.isNullOrBlank() && it.isVisible }
        if (totalStrokes == 0 && rasterLayerCount == 0) {
            error("El lienzo no tiene trazos ni capas para exportar.")
        }

        val clampedSec = durationSeconds.coerceIn(5, 45)
        val holdFrames = (FPS * 1.4f).toInt() // 1.4s final showcase hold
        val drawFrames = max(FPS * 3, clampedSec * FPS - holdFrames)
        val totalFrames = drawFrames + holdFrames

        val format = MediaFormat.createVideoFormat(MIME_AVC, outW, outH).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, I_FRAME_INTERVAL)
        }

        val codec = MediaCodec.createEncoderByType(MIME_AVC)
        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var inputSurface: Surface? = null
        var muxerStarted = false
        var trackIndex = -1
        var encodedFrameIdx = 0L

        val frameBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val frameCanvas = Canvas(frameBitmap)
        val drawPaint = Paint(Paint.FILTER_BITMAP_FLAG)
        val scale = outW.toFloat() / project.widthPx.toFloat()
        val videoBgColor = if (project.isTransparentBackground) Color.parseColor("#181A20") else project.backgroundColorArgb

        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            inputSurface = codec.createInputSurface()
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()

            fun drainEncoder(endOfStream: Boolean) {
                if (endOfStream) {
                    codec.signalEndOfInputStream()
                }
                while (true) {
                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                trackIndex = muxer.addTrack(codec.outputFormat)
                                muxer.start()
                                muxerStarted = true
                            }
                        }
                        outIdx >= 0 -> {
                            val encodedData = codec.getOutputBuffer(outIdx)
                            if (encodedData != null) {
                                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                    bufferInfo.size = 0
                                }
                                if (bufferInfo.size != 0 && muxerStarted) {
                                    encodedData.position(bufferInfo.offset)
                                    encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                    // Deterministic constant-framerate (CFR 30fps) presentation timestamp
                                    bufferInfo.presentationTimeUs = encodedFrameIdx * (1_000_000L / FPS)
                                    muxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                                    encodedFrameIdx++
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                break
                            }
                        }
                    }
                }
            }

            val srcRect = Rect(0, 0, outW, outH)
            val dstRect = Rect(0, 0, outW, outH)

            for (frame in 0 until totalFrames) {
                coroutineContext.ensureActive()

                val progressRatio = if (frame < drawFrames) {
                    (frame + 1).toFloat() / drawFrames.toFloat()
                } else {
                    1f
                }

                // Render current timelapse frame into reusable offscreen bitmap
                if (totalStrokes > 0) {
                    val cursor = progressRatio * totalStrokes.toFloat()
                    val fullCount = ceil(cursor.toDouble()).toInt().coerceIn(0, totalStrokes)
                    val frac = if (fullCount == 0) 0f else {
                        val rem = cursor - floor(cursor)
                        if (rem <= 0.001f) 1f else rem
                    }
                    BrushStrokeRenderer.renderProject(
                        targetCanvas = frameCanvas,
                        project = project,
                        scale = scale,
                        maxStrokes = fullCount,
                        lastStrokePointFraction = frac,
                        forceTransparentBackground = true,
                        destination = frameBitmap
                    )
                } else {
                    // Progressive layer reveal for imported multi-layer Sony Sketch projects
                    val visibleRaster = max(1, ceil((progressRatio * rasterLayerCount).toDouble()).toInt())
                    BrushStrokeRenderer.renderProject(
                        targetCanvas = frameCanvas,
                        project = project,
                        scale = scale,
                        maxStrokes = 0,
                        forceTransparentBackground = true,
                        maxVisibleRasterLayers = visibleRaster,
                        destination = frameBitmap
                    )
                }

                // Composite onto opaque video frame on MediaCodec InputSurface
                val surfaceCanvas = inputSurface.lockCanvas(null)
                try {
                    surfaceCanvas.drawColor(videoBgColor)
                    surfaceCanvas.drawBitmap(frameBitmap, srcRect, dstRect, drawPaint)
                } finally {
                    inputSurface.unlockCanvasAndPost(surfaceCanvas)
                }

                drainEncoder(endOfStream = false)

                if (frame % 6 == 0 || frame == totalFrames - 1) {
                    val pct = (frame.toFloat() / totalFrames.toFloat()).coerceIn(0f, 0.94f)
                    onProgress(pct, "Codificando H.264 · ${(pct * 100).toInt()}%")
                }
            }

            drainEncoder(endOfStream = true)
        } finally {
            if (!frameBitmap.isRecycled) frameBitmap.recycle()
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { inputSurface?.release() }
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
            runCatching { muxer.release() }
        }
    }

    private fun copyMp4ToMediaStore(context: Context, sourceFile: File, displayName: String): Uri? {
        if (!sourceFile.exists() || sourceFile.length() == 0L) return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/TrazoStudio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            runCatching {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out)
                    }
                }
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            }.getOrElse {
                resolver.delete(uri, null, null)
                null
            }
        } else {
            val outDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "TrazoStudio").apply { mkdirs() }
            val outFile = File(outDir, displayName)
            runCatching {
                sourceFile.copyTo(outFile, overwrite = true)
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            }.getOrNull()
        }
    }
}
