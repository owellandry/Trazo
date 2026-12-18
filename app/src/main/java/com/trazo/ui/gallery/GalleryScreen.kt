package com.trazo.ui.gallery

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import android.net.Uri
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.trazo.R
import com.trazo.data.db.ArtworkEntity
import com.trazo.data.model.BackgroundChoice
import com.trazo.data.model.CanvasPreset
import com.trazo.data.model.CanvasPresets
import com.trazo.data.storage.SketchImportProgress
import com.trazo.ui.components.StudioSectionHeader
import com.trazo.ui.components.StudioToolIconButton
import com.trazo.ui.components.TrazoBrandEmblem
import com.trazo.ui.theme.InkMuted
import com.trazo.ui.theme.OnStudioAccent
import com.trazo.ui.theme.OnStudioAccentSoft
import com.trazo.ui.theme.InkPrimary
import com.trazo.ui.theme.InkSecondary
import com.trazo.ui.theme.StudioAccent
import com.trazo.ui.theme.StudioAccentSoft
import com.trazo.ui.theme.StudioBorder
import com.trazo.ui.theme.StudioBorderSubtle
import com.trazo.ui.theme.StudioCanvasBackdrop
import com.trazo.ui.theme.StudioError
import com.trazo.ui.theme.StudioGold
import com.trazo.ui.theme.StudioSurface
import com.trazo.ui.theme.StudioSurfaceElevated
import com.trazo.ui.theme.StudioSurfaceHigh
import com.trazo.ui.theme.StudioVoid
import com.trazo.ui.theme.StylusTeal
import com.trazo.viewmodel.GalleryStatusFilter
import com.trazo.viewmodel.GalleryUiState
import java.io.File
import java.util.Locale

@Composable
fun GalleryScreen(
    state: GalleryUiState,
    sketchImportProgress: SketchImportProgress,
    onSearchChange: (String) -> Unit,
    onStatusFilterChange: (GalleryStatusFilter) -> Unit,
    onTagClick: (String?) -> Unit,
    onOpenArtwork: (String) -> Unit,
    onOpenTimelapse: (String) -> Unit,
    onOpenExport: (ArtworkEntity) -> Unit,
    onOpenBrushStudio: () -> Unit,
    onImportSketchDocuments: (List<Uri>) -> Unit,
    onImportSketchFolder: (Uri) -> Unit,
    onClearSketchImport: () -> Unit,
    onCreateArtwork: (title: String, widthPx: Int, heightPx: Int, bgArgb: Int, tags: List<String>) -> Unit,
    onUpdateMetadata: (artworkId: String, title: String, isCompleted: Boolean, tags: List<String>) -> Unit,
    onDuplicateArtwork: (String) -> Unit,
    onDeleteArtwork: (String) -> Unit
) {
    var showNewCanvasSheet by remember { mutableStateOf(false) }
    var showImportSketchSheet by remember { mutableStateOf(false) }
    var editingMetadataArtwork by remember { mutableStateOf<ArtworkEntity?>(null) }
    var searchExpanded by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioVoid)
    ) {
        val isTablet = maxWidth >= 680.dp

        if (isTablet) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
            Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 32.dp, end = 28.dp, top = 18.dp, bottom = 14.dp)
                ) {
                    TrazoBrandEmblem(modifier = Modifier.size(42.dp))
                    Column(
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                        modifier = Modifier.padding(start = 14.dp)
                    ) {
                        Text("Tu estudio", style = MaterialTheme.typography.headlineMedium, color = InkPrimary)
                        Text(
                            "${state.totalCount} ${if (state.totalCount == 1) "obra" else "obras"} · Todo tu trabajo en un solo lugar",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkSecondary
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = { Text("Buscar obras", color = InkMuted) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = InkMuted, modifier = Modifier.size(19.dp)) },
                        singleLine = true,
                        shape = RoundedCornerShape(13.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = StudioSurface,
                            unfocusedContainerColor = StudioSurface,
                            focusedBorderColor = StudioAccent,
                            unfocusedBorderColor = StudioBorder
                        ),
                        modifier = Modifier
                            .width(250.dp)
                            .testTag("gallery_search_input")
                    )
                    TextButton(
                        onClick = { showImportSketchSheet = true },
                        modifier = Modifier.padding(start = 8.dp).testTag("gallery_import_sketch_button")
                    ) {
                        Text("Importar", color = InkSecondary)
                    }
                    TextButton(
                        onClick = onOpenBrushStudio,
                        modifier = Modifier.testTag("gallery_brush_studio_button")
                    ) {
                        Text("Pinceles", color = InkSecondary)
                    }
                    StudioPrimaryGradientButton(
                        text = "Nuevo lienzo",
                        icon = Icons.Default.Add,
                        compact = true,
                        onClick = { showNewCanvasSheet = true },
                        modifier = Modifier.testTag("fab_new_canvas")
                    )
                }

                LazyRow(
                    contentPadding = PaddingValues(start = 32.dp, end = 28.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(GalleryStatusFilter.entries) { filter ->
                        val active = state.statusFilter == filter && state.selectedTag == null
                        val count = when (filter) {
                            GalleryStatusFilter.ALL -> state.totalCount
                            GalleryStatusFilter.COMPLETED -> state.completedCount
                            GalleryStatusFilter.IN_PROGRESS -> state.totalCount - state.completedCount
                        }
                        Surface(
                            onClick = {
                                onStatusFilterChange(filter)
                                if (state.selectedTag != null) onTagClick(null)
                            },
                            color = if (active) StudioAccentSoft else StudioSurface,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (active) StudioAccent.copy(alpha = 0.55f) else StudioBorderSubtle),
                            modifier = Modifier.testTag("filter_status_${filter.name.lowercase()}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(filter.label, style = MaterialTheme.typography.labelLarge, color = if (active) OnStudioAccentSoft else InkSecondary)
                                Text("$count", style = MaterialTheme.typography.labelSmall, color = if (active) StudioAccent else InkMuted)
                            }
                        }
                    }
                    if (state.allTags.isNotEmpty()) {
                        item {
                            Box(
                                modifier = Modifier.padding(horizontal = 4.dp).width(1.dp).height(22.dp)
                                    .background(StudioBorder)
                            )
                        }
                        items(state.allTags) { tag ->
                            val active = state.selectedTag == tag
                            Surface(
                                onClick = { onTagClick(tag) },
                                color = if (active) StudioAccentSoft else StudioSurface,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, if (active) StudioAccent.copy(alpha = 0.55f) else StudioBorderSubtle),
                                modifier = Modifier.testTag("filter_tag_$tag")
                            ) {
                                Text(
                                    text = "#$tag",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) OnStudioAccentSoft else InkSecondary,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = StudioBorderSubtle)

                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 250.dp),
                    contentPadding = PaddingValues(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 36.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalArrangement = Arrangement.spacedBy(26.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    if (state.artworks.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            StudioEmptyPortfolio(
                                onQuickPreset = { preset ->
                                    onCreateArtwork(preset.title, preset.widthPx, preset.heightPx, BackgroundChoice.TRANSPARENT.argb, listOf("Boceto"))
                                },
                                onCustomCanvas = { showNewCanvasSheet = true },
                                onOpenBrushStudio = onOpenBrushStudio,
                                onImportSketch = { showImportSketchSheet = true }
                            )
                        }
                    } else if (state.filteredArtworks.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            EmptyFilterNotice {
                                onSearchChange("")
                                onStatusFilterChange(GalleryStatusFilter.ALL)
                                onTagClick(null)
                            }
                        }
                    } else {
                        items(state.filteredArtworks, key = { it.id }) { artwork ->
                            PortfolioArtworkItem(
                                artwork = artwork,
                                onOpen = { onOpenArtwork(artwork.id) },
                                onTimelapse = { onOpenTimelapse(artwork.id) },
                                onExport = { onOpenExport(artwork) },
                                onEditMetadata = { editingMetadataArtwork = artwork },
                                onDuplicate = { onDuplicateArtwork(artwork.id) },
                                onDelete = { onDeleteArtwork(artwork.id) }
                            )
                        }
                    }
                }
            }
        } else {
            // Compact Phone Portfolio Layout
            Column(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(StudioSurface)
                        .statusBarsPadding()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp)
                            .padding(horizontal = 16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TrazoBrandEmblem(modifier = Modifier.size(30.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                                Text("Trazo", style = MaterialTheme.typography.titleLarge, color = InkPrimary)
                                Text(
                                    "${state.totalCount} ${if (state.totalCount == 1) "obra" else "obras"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkMuted
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StudioToolIconButton(
                                icon = if (searchExpanded) Icons.Default.Close else Icons.Default.Search,
                                contentDescription = "Buscar obra",
                                active = searchExpanded || state.searchQuery.isNotEmpty(),
                                activeContainer = StudioAccentSoft,
                                activeTint = StudioAccent,
                                size = 38.dp,
                                iconSize = 19.dp,
                                modifier = Modifier.testTag("gallery_search_toggle")
                            ) {
                                searchExpanded = !searchExpanded
                                if (!searchExpanded && state.searchQuery.isNotEmpty()) onSearchChange("")
                            }

                            StudioToolIconButton(
                                icon = Icons.Default.FileUpload,
                                contentDescription = "Importar desde Sketch",
                                inactiveTint = StylusTeal,
                                size = 38.dp,
                                iconSize = 19.dp,
                                modifier = Modifier.testTag("gallery_import_sketch_button"),
                                onClick = { showImportSketchSheet = true }
                            )

                            StudioToolIconButton(
                                icon = Icons.Default.Brush,
                                contentDescription = stringResource(R.string.gallery_brushes_button),
                                size = 38.dp,
                                iconSize = 19.dp,
                                modifier = Modifier.testTag("gallery_brush_studio_button"),
                                onClick = onOpenBrushStudio
                            )

                            StudioPrimaryGradientButton(
                                text = "Nuevo",
                                icon = Icons.Default.Add,
                                compact = true,
                                onClick = { showNewCanvasSheet = true },
                                modifier = Modifier.testTag("fab_new_canvas")
                            )
                        }
                    }

                    AnimatedVisibility(visible = searchExpanded) {
                        Box(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                            OutlinedTextField(
                                value = state.searchQuery,
                                onValueChange = onSearchChange,
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.gallery_search_placeholder),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = InkMuted
                                    )
                                },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = InkMuted, modifier = Modifier.size(18.dp)) },
                                trailingIcon = {
                                    if (state.searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { onSearchChange("") }) {
                                            Icon(Icons.Default.Close, contentDescription = "Limpiar", tint = InkSecondary, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = StudioSurface,
                                    unfocusedContainerColor = StudioSurface,
                                    focusedBorderColor = StudioAccent,
                                    unfocusedBorderColor = StudioBorder
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("gallery_search_input")
                            )
                        }
                    }

                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    ) {
                        items(GalleryStatusFilter.entries) { filter ->
                            val active = state.statusFilter == filter && state.selectedTag == null
                            val count = when (filter) {
                                GalleryStatusFilter.ALL -> state.totalCount
                                GalleryStatusFilter.COMPLETED -> state.completedCount
                                GalleryStatusFilter.IN_PROGRESS -> state.totalCount - state.completedCount
                            }
                            Surface(
                                onClick = {
                                    onStatusFilterChange(filter)
                                    if (state.selectedTag != null) onTagClick(null)
                                },
                                color = if (active) StudioAccentSoft else StudioSurface,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (active) StudioAccent.copy(alpha = 0.55f) else StudioBorderSubtle
                                ),
                                modifier = Modifier.testTag("filter_status_${filter.name.lowercase()}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.5.dp)
                                ) {
                                    if (filter == GalleryStatusFilter.COMPLETED) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(StudioGold)
                                        )
                                    }
                                    Text(
                                        filter.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (active) OnStudioAccentSoft else InkSecondary
                                    )
                                    if (count > 0) {
                                        Text(
                                            "$count",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (active) StudioAccent else InkMuted
                                        )
                                    }
                                }
                            }
                        }

                        if (state.allTags.isNotEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .padding(vertical = 6.dp)
                                        .width(1.dp)
                                        .height(18.dp)
                                .background(StudioBorder)
                                )
                            }
                            items(state.allTags) { tag ->
                                val active = state.selectedTag == tag
                                Surface(
                                    onClick = { onTagClick(tag) },
                                    color = if (active) StudioAccentSoft else StudioSurface,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (active) StudioAccent.copy(alpha = 0.55f) else StudioBorderSubtle
                                    ),
                                    modifier = Modifier.testTag("filter_tag_$tag")
                                ) {
                                    Text(
                                        text = "#$tag",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (active) OnStudioAccentSoft else InkSecondary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = StudioBorderSubtle, thickness = 1.dp)
                }

                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 168.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 36.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                ) {
                    if (state.artworks.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            StudioEmptyPortfolio(
                                onQuickPreset = { preset ->
                                    onCreateArtwork(preset.title, preset.widthPx, preset.heightPx, BackgroundChoice.TRANSPARENT.argb, listOf("Boceto"))
                                },
                                onCustomCanvas = { showNewCanvasSheet = true },
                                onOpenBrushStudio = onOpenBrushStudio,
                                onImportSketch = { showImportSketchSheet = true }
                            )
                        }
                    } else if (state.filteredArtworks.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            EmptyFilterNotice {
                                onSearchChange("")
                                onStatusFilterChange(GalleryStatusFilter.ALL)
                                onTagClick(null)
                            }
                        }
                    } else {
                        items(state.filteredArtworks, key = { it.id }) { artwork ->
                            PortfolioArtworkItem(
                                artwork = artwork,
                                onOpen = { onOpenArtwork(artwork.id) },
                                onTimelapse = { onOpenTimelapse(artwork.id) },
                                onExport = { onOpenExport(artwork) },
                                onEditMetadata = { editingMetadataArtwork = artwork },
                                onDuplicate = { onDuplicateArtwork(artwork.id) },
                                onDelete = { onDeleteArtwork(artwork.id) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNewCanvasSheet) {
        NewCanvasModalSheet(
            existingTags = state.allTags,
            onDismiss = { showNewCanvasSheet = false },
            onCreate = { title, w, h, bgArgb, tags ->
                showNewCanvasSheet = false
                onCreateArtwork(title, w, h, bgArgb, tags)
            }
        )
    }

    if (showImportSketchSheet) {
        ImportSketchModalSheet(
            progress = sketchImportProgress,
            onImportDocuments = onImportSketchDocuments,
            onImportFolderTree = onImportSketchFolder,
            onDismiss = {
                showImportSketchSheet = false
                onClearSketchImport()
            }
        )
    }

    editingMetadataArtwork?.let { target ->
        EditArtworkMetadataDialog(
            artwork = target,
            existingTags = state.allTags,
            onDismiss = { editingMetadataArtwork = null },
            onSave = { title, isCompleted, tags ->
                onUpdateMetadata(target.id, title, isCompleted, tags)
                editingMetadataArtwork = null
            }
        )
    }
}

@Composable
fun StudioPrimaryGradientButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(if (compact) 8.dp else 10.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(shape)
            .background(StudioAccent)
            .clickable(onClick = onClick)
            .padding(
                horizontal = if (compact) 13.dp else 16.dp,
                vertical = if (compact) 8.5.dp else 12.dp
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = OnStudioAccent, modifier = Modifier.size(if (compact) 16.dp else 18.dp))
            Text(text, style = MaterialTheme.typography.labelLarge, color = OnStudioAccent)
        }
    }
}

@Composable
private fun EmptyFilterNotice(onReset: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 56.dp)
    ) {
        Icon(Icons.Outlined.Draw, contentDescription = null, tint = InkMuted, modifier = Modifier.size(34.dp))
        Text(stringResource(R.string.gallery_no_matches), style = MaterialTheme.typography.titleMedium, color = InkSecondary)
        TextButton(onClick = onReset) {
            Text("Ver toda la galería", color = StudioAccent)
        }
    }
}

@Composable
private fun StudioEmptyPortfolio(
    onQuickPreset: (CanvasPreset) -> Unit,
    onCustomCanvas: () -> Unit,
    onOpenBrushStudio: () -> Unit,
    onImportSketch: () -> Unit
) {
    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
    ) {
        Surface(
            color = StudioSurface,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, StudioBorderSubtle),
            modifier = Modifier.fillMaxWidth().widthIn(max = 1040.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 26.dp)
            ) {
                TrazoBrandEmblem(modifier = Modifier.size(48.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Empieza tu primera obra", style = MaterialTheme.typography.headlineMedium, color = InkPrimary)
                    Text(
                        "Crea un lienzo nuevo o importa tu trabajo de Sony Sketch.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = InkSecondary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    StudioPrimaryGradientButton(
                        text = "Nuevo lienzo",
                        icon = Icons.Default.Add,
                        onClick = onCustomCanvas,
                        modifier = Modifier.testTag("empty_create_canvas_button")
                    )
                    TextButton(onClick = onImportSketch, modifier = Modifier.testTag("empty_import_sketch_card")) {
                        Text("Importar", color = InkSecondary)
                    }
                    TextButton(onClick = onOpenBrushStudio, modifier = Modifier.testTag("empty_brushes_button")) {
                        Text("Explorar pinceles", color = InkSecondary)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                    Text("Formatos para empezar", style = MaterialTheme.typography.labelLarge, color = InkSecondary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        items(CanvasPresets.all.take(6)) { preset ->
                            Surface(
                                onClick = { onQuickPreset(preset) },
                                color = StudioSurfaceElevated,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, StudioBorderSubtle),
                                modifier = Modifier.width(170.dp).testTag("empty_preset_${preset.id}")
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp)
                                ) {
                                    Text(preset.title, style = MaterialTheme.typography.labelLarge, color = InkPrimary)
                                    Text(
                                        "${preset.widthPx} × ${preset.heightPx}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = InkSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PortfolioArtworkItem(
    artwork: ArtworkEntity,
    onOpen: () -> Unit,
    onTimelapse: () -> Unit,
    onExport: () -> Unit,
    onEditMetadata: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val thumbFile = remember(artwork.thumbnailPath, artwork.updatedAt) {
        if (artwork.thumbnailPath.isNotBlank()) File(artwork.thumbnailPath) else null
    }
    val hasThumb = thumbFile != null && thumbFile.exists() && thumbFile.length() > 0L

    Surface(
        color = StudioSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, StudioBorderSubtle),
        modifier = Modifier.fillMaxWidth().testTag("artwork_card_${artwork.id}")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().padding(10.dp)
        ) {
        // Museum-Grade Matte Framed Canvas Preview
        val frameShape = RoundedCornerShape(14.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.95f)
                .clip(frameShape)
                .background(StudioCanvasBackdrop)
                .border(1.dp, StudioBorder, frameShape)
                .clickable(onClick = onOpen)
        ) {
            val isTransparent = ((artwork.backgroundColorArgb ushr 24) and 0xFF) == 0
            if (isTransparent) {
                AlphaCheckerboard(modifier = Modifier.fillMaxSize())
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(artwork.backgroundColorArgb))
                )
            }

            if (hasThumb) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(thumbFile)
                        .size(512, 512)
                        .precision(Precision.INEXACT)
                        .memoryCacheKey("${artwork.id}_${artwork.updatedAt}")
                        .crossfade(false)
                        .build(),
                    contentDescription = artwork.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        Icons.Outlined.Draw,
                        contentDescription = null,
                        tint = if (isTransparent) InkMuted else Color(0xFF7B8090),
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            // Subtle bottom edge scrim so floating play pill always reads cleanly
            if (artwork.strokeCount > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.42f))
                            )
                        )
                )
            }

            // Machined Completed Badge (top-left)
            if (artwork.isCompleted) {
                Surface(
                    color = Color(0xD914151A),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, StudioGold.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(StudioGold)
                        )
                        Text("Terminado", style = MaterialTheme.typography.labelSmall, color = StudioGold)
                    }
                }
            }

            // Floating Frosted Timelapse Play Pill (bottom-right)
            if (artwork.strokeCount > 0) {
                Surface(
                    onClick = onTimelapse,
                    color = Color(0xD916181F),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = stringResource(R.string.cd_timelapse),
                        tint = Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }

        // Ultra-Clean Procreate-Style Metadata Caption
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = artwork.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${artwork.widthPx}×${artwork.heightPx} · ${formatCompactBytes(artwork.storageBytes)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = InkSecondary,
                    maxLines = 1
                )
                val tags = artwork.tagsList()
                if (tags.isNotEmpty()) {
                    Text(
                        text = tags.take(2).joinToString("  ") { "#$it" },
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioAccent.copy(alpha = 0.92f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        Icons.Default.MoreHoriz,
                        contentDescription = "Opciones de obra",
                        tint = InkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = StudioSurface
                ) {
                    DropdownMenuItem(
                        text = { Text("Etiquetas y estado") },
                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = InkPrimary) },
                        onClick = {
                            menuExpanded = false
                            onEditMetadata()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Ver Timelapse") },
                        leadingIcon = { Icon(Icons.Default.PlayCircle, contentDescription = null, tint = StylusTeal) },
                        onClick = {
                            menuExpanded = false
                            onTimelapse()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Exportar PNG HD") },
                        leadingIcon = { Icon(Icons.Default.Download, contentDescription = null, tint = StudioAccent) },
                        onClick = {
                            menuExpanded = false
                            onExport()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Duplicar") },
                        leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null, tint = InkSecondary) },
                        onClick = {
                            menuExpanded = false
                            onDuplicate()
                        }
                    )
                    HorizontalDivider(color = StudioBorderSubtle)
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_delete), color = StudioError) },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = StudioError) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
    }
}

@Composable
fun VisualFormatPresetCard(
    preset: CanvasPreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .width(124.dp)
            .clip(shape)
            .background(if (selected) StudioAccentSoft else StudioSurfaceElevated)
            .border(
                width = 1.dp,
                color = if (selected) StudioAccent else StudioBorder,
                shape = shape
            )
            .clickable(onClick = onClick)
            .testTag("preset_${preset.id}")
            .padding(horizontal = 10.dp, vertical = 12.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            // Proportional miniature canvas sheet with drafting crosshair guide
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(46.dp)
            ) {
                val ratio = preset.widthPx.toFloat() / preset.heightPx.toFloat()
                val boxW = if (ratio >= 1f) 40.dp else (40f * ratio).coerceAtLeast(20f).dp
                val boxH = if (ratio <= 1f) 40.dp else (40f / ratio).coerceAtLeast(20f).dp
                Box(
                    modifier = Modifier
                        .size(width = boxW, height = boxH)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (selected) StudioAccent.copy(alpha = 0.22f) else Color(0xFF121318))
                        .border(
                            width = 1.2.dp,
                            color = if (selected) StudioAccent else InkMuted.copy(alpha = 0.75f),
                            shape = RoundedCornerShape(4.dp)
                        )
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val lineColor = if (selected) StudioAccent.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.12f)
                        drawLine(
                            color = lineColor,
                            start = Offset(size.width / 2f, 2.dp.toPx()),
                            end = Offset(size.width / 2f, size.height - 2.dp.toPx()),
                            strokeWidth = 0.7.dp.toPx()
                        )
                        drawLine(
                            color = lineColor,
                            start = Offset(2.dp.toPx(), size.height / 2f),
                            end = Offset(size.width - 2.dp.toPx(), size.height / 2f),
                            strokeWidth = 0.7.dp.toPx()
                        )
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = preset.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${preset.widthPx}×${preset.heightPx}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) StudioAccent else InkMuted
                )
            }
        }
    }
}

@Composable
fun AlphaCheckerboard(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cell = 10.dp.toPx()
        val cols = (size.width / cell).toInt() + 1
        val rows = (size.height / cell).toInt() + 1
        val light = Color(0xFF232328)
        val dark = Color(0xFF18181C)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                drawRect(
                    color = if ((r + c) % 2 == 0) light else dark,
                    topLeft = Offset(c * cell, r * cell),
                    size = Size(cell, cell)
                )
            }
        }
    }
}

fun formatCompactBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    return String.format(Locale.US, "%.2f MB", kb / 1024.0)
}
