package com.trazo.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.trazo.data.model.CanvasProjectData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExportResult(
    val success: Boolean,
    val outputWidth: Int = 0,
    val outputHeight: Int = 0,
    val fileSizeBytes: Long = 0L,
    val displayPath: String = "",
    val shareUri: Uri? = null,
    val errorMessage: String? = null
)

/**
 * Memory-safe high-resolution PNG exporter with full ARGB_8888 alpha transparency support.
 * Uses scoped MediaStore on Android 10+ (zero runtime storage permissions required).
 */
object PngExporter {

    suspend fun exportToGallery(
        context: Context,
        title: String,
        project: CanvasProjectData,
        requestedScale: Float,
        transparentBackground: Boolean,
        maxStrokes: Int = project.strokes.size
    ): ExportResult = withContext(Dispatchers.IO) {
        val safeScale = MemoryBudgetManager.computeMaxSafeExportScale(
            nativeWidth = project.widthPx,
            nativeHeight = project.heightPx,
            requestedScale = requestedScale
        )
        val outW = (project.widthPx * safeScale).toInt().coerceAtLeast(1)
        val outH = (project.heightPx * safeScale).toInt().coerceAtLeast(1)

        var bitmap: Bitmap? = null
        try {
            bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            BrushStrokeRenderer.renderProject(
                targetCanvas = canvas,
                project = project,
                scale = safeScale,
                maxStrokes = maxStrokes,
                forceTransparentBackground = transparentBackground,
                destination = bitmap
            )

            val sanitizedName = title.replace(Regex("[^a-zA-Z0-9_\\- ]"), "").trim().ifBlank { "Trazo" }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "${sanitizedName}_${outW}x${outH}_$stamp.png"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/TrazoStudio")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext ExportResult(false, errorMessage = "No se pudo crear el archivo en la galería")

                resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                } ?: return@withContext ExportResult(false, errorMessage = "Error al escribir PNG")

                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)

                val size = runCatching {
                    resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
                }.getOrDefault(0L)

                ExportResult(
                    success = true,
                    outputWidth = outW,
                    outputHeight = outH,
                    fileSizeBytes = size,
                    displayPath = "Pictures/TrazoStudio/$fileName",
                    shareUri = uri
                )
            } else {
                val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "TrazoStudio").apply { mkdirs() }
                val outFile = File(dir, fileName)
                FileOutputStream(outFile).use { fos ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
                }
                val shareUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
                ExportResult(
                    success = true,
                    outputWidth = outW,
                    outputHeight = outH,
                    fileSizeBytes = outFile.length(),
                    displayPath = outFile.absolutePath,
                    shareUri = shareUri
                )
            }
        } catch (oom: OutOfMemoryError) {
            ExportResult(false, errorMessage = "Memoria insuficiente para ${outW}×${outH}. Intenta escala 1×.")
        } catch (e: Exception) {
            ExportResult(false, errorMessage = e.localizedMessage ?: "Error al exportar PNG")
        } finally {
            bitmap?.recycle()
        }
    }

    suspend fun exportForShare(
        context: Context,
        title: String,
        project: CanvasProjectData,
        requestedScale: Float,
        transparentBackground: Boolean
    ): ExportResult = withContext(Dispatchers.IO) {
        val safeScale = MemoryBudgetManager.computeMaxSafeExportScale(
            nativeWidth = project.widthPx,
            nativeHeight = project.heightPx,
            requestedScale = requestedScale
        )
        val outW = (project.widthPx * safeScale).toInt().coerceAtLeast(1)
        val outH = (project.heightPx * safeScale).toInt().coerceAtLeast(1)

        var bitmap: Bitmap? = null
        try {
            bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            BrushStrokeRenderer.renderProject(
                targetCanvas = canvas,
                project = project,
                scale = safeScale,
                forceTransparentBackground = transparentBackground,
                destination = bitmap
            )

            val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
            // Keep export cache lean by pruning old temporary exports
            exportsDir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(3)?.forEach { it.delete() }

            val sanitized = title.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "Trazo" }
            val file = File(exportsDir, "${sanitized}_${outW}x${outH}.png")
            FileOutputStream(file).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            ExportResult(
                success = true,
                outputWidth = outW,
                outputHeight = outH,
                fileSizeBytes = file.length(),
                displayPath = file.name,
                shareUri = uri
            )
        } catch (oom: OutOfMemoryError) {
            ExportResult(false, errorMessage = "Memoria insuficiente para compartir en esa escala.")
        } catch (e: Exception) {
            ExportResult(false, errorMessage = e.localizedMessage ?: "No se pudo preparar el archivo PNG")
        } finally {
            bitmap?.recycle()
        }
    }
}
