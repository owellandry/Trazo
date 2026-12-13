package com.example.ui.timelapse

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.ArtworkEntity
import com.example.data.model.CanvasProjectData
import com.example.engine.BrushStrokeRenderer
import com.example.engine.ExportResult
import com.example.engine.Mp4ExportProgress
import com.example.engine.TimelapseVideoQuality
import com.example.ui.components.StudioGlassPanel
import com.example.ui.components.StudioSectionHeader
import com.example.ui.components.StudioSlimSlider
import com.example.ui.components.StudioToolIconButton
import com.example.ui.gallery.AlphaCheckerboard
import com.example.ui.gallery.StudioPrimaryGradientButton
import com.example.ui.gallery.formatCompactBytes
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.StudioAccent
import com.example.ui.theme.StudioAccentSoft
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCanvasBackdrop
import com.example.ui.theme.StudioErrorContainer
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StylusTeal
import com.example.ui.theme.StylusTealContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

@Composable
fun TimelapseScreen(
    artworkId: String,
    loadProject: suspend (String) -> Pair<ArtworkEntity, CanvasProjectData>?,
    exportResult: ExportResult?,
    mp4Progress: Mp4ExportProgress,
    onExportFramePng: (artworkId: String, maxStrokes: Int, transparentBackground: Boolean) -> Unit,
    onExportMp4: (artworkId: String, quality: TimelapseVideoQuality, durationSeconds: Int) -> Unit,
    onClearExportResult: () -> Unit,
    onClearMp4Progress: () -> Unit,
    onBack: () -> Unit
) {
    var artwork by remember { mutableStateOf<ArtworkEntity?>(null) }
    var project by remember { mutableStateOf<CanvasProjectData?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var showMp4ExportSheet by remember { mutableStateOf(false) }

    var isPlaying by remember { mutableStateOf(true) }
    var speedMultiplier by remember { mutableFloatStateOf(2f) }
    var forceTransparent by remember { mutableStateOf(false) }
    var cursor by remember { mutableFloatStateOf(0f) }

    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    val totalUnits = remember(project) {
        val p = project ?: return@remember 0
        if (p.strokes.isNotEmpty()) p.strokes.size else p.layers.count { !it.rasterImagePath.isNullOrBlank() && it.isVisible }
    }
    val isLayerRevealMode = remember(project) {
        val p = project ?: return@remember false
        p.strokes.isEmpty() && p.hasRasterLayers
    }

    LaunchedEffect(artworkId) {
        isLoading = true
        val loaded = loadProject(artworkId)
        artwork = loaded?.first
        project = loaded?.second
        forceTransparent = loaded?.second?.isTransparentBackground == true
        cursor = 0f
        val hasContent = loaded?.second?.let { it.strokes.isNotEmpty() || it.hasRasterLayers } == true
        isPlaying = hasContent
        isLoading = false
    }

    LaunchedEffect(exportResult) {
        exportResult?.let { res ->
            val msg = if (res.success) {
                "Fotograma PNG guardado (${res.outputWidth}×${res.outputHeight})"
            } else {
                res.errorMessage ?: "Error al guardar fotograma"
            }
            snackbarHostState.showSnackbar(msg)
            onClearExportResult()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            previewBitmap?.let { if (!it.isRecycled) it.recycle() }
            previewBitmap = null
        }
    }

    LaunchedEffect(isPlaying, speedMultiplier, project, totalUnits) {
        val total = totalUnits.toFloat()
        if (total <= 0f || !isPlaying) return@LaunchedEffect

        if (cursor >= total) cursor = 0f

        val frameDelayMs = 33L
        while (isPlaying && cursor < total) {
            val baseStep = if (isLayerRevealMode) 0.03f else 0.14f
            val step = (baseStep * speedMultiplier).coerceAtMost(max(0.15f, total * 0.08f))
            cursor = (cursor + step).coerceAtMost(total)
            delay(frameDelayMs)
        }
        if (cursor >= total) isPlaying = false
    }

    LaunchedEffect(project, cursor, forceTransparent) {
        val proj = project ?: return@LaunchedEffect
        val rendered = withContext(Dispatchers.Default) {
            val longest = max(proj.widthPx, proj.heightPx).coerceAtLeast(1)
            val scale = (960f / longest.toFloat()).coerceAtMost(1f)
            val w = max(1, (proj.widthPx * scale).toInt())
            val h = max(1, (proj.heightPx * scale).toInt())
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)

            if (isLayerRevealMode) {
                val visibleLayers = ceil(cursor.toDouble()).toInt().coerceIn(0, proj.layers.size)
                BrushStrokeRenderer.renderProject(
                    targetCanvas = canvas,
                    project = proj,
                    scale = scale,
                    maxStrokes = 0,
                    forceTransparentBackground = forceTransparent,
                    maxVisibleRasterLayers = visibleLayers
                )
            } else {
                val fullCount = ceil(cursor.toDouble()).toInt().coerceIn(0, proj.strokes.size)
                val frac = if (fullCount == 0) 0f else {
                    val remainder = cursor - floor(cursor)
                    if (remainder <= 0.001f) 1f else remainder
                }
                BrushStrokeRenderer.renderProject(
                    targetCanvas = canvas,
                    project = proj,
                    scale = scale,
                    maxStrokes = fullCount,
                    lastStrokePointFraction = frac,
                    forceTransparentBackground = forceTransparent
                )
            }
            bmp
        }
        val old = previewBitmap
        previewBitmap = rendered
        if (old != null && old != rendered && !old.isRecycled) old.recycle()
    }

    Scaffold(
        containerColor = StudioCanvasBackdrop,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { _ ->
        Box(modifier = Modifier.fillMaxSize()) {
            // Subtle cinema stage radial spotlight backdrop
            ComposeCanvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF22242E),
                            StudioCanvasBackdrop,
                            Color(0xFF0A0A0D)
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.45f),
                        radius = size.maxDimension * 0.65f
                    )
                )
            }

            Column(modifier = Modifier.fillMaxSize()) {
                // Machined Cinema Top Header
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(listOf(Color(0xFF1D1E24), Color(0xFF16171C)))
                        )
                        .statusBarsPadding()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .padding(horizontal = 12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            StudioToolIconButton(
                                icon = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Volver",
                                inactiveTint = InkPrimary,
                                size = 38.dp,
                                iconSize = 20.dp,
                                modifier = Modifier.testTag("timelapse_back"),
                                onClick = onBack
                            )
                            Column {
                                Text("Timelapse", style = MaterialTheme.typography.titleMedium, color = InkPrimary)
                                Text(artwork?.title ?: "", style = MaterialTheme.typography.labelSmall, color = InkMuted)
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StudioToolIconButton(
                                icon = Icons.Default.GridOn,
                                contentDescription = "Fondo transparente",
                                active = forceTransparent,
                                activeContainer = StylusTeal.copy(alpha = 0.24f),
                                activeTint = StylusTeal,
                                size = 36.dp,
                                iconSize = 18.dp,
                                modifier = Modifier.testTag("timelapse_alpha_toggle"),
                                onClick = { forceTransparent = !forceTransparent }
                            )
                            StudioToolIconButton(
                                icon = Icons.Default.CameraAlt,
                                contentDescription = stringResource(R.string.timelapse_save_frame),
                                enabled = totalUnits > 0,
                                inactiveTint = InkSecondary,
                                size = 36.dp,
                                iconSize = 18.dp,
                                modifier = Modifier.testTag("timelapse_save_frame"),
                                onClick = {
                                    val currentCount = ceil(cursor.toDouble()).toInt().coerceAtLeast(1)
                                    onExportFramePng(artworkId, currentCount, forceTransparent)
                                }
                            )
                            StudioPrimaryGradientButton(
                                text = "MP4",
                                icon = Icons.Default.Movie,
                                compact = true,
                                onClick = {
                                    if (totalUnits > 0) {
                                        isPlaying = false
                                        onClearMp4Progress()
                                        showMp4ExportSheet = true
                                    }
                                },
                                modifier = Modifier.testTag("timelapse_export_mp4_button")
                            )
                        }
                    }
                    HorizontalDivider(color = Color.White.copy(alpha = 0.07f))
                }

                val proj = project
                if (isLoading || proj == null) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        CircularProgressIndicator(color = StudioAccent)
                    }
                    return@Scaffold
                }

                // Cinema Stage Artwork Frame
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(20.dp)
                ) {
                    if (totalUnits == 0) {
                        Text(
                            text = stringResource(R.string.timelapse_empty),
                            style = MaterialTheme.typography.bodyLarge,
                            color = InkMuted
                        )
                    } else {
                        val aspect = (proj.widthPx.toFloat() / proj.heightPx.toFloat()).coerceIn(0.45f, 2.2f)
                        val stageShape = RoundedCornerShape(14.dp)
                        Box(
                            modifier = Modifier
                                .aspectRatio(aspect)
                                .shadow(
                                    elevation = 20.dp,
                                    shape = stageShape,
                                    ambientColor = Color.Black.copy(alpha = 0.8f),
                                    spotColor = Color.Black.copy(alpha = 0.85f)
                                )
                                .clip(stageShape)
                                .background(StudioCanvasBackdrop)
                                .border(
                                    width = 1.dp,
                                    brush = Brush.verticalGradient(
                                        listOf(Color.White.copy(alpha = 0.18f), Color.White.copy(alpha = 0.04f))
                                    ),
                                    shape = stageShape
                                )
                        ) {
                            AlphaCheckerboard(modifier = Modifier.fillMaxSize())
                            previewBitmap?.let { bmp ->
                                if (!bmp.isRecycled) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Reproducción timelapse del dibujo",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }
                }

                // Machined Frosted Glass Cinema Playback Deck
                StudioGlassPanel(
                    cornerRadius = 18.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp)
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        val shown = ceil(cursor.toDouble()).toInt().coerceIn(0, totalUnits)
                        val pct = if (totalUnits > 0) ((cursor / totalUnits) * 100f).toInt().coerceIn(0, 100) else 0

                        StudioSlimSlider(
                            label = if (isLayerRevealMode) "Capa $shown / $totalUnits" else "Trazo $shown / $totalUnits",
                            valueText = "$pct%",
                            value = cursor,
                            valueRange = 0f..max(1f, totalUnits.toFloat()),
                            accentColor = StudioAccent,
                            onValueChange = {
                                isPlaying = false
                                cursor = it
                            },
                            modifier = Modifier.testTag("timelapse_scrubber")
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                StudioToolIconButton(
                                    icon = Icons.Default.Replay,
                                    contentDescription = "Reiniciar",
                                    enabled = totalUnits > 0,
                                    size = 38.dp,
                                    iconSize = 20.dp,
                                    modifier = Modifier.testTag("timelapse_restart"),
                                    onClick = {
                                        cursor = 0f
                                        isPlaying = true
                                    }
                                )

                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(46.dp)
                                        .shadow(
                                            elevation = 10.dp,
                                            shape = CircleShape,
                                            ambientColor = StudioAccent.copy(alpha = 0.5f),
                                            spotColor = StudioAccent.copy(alpha = 0.6f)
                                        )
                                        .clip(CircleShape)
                                        .background(
                                            Brush.verticalGradient(listOf(Color(0xFF4BA8FF), Color(0xFF217CE6)))
                                        )
                                        .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                        .clickable {
                                            if (cursor >= totalUnits) cursor = 0f
                                            isPlaying = !isPlaying
                                        }
                                        .testTag("timelapse_play_pause")
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = if (isPlaying) "Pausar" else "Reproducir",
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(1f, 2f, 4f, 8f).forEach { spd ->
                                    val active = speedMultiplier == spd
                                    Surface(
                                        onClick = { speedMultiplier = spd },
                                        color = if (active) StudioAccentSoft else StudioSurfaceElevated,
                                        shape = RoundedCornerShape(9.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (active) StudioAccent else Color.White.copy(alpha = 0.08f)
                                        )
                                    ) {
                                        Text(
                                            text = "${spd.toInt()}×",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (active) Color.White else InkSecondary,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.5.dp)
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

    if (showMp4ExportSheet) {
        ExportTimelapseMp4Sheet(
            artworkTitle = artwork?.title ?: "Obra",
            progress = mp4Progress,
            onStartExport = { quality, durationSec ->
                onExportMp4(artworkId, quality, durationSec)
            },
            onDismiss = {
                if (!mp4Progress.isExporting) {
                    showMp4ExportSheet = false
                    onClearMp4Progress()
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportTimelapseMp4Sheet(
    artworkTitle: String,
    progress: Mp4ExportProgress,
    onStartExport: (TimelapseVideoQuality, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedQuality by remember { mutableStateOf(TimelapseVideoQuality.HD_720P) }
    var selectedDurationSec by remember { mutableIntStateOf(15) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = StudioSurface
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 28.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                    Text("Exportar Timelapse MP4", style = MaterialTheme.typography.headlineSmall, color = InkPrimary)
                    Text("$artworkTitle · H.264 AVC · 30 fps", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                }
                Surface(
                    color = StylusTealContainer.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, StylusTeal.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = "MP4 H.264",
                        style = MaterialTheme.typography.labelSmall,
                        color = StylusTeal,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioSectionHeader("Calidad de video")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TimelapseVideoQuality.entries.forEach { quality ->
                        val active = selectedQuality == quality
                        Surface(
                            onClick = { if (!progress.isExporting) selectedQuality = quality },
                            color = if (active) StudioAccentSoft else StudioSurfaceElevated,
                            shape = RoundedCornerShape(11.dp),
                            border = BorderStroke(1.dp, if (active) StudioAccent else Color.White.copy(alpha = 0.08f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 11.dp)) {
                                Text(
                                    text = quality.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (active) Color.White else InkSecondary
                                )
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioSectionHeader("Duración del video")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(10, 15, 30).forEach { sec ->
                        val active = selectedDurationSec == sec
                        Surface(
                            onClick = { if (!progress.isExporting) selectedDurationSec = sec },
                            color = if (active) StudioAccentSoft else StudioSurfaceElevated,
                            shape = RoundedCornerShape(11.dp),
                            border = BorderStroke(1.dp, if (active) StudioAccent else Color.White.copy(alpha = 0.08f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 11.dp)) {
                                Text(
                                    text = "${sec}s",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (active) Color.White else InkSecondary
                                )
                            }
                        }
                    }
                }
            }

            if (progress.isExporting) {
                Surface(
                    color = Color(0xFF1C1E26),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StudioAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(14.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(progress.statusText.ifBlank { "Renderizando…" }, style = MaterialTheme.typography.labelLarge, color = InkPrimary)
                            Text("${(progress.progressFraction * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = StylusTeal)
                        }
                        LinearProgressIndicator(
                            progress = { progress.progressFraction.coerceIn(0f, 1f) },
                            color = StudioAccent,
                            trackColor = Color(0xFF2A2D38),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(99.dp))
                        )
                    }
                }
            }

            progress.result?.let { res ->
                Surface(
                    color = if (res.success) StylusTealContainer.copy(alpha = 0.65f) else StudioErrorContainer,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (res.success) StudioSuccess.copy(alpha = 0.4f) else Color.White.copy(alpha = 0.1f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        if (res.success) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = StudioSuccess)
                        }
                        Text(
                            text = if (res.success) {
                                "MP4 guardado en Movies/TrazoStudio (${res.outputWidth}×${res.outputHeight} · ${formatCompactBytes(res.fileSizeBytes)})"
                            } else {
                                res.errorMessage ?: "Error al exportar video MP4"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = InkPrimary
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StudioPrimaryGradientButton(
                    text = if (progress.isExporting) "Generando MP4…" else "Guardar MP4",
                    icon = Icons.Default.Movie,
                    onClick = {
                        if (!progress.isExporting) {
                            onStartExport(selectedQuality, selectedDurationSec)
                        }
                    },
                    modifier = Modifier
                        .weight(1.3f)
                        .height(50.dp)
                        .testTag("mp4_confirm_export_button")
                )

                val shareUri = progress.result?.shareUri
                if (shareUri != null) {
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "video/mp4"
                                putExtra(Intent.EXTRA_STREAM, shareUri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, "Compartir Timelapse MP4"))
                        },
                        border = BorderStroke(1.dp, StudioBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("mp4_share_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Compartir", color = InkPrimary)
                    }
                }
            }
        }
    }
}
