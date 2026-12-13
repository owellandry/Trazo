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
        // Subtle atmospheric drafting-desk glow behind the gallery
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        StudioAccent.copy(alpha = 0.08f),
                        StylusTeal.copy(alpha = 0.03f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.15f, size.height * 0.06f),
                    radius = size.maxDimension * 0.72f
                )
            )
        }

        val isTablet = maxWidth >= 680.dp

        if (isTablet) {
            // Tablet Studio Portfolio: Machined Left Sidebar + Wide Museum Grid
            Row(modifier = Modifier.fillMaxSize()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .width(256.dp)
                        .fillMaxHeight()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF1D1E24), Color(0xFF15161A))
                            )
                        )
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TrazoBrandEmblem(modifier = Modifier.size(32.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text("Trazo Studio", style = MaterialTheme.typography.titleLarge, color = InkPrimary)
                            Text("TABLET PRO", style = MaterialTheme.typography.labelSmall, color = StylusTeal)
                        }
                    }

                    StudioPrimaryGradientButton(
                        text = "Nuevo lienzo",
                        icon = Icons.Default.Add,
                        onClick = { showNewCanvasSheet = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("fab_new_canvas")
                    )

                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = { Text("Buscar obra…", style = MaterialTheme.typography.bodySmall, color = InkMuted) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = InkMuted, modifier = Modifier.size(16.dp)) },
                        singleLine = true,
                        shape = RoundedCornerShape(11.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color(0xFF111216),
                            unfocusedContainerColor = Color(0xFF111216),
                            focusedBorderColor = StudioAccent,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.08f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gallery_search_input")
                    )

                    StudioSectionHeader("Galería")
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        GalleryStatusFilter.entries.forEach { filter ->
                            val active = state.statusFilter == filter && state.selectedTag == null
                            val count = when (filter) {
                                GalleryStatusFilter.ALL -> state.totalCount
                                GalleryStatusFilter.COMPLETED -> state.completedCount
                                GalleryStatusFilter.IN_PROGRESS -> state.totalCount - state.completedCount
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (active) Color(0xFF262831) else Color.Transparent)
                                    .then(
                                        if (active) Modifier.border(
                                            1.dp,
                                            Color.White.copy(alpha = 0.10f),
                                            RoundedCornerShape(10.dp)
                                        ) else Modifier
                                    )
                                    .clickable {
                                        onStatusFilterChange(filter)
                                        if (state.selectedTag != null) onTagClick(null)
                                    }
                                    .testTag("filter_status_${filter.name.lowercase()}")
                                    .padding(horizontal = 10.dp, vertical = 10.dp)
                            ) {
                                if (active) {
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(16.dp)
                                            .clip(CircleShape)
                                            .background(StudioAccent)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                                            color = if (active) InkPrimary else InkSecondary
                                        )
                                    }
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
                        HorizontalDivider(color = Color.White.copy(alpha = 0.07f))
                        StudioSectionHeader("Etiquetas")
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            state.allTags.forEach { tag ->
                                val active = state.selectedTag == tag
                                Surface(
                                    onClick = { onTagClick(tag) },
                                    color = if (active) StudioAccentSoft else Color.Transparent,
                                    shape = RoundedCornerShape(9.dp),
                                    border = BorderStroke(1.dp, if (active) StudioAccent else Color.Transparent),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("filter_tag_$tag")
                                ) {
                                    Text(
                                        text = "#$tag",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (active) StudioAccent else InkSecondary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.weight(1f))
                    HorizontalDivider(color = Color.White.copy(alpha = 0.07f))

                    Surface(
                        onClick = { showImportSketchSheet = true },
                        color = Color(0xFF1E242C),
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, StylusTeal.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gallery_import_sketch_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp)
                        ) {
                            Icon(Icons.Default.FileUpload, contentDescription = null, tint = StylusTeal, modifier = Modifier.size(18.dp))
                            Text("Importar de Sketch", style = MaterialTheme.typography.labelLarge, color = InkPrimary)
                        }
                    }

                    Surface(
                        onClick = onOpenBrushStudio,
                        color = Color(0xFF22242C),
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gallery_brush_studio_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp)
                        ) {
                            Icon(Icons.Default.Brush, contentDescription = null, tint = StudioAccent, modifier = Modifier.size(18.dp))
                            Text("Estudio de Pinceles", style = MaterialTheme.typography.labelLarge, color = InkPrimary)
                        }
                    }
                }

                VerticalDivider(color = Color.White.copy(alpha = 0.07f), thickness = 1.dp)

                // Tablet Portfolio Grid
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 204.dp),
                    contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 36.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .statusBarsPadding()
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
        } else {
            // Compact Phone Portfolio Layout
            Column(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF1D1E24), Color(0xFF16171C))
                            )
                        )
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
                                    text = "STUDIO · S-PEN",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StylusTeal.copy(alpha = 0.85f)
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
                                activeContainer = Color(0xFF282B36),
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
                                    focusedContainerColor = Color(0xFF101114),
                                    unfocusedContainerColor = Color(0xFF101114),
                                    focusedBorderColor = StudioAccent,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.08f)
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
                                color = if (active) Color(0xFF282A33) else Color.Transparent,
                                shape = RoundedCornerShape(9.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (active) Color.White.copy(alpha = 0.14f) else Color.Transparent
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
                                        color = if (active) InkPrimary else InkMuted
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
                                        .background(Color.White.copy(alpha = 0.10f))
                                )
                            }
                            items(state.allTags) { tag ->
                                val active = state.selectedTag == tag
                                Surface(
                                    onClick = { onTagClick(tag) },
                                    color = if (active) StudioAccentSoft else Color(0xFF1F2026),
                                    shape = RoundedCornerShape(9.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (active) StudioAccent else Color.White.copy(alpha = 0.08f)
                                    ),
                                    modifier = Modifier.testTag("filter_tag_$tag")
                                ) {
                                    Text(
                                        text = "#$tag",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (active) StudioAccent else InkSecondary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.07f), thickness = 1.dp)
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
    val shape = RoundedCornerShape(if (compact) 10.dp else 12.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .shadow(
                elevation = if (compact) 6.dp else 10.dp,
                shape = shape,
                ambientColor = StudioAccent.copy(alpha = 0.45f),
                spotColor = StudioAccent.copy(alpha = 0.55f)
            )
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF4BA8FF), Color(0xFF217CE6))
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.35f), Color.White.copy(alpha = 0.05f))
                ),
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(
                horizontal = if (compact) 13.dp else 16.dp,
                vertical = if (compact) 8.5.dp else 12.dp
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(if (compact) 16.dp else 18.dp))
            Text(text, style = MaterialTheme.typography.labelLarge, color = Color.White)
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
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        // Museum-Grade Editorial Hero Card
        val heroShape = RoundedCornerShape(20.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = 16.dp,
                    shape = heroShape,
                    ambientColor = Color.Black.copy(alpha = 0.7f),
                    spotColor = Color.Black.copy(alpha = 0.8f)
                )
                .clip(heroShape)
                .background(
                    Brush.verticalGradient(listOf(Color(0xFF1F2027), Color(0xFF16171C)))
                )
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.04f))
                    ),
                    shape = heroShape
                )
        ) {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_studio_empty_1797142033079),
                        contentDescription = "Estudio de ilustración digital Trazo Studio",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    // Deep cinematic bottom scrim fading seamlessly into card surface
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Black.copy(alpha = 0.25f),
                                        0.5f to Color(0x6616171C),
                                        1.0f to Color(0xFF17181E)
                                    )
                                )
                            )
                    )

                    // Floating S-Pen Live Status Pill (top-left)
                    Surface(
                        color = Color(0xCC121318),
                        shape = RoundedCornerShape(99.dp),
                        border = BorderStroke(1.dp, StylusTeal.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(StylusTeal)
                            )
                            Text(
                                text = "S-PEN READY · 4096 NIVELES",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkPrimary
                            )
                        }
                    }

                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 20.dp, vertical = 14.dp)
                    ) {
                        Text(
                            text = "Comienza tu próxima obra",
                            style = MaterialTheme.typography.headlineSmall,
                            color = InkPrimary
                        )
                        Text(
                            text = "Rotación 360° · Gestos táctiles · Timelapse MP4 · Importador Sony Sketch",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkSecondary
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 18.dp)
                ) {
                    StudioPrimaryGradientButton(
                        text = "Nuevo lienzo",
                        icon = Icons.Default.Add,
                        onClick = onCustomCanvas,
                        modifier = Modifier
                            .weight(1.15f)
                            .testTag("empty_create_canvas_button")
                    )

                    Surface(
                        onClick = onOpenBrushStudio,
                        color = Color(0xFF23252E),
                        contentColor = InkPrimary,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("empty_brushes_button")
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 12.dp)
                        ) {
                            Icon(Icons.Default.Brush, contentDescription = null, tint = StylusTeal, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pinceles", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        // Dedicated Sony Sketch Migration Banner Card
        val importShape = RoundedCornerShape(15.dp)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(importShape)
                .background(Brush.horizontalGradient(listOf(Color(0xFF1A2530), Color(0xFF181A22))))
                .border(1.dp, StylusTeal.copy(alpha = 0.35f), importShape)
                .clickable(onClick = onImportSketch)
                .testTag("empty_import_sketch_card")
                .padding(horizontal = 16.dp, vertical = 13.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(StylusTeal.copy(alpha = 0.16f))
            ) {
                Icon(Icons.Default.FileUpload, contentDescription = null, tint = StylusTeal, modifier = Modifier.size(20.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                Text("Trae tus dibujos desde Sketch", style = MaterialTheme.typography.titleSmall, color = InkPrimary)
                Text(
                    "Importa .sktz, .sketch, respaldos .zip o tu carpeta completa conservando capas",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
            }
        }

        // Quick-Start Proportional Canvas Formats
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StudioSectionHeader("Inicio rápido · Formatos de estudio")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(CanvasPresets.all.take(5)) { preset ->
                    VisualFormatPresetCard(
                        preset = preset,
                        selected = false,
                        onClick = { onQuickPreset(preset) }
                    )
                }
            }
        }

        // Studio Engine Architecture Spec Strip
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            StudioSpecPill(
                icon = Icons.Outlined.Draw,
                title = "S-Pen Nativo",
                subtitle = "Hover · Tilt",
                tint = StylusTeal,
                modifier = Modifier.weight(1f)
            )
            StudioSpecPill(
                icon = Icons.Default.Memory,
                title = "Anti-OOM",
                subtitle = ".trazo.gz ligero",
                tint = StudioAccent,
                modifier = Modifier.weight(1f)
            )
            StudioSpecPill(
                icon = Icons.Default.HighQuality,
                title = "PNG 4K",
                subtitle = "32-bit Alpha",
                tint = StudioGold,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun StudioSpecPill(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .clip(shape)
            .background(Color(0xFF1A1B21))
            .border(1.dp, Color.White.copy(alpha = 0.07f), shape)
            .padding(horizontal = 10.dp, vertical = 10.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(tint.copy(alpha = 0.14f))
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = InkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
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

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("artwork_card_${artwork.id}")
    ) {
        // Museum-Grade Matte Framed Canvas Preview
        val frameShape = RoundedCornerShape(14.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.95f)
                .shadow(
                    elevation = 2.dp,
                    shape = frameShape,
                    ambientColor = Color.Black.copy(alpha = 0.45f),
                    spotColor = Color.Black.copy(alpha = 0.55f)
                )
                .clip(frameShape)
                .background(StudioCanvasBackdrop)
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.04f))
                    ),
                    shape = frameShape
                )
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
                            tint = InkPrimary,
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
                    style = MaterialTheme.typography.titleSmall,
                    color = InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${artwork.widthPx}×${artwork.heightPx} · ${formatCompactBytes(artwork.storageBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted,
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
                    containerColor = Color(0xFF1D1E24)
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
            .background(
                if (selected) {
                    Brush.verticalGradient(listOf(StudioAccentSoft.copy(alpha = 0.85f), Color(0xFF162538)))
                } else {
                    Brush.verticalGradient(listOf(Color(0xFF22232B), Color(0xFF18191F)))
                }
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                brush = if (selected) {
                    Brush.verticalGradient(listOf(StudioAccent, StudioAccent.copy(alpha = 0.5f)))
                } else {
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.03f)))
                },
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
