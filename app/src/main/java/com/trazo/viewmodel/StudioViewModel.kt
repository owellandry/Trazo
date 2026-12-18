package com.trazo.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.trazo.data.db.ArtworkEntity
import com.trazo.data.db.TrazoDatabase
import com.trazo.data.model.BrushConfig
import com.trazo.data.model.BuiltInBrushes
import com.trazo.data.model.CanvasProjectData
import com.trazo.data.model.DrawingLayer
import com.trazo.data.model.DrawingStroke
import com.trazo.data.storage.ArtworkRepository
import com.trazo.data.storage.SketchImportProgress
import com.trazo.data.storage.SketchImporter
import com.trazo.engine.BrushStrokeRenderer
import com.trazo.engine.BucketFillEngine
import com.trazo.engine.FillReferenceMode
import com.trazo.engine.PressureCalibration
import com.trazo.engine.ExportResult
import com.trazo.engine.MemoryBudgetManager
import com.trazo.engine.MemoryTelemetry
import com.trazo.engine.Mp4ExportProgress
import com.trazo.engine.PngExporter
import com.trazo.engine.TimelapseMp4Exporter
import com.trazo.engine.TimelapseVideoQuality
import com.trazo.ui.canvas.CanvasGestureSettings
import com.trazo.ui.canvas.StylusTelemetry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class GalleryStatusFilter(val label: String) {
    ALL("Todos"),
    COMPLETED("Terminados"),
    IN_PROGRESS("En progreso")
}

data class GalleryUiState(
    val artworks: List<ArtworkEntity> = emptyList(),
    val filteredArtworks: List<ArtworkEntity> = emptyList(),
    val allTags: List<String> = emptyList(),
    val searchQuery: String = "",
    val statusFilter: GalleryStatusFilter = GalleryStatusFilter.ALL,
    val selectedTag: String? = null,
    val totalCount: Int = 0,
    val completedCount: Int = 0
)

data class CanvasSessionState(
    val isLoading: Boolean = false,
    val loadError: String? = null,
    val saveError: String? = null,
    val isFillingBucket: Boolean = false,
    val artwork: ArtworkEntity? = null,
    val project: CanvasProjectData? = null,
    val revision: Int = 0,
    val activeLayerId: String = "",
    val activeBrush: BrushConfig = BuiltInBrushes.defaults.first(),
    val activeColorArgb: Int = Color.parseColor("#F3F4F8"),
    val recentColors: List<Int> = listOf(
        Color.parseColor("#F3F4F8"),
        Color.parseColor("#14161D"),
        Color.parseColor("#F47B4E"),
        Color.parseColor("#F5B759"),
        Color.parseColor("#4ECDC4"),
        Color.parseColor("#6C8CFF"),
        Color.parseColor("#E85D75"),
        Color.parseColor("#7BD389")
    ),
    val stylusOnlyMode: Boolean = false,
    val isEraserMode: Boolean = false,
    val fillReferenceMode: FillReferenceMode = FillReferenceMode.VISIBLE_LAYERS,
    val gestureSettings: CanvasGestureSettings = CanvasGestureSettings(
        pressureGamma = PressureCalibration.gamma,
        pressureGain = PressureCalibration.gain
    ),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val isSaving: Boolean = false,
    val memoryTelemetry: MemoryTelemetry? = null
)

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val database = TrazoDatabase.getInstance(application)
    private val repository = ArtworkRepository(
        context = application,
        artworkDao = database.artworkDao(),
        brushDao = database.brushDao()
    )

    private val _searchQuery = MutableStateFlow("")
    private val _statusFilter = MutableStateFlow(GalleryStatusFilter.ALL)
    private val _selectedTag = MutableStateFlow<String?>(null)

    val brushes: StateFlow<List<BrushConfig>> = repository.brushes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BuiltInBrushes.defaults)

    val galleryState: StateFlow<GalleryUiState> = combine(
        repository.artworks,
        _searchQuery,
        _statusFilter,
        _selectedTag
    ) { artworks, query, status, selectedTag ->
        val tags = artworks.flatMap { it.tagsList() }.distinct().sorted()
        val trimmed = query.trim().lowercase()
        val filtered = artworks.filter { art ->
            val matchesStatus = when (status) {
                GalleryStatusFilter.ALL -> true
                GalleryStatusFilter.COMPLETED -> art.isCompleted
                GalleryStatusFilter.IN_PROGRESS -> !art.isCompleted
            }
            val matchesTag = selectedTag == null || art.tagsList().any { it.equals(selectedTag, ignoreCase = true) }
            val matchesQuery = trimmed.isEmpty() ||
                art.title.lowercase().contains(trimmed) ||
                art.tagsList().any { it.lowercase().contains(trimmed) }
            matchesStatus && matchesTag && matchesQuery
        }
        GalleryUiState(
            artworks = artworks,
            filteredArtworks = filtered,
            allTags = tags,
            searchQuery = query,
            statusFilter = status,
            selectedTag = selectedTag,
            totalCount = artworks.size,
            completedCount = artworks.count { it.isCompleted }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GalleryUiState())

    private val _canvasState = MutableStateFlow(CanvasSessionState())
    val canvasState: StateFlow<CanvasSessionState> = _canvasState.asStateFlow()

    private val _stylusTelemetry = MutableStateFlow(StylusTelemetry())
    val stylusTelemetry: StateFlow<StylusTelemetry> = _stylusTelemetry.asStateFlow()

    private val _exporting = MutableStateFlow(false)
    val exporting: StateFlow<Boolean> = _exporting.asStateFlow()

    private val _lastExportResult = MutableStateFlow<ExportResult?>(null)
    val lastExportResult: StateFlow<ExportResult?> = _lastExportResult.asStateFlow()

    private val _sketchImportProgress = MutableStateFlow(SketchImportProgress())
    val sketchImportProgress: StateFlow<SketchImportProgress> = _sketchImportProgress.asStateFlow()

    private val _mp4ExportProgress = MutableStateFlow(Mp4ExportProgress())
    val mp4ExportProgress: StateFlow<Mp4ExportProgress> = _mp4ExportProgress.asStateFlow()

    // Bounded undo/redo stacks (stores lightweight immutable stroke lists, never full bitmaps!)
    private val undoStack = ArrayDeque<CanvasProjectData>()
    private val redoStack = ArrayDeque<CanvasProjectData>()
    private val maxUndoDepth = 50
    private var autoSaveJob: Job? = null
    private var autoSaveDirtySinceMs: Long? = null
    private var openArtworkJob: Job? = null
    private var loadingArtworkId: String? = null

    init {
        viewModelScope.launch {
            repository.ensureBuiltInBrushesSeeded()
        }
    }

    // Gallery filters
    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setStatusFilter(filter: GalleryStatusFilter) {
        _statusFilter.value = filter
    }

    fun selectTag(tag: String?) {
        _selectedTag.value = if (_selectedTag.value == tag) null else tag
    }

    // Artwork CRUD
    fun createAndOpenArtwork(
        title: String,
        widthPx: Int,
        heightPx: Int,
        backgroundColorArgb: Int,
        tags: List<String>,
        onReady: (String) -> Unit
    ) {
        viewModelScope.launch {
            val entity = repository.createArtwork(
                title = title,
                widthPx = widthPx.coerceIn(256, 4096),
                heightPx = heightPx.coerceIn(256, 4096),
                backgroundColorArgb = backgroundColorArgb,
                tags = tags
            )
            onReady(entity.id)
        }
    }

    fun updateArtworkMetadata(artworkId: String, title: String, isCompleted: Boolean, tags: List<String>) {
        viewModelScope.launch {
            repository.updateArtworkMetadata(artworkId, title, isCompleted, tags)
            if (_canvasState.value.artwork?.id == artworkId) {
                val refreshed = repository.getArtwork(artworkId)
                _canvasState.update { it.copy(artwork = refreshed) }
            }
        }
    }

    fun duplicateArtwork(artworkId: String) {
        viewModelScope.launch {
            repository.duplicateArtwork(artworkId)
        }
    }

    fun deleteArtwork(artworkId: String) {
        viewModelScope.launch {
            repository.deleteArtwork(artworkId)
        }
    }

    // Brush CRUD
    fun saveBrush(brush: BrushConfig, selectAsActive: Boolean = false) {
        viewModelScope.launch {
            repository.saveBrush(brush)
            if (selectAsActive) {
                selectBrush(brush)
            }
        }
    }

    fun deleteCustomBrush(brushId: String) {
        viewModelScope.launch {
            repository.deleteCustomBrush(brushId)
            if (_canvasState.value.activeBrush.id == brushId) {
                val fallback = brushes.value.firstOrNull { it.id != brushId } ?: BuiltInBrushes.defaults.first()
                selectBrush(fallback)
            }
        }
    }

    // Canvas session
    fun openArtwork(artworkId: String) {
        val current = _canvasState.value
        if (current.artwork?.id == artworkId && current.project != null) return
        if (loadingArtworkId == artworkId && openArtworkJob?.isActive == true) return

        openArtworkJob?.cancel()
        autoSaveJob?.cancel()
        autoSaveDirtySinceMs = null
        loadingArtworkId = artworkId
        openArtworkJob = viewModelScope.launch {
            _canvasState.update {
                it.copy(
                    isLoading = true,
                    artwork = null,
                    project = null,
                    loadError = null,
                    saveError = null
                )
            }
            try {
                val entity = repository.getArtwork(artworkId)
                    ?: throw IllegalArgumentException("No se encontró la obra")
                val project = repository.loadProject(entity)
                undoStack.clear()
                redoStack.clear()

                val defaultColor = if (project.backgroundColorArgb == Color.WHITE || project.backgroundColorArgb == 0xFFF7F2E7.toInt()) {
                    Color.parseColor("#181A22")
                } else {
                    Color.parseColor("#F3F4F8")
                }

                val currentBrush = brushes.value.firstOrNull { !it.isEraser } ?: BuiltInBrushes.defaults.first()
                val mem = MemoryBudgetManager.snapshotTelemetry(
                    nativeWidth = project.widthPx,
                    nativeHeight = project.heightPx,
                    journalSizeBytes = entity.storageBytes
                )

                _canvasState.update { state ->
                    state.copy(
                        isLoading = false,
                        loadError = null,
                        artwork = entity,
                        project = project,
                        revision = state.revision + 1,
                        activeLayerId = (project.layers.lastOrNull { it.isVisible && !it.isLocked }
                            ?: project.layers.lastOrNull { !it.isLocked }
                            ?: project.layers.lastOrNull())?.id ?: "",
                        activeBrush = currentBrush,
                        activeColorArgb = defaultColor,
                        isEraserMode = false,
                        canUndo = false,
                        canRedo = false,
                        memoryTelemetry = mem
                    )
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _canvasState.update {
                    it.copy(
                        isLoading = false,
                        artwork = null,
                        project = null,
                        loadError = "No se pudo abrir esta obra. El archivo no se modificó."
                    )
                }
            } finally {
                if (loadingArtworkId == artworkId) loadingArtworkId = null
            }
        }
    }

    fun commitStroke(stroke: DrawingStroke) {
        val state = _canvasState.value
        if (state.isFillingBucket) return
        val currentProject = state.project ?: return
        if (currentProject.layers.firstOrNull { it.id == stroke.layerId }?.isLocked == true) return
        pushUndoSnapshot(currentProject)

        val updatedProject = currentProject.copy(strokes = currentProject.strokes + stroke)
        _canvasState.update {
            it.copy(
                project = updatedProject,
                revision = it.revision + 1,
                canUndo = undoStack.isNotEmpty(),
                canRedo = false
            )
        }
        scheduleAutoSave()
    }

    fun undo() {
        if (_canvasState.value.isFillingBucket) return
        val currentProject = _canvasState.value.project ?: return
        if (undoStack.isEmpty()) return
        redoStack.addLast(currentProject)
        val previous = undoStack.removeLast()
        _canvasState.update {
            it.copy(
                project = previous,
                activeLayerId = previous.layers.firstOrNull { layer -> layer.id == it.activeLayerId }?.id
                    ?: previous.layers.lastOrNull()?.id.orEmpty(),
                revision = it.revision + 1,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        scheduleAutoSave()
    }

    fun redo() {
        if (_canvasState.value.isFillingBucket) return
        val currentProject = _canvasState.value.project ?: return
        if (redoStack.isEmpty()) return
        undoStack.addLast(currentProject)
        val next = redoStack.removeLast()
        _canvasState.update {
            it.copy(
                project = next,
                activeLayerId = next.layers.firstOrNull { layer -> layer.id == it.activeLayerId }?.id
                    ?: next.layers.lastOrNull()?.id.orEmpty(),
                revision = it.revision + 1,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        scheduleAutoSave()
    }

    fun selectBrush(brush: BrushConfig) {
        _canvasState.update {
            it.copy(
                activeBrush = brush,
                isEraserMode = brush.isEraser
            )
        }
    }

    fun updateActiveBrushSize(newSizePx: Float) {
        _canvasState.update {
            it.copy(activeBrush = it.activeBrush.copy(baseSizePx = newSizePx.coerceIn(2f, 220f)))
        }
    }

    fun updateActiveBrushOpacity(newOpacity: Float) {
        _canvasState.update {
            it.copy(activeBrush = it.activeBrush.copy(opacity = newOpacity.coerceIn(0.05f, 1.0f)))
        }
    }

    fun setActiveColor(colorArgb: Int) {
        _canvasState.update { state ->
            val updatedRecent = (listOf(colorArgb) + state.recentColors.filterNot { it == colorArgb }).take(10)
            state.copy(
                activeColorArgb = colorArgb,
                recentColors = updatedRecent,
                isEraserMode = false
            )
        }
    }

    fun setFillReferenceMode(mode: FillReferenceMode) {
        _canvasState.update { it.copy(fillReferenceMode = mode) }
    }

    fun fillCanvasAt(
        canvasX: Float,
        canvasY: Float,
        colorArgb: Int
    ) {
        val initialState = _canvasState.value
        val artwork = initialState.artwork ?: return
        val project = initialState.project ?: return
        if (initialState.isFillingBucket) return

        val targetLayer = project.layers.firstOrNull { it.id == initialState.activeLayerId } ?: return
        if (targetLayer.isLocked) {
            _canvasState.update { it.copy(saveError = "No puedes rellenar porque esta capa está bloqueada.") }
            return
        }
        _canvasState.update { it.copy(isFillingBucket = true, saveError = null) }
        viewModelScope.launch {
            var mergedMask: Bitmap? = null
            try {
                val inputs = withContext(Dispatchers.Default) {
                    BrushStrokeRenderer.renderFillInputs(
                        project = project,
                        mode = initialState.fillReferenceMode,
                        activeLayerId = initialState.activeLayerId,
                        targetLayerId = targetLayer.id
                    )
                }
                val fillResult = try {
                    withContext(Dispatchers.Default) {
                        BucketFillEngine.createFill(
                            reference = inputs.reference,
                            referenceScale = 1f,
                            canvasX = canvasX,
                            canvasY = canvasY,
                            fillColorArgb = colorArgb,
                            lineCoverage = inputs.lineCoverage
                        )
                    }
                } finally {
                    inputs.recycle()
                }
                if (fillResult == null) {
                    _canvasState.update {
                        if (it.artwork?.id == artwork.id) {
                            it.copy(isFillingBucket = false, saveError = "No se encontró una región para rellenar.")
                        } else it
                    }
                    return@launch
                }

                val currentState = _canvasState.value
                val currentProject = currentState.project
                if (currentState.artwork?.id != artwork.id || currentProject == null ||
                    currentProject.layers.none { it.id == targetLayer.id }
                ) return@launch

                val existingFillLayer = currentProject.layers.firstOrNull { layer ->
                    layer.sourceType == "bucket_fill" &&
                        layer.sourceMetadata["targetLayerId"] == targetLayer.id
                }
                val recolorStrokeIds = withContext(Dispatchers.Default) {
                    BucketFillEngine.findStrokesInRegion(
                        strokes = currentProject.strokes,
                        eligibleLayerIds = currentProject.layers
                            .filter { it.isVisible && !it.isLocked }
                            .mapTo(HashSet()) { it.id },
                        fill = requireNotNull(fillResult)
                    )
                }
                if (existingFillLayer == null && currentProject.layers.size >= 16) {
                    _canvasState.update {
                        if (it.artwork?.id == artwork.id) {
                            it.copy(saveError = "No hay espacio para otra capa de relleno.")
                        } else it
                    }
                    return@launch
                }
                mergedMask = withContext(Dispatchers.Default) {
                    BucketFillEngine.composeFillBitmap(
                        existingPath = existingFillLayer?.rasterImagePath,
                        fill = requireNotNull(fillResult),
                        fillColorArgb = colorArgb
                    )
                }
                val rasterPath = repository.saveBucketFillBitmap(artwork.id, requireNotNull(mergedMask))

                val latestState = _canvasState.value
                val latestProject = latestState.project
                if (latestState.artwork?.id != artwork.id || latestProject == null ||
                    latestProject.layers.none { it.id == targetLayer.id }
                ) return@launch

                val fillLayer = DrawingLayer(
                    id = existingFillLayer?.id ?: UUID.randomUUID().toString(),
                    name = "Relleno",
                    rasterImagePath = rasterPath,
                    sourceType = "bucket_fill",
                    sourceMetadata = mapOf("targetLayerId" to targetLayer.id)
                )
                val updatedLayers = BucketFillEngine.placeFillLayer(
                    layers = latestProject.layers,
                    targetLayerId = targetLayer.id,
                    fillLayer = fillLayer,
                    existingFillId = existingFillLayer?.id
                )

                pushUndoSnapshot(latestProject)
                val updatedStrokes = if (recolorStrokeIds.isEmpty()) {
                    latestProject.strokes
                } else {
                    latestProject.strokes.map { stroke ->
                        if (stroke.id in recolorStrokeIds) stroke.copy(colorArgb = colorArgb) else stroke
                    }
                }
                val updatedProject = latestProject.copy(layers = updatedLayers, strokes = updatedStrokes)
                _canvasState.update {
                    if (it.artwork?.id == artwork.id) {
                        it.copy(
                            project = updatedProject,
                            revision = it.revision + 1,
                            isFillingBucket = false,
                            saveError = null,
                            canUndo = undoStack.isNotEmpty(),
                            canRedo = false
                        )
                    } else it
                }
                BrushStrokeRenderer.evictRasterCache()
                scheduleAutoSave()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                _canvasState.update {
                    if (it.artwork?.id == artwork.id) {
                        it.copy(
                            isFillingBucket = false,
                            saveError = "No se pudo completar el relleno: ${failure.localizedMessage ?: "memoria insuficiente"}"
                        )
                    } else it
                }
            } finally {
                mergedMask?.takeIf { !it.isRecycled }?.recycle()
                _canvasState.update {
                    if (it.artwork?.id == artwork.id && it.isFillingBucket) it.copy(isFillingBucket = false) else it
                }
            }
        }
    }

    fun toggleEraserMode() {
        _canvasState.update { it.copy(isEraserMode = !it.isEraserMode) }
    }

    fun toggleStylusOnlyMode() {
        _canvasState.update { it.copy(stylusOnlyMode = !it.stylusOnlyMode) }
    }

    fun updateGestureSettings(settings: CanvasGestureSettings) {
        PressureCalibration.save(getApplication(), settings.pressureGamma, settings.pressureGain)
        _canvasState.update { it.copy(gestureSettings = settings) }
    }

    fun updateStylusTelemetry(telemetry: StylusTelemetry) {
        if (_stylusTelemetry.value == telemetry) return
        _stylusTelemetry.value = telemetry
    }

    fun refreshMemoryTelemetry() {
        val art = _canvasState.value.artwork ?: return
        val proj = _canvasState.value.project ?: return
        val mem = MemoryBudgetManager.snapshotTelemetry(proj.widthPx, proj.heightPx, art.storageBytes)
        _canvasState.update { it.copy(memoryTelemetry = mem) }
    }

    // Layer operations
    fun selectLayer(layerId: String) {
        _canvasState.update { it.copy(activeLayerId = layerId) }
    }

    fun addLayer() {
        val state = _canvasState.value
        if (state.isFillingBucket) return
        val proj = state.project ?: return
        if (proj.layers.size >= 16) return
        pushUndoSnapshot(proj)
        val newLayer = DrawingLayer(
            id = UUID.randomUUID().toString(),
            name = "Capa ${proj.layers.size + 1}"
        )
        val updated = proj.copy(layers = proj.layers + newLayer)
        _canvasState.update {
            it.copy(project = updated, activeLayerId = newLayer.id, revision = it.revision + 1)
        }
        scheduleAutoSave()
    }

    fun toggleLayerVisibility(layerId: String) {
        val state = _canvasState.value
        if (state.isFillingBucket) return
        val proj = state.project ?: return
        pushUndoSnapshot(proj)
        val updatedLayers = proj.layers.map {
            if (it.id == layerId) it.copy(isVisible = !it.isVisible) else it
        }
        _canvasState.update {
            it.copy(project = proj.copy(layers = updatedLayers), revision = it.revision + 1)
        }
        scheduleAutoSave()
    }

    fun updateLayerOpacity(layerId: String, opacity: Float) {
        val state = _canvasState.value
        if (state.isFillingBucket) return
        val proj = state.project ?: return
        pushUndoSnapshot(proj)
        val updatedLayers = proj.layers.map {
            if (it.id == layerId) it.copy(opacity = opacity.coerceIn(0f, 1f)) else it
        }
        _canvasState.update {
            it.copy(project = proj.copy(layers = updatedLayers), revision = it.revision + 1)
        }
        scheduleAutoSave()
    }

    fun deleteLayer(layerId: String) {
        val state = _canvasState.value
        if (state.isFillingBucket) return
        val proj = state.project ?: return
        if (proj.layers.size <= 1) return
        pushUndoSnapshot(proj)
        val remainingLayers = proj.layers.filterNot { it.id == layerId }
        val remainingStrokes = proj.strokes.filterNot { it.layerId == layerId }
        val nextActive = if (_canvasState.value.activeLayerId == layerId) remainingLayers.last().id else _canvasState.value.activeLayerId
        _canvasState.update {
            it.copy(
                project = proj.copy(layers = remainingLayers, strokes = remainingStrokes),
                activeLayerId = nextActive,
                revision = it.revision + 1
            )
        }
        scheduleAutoSave()
    }

    fun setCanvasBackgroundColor(argb: Int) {
        val state = _canvasState.value
        if (state.isFillingBucket) return
        val proj = state.project ?: return
        pushUndoSnapshot(proj)
        _canvasState.update {
            it.copy(project = proj.copy(backgroundColorArgb = argb), revision = it.revision + 1)
        }
        scheduleAutoSave()
    }

    fun toggleCurrentArtworkCompleted() {
        val art = _canvasState.value.artwork ?: return
        updateArtworkMetadata(
            artworkId = art.id,
            title = art.title,
            isCompleted = !art.isCompleted,
            tags = art.tagsList()
        )
    }

    private fun scheduleAutoSave() {
        val now = SystemClock.elapsedRealtime()
        val dirtySince = autoSaveDirtySinceMs ?: now.also { autoSaveDirtySinceMs = it }
        val delayMs = minOf(700L, (5_000L - (now - dirtySince)).coerceAtLeast(0L))
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(delayMs)
            autoSaveDirtySinceMs = null
            persistCurrentProject(refreshThumbnail = false)
        }
    }

    private fun pushUndoSnapshot(project: CanvasProjectData) {
        if (undoStack.size >= maxUndoDepth) undoStack.removeFirst()
        undoStack.addLast(project)
        redoStack.clear()
    }

    fun saveNow(onSaved: (() -> Unit)? = null) {
        autoSaveJob?.cancel()
        autoSaveDirtySinceMs = null
        viewModelScope.launch {
            val art = _canvasState.value.artwork
            val proj = _canvasState.value.project
            if (art == null || proj == null) {
                onSaved?.invoke()
                return@launch
            }
            persistCurrentProject(refreshThumbnail = true, onJournalSaved = onSaved)
        }
    }

    private suspend fun persistCurrentProject(
        refreshThumbnail: Boolean,
        onJournalSaved: (() -> Unit)? = null
    ) {
        val art = _canvasState.value.artwork ?: return
        val proj = _canvasState.value.project ?: return
        val thumbFile = java.io.File(art.thumbnailPath)
        val thumbMissing = art.thumbnailPath.isBlank() || !thumbFile.exists() || thumbFile.length() == 0L
        val wantThumb = refreshThumbnail || thumbMissing
        try {
            if (onJournalSaved != null) {
                repository.saveProjectAndThumbnail(art.id, proj, null)
                onJournalSaved()
            }
            if (!wantThumb) {
                if (onJournalSaved == null) {
                    repository.saveProjectAndThumbnail(art.id, proj, null)
                }
                clearSaveErrorFor(art.id)
                return
            }
            val thumb = withContext(Dispatchers.Default) {
                BrushStrokeRenderer.renderThumbnail(proj, maxDimension = 320)
            }
            try {
                repository.saveProjectAndThumbnail(art.id, proj, thumb)
                clearSaveErrorFor(art.id)
            } finally {
                if (!thumb.isRecycled) thumb.recycle()
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            _canvasState.update { state ->
                if (state.artwork?.id == art.id) {
                    state.copy(saveError = "No se pudo guardar la obra: ${failure.localizedMessage ?: "error de almacenamiento"}")
                } else state
            }
        }
    }

    private fun clearSaveErrorFor(artworkId: String) {
        _canvasState.update { state ->
            if (state.artwork?.id == artworkId) state.copy(saveError = null) else state
        }
    }

    // High-res Export with Transparency
    fun exportPngToGallery(
        artworkId: String,
        scale: Float,
        transparentBackground: Boolean,
        maxStrokes: Int? = null
    ) {
        viewModelScope.launch {
            _exporting.value = true
            _lastExportResult.value = null
            val (title, project) = resolveTitleAndProject(artworkId)
            val res = if (project != null) {
                PngExporter.exportToGallery(
                    context = getApplication(),
                    title = title,
                    project = project,
                    requestedScale = scale,
                    transparentBackground = transparentBackground,
                    maxStrokes = maxStrokes ?: project.strokes.size
                )
            } else {
                ExportResult(false, errorMessage = "Obra no encontrada")
            }
            _exporting.value = false
            _lastExportResult.value = res
        }
    }

    fun exportPngForShare(
        artworkId: String,
        scale: Float,
        transparentBackground: Boolean,
        onShareReady: (ExportResult) -> Unit
    ) {
        viewModelScope.launch {
            _exporting.value = true
            val (title, project) = resolveTitleAndProject(artworkId)
            val res = if (project != null) {
                PngExporter.exportForShare(
                    context = getApplication(),
                    title = title,
                    project = project,
                    requestedScale = scale,
                    transparentBackground = transparentBackground
                )
            } else {
                ExportResult(false, errorMessage = "Obra no encontrada")
            }
            _exporting.value = false
            _lastExportResult.value = res
            onShareReady(res)
        }
    }

    fun clearExportResult() {
        _lastExportResult.value = null
    }

    // Sony Sketch Deep Import (.sktz / .sketch / .zip / PNG / Folder)
    fun importSketchDocuments(uris: List<Uri>) {
        if (_sketchImportProgress.value.isImporting) return
        viewModelScope.launch {
            SketchImporter.importDocumentUris(
                context = getApplication(),
                repository = repository,
                uris = uris,
                onProgress = { progress -> _sketchImportProgress.value = progress }
            )
        }
    }

    fun importSketchFolder(treeUri: Uri) {
        if (_sketchImportProgress.value.isImporting) return
        viewModelScope.launch {
            SketchImporter.importFolderTree(
                context = getApplication(),
                repository = repository,
                treeUri = treeUri,
                onProgress = { progress -> _sketchImportProgress.value = progress }
            )
        }
    }

    fun clearSketchImportProgress() {
        if (!_sketchImportProgress.value.isImporting) {
            _sketchImportProgress.value = SketchImportProgress()
        }
    }

    // Native Hardware MP4 Timelapse Export
    fun exportTimelapseMp4(
        artworkId: String,
        quality: TimelapseVideoQuality,
        durationSeconds: Int
    ) {
        if (_mp4ExportProgress.value.isExporting) return
        viewModelScope.launch {
            _mp4ExportProgress.value = Mp4ExportProgress(
                isExporting = true,
                progressFraction = 0.02f,
                statusText = "Preparando lienzo y codificador H.264…"
            )
            val (title, project) = resolveTitleAndProject(artworkId)
            if (project == null) {
                _mp4ExportProgress.value = Mp4ExportProgress(
                    isExporting = false,
                    result = com.trazo.engine.Mp4ExportResult(false, errorMessage = "Obra no encontrada")
                )
                return@launch
            }
            val result = TimelapseMp4Exporter.exportToGallery(
                context = getApplication(),
                title = title,
                project = project,
                quality = quality,
                durationSeconds = durationSeconds,
                onProgress = { frac, status ->
                    _mp4ExportProgress.value = Mp4ExportProgress(
                        isExporting = true,
                        progressFraction = frac,
                        statusText = status
                    )
                }
            )
            _mp4ExportProgress.value = Mp4ExportProgress(
                isExporting = false,
                progressFraction = if (result.success) 1f else 0f,
                statusText = if (result.success) "Video MP4 guardado" else "",
                result = result
            )
        }
    }

    fun clearMp4ExportProgress() {
        if (!_mp4ExportProgress.value.isExporting) {
            _mp4ExportProgress.value = Mp4ExportProgress()
        }
    }

    suspend fun loadProjectForViewer(artworkId: String): Pair<ArtworkEntity, CanvasProjectData>? {
        val current = _canvasState.value
        if (current.artwork?.id == artworkId && current.project != null) {
            return current.artwork to current.project
        }
        val entity = repository.getArtwork(artworkId) ?: return null
        val proj = repository.loadProject(entity)
        return entity to proj
    }

    private suspend fun resolveTitleAndProject(artworkId: String): Pair<String, CanvasProjectData?> {
        val current = _canvasState.value
        if (current.artwork?.id == artworkId && current.project != null) {
            return current.artwork.title to current.project
        }
        val entity = repository.getArtwork(artworkId) ?: return "Trazo" to null
        return entity.title to repository.loadProject(entity)
    }
}
