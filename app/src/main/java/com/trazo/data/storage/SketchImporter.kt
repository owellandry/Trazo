package com.trazo.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Xml
import com.trazo.data.db.ArtworkEntity
import com.trazo.data.model.CanvasProjectData
import com.trazo.data.model.DrawingLayer
import com.trazo.data.model.RasterLayerTransform
import com.trazo.engine.BrushStrokeRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlin.math.max

data class SketchImportProgress(
    val isImporting: Boolean = false,
    val currentFileName: String = "",
    val processedCount: Int = 0,
    val totalCount: Int = 0,
    val importedArtworks: Int = 0,
    val importedLayers: Int = 0,
    val skippedCount: Int = 0,
    val summaryMessage: String? = null,
    val errorMessage: String? = null
)

data class ParsedLayerMeta(
    val fileKey: String? = null,
    val name: String? = null,
    val isVisible: Boolean = true,
    val opacity: Float = 1f,
    val sourceType: String? = null,
    val x: Float? = null,
    val y: Float? = null,
    val widthPx: Int? = null,
    val heightPx: Int? = null,
    val scale: Float? = null,
    val rotationDeg: Float? = null,
    val blendMode: String = "normal",
    val isLocked: Boolean = false,
    val isAlphaLocked: Boolean = false,
    val effectsEnabled: Boolean = false,
    val hue: Float = 0f,
    val saturation: Float = 0f,
    val brightness: Float = 0f,
    val sourceMetadata: Map<String, String> = emptyMap()
)

data class ParsedSketchMeta(
    val title: String? = null,
    val widthPx: Int? = null,
    val heightPx: Int? = null,
    val backgroundColorArgb: Int? = null,
    val layersMeta: List<ParsedLayerMeta> = emptyList(),
    val sourceMetadata: Map<String, String> = emptyMap()
)

/**
 * Deep importer for Sony Sketch (com.sonymobile.sketch) and Sketch backup archives:
 *
 * Supported inputs (via Play-compliant Android Storage Access Framework):
 * 1. Native Sony Sketch `.sktz` & `.sketch` layered ZIP containers:
 *    - Parses `meta.json`, `edit_info.json`, `sketch.xml`, `settings.xml`
 *    - Extracts raster layers from `layers/` and uses `sketch.xml` for their native order and transforms
 *    - Preserves visibility, opacity, blend/lock/effect flags, source attributes, canvas and background
 *    - Falls back to `thumbnail.jpg` / `preview.png` if no separate layer PNGs exist
 * 2. Bulk `.zip` backup archives containing multiple `.sktz`/`.sketch` files, unpacked project folders,
 *    or exported PNG/JPG/WebP drawings.
 * 3. Direct `.png`, `.jpg`, `.jpeg`, `.webp` artwork images exported from Sketch.
 * 4. Entire user-selected folders (`OpenDocumentTree`) scanned recursively.
 */
object SketchImporter {

    private const val MAX_CANVAS_DIM = 4096
    private const val MAX_SINGLE_ENTRY_BYTES = 40L * 1024L * 1024L // 40 MB safety cap per zip entry
    private const val MAX_BATCH_FILES = 250

    private val imageExtensions = setOf("png", "jpg", "jpeg", "webp")
    private val archiveExtensions = setOf("sktz", "sketch", "zip")

    suspend fun importDocumentUris(
        context: Context,
        repository: ArtworkRepository,
        uris: List<Uri>,
        extraTags: List<String> = listOf("Sketch"),
        onProgress: (SketchImportProgress) -> Unit
    ): SketchImportProgress = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) {
            return@withContext SketchImportProgress(summaryMessage = "No se seleccionaron archivos.")
        }

        var importedArtworks = 0
        var importedLayers = 0
        var skipped = 0
        val total = uris.size

        uris.forEachIndexed { index, uri ->
            val displayName = queryDisplayName(context, uri) ?: "Sketch_${index + 1}"
            onProgress(
                SketchImportProgress(
                    isImporting = true,
                    currentFileName = displayName,
                    processedCount = index,
                    totalCount = total,
                    importedArtworks = importedArtworks,
                    importedLayers = importedLayers,
                    skippedCount = skipped
                )
            )

            val tempFile = copyUriToTempFile(context, uri, displayName)
            if (tempFile == null) {
                skipped++
            } else {
                try {
                    val result = importLocalFile(
                        file = tempFile,
                        displayName = displayName,
                        repository = repository,
                        extraTags = extraTags
                    )
                    importedArtworks += result.artworksImported
                    importedLayers += result.layersImported
                    if (result.artworksImported == 0) skipped++
                } catch (_: Exception) {
                    skipped++
                } finally {
                    tempFile.delete()
                }
            }
        }

        val finalState = SketchImportProgress(
            isImporting = false,
            processedCount = total,
            totalCount = total,
            importedArtworks = importedArtworks,
            importedLayers = importedLayers,
            skippedCount = skipped,
            summaryMessage = buildSummary(importedArtworks, importedLayers, skipped)
        )
        onProgress(finalState)
        finalState
    }

    suspend fun importFolderTree(
        context: Context,
        repository: ArtworkRepository,
        treeUri: Uri,
        extraTags: List<String> = listOf("Sketch"),
        onProgress: (SketchImportProgress) -> Unit
    ): SketchImportProgress = withContext(Dispatchers.IO) {
        onProgress(
            SketchImportProgress(
                isImporting = true,
                currentFileName = "Escaneando carpeta de Sketch…"
            )
        )

        val discovered = mutableListOf<Pair<Uri, String>>()
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (rootDocId != null) {
            collectSupportedTreeFiles(
                context = context,
                treeUri = treeUri,
                parentDocId = rootDocId,
                depth = 0,
                out = discovered
            )
        }

        if (discovered.isEmpty()) {
            val emptyState = SketchImportProgress(
                isImporting = false,
                summaryMessage = "No se encontraron archivos .sktz, .sketch, .zip ni imágenes en esa carpeta."
            )
            onProgress(emptyState)
            return@withContext emptyState
        }

        var importedArtworks = 0
        var importedLayers = 0
        var skipped = 0
        val total = discovered.size

        discovered.forEachIndexed { index, (docUri, name) ->
            onProgress(
                SketchImportProgress(
                    isImporting = true,
                    currentFileName = name,
                    processedCount = index,
                    totalCount = total,
                    importedArtworks = importedArtworks,
                    importedLayers = importedLayers,
                    skippedCount = skipped
                )
            )
            val tempFile = copyUriToTempFile(context, docUri, name)
            if (tempFile == null) {
                skipped++
            } else {
                try {
                    val res = importLocalFile(tempFile, name, repository, extraTags)
                    importedArtworks += res.artworksImported
                    importedLayers += res.layersImported
                    if (res.artworksImported == 0) skipped++
                } catch (_: Exception) {
                    skipped++
                } finally {
                    tempFile.delete()
                }
            }
        }

        val finalState = SketchImportProgress(
            isImporting = false,
            processedCount = total,
            totalCount = total,
            importedArtworks = importedArtworks,
            importedLayers = importedLayers,
            skippedCount = skipped,
            summaryMessage = buildSummary(importedArtworks, importedLayers, skipped)
        )
        onProgress(finalState)
        finalState
    }

    data class LocalImportCount(val artworksImported: Int, val layersImported: Int)

    /**
     * Imports a local file (either a single Sony Sketch `.sktz`/`.sketch`, a bulk `.zip`,
     * or a standalone `.png`/`.jpg`/`.webp` drawing). Exposed as internal for unit testing!
     */
    internal suspend fun importLocalFile(
        file: File,
        displayName: String,
        repository: ArtworkRepository,
        extraTags: List<String> = listOf("Sketch")
    ): LocalImportCount {
        val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
        if (isZipArchive(file)) {
            return importZipContainer(file, displayName, repository, extraTags)
        }
        if (ext in imageExtensions || isDecodableImage(file)) {
            val ok = importSingleRasterImage(
                imageFile = file,
                title = stripExtension(displayName),
                repository = repository,
                extraTags = extraTags
            )
            return if (ok != null) LocalImportCount(1, 1) else LocalImportCount(0, 0)
        }
        return LocalImportCount(0, 0)
    }

    private suspend fun importZipContainer(
        zipFile: File,
        displayName: String,
        repository: ArtworkRepository,
        extraTags: List<String>
    ): LocalImportCount {
        val extractRoot = File(zipFile.parentFile, "sktz_unpack_${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val extractedFiles = safeUnzipToDir(zipFile, extractRoot)
            if (extractedFiles.isEmpty()) return LocalImportCount(0, 0)

            // Case 1: Bulk ZIP backup containing nested `.sktz` or `.sketch` archives
            val nestedArchives = extractedFiles.filter { f ->
                val e = f.extension.lowercase(Locale.US)
                e == "sktz" || e == "sketch"
            }
            if (nestedArchives.isNotEmpty()) {
                var artCount = 0
                var layerCount = 0
                for (nested in nestedArchives.sortedWith(NaturalFileNameComparator)) {
                    val sub = importLocalFile(nested, nested.name, repository, extraTags)
                    artCount += sub.artworksImported
                    layerCount += sub.layersImported
                }
                return LocalImportCount(artCount, layerCount)
            }

            // Case 2: Single Sony Sketch `.sktz` / `.sketch` project at root (or wrapped in a single folder)
            val singleRoot = unwrapSingleParentDir(extractRoot)
            if (looksLikeSketchProjectDir(singleRoot)) {
                val layers = importExtractedSketchProjectDir(
                    projectDir = singleRoot,
                    fallbackTitle = stripExtension(displayName),
                    repository = repository,
                    extraTags = extraTags
                )
                return if (layers > 0) LocalImportCount(1, layers) else LocalImportCount(0, 0)
            }

            // Case 3: Bulk ZIP containing multiple unpacked project subfolders
            val subProjectDirs = singleRoot.listFiles()
                ?.filter { it.isDirectory && looksLikeSketchProjectDir(it) }
                ?.sortedWith(NaturalFileNameComparator)
                .orEmpty()
            if (subProjectDirs.isNotEmpty()) {
                var artCount = 0
                var layerCount = 0
                for (dir in subProjectDirs) {
                    val layers = importExtractedSketchProjectDir(
                        projectDir = dir,
                        fallbackTitle = dir.name,
                        repository = repository,
                        extraTags = extraTags
                    )
                    if (layers > 0) {
                        artCount++
                        layerCount += layers
                    }
                }
                return LocalImportCount(artCount, layerCount)
            }

            // Case 4: Bulk ZIP containing loose exported drawing images (skipping tiny thumbnails if full images exist)
            val allImages = extractedFiles
                .filter { it.extension.lowercase(Locale.US) in imageExtensions && !it.name.startsWith(".") }
                .sortedWith(NaturalFileNameComparator)
            val filteredImages = if (allImages.any { !it.name.contains("thumb", ignoreCase = true) }) {
                allImages.filterNot { it.name.contains("thumb", ignoreCase = true) }
            } else {
                allImages
            }
            if (filteredImages.isNotEmpty()) {
                // If it's a `.sktz`/`.sketch` with root-level PNGs, treat as a single multi-layer project!
                val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
                if (ext == "sktz" || ext == "sketch") {
                    val layers = importExtractedSketchProjectDir(
                        projectDir = singleRoot,
                        fallbackTitle = stripExtension(displayName),
                        repository = repository,
                        extraTags = extraTags
                    )
                    return if (layers > 0) LocalImportCount(1, layers) else LocalImportCount(0, 0)
                }

                var artCount = 0
                for (img in filteredImages.take(MAX_BATCH_FILES)) {
                    val imported = importSingleRasterImage(
                        imageFile = img,
                        title = stripExtension(img.name),
                        repository = repository,
                        extraTags = extraTags
                    )
                    if (imported != null) artCount++
                }
                return LocalImportCount(artCount, artCount)
            }

            return LocalImportCount(0, 0)
        } finally {
            extractRoot.deleteRecursively()
        }
    }

    /**
     * Parses a Sony Sketch unpacked directory (`layers/N.png`, `meta.json`, `edit_info.json`,
     * `sketch.xml`, `settings.xml`, `thumbnail.jpg`) and persists it into Trazo Studio.
     */
    internal suspend fun importExtractedSketchProjectDir(
        projectDir: File,
        fallbackTitle: String,
        repository: ArtworkRepository,
        extraTags: List<String>
    ): Int {
        val meta = parseProjectMetadata(projectDir)

        // Locate layer images: prefer `layers/` (or `Layers/`), then `images/`, then root numbered/layer PNGs, then thumbnail
        val layersFolder = projectDir.listFiles()?.firstOrNull {
            it.isDirectory && (it.name.equals("layers", ignoreCase = true) || it.name.equals("layer", ignoreCase = true))
        }
        val candidateLayerFiles: List<File> = when {
            layersFolder != null -> layersFolder.listFiles()
                ?.filter { it.isFile && it.extension.lowercase(Locale.US) in imageExtensions }
                ?.sortedWith(NaturalFileNameComparator)
                .orEmpty()
            else -> {
                val rootPngs = projectDir.walkTopDown()
                    .maxDepth(2)
                    .filter {
                        it.isFile &&
                            it.extension.lowercase(Locale.US) in imageExtensions &&
                            !it.name.contains("thumb", ignoreCase = true)
                    }
                    .toList()
                    .sortedWith(NaturalFileNameComparator)
                if (rootPngs.isNotEmpty()) {
                    rootPngs
                } else {
                    // Fallback to thumbnail.jpg / preview.png
                    projectDir.walkTopDown()
                        .maxDepth(2)
                        .filter { it.isFile && it.extension.lowercase(Locale.US) in imageExtensions }
                        .toList()
                        .sortedWith(NaturalFileNameComparator)
                        .take(1)
                }
            }
        }

        if (candidateLayerFiles.isEmpty()) return 0

        // Determine native canvas dimensions from metadata or first valid layer image
        val firstDims = readImageBounds(candidateLayerFiles.first())
        val rawW = meta.widthPx?.takeIf { it in 64..16384 } ?: firstDims?.first ?: 2048
        val rawH = meta.heightPx?.takeIf { it in 64..16384 } ?: firstDims?.second ?: 2048
        val (canvasW, canvasH) = clampCanvasDimensions(rawW, rawH)
        val coordinateScaleX = canvasW.toFloat() / rawW
        val coordinateScaleY = canvasH.toFloat() / rawH

        val artworkId = UUID.randomUUID().toString()
        val destLayersDir = repository.rasterLayersDirFor(artworkId)
        val builtLayers = mutableListOf<DrawingLayer>()

        // Sony's sketch.xml is authoritative for z-order. Its image/drawing nodes often
        // reference numerically named PNGs in a non-numeric sequence (e.g. 1, 38, 36, 12, 40).
        val usedFiles = HashSet<File>()
        val orderedSources = mutableListOf<Pair<File, ParsedLayerMeta?>>()
        meta.layersMeta.forEachIndexed { metaIndex, layerMeta ->
            val fileKey = layerMeta.fileKey?.substringAfterLast('/')?.substringAfterLast('\\')
            val matchedFile = candidateLayerFiles.firstOrNull { candidate ->
                candidate !in usedFiles && !fileKey.isNullOrBlank() &&
                    (candidate.name.equals(fileKey, ignoreCase = true) ||
                        stripExtension(candidate.name).equals(stripExtension(fileKey), ignoreCase = true))
            } ?: candidateLayerFiles.getOrNull(metaIndex)?.takeIf { it !in usedFiles }

            if (matchedFile != null) {
                usedFiles.add(matchedFile)
                orderedSources.add(matchedFile to layerMeta)
            }
        }
        candidateLayerFiles.filterNot { it in usedFiles }
            .sortedWith(NaturalFileNameComparator)
            .forEach { orderedSources.add(it to null) }

        orderedSources.forEachIndexed { idx, (srcImage, matchedMeta) ->
            val extension = srcImage.extension.lowercase(Locale.US).ifBlank { "png" }
            val destImage = File(destLayersDir, "layer_${idx + 1}.$extension")
            if (copyLayerImage(srcImage, destImage)) {
                val sourceDims = readImageBounds(srcImage)
                val hasTransform = matchedMeta != null && listOf(
                    matchedMeta.x,
                    matchedMeta.y,
                    matchedMeta.widthPx?.toFloat(),
                    matchedMeta.heightPx?.toFloat(),
                    matchedMeta.scale,
                    matchedMeta.rotationDeg
                ).any { it != null }
                val rasterTransform = if (matchedMeta != null && hasTransform) {
                    RasterLayerTransform(
                        x = (matchedMeta.x ?: 0f) * coordinateScaleX,
                        y = (matchedMeta.y ?: 0f) * coordinateScaleY,
                        widthPx = matchedMeta.widthPx ?: sourceDims?.first ?: 0,
                        heightPx = matchedMeta.heightPx ?: sourceDims?.second ?: 0,
                        scale = (matchedMeta.scale ?: 1f) * coordinateScaleX,
                        rotationDeg = matchedMeta.rotationDeg ?: 0f
                    )
                } else null
                val typeLabel = when (matchedMeta?.sourceType?.lowercase(Locale.US)) {
                    "image" -> "Imagen"
                    "drawing" -> "Dibujo"
                    else -> "Capa"
                }
                val sourceId = matchedMeta?.sourceMetadata?.get("id")
                    ?: matchedMeta?.fileKey?.let { stripExtension(it.substringAfterLast('/')) }

                builtLayers.add(
                    DrawingLayer(
                        id = UUID.randomUUID().toString(),
                        name = matchedMeta?.name?.takeIf { it.isNotBlank() }
                            ?: sourceId?.let { "$typeLabel $it" }
                            ?: "$typeLabel ${idx + 1}",
                        isVisible = matchedMeta?.isVisible ?: true,
                        opacity = matchedMeta?.opacity?.coerceIn(0f, 1f) ?: 1f,
                        rasterImagePath = destImage.absolutePath,
                        sourceType = matchedMeta?.sourceType,
                        rasterTransform = rasterTransform,
                        blendMode = matchedMeta?.blendMode ?: "normal",
                        isLocked = matchedMeta?.isLocked ?: false,
                        isAlphaLocked = matchedMeta?.isAlphaLocked ?: false,
                        effectsEnabled = matchedMeta?.effectsEnabled ?: false,
                        hue = matchedMeta?.hue ?: 0f,
                        saturation = matchedMeta?.saturation ?: 0f,
                        brightness = matchedMeta?.brightness ?: 0f,
                        sourceMetadata = matchedMeta?.sourceMetadata.orEmpty()
                    )
                )
            }
        }

        if (builtLayers.isEmpty()) {
            destLayersDir.deleteRecursively()
            return 0
        }

        val bgArgb = meta.backgroundColorArgb ?: Color.WHITE
        val project = CanvasProjectData(
            widthPx = canvasW,
            heightPx = canvasH,
            backgroundColorArgb = bgArgb,
            layers = builtLayers,
            strokes = emptyList(),
            sourceMetadata = meta.sourceMetadata
        )

        val thumbBitmap = runCatching {
            BrushStrokeRenderer.renderThumbnail(project, maxDimension = 512)
        }.getOrNull()

        try {
            val finalTitle = meta.title?.takeIf { it.isNotBlank() } ?: fallbackTitle.ifBlank { "Dibujo Sketch" }
            val tags = (extraTags + if (builtLayers.size > 1) listOf("Capas") else emptyList()).distinct()
            repository.createImportedArtwork(
                artworkId = artworkId,
                title = finalTitle,
                project = project,
                tags = tags,
                thumbnailBitmap = thumbBitmap
            )
        } finally {
            if (thumbBitmap != null && !thumbBitmap.isRecycled) thumbBitmap.recycle()
        }

        return builtLayers.size
    }

    private suspend fun importSingleRasterImage(
        imageFile: File,
        title: String,
        repository: ArtworkRepository,
        extraTags: List<String>
    ): ArtworkEntity? {
        val dims = readImageBounds(imageFile) ?: return null
        val (canvasW, canvasH) = clampCanvasDimensions(dims.first, dims.second)

        val artworkId = UUID.randomUUID().toString()
        val destLayersDir = repository.rasterLayersDirFor(artworkId)
        val destPng = File(destLayersDir, "layer_1.png")
        if (!copyOrNormalizePng(imageFile, destPng, canvasW, canvasH)) {
            destLayersDir.deleteRecursively()
            return null
        }

        val hasAlphaExt = imageFile.extension.lowercase(Locale.US) in setOf("png", "webp")
        val project = CanvasProjectData(
            widthPx = canvasW,
            heightPx = canvasH,
            backgroundColorArgb = if (hasAlphaExt) 0x00000000 else Color.WHITE,
            layers = listOf(
                DrawingLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Dibujo importado",
                    isVisible = true,
                    opacity = 1f,
                    rasterImagePath = destPng.absolutePath
                )
            ),
            strokes = emptyList()
        )

        val thumb = runCatching { BrushStrokeRenderer.renderThumbnail(project, maxDimension = 512) }.getOrNull()
        return try {
            repository.createImportedArtwork(
                artworkId = artworkId,
                title = title.ifBlank { "Dibujo Sketch" },
                project = project,
                tags = extraTags,
                thumbnailBitmap = thumb
            )
        } finally {
            if (thumb != null && !thumb.isRecycled) thumb.recycle()
        }
    }

    /**
     * Reads `meta.json`, `edit_info.json`, `sketch.xml`, and `settings.xml` from a Sony Sketch project.
     * Exposed as internal for unit tests!
     */
    internal fun parseProjectMetadata(projectDir: File): ParsedSketchMeta {
        var title: String? = null
        var widthPx: Int? = null
        var heightPx: Int? = null
        var bgArgb: Int? = null
        val layersMeta = mutableListOf<ParsedLayerMeta>()
        val sourceMetadata = linkedMapOf<String, String>()

        // 1. Parse JSON metadata (`meta.json`, `edit_info.json`)
        listOf("meta.json", "edit_info.json").forEach { fileName ->
            val f = File(projectDir, fileName)
            if (f.exists() && f.isFile && f.length() in 2..1_000_000L) {
                runCatching {
                    val json = JSONObject(f.readText(Charsets.UTF_8))
                    putJsonMetadata(sourceMetadata, "sktz.$fileName", json)
                    if (title.isNullOrBlank()) {
                        title = json.optString("title").ifBlank {
                            json.optString("name").ifBlank { json.optString("projectName") }
                        }.ifBlank { null }
                    }
                    if (widthPx == null) {
                        val w = json.optInt("width", json.optInt("canvasWidth", 0))
                        if (w > 0) widthPx = w
                    }
                    if (heightPx == null) {
                        val h = json.optInt("height", json.optInt("canvasHeight", 0))
                        if (h > 0) heightPx = h
                    }
                    if (bgArgb == null) {
                        parseOptionalColor(json.opt("backgroundColor") ?: json.opt("bgColor") ?: json.opt("background"))
                            ?.let { bgArgb = it }
                    }
                    val layersArr: JSONArray? = json.optJSONArray("layers")
                    if (layersArr != null && layersMeta.isEmpty()) {
                        for (i in 0 until layersArr.length()) {
                            val obj = layersArr.optJSONObject(i) ?: continue
                            val rawOp = when {
                                obj.has("opacity") -> obj.optDouble("opacity", 1.0)
                                obj.has("alpha") -> obj.optDouble("alpha", 1.0)
                                else -> 1.0
                            }
                            val normalizedOp = if (rawOp > 1.0) (rawOp / 255.0).toFloat() else rawOp.toFloat()
                            val layerAttrs = jsonObjectMetadata(obj)
                            val layerVisible = jsonBoolean(obj, "visible", jsonBoolean(obj, "isVisible", true))
                            layersMeta.add(
                                ParsedLayerMeta(
                                    fileKey = obj.optString("file").ifBlank {
                                        obj.optString("src").ifBlank { obj.optString("id") }
                                    }.ifBlank { null },
                                    name = obj.optString("name").ifBlank { null },
                                    isVisible = layerVisible,
                                    opacity = normalizedOp.coerceIn(0f, 1f),
                                    sourceType = obj.optString("type").ifBlank { null },
                                    x = jsonFloat(obj, "x"),
                                    y = jsonFloat(obj, "y"),
                                    widthPx = jsonFloat(obj, "width")?.toInt(),
                                    heightPx = jsonFloat(obj, "height")?.toInt(),
                                    scale = jsonFloat(obj, "scale"),
                                    rotationDeg = jsonFloat(obj, "rotation") ?: jsonFloat(obj, "rotationDeg"),
                                    blendMode = obj.optString("blend_mode", obj.optString("blendMode", "normal")),
                                    isLocked = jsonBoolean(obj, "locked", jsonBoolean(obj, "isLocked", false)),
                                    isAlphaLocked = jsonBoolean(obj, "alpha_locked", jsonBoolean(obj, "isAlphaLocked", false)),
                                    effectsEnabled = jsonBoolean(obj, "effects_enabled", jsonBoolean(obj, "effectsEnabled", false)),
                                    hue = jsonFloat(obj, "hue") ?: 0f,
                                    saturation = jsonFloat(obj, "saturation") ?: 0f,
                                    brightness = jsonFloat(obj, "brightness") ?: 0f,
                                    sourceMetadata = layerAttrs
                                )
                            )
                        }
                    }
                }
            }
        }

        // 2. Parse XML metadata (`sketch.xml`, `settings.xml`)
        val xmlLayers = mutableListOf<ParsedLayerMeta>()
        val xmlTagCounts = HashMap<String, Int>()
        listOf("sketch.xml", "settings.xml").forEach { fileName ->
            val f = File(projectDir, fileName)
            if (f.exists() && f.isFile && f.length() in 4..1_000_000L) {
                runCatching {
                    val xmlBytes = f.readBytes()
                    val parser = Xml.newPullParser()
                    parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
                    var event = parser.eventType
                    while (event != XmlPullParser.END_DOCUMENT) {
                        if (event == XmlPullParser.START_TAG) {
                            val tag = parser.name.lowercase(Locale.US)
                            val ordinal = xmlTagCounts.getOrDefault("$fileName.$tag", 0)
                            xmlTagCounts["$fileName.$tag"] = ordinal + 1
                            val attrs = xmlAttributes(parser)
                            attrs.forEach { (key, value) ->
                                if (sourceMetadata.size < 1024) {
                                    sourceMetadata["sktz.$fileName.$tag.$ordinal.$key"] = value.take(4096)
                                }
                            }
                            when {
                                tag in setOf("sketch", "canvas", "project", "settings") -> {
                                    if (title.isNullOrBlank()) {
                                        title = parser.getAttributeValue(null, "title")
                                            ?: parser.getAttributeValue(null, "name")
                                    }
                                    if (widthPx == null) {
                                        parser.getAttributeValue(null, "width")?.toIntOrNull()?.takeIf { it > 0 }?.let { widthPx = it }
                                    }
                                    if (heightPx == null) {
                                        parser.getAttributeValue(null, "height")?.toIntOrNull()?.takeIf { it > 0 }?.let { heightPx = it }
                                    }
                                    if (bgArgb == null) {
                                        val bgAttr = parser.getAttributeValue(null, "backgroundColor")
                                            ?: parser.getAttributeValue(null, "background")
                                        parseOptionalColor(bgAttr)?.let { bgArgb = it }
                                    }
                                }
                                tag == "texture" -> {
                                    val isBackground = parser.getAttributeValue(null, "background")
                                        ?.let { it.equals("true", true) || it == "1" } ?: false
                                    if (isBackground && bgArgb == null) {
                                        parseOptionalColor(parser.getAttributeValue(null, "color"))?.let { bgArgb = it }
                                    }
                                }
                                tag in setOf("layer", "image", "drawing") -> {
                                    val lName = parser.getAttributeValue(null, "name")
                                    val lFile = parser.getAttributeValue(null, "src")
                                        ?: parser.getAttributeValue(null, "file")
                                        ?: parser.getAttributeValue(null, "id")
                                    if (!lFile.isNullOrBlank()) {
                                        val visStr = parser.getAttributeValue(null, "visible")
                                            ?: parser.getAttributeValue(null, "isVisible")
                                        val isVisible = visStr?.lowercase(Locale.US) != "false" && visStr != "0"
                                        val opRaw = (parser.getAttributeValue(null, "opacity")
                                            ?: parser.getAttributeValue(null, "alpha"))?.toFloatOrNull()
                                        val opacity = when {
                                            opRaw == null -> 1f
                                            opRaw > 1f -> (opRaw / 255f).coerceIn(0f, 1f)
                                            else -> opRaw.coerceIn(0f, 1f)
                                        }
                                        xmlLayers.add(
                                            ParsedLayerMeta(
                                                fileKey = lFile,
                                                name = lName,
                                                isVisible = isVisible,
                                                opacity = opacity,
                                                sourceType = tag,
                                                x = parser.getAttributeValue(null, "x")?.toFloatOrNull(),
                                                y = parser.getAttributeValue(null, "y")?.toFloatOrNull(),
                                                widthPx = parser.getAttributeValue(null, "width")?.toFloatOrNull()?.toInt(),
                                                heightPx = parser.getAttributeValue(null, "height")?.toFloatOrNull()?.toInt(),
                                                scale = parser.getAttributeValue(null, "scale")?.toFloatOrNull(),
                                                rotationDeg = parser.getAttributeValue(null, "rotation")?.toFloatOrNull(),
                                                blendMode = parser.getAttributeValue(null, "blend_mode") ?: "normal",
                                                isLocked = parser.getAttributeValue(null, "locked")?.let(::parseXmlBoolean) ?: false,
                                                isAlphaLocked = parser.getAttributeValue(null, "alpha_locked")?.let(::parseXmlBoolean) ?: false,
                                                effectsEnabled = parser.getAttributeValue(null, "effects_enabled")?.let(::parseXmlBoolean) ?: false,
                                                hue = parser.getAttributeValue(null, "hue")?.toFloatOrNull() ?: 0f,
                                                saturation = parser.getAttributeValue(null, "saturation")?.toFloatOrNull() ?: 0f,
                                                brightness = parser.getAttributeValue(null, "brightness")?.toFloatOrNull() ?: 0f,
                                                sourceMetadata = attrs
                                            )
                                        )
                                    }
                                }
                            }
                        }
                        event = parser.next()
                    }
                }
            }
        }

        // XML preserves the native layer stack order; JSON is only a fallback when XML has no stack.
        if (xmlLayers.isNotEmpty()) {
            layersMeta.clear()
            layersMeta.addAll(xmlLayers)
        }

        return ParsedSketchMeta(
            title = title,
            widthPx = widthPx,
            heightPx = heightPx,
            backgroundColorArgb = bgArgb,
            layersMeta = layersMeta,
            sourceMetadata = sourceMetadata
        )
    }

    private fun xmlAttributes(parser: org.xmlpull.v1.XmlPullParser): Map<String, String> = buildMap {
        for (index in 0 until parser.attributeCount) {
            val name = parser.getAttributeName(index)
            val value = parser.getAttributeValue(index)
            if (name.isNotBlank() && value != null) put(name, value)
        }
    }

    private fun parseXmlBoolean(value: String): Boolean =
        value.equals("true", ignoreCase = true) || value == "1"

    private fun jsonFloat(obj: JSONObject, key: String): Float? {
        val value = obj.opt(key)
        if (value is Number) return value.toFloat()
        if (value is String) return value.toFloatOrNull()
        return null
    }

    private fun jsonBoolean(obj: JSONObject, key: String, fallback: Boolean): Boolean {
        val value = obj.opt(key)
        if (value is Boolean) return value
        if (value is Number) return value.toInt() != 0
        if (value is String) {
            return when (value.lowercase(Locale.US)) {
                "true", "1", "yes" -> true
                "false", "0", "no" -> false
                else -> fallback
            }
        }
        return fallback
    }

    private fun jsonObjectMetadata(obj: JSONObject): Map<String, String> = buildMap {
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = obj.opt(key)
            if (value != null && value !is JSONObject && value !is JSONArray) {
                put(key, value.toString().take(4096))
            }
        }
    }

    private fun putJsonMetadata(target: MutableMap<String, String>, prefix: String, obj: JSONObject) {
        val keys = obj.keys()
        while (keys.hasNext() && target.size < 1024) {
            val key = keys.next()
            val value = obj.opt(key)
            if (value != null && value !is JSONObject && value !is JSONArray) {
                target["$prefix.$key"] = value.toString().take(4096)
            }
        }
    }

    private fun parseOptionalColor(raw: Any?): Int? {
        return when (raw) {
            is Number -> raw.toInt()
            is String -> {
                val trimmed = raw.trim()
                if (trimmed.equals("transparent", ignoreCase = true)) return 0x00000000
                runCatching { Color.parseColor(trimmed) }.getOrNull()
            }
            else -> null
        }
    }

    private fun looksLikeSketchProjectDir(dir: File): Boolean {
        val children = dir.listFiles().orEmpty()
        val hasLayersDir = children.any { it.isDirectory && (it.name.equals("layers", ignoreCase = true) || it.name.equals("layer", ignoreCase = true)) }
        val hasMeta = children.any {
            it.isFile && it.name.lowercase(Locale.US) in setOf("meta.json", "edit_info.json", "sketch.xml", "settings.xml", "document.json")
        }
        return hasLayersDir || hasMeta
    }

    private fun unwrapSingleParentDir(dir: File): File {
        var current = dir
        repeat(3) {
            val children = current.listFiles()?.filterNot { it.name.startsWith(".") || it.name == "__MACOSX" }.orEmpty()
            if (children.size == 1 && children[0].isDirectory) {
                current = children[0]
            } else {
                return current
            }
        }
        return current
    }

    private fun safeUnzipToDir(zipFile: File, destDir: File): List<File> {
        val canonicalDest = destDir.canonicalFile
        val extracted = mutableListOf<File>()
        ZipInputStream(BufferedInputStream(FileInputStream(zipFile), 16 * 1024)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && !entry.name.startsWith("__MACOSX/")) {
                    val outFile = File(canonicalDest, entry.name).canonicalFile
                    // Zip-Slip path traversal guard
                    if (outFile.path.startsWith(canonicalDest.path + File.separator)) {
                        outFile.parentFile?.mkdirs()
                        var written = 0L
                        val buf = ByteArray(8192)
                        FileOutputStream(outFile).use { fos ->
                            while (true) {
                                val read = zis.read(buf)
                                if (read <= 0) break
                                written += read
                                if (written > MAX_SINGLE_ENTRY_BYTES) break
                                fos.write(buf, 0, read)
                            }
                        }
                        if (written in 1..MAX_SINGLE_ENTRY_BYTES) {
                            extracted.add(outFile)
                        } else {
                            outFile.delete()
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return extracted
    }

    private fun isZipArchive(file: File): Boolean {
        if (!file.exists() || file.length() < 4L) return false
        return runCatching {
            FileInputStream(file).use { fis ->
                val header = ByteArray(4)
                fis.read(header) == 4 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte()
            }
        }.getOrDefault(false)
    }

    private fun isDecodableImage(file: File): Boolean = readImageBounds(file) != null

    private fun readImageBounds(file: File): Pair<Int, Int>? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        return if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
    }

    private fun clampCanvasDimensions(w: Int, h: Int): Pair<Int, Int> {
        val longest = max(w, h)
        if (longest <= MAX_CANVAS_DIM) return w.coerceAtLeast(128) to h.coerceAtLeast(128)
        val scale = MAX_CANVAS_DIM.toFloat() / longest.toFloat()
        return (w * scale).toInt().coerceAtLeast(128) to (h * scale).toInt().coerceAtLeast(128)
    }

    private fun copyOrNormalizePng(src: File, dst: File, maxW: Int, maxH: Int): Boolean {
        val bounds = readImageBounds(src) ?: return false
        // Fast zero-recompression copy if source is already a PNG within our safe bounds
        if (src.extension.equals("png", ignoreCase = true) && bounds.first <= maxW && bounds.second <= maxH) {
            return runCatching {
                src.copyTo(dst, overwrite = true)
                dst.exists() && dst.length() > 0L
            }.getOrDefault(false)
        }

        // Decode with OOM-safe subsampling and write as lossless ARGB_8888 PNG
        var sample = 1
        while ((bounds.first / (sample * 2)) >= maxW && (bounds.second / (sample * 2)) >= maxH) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = runCatching { BitmapFactory.decodeFile(src.absolutePath, opts) }.getOrNull() ?: return false
        return try {
            FileOutputStream(dst).use { fos ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            dst.exists() && dst.length() > 0L
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    /** Keep native layer pixels and format intact; normalization would soften large or transformed layers. */
    private fun copyLayerImage(src: File, dst: File): Boolean {
        if (src.length() !in 1..MAX_SINGLE_ENTRY_BYTES || readImageBounds(src) == null) return false
        return runCatching {
            dst.parentFile?.mkdirs()
            src.copyTo(dst, overwrite = true)
            dst.exists() && dst.length() == src.length()
        }.getOrDefault(false)
    }

    private fun collectSupportedTreeFiles(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        depth: Int,
        out: MutableList<Pair<Uri, String>>
    ) {
        if (depth > 4 || out.size >= MAX_BATCH_FILES) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext() && out.size < MAX_BATCH_FILES) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null) ?: continue
                    val mime = (if (mimeIdx >= 0) cursor.getString(mimeIdx) else null) ?: ""
                    if (name.startsWith(".")) continue

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        collectSupportedTreeFiles(context, treeUri, docId, depth + 1, out)
                    } else {
                        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
                        val supported = ext in archiveExtensions ||
                            ext in imageExtensions ||
                            mime.startsWith("image/") ||
                            mime == "application/zip" ||
                            mime == "application/octet-stream"
                        if (supported) {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            out.add(docUri to name)
                        }
                    }
                }
            }
        }
    }

    private fun copyUriToTempFile(context: Context, uri: Uri, displayName: String): File? {
        val safeExt = displayName.substringAfterLast('.', "tmp")
            .filter { it.isLetterOrDigit() }
            .take(8)
            .ifBlank { "tmp" }
        val tmp = File(context.cacheDir, "sketch_import_${UUID.randomUUID()}.$safeExt")
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tmp).use { output ->
                    copyStreamCapped(input, output, 200L * 1024L * 1024L)
                }
            } ?: return null
            if (tmp.exists() && tmp.length() > 0L) tmp else {
                tmp.delete()
                null
            }
        }.getOrElse {
            tmp.delete()
            null
        }
    }

    private fun copyStreamCapped(input: InputStream, output: FileOutputStream, maxBytes: Long) {
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) break
            output.write(buf, 0, n)
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun stripExtension(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) else name
    }

    private fun buildSummary(artworks: Int, layers: Int, skipped: Int): String {
        if (artworks == 0) {
            return "No se pudieron importar dibujos compatibles (.sktz, .sketch, .zip, PNG/JPG)."
        }
        val base = if (artworks == 1) {
            "1 obra importada con $layers ${if (layers == 1) "capa" else "capas"}."
        } else {
            "$artworks obras importadas ($layers capas totales) etiquetadas con #Sketch."
        }
        return if (skipped > 0) "$base ($skipped omitidos)" else base
    }

    /**
     * Natural numeric sorting so `layers/2.png` always comes before `layers/10.png`.
     */
    internal object NaturalFileNameComparator : Comparator<File> {
        private val tokenRegex = Regex("(\\d+)|(\\D+)")
        override fun compare(a: File, b: File): Int {
            val ta = tokenRegex.findAll(a.name.lowercase(Locale.US)).map { it.value }.toList()
            val tb = tokenRegex.findAll(b.name.lowercase(Locale.US)).map { it.value }.toList()
            val len = minOf(ta.size, tb.size)
            for (i in 0 until len) {
                val sa = ta[i]
                val sb = tb[i]
                if (sa == sb) continue
                val na = sa.toLongOrNull()
                val nb = sb.toLongOrNull()
                if (na != null && nb != null) {
                    val cmp = na.compareTo(nb)
                    if (cmp != 0) return cmp
                } else {
                    val cmp = sa.compareTo(sb)
                    if (cmp != 0) return cmp
                }
            }
            return ta.size.compareTo(tb.size)
        }
    }
}
