package com.trazo.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.util.AtomicFile
import com.trazo.data.db.ArtworkDao
import com.trazo.data.db.ArtworkEntity
import com.trazo.data.db.BrushDao
import com.trazo.data.db.BrushEntity
import com.trazo.data.model.BrushConfig
import com.trazo.data.model.BuiltInBrushes
import com.trazo.data.model.CanvasProjectData
import com.trazo.data.model.DrawingLayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class ArtworkRepository(
    private val context: Context,
    private val artworkDao: ArtworkDao,
    private val brushDao: BrushDao
) {
    private val saveMutex = Mutex()

    private val artworksDir: File
        get() = File(context.filesDir, "artworks").apply { mkdirs() }

    val artworks: Flow<List<ArtworkEntity>> = artworkDao.observeAllArtworks()

    val brushes: Flow<List<BrushConfig>> = brushDao.observeAllBrushes()
        .map { list -> list.map { it.toBrushConfig() } }

    suspend fun ensureBuiltInBrushesSeeded() = withContext(Dispatchers.IO) {
        // Add newly introduced presets to existing installs without overwriting built-ins
        // that users have already customized in the brush editor.
        val existingIds = brushDao.getBuiltInBrushIds().toHashSet()
        val missingPresets = BuiltInBrushes.defaults
            .mapIndexedNotNull { idx, config ->
                if (config.id in existingIds) null else BrushEntity.fromBrushConfig(config, sortOrder = idx)
            }
        if (missingPresets.isNotEmpty()) brushDao.upsertBrushes(missingPresets)
        val presetsById = BuiltInBrushes.defaults.associateBy { it.id }
        val refreshed = brushDao.getBuiltInBrushes().mapNotNull { entity ->
            val preset = presetsById[entity.id] ?: return@mapNotNull null
            val stored = entity.toBrushConfig()
            if (!stored.hasUntouchedResponse() || preset.hasUntouchedResponse()) return@mapNotNull null
            BrushEntity.fromBrushConfig(stored.withResponseFrom(preset), sortOrder = entity.sortOrder)
        }
        if (refreshed.isNotEmpty()) brushDao.upsertBrushes(refreshed)
    }

    suspend fun saveBrush(brush: BrushConfig) = withContext(Dispatchers.IO) {
        brushDao.upsertBrush(
            BrushEntity.fromBrushConfig(
                config = brush,
                sortOrder = if (brush.isBuiltIn) 0 else 100
            )
        )
    }

    suspend fun deleteCustomBrush(brushId: String) = withContext(Dispatchers.IO) {
        brushDao.deleteCustomBrush(brushId)
    }

    suspend fun createArtwork(
        title: String,
        widthPx: Int,
        heightPx: Int,
        backgroundColorArgb: Int,
        tags: List<String>
    ): ArtworkEntity = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val journalFile = File(artworksDir, "$id.trazo.gz")
        val thumbFile = File(artworksDir, "$id.thumb.png")

        val initialProject = CanvasProjectData(
            widthPx = widthPx,
            heightPx = heightPx,
            backgroundColorArgb = backgroundColorArgb,
            layers = listOf(DrawingLayer(name = "Capa 1")),
            strokes = emptyList()
        )
        val bytes = CompactStrokeStorage.saveProject(journalFile, initialProject)
        val now = System.currentTimeMillis()
        val entity = ArtworkEntity(
            id = id,
            title = title.ifBlank { "Sin título" },
            widthPx = widthPx,
            heightPx = heightPx,
            backgroundColorArgb = backgroundColorArgb,
            isCompleted = false,
            tagsCsv = tags.joinToString(", "),
            strokeCount = 0,
            storageBytes = bytes,
            thumbnailPath = thumbFile.absolutePath,
            journalPath = journalFile.absolutePath,
            createdAt = now,
            updatedAt = now
        )
        artworkDao.upsertArtwork(entity)
        entity
    }

    suspend fun getArtwork(id: String): ArtworkEntity? = withContext(Dispatchers.IO) {
        artworkDao.getArtworkById(id)
    }

    suspend fun loadProject(entity: ArtworkEntity): CanvasProjectData = withContext(Dispatchers.IO) {
        CompactStrokeStorage.loadProject(File(entity.journalPath))
    }

    suspend fun saveProjectAndThumbnail(
        artworkId: String,
        project: CanvasProjectData,
        thumbnailBitmap: Bitmap?
    ) = withContext(Dispatchers.IO) {
        saveMutex.withLock {
            val existing = artworkDao.getArtworkById(artworkId) ?: return@withLock
            val journalFile = File(existing.journalPath.ifBlank { File(artworksDir, "$artworkId.trazo.gz").absolutePath })
            val thumbFile = File(existing.thumbnailPath.ifBlank { File(artworksDir, "$artworkId.thumb.png").absolutePath })

            val bytes = CompactStrokeStorage.saveProject(journalFile, project)
            val rasterBytes = project.layers
                .mapNotNull { it.rasterImagePath }
                .sumOf { path -> runCatching { File(path).length() }.getOrDefault(0L) }

            if (thumbnailBitmap != null && !thumbnailBitmap.isRecycled) {
                runCatching {
                    val tmpThumb = File(artworksDir, "$artworkId.thumb.tmp.png")
                    FileOutputStream(tmpThumb).use { fos ->
                        thumbnailBitmap.compress(Bitmap.CompressFormat.PNG, 90, fos)
                    }
                    if (thumbFile.exists()) thumbFile.delete()
                    tmpThumb.renameTo(thumbFile)
                }
            }

            artworkDao.upsertArtwork(
                existing.copy(
                    backgroundColorArgb = project.backgroundColorArgb,
                    strokeCount = project.strokes.size,
                    storageBytes = bytes + rasterBytes,
                    thumbnailPath = thumbFile.absolutePath,
                    journalPath = journalFile.absolutePath,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun saveBucketFillBitmap(artworkId: String, bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        val file = File(rasterLayersDirFor(artworkId), "bucket-${UUID.randomUUID()}.png")
        val atomicFile = AtomicFile(file)
        val output = atomicFile.startWrite()
        try {
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                error("No se pudo codificar la capa de relleno")
            }
            atomicFile.finishWrite(output)
        } catch (failure: Throwable) {
            try {
                atomicFile.failWrite(output)
            } catch (cleanupFailure: Throwable) {
                failure.addSuppressed(cleanupFailure)
            }
            throw failure
        }
        file.absolutePath
    }

    suspend fun updateArtworkMetadata(
        artworkId: String,
        title: String,
        isCompleted: Boolean,
        tags: List<String>
    ) = withContext(Dispatchers.IO) {
        val existing = artworkDao.getArtworkById(artworkId) ?: return@withContext
        artworkDao.upsertArtwork(
            existing.copy(
                title = title.ifBlank { existing.title },
                isCompleted = isCompleted,
                tagsCsv = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(", "),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun createImportedArtwork(
        artworkId: String,
        title: String,
        project: CanvasProjectData,
        tags: List<String>,
        thumbnailBitmap: Bitmap?,
        isCompleted: Boolean = false
    ): ArtworkEntity = withContext(Dispatchers.IO) {
        val journalFile = File(artworksDir, "$artworkId.trazo.gz")
        val thumbFile = File(artworksDir, "$artworkId.thumb.png")

        val journalBytes = CompactStrokeStorage.saveProject(journalFile, project)
        val rasterBytes = project.layers
            .mapNotNull { it.rasterImagePath }
            .sumOf { path -> runCatching { File(path).length() }.getOrDefault(0L) }

        if (thumbnailBitmap != null && !thumbnailBitmap.isRecycled) {
            runCatching {
                val tmpThumb = File(artworksDir, "$artworkId.thumb.tmp.png")
                FileOutputStream(tmpThumb).use { fos ->
                    thumbnailBitmap.compress(Bitmap.CompressFormat.PNG, 90, fos)
                }
                if (thumbFile.exists()) thumbFile.delete()
                tmpThumb.renameTo(thumbFile)
            }
        }

        val now = System.currentTimeMillis()
        val entity = ArtworkEntity(
            id = artworkId,
            title = title.ifBlank { "Importado de Sketch" },
            widthPx = project.widthPx,
            heightPx = project.heightPx,
            backgroundColorArgb = project.backgroundColorArgb,
            isCompleted = isCompleted,
            tagsCsv = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(", "),
            strokeCount = project.strokes.size,
            storageBytes = journalBytes + rasterBytes,
            thumbnailPath = thumbFile.absolutePath,
            journalPath = journalFile.absolutePath,
            createdAt = now,
            updatedAt = now
        )
        artworkDao.upsertArtwork(entity)
        entity
    }

    fun rasterLayersDirFor(artworkId: String): File {
        return File(artworksDir, "${artworkId}_layers").apply { mkdirs() }
    }

    suspend fun duplicateArtwork(sourceId: String): ArtworkEntity? = withContext(Dispatchers.IO) {
        val source = artworkDao.getArtworkById(sourceId) ?: return@withContext null
        val newId = UUID.randomUUID().toString()
        val newJournal = File(artworksDir, "$newId.trazo.gz")
        val newThumb = File(artworksDir, "$newId.thumb.png")

        val oldLayersDir = File(artworksDir, "${sourceId}_layers")
        val loadedProject = loadProject(source)
        val remappedLayers = if (oldLayersDir.exists() && loadedProject.hasRasterLayers) {
            val newLayersDir = rasterLayersDirFor(newId)
            loadedProject.layers.map { layer ->
                val path = layer.rasterImagePath
                if (!path.isNullOrBlank()) {
                    val srcFile = File(path)
                    if (srcFile.exists()) {
                        val dstFile = File(newLayersDir, srcFile.name)
                        srcFile.copyTo(dstFile, overwrite = true)
                        layer.copy(rasterImagePath = dstFile.absolutePath)
                    } else layer
                } else layer
            }
        } else {
            loadedProject.layers
        }
        CompactStrokeStorage.saveProject(newJournal, loadedProject.copy(layers = remappedLayers))

        val oldThumb = File(source.thumbnailPath)
        if (oldThumb.exists()) oldThumb.copyTo(newThumb, overwrite = true)

        val now = System.currentTimeMillis()
        val copy = source.copy(
            id = newId,
            title = "${source.title} (copia)",
            journalPath = newJournal.absolutePath,
            thumbnailPath = newThumb.absolutePath,
            createdAt = now,
            updatedAt = now
        )
        artworkDao.upsertArtwork(copy)
        copy
    }

    suspend fun deleteArtwork(artworkId: String) = withContext(Dispatchers.IO) {
        val existing = artworkDao.getArtworkById(artworkId)
        if (existing != null) {
            runCatching { File(existing.journalPath).delete() }
            runCatching { File(existing.thumbnailPath).delete() }
            runCatching { File(artworksDir, "${artworkId}_layers").deleteRecursively() }
        }
        artworkDao.deleteArtworkById(artworkId)
    }
}
