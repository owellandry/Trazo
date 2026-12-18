package com.trazo.ui.canvas

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoFixNormal
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewSidebar
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import com.trazo.R
import com.trazo.data.model.BrushConfig
import com.trazo.data.model.DrawingStroke
import com.trazo.ui.components.StudioGlassPanel
import com.trazo.ui.components.StudioToolIconButton
import com.trazo.ui.components.StudioVerticalSlider
import com.trazo.ui.theme.InkMuted
import com.trazo.ui.theme.InkPrimary
import com.trazo.ui.theme.InkSecondary
import com.trazo.ui.theme.OnStudioAccent
import com.trazo.ui.theme.OnStudioAccentSoft
import com.trazo.ui.theme.StudioAccent
import com.trazo.ui.theme.StudioAccentSoft
import com.trazo.ui.theme.StudioBorderSubtle
import com.trazo.ui.theme.StudioCanvasBackdrop
import com.trazo.ui.theme.StudioGold
import com.trazo.ui.theme.StudioSurface
import com.trazo.ui.theme.StudioSurfaceHigh
import com.trazo.ui.theme.StylusTeal
import com.trazo.ui.theme.StylusTealContainer
import com.trazo.viewmodel.CanvasSessionState

private enum class ActiveCanvasPopover {
    NONE, BRUSHES, COLOR, LAYERS
}

private enum class TabletDockTab(val label: String) {
    COLOR("Color"),
    BRUSHES("Pinceles"),
    LAYERS("Capas")
}

@Composable
fun CanvasScreen(
    state: CanvasSessionState,
    brushes: List<BrushConfig>,
    stylusTelemetry: StateFlow<StylusTelemetry>,
    onBack: () -> Unit,
    onStrokeCommitted: (DrawingStroke) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSelectBrush: (BrushConfig) -> Unit,
    onBrushSizeChange: (Float) -> Unit,
    onBrushOpacityChange: (Float) -> Unit,
    onSelectColor: (Int) -> Unit,
    onToggleEraser: () -> Unit,
    onToggleStylusOnly: () -> Unit,
    onGestureSettingsChange: (CanvasGestureSettings) -> Unit,
    onTelemetryUpdate: (StylusTelemetry) -> Unit,
    onSelectLayer: (String) -> Unit,
    onAddLayer: () -> Unit,
    onToggleLayerVisibility: (String) -> Unit,
    onLayerOpacityChange: (String, Float) -> Unit,
    onDeleteLayer: (String) -> Unit,
    onBackgroundChange: (Int) -> Unit,
    onToggleCompleted: () -> Unit,
    onOpenBrushStudio: () -> Unit,
    onOpenTimelapse: () -> Unit,
    onOpenExport: () -> Unit,
    onBucketFillRequested: (Float, Float, Int) -> Unit,
    onFillReferenceMode: (com.trazo.engine.FillReferenceMode) -> Unit,
    onRefreshMemory: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()
    val density = androidx.compose.ui.platform.LocalDensity.current
    var activePopover by remember { mutableStateOf(ActiveCanvasPopover.NONE) }
    var tabletDockVisible by remember { mutableStateOf(true) }
    var tabletDockTab by remember { mutableStateOf(TabletDockTab.COLOR) }
    var overflowExpanded by remember { mutableStateOf(false) }
    var showMemoryDialog by remember { mutableStateOf(false) }
    var showGesturesDialog by remember { mutableStateOf(false) }
    var isFocusFullscreen by remember { mutableStateOf(false) }
    var isDraggingSize by remember { mutableStateOf(false) }
    var isDraggingOpacity by remember { mutableStateOf(false) }
    var canvasViewRef by remember { mutableStateOf<SPenCanvasView?>(null) }
    var rootCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var colorOrbCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var isBucketDragging by remember { mutableStateOf(false) }
    var bucketDragPosition by remember { mutableStateOf<Offset?>(null) }

    var gestureFeedbackText by remember { mutableStateOf<String?>(null) }
    var gestureFeedbackNonce by remember { mutableIntStateOf(0) }

    fun showGestureFeedback(msg: String) {
        gestureFeedbackText = msg
        gestureFeedbackNonce++
    }

    LaunchedEffect(gestureFeedbackNonce) {
        if (gestureFeedbackText != null) {
            delay(1300)
            gestureFeedbackText = null
        }
    }

    BackHandler {
        when {
            activePopover != ActiveCanvasPopover.NONE -> activePopover = ActiveCanvasPopover.NONE
            isFocusFullscreen -> isFocusFullscreen = false
            else -> onBack()
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioCanvasBackdrop)
            .onGloballyPositioned { rootCoordinates = it }
    ) {
        val isTabletWorkspace = maxWidth >= 680.dp
        val project = state.project

        if (state.isLoading || project == null) {
            if (state.isLoading || state.loadError == null) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    CircularProgressIndicator(color = StudioAccent)
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize().padding(24.dp)
                ) {
                    Text(
                        text = state.loadError,
                        style = MaterialTheme.typography.titleMedium,
                        color = InkPrimary
                    )
                    Text(
                        text = "No se guardó ningún lienzo vacío sobre el archivo.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkMuted
                    )
                    TextButton(onClick = onBack) {
                        Text("Volver a la galería")
                    }
                }
            }
            return@BoxWithConstraints
        }

        Row(modifier = Modifier.fillMaxSize()) {
            // Main Full-Bleed Canvas Stage with Floating Procreate / Adobe Fresco Glass HUD
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                AndroidView(
                    factory = { ctx ->
                        SPenCanvasView(ctx).also { view -> canvasViewRef = view }
                    },
                    update = { view ->
                        view.activeBrush = state.activeBrush
                        view.activeColorArgb = state.activeColorArgb
                        view.activeLayerId = state.activeLayerId
                        view.stylusOnlyMode = state.stylusOnlyMode
                        view.isEraserOverride = state.isEraserMode
                        view.isBucketFillPending = state.isFillingBucket
                        view.gestureSettings = state.gestureSettings
                        view.onStrokeCommitted = { stroke ->
                            if (!isTabletWorkspace && activePopover != ActiveCanvasPopover.NONE) {
                                activePopover = ActiveCanvasPopover.NONE
                            }
                            onStrokeCommitted(stroke)
                        }
                        view.onTelemetryChanged = onTelemetryUpdate
                        view.onBucketFillRequested = onBucketFillRequested
                        view.onLockedLayerDrawAttempt = {
                            uiScope.launch {
                                snackbarHostState.showSnackbar("No puedes pintar porque esta capa está bloqueada.")
                            }
                        }
                        view.onTwoFingerTapUndo = {
                            if (state.canUndo) {
                                onUndo()
                                showGestureFeedback("Deshacer · 2 dedos")
                            }
                        }
                        view.onThreeFingerTapRedo = {
                            if (state.canRedo) {
                                onRedo()
                                showGestureFeedback("Rehacer · 3 dedos")
                            }
                        }
                        view.onFourFingerTapFullscreen = {
                            activePopover = ActiveCanvasPopover.NONE
                            isFocusFullscreen = !isFocusFullscreen
                            showGestureFeedback(if (isFocusFullscreen) "Pantalla completa · 4 dedos" else "Herramientas visibles")
                        }
                        view.onEyedropperColorPicked = { pickedArgb ->
                            onSelectColor(pickedArgb)
                            showGestureFeedback("Color capturado · Cuentagotas")
                        }
                        view.updateProject(project, state.revision)
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("spen_drawing_canvas")
                )

                // 1. Floating Top-Edge Specular Glass Pill Clusters (Procreate / Adobe Fresco style)
                androidx.compose.animation.AnimatedVisibility(
                    visible = !isFocusFullscreen,
                    enter = slideInVertically { -it } + fadeIn(),
                    exit = slideOutVertically { -it } + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        // Left Floating Pill: Back + Title + Zoom Fit
                        StudioGlassPanel(cornerRadius = 14.dp) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                            ) {
                                StudioToolIconButton(
                                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.cd_back_to_gallery),
                                    inactiveTint = InkPrimary,
                                    size = 34.dp,
                                    modifier = Modifier.testTag("canvas_back_button"),
                                    onClick = onBack
                                )

                                Column(modifier = Modifier.padding(end = 4.dp)) {
                                    Text(
                                        text = state.artwork?.title ?: "Lienzo",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = InkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.width(if (isTabletWorkspace) 140.dp else 82.dp)
                                    )
                                    Text(
                                        text = if (state.isSaving) "Guardando…" else "${project.widthPx}×${project.heightPx}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = InkMuted,
                                        maxLines = 1
                                    )
                                }

                                Surface(
                                    onClick = { canvasViewRef?.resetViewport() },
                                    color = StudioSurfaceHigh,
                                    shape = RoundedCornerShape(7.dp),
                                    border = BorderStroke(0.8.dp, StudioBorderSubtle),
                                    modifier = Modifier.testTag("canvas_reset_zoom")
                                ) {
                                    TelemetryZoomLabel(stylusTelemetry)
                                }

                                TelemetryRotationChip(
                                    telemetry = stylusTelemetry,
                                    onClick = {
                                        canvasViewRef?.resetRotationOnly()
                                        showGestureFeedback("Rotación restablecida · 0°")
                                    }
                                )
                            }
                        }

                        // Right Floating Pill: Core Drawing Tools + Machined Color Disc + Overflow
                        StudioGlassPanel(cornerRadius = 14.dp) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                            ) {
                                val brushActive = (!state.isEraserMode && !isTabletWorkspace && activePopover == ActiveCanvasPopover.BRUSHES) ||
                                    (isTabletWorkspace && tabletDockVisible && tabletDockTab == TabletDockTab.BRUSHES)
                                StudioToolIconButton(
                                    icon = Icons.Default.Brush,
                                    contentDescription = "Pinceles",
                                    active = brushActive || !state.isEraserMode,
                                    activeContainer = if (brushActive) StudioAccent else StudioAccentSoft,
                                    activeTint = if (brushActive) OnStudioAccent else StudioAccent,
                                    size = 34.dp,
                                    modifier = Modifier.testTag("canvas_brush_popover_button")
                                ) {
                                    if (state.isEraserMode) onToggleEraser()
                                    if (isTabletWorkspace) {
                                        tabletDockVisible = true
                                        tabletDockTab = TabletDockTab.BRUSHES
                                    } else {
                                        activePopover = if (activePopover == ActiveCanvasPopover.BRUSHES) ActiveCanvasPopover.NONE else ActiveCanvasPopover.BRUSHES
                                    }
                                }

                                StudioToolIconButton(
                                    icon = Icons.Default.AutoFixNormal,
                                    contentDescription = stringResource(R.string.cd_eraser_toggle),
                                    active = state.isEraserMode,
                                    size = 34.dp,
                                    modifier = Modifier.testTag("canvas_eraser_toggle")
                                ) {
                                    activePopover = ActiveCanvasPopover.NONE
                                    onToggleEraser()
                                }

                                val layersActive = (!isTabletWorkspace && activePopover == ActiveCanvasPopover.LAYERS) ||
                                    (isTabletWorkspace && tabletDockVisible && tabletDockTab == TabletDockTab.LAYERS)
                                StudioToolIconButton(
                                    icon = Icons.Default.Layers,
                                    contentDescription = stringResource(R.string.cd_layers),
                                    active = layersActive,
                                    size = 34.dp,
                                    modifier = Modifier.testTag("canvas_layers_button")
                                ) {
                                    if (isTabletWorkspace) {
                                        tabletDockVisible = true
                                        tabletDockTab = TabletDockTab.LAYERS
                                    } else {
                                        activePopover = if (activePopover == ActiveCanvasPopover.LAYERS) ActiveCanvasPopover.NONE else ActiveCanvasPopover.LAYERS
                                    }
                                }

                                if (isTabletWorkspace) {
                                    StudioToolIconButton(
                                        icon = Icons.Default.PlayCircle,
                                        contentDescription = "Timelapse",
                                        inactiveTint = StylusTeal,
                                        size = 34.dp,
                                        modifier = Modifier.testTag("canvas_timelapse_button"),
                                        onClick = onOpenTimelapse
                                    )
                                    StudioToolIconButton(
                                        icon = Icons.Default.Download,
                                        contentDescription = "Exportar PNG",
                                        inactiveTint = StudioAccent,
                                        size = 34.dp,
                                        modifier = Modifier.testTag("canvas_export_button"),
                                        onClick = onOpenExport
                                    )
                                }

                                // Machined Dual-Ring Color Disc
                                val colorActive = (!isTabletWorkspace && activePopover == ActiveCanvasPopover.COLOR) ||
                                    (isTabletWorkspace && tabletDockVisible && tabletDockTab == TabletDockTab.COLOR)
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .onGloballyPositioned { colorOrbCoordinates = it }
                                        .pointerInput(state.activeColorArgb, isTabletWorkspace, state.isFillingBucket) {
                                            awaitEachGesture {
                                                val down = awaitFirstDown(requireUnconsumed = false)
                                                var releasedWithoutDrag = false
                                                var latestPosition = down.position
                                                val holdForBucketMs = 260L
                                                val stillHolding = withTimeoutOrNull(holdForBucketMs) {
                                                    while (true) {
                                                        val event = awaitPointerEvent()
                                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                        latestPosition = change.position
                                                        if (!change.pressed) {
                                                            releasedWithoutDrag = true
                                                            break
                                                        }
                                                        // Dragging off the disc starts the bucket at once.
                                                        // A tap that stays put still opens the color panel.
                                                        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                                            break
                                                        }
                                                    }
                                                }

                                                if (releasedWithoutDrag && !state.isFillingBucket) {
                                                    if (isTabletWorkspace) {
                                                        tabletDockVisible = true
                                                        tabletDockTab = TabletDockTab.COLOR
                                                    } else {
                                                        activePopover = if (activePopover == ActiveCanvasPopover.COLOR) {
                                                            ActiveCanvasPopover.NONE
                                                        } else {
                                                            ActiveCanvasPopover.COLOR
                                                        }
                                                    }
                                                    return@awaitEachGesture
                                                }

                                                if (state.isFillingBucket) return@awaitEachGesture
                                                val dragColor = state.activeColorArgb
                                                isBucketDragging = true
                                                colorOrbCoordinates?.let { orb ->
                                                    rootCoordinates?.let { root ->
                                                        bucketDragPosition = root.localPositionOf(orb, latestPosition)
                                                    }
                                                }
                                                var releasePositionOnScreen: Offset? = null
                                                while (true) {
                                                    val event = awaitPointerEvent()
                                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                    colorOrbCoordinates?.let { orb ->
                                                        rootCoordinates?.let { root ->
                                                            bucketDragPosition = root.localPositionOf(orb, change.position)
                                                        }
                                                        if (!change.pressed) releasePositionOnScreen = orb.localToScreen(change.position)
                                                    }
                                                    change.consume()
                                                    if (!change.pressed) break
                                                }
                                                isBucketDragging = false
                                                bucketDragPosition = null
                                                releasePositionOnScreen?.let { drop ->
                                                    val accepted = canvasViewRef?.dropBucketFillAtScreen(drop.x, drop.y, dragColor) == true
                                                    if (!accepted) {
                                                        uiScope.launch {
                                                            snackbarHostState.showSnackbar("Suelta el color en una zona libre del lienzo.")
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        .testTag("canvas_color_orb")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(Color(state.activeColorArgb))
                                            .border(
                                                width = if (colorActive) 2.5.dp else 1.8.dp,
                                                color = if (colorActive) StudioAccent else Color.White.copy(alpha = 0.88f),
                                                shape = CircleShape
                                            )
                                    )
                                    if (isBucketDragging) {
                                        Icon(
                                            imageVector = Icons.Default.FormatColorFill,
                                            contentDescription = "Suelta para rellenar",
                                            tint = if (Color(state.activeColorArgb).luminance() > 0.55f) Color.Black else Color.White,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }

                                if (isTabletWorkspace) {
                                    StudioToolIconButton(
                                        icon = Icons.Default.ViewSidebar,
                                        contentDescription = "Panel lateral",
                                        active = tabletDockVisible,
                                        activeContainer = StudioAccentSoft,
                                        activeTint = StudioAccent,
                                        size = 34.dp,
                                        modifier = Modifier.testTag("tablet_dock_toggle")
                                    ) {
                                        tabletDockVisible = !tabletDockVisible
                                    }
                                }

                                Box {
                                    StudioToolIconButton(
                                        icon = Icons.Default.MoreHoriz,
                                        contentDescription = "Más herramientas",
                                        size = 34.dp,
                                        modifier = Modifier.testTag("canvas_more_menu")
                                    ) {
                                        overflowExpanded = true
                                    }

                                    DropdownMenu(
                                        expanded = overflowExpanded,
                                        onDismissRequest = { overflowExpanded = false },
                                        containerColor = StudioSurface
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Ver Timelapse") },
                                            leadingIcon = { Icon(Icons.Default.PlayCircle, contentDescription = null, tint = StylusTeal) },
                                            onClick = { overflowExpanded = false; onOpenTimelapse() }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Exportar PNG HD / Alpha") },
                                            leadingIcon = { Icon(Icons.Default.Download, contentDescription = null, tint = StudioAccent) },
                                            onClick = { overflowExpanded = false; onOpenExport() }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Estudio de Pinceles") },
                                            leadingIcon = { Icon(Icons.Default.Tune, contentDescription = null, tint = InkPrimary) },
                                            onClick = { overflowExpanded = false; onOpenBrushStudio() }
                                        )
                                        HorizontalDivider(color = StudioBorderSubtle)
                                        val isCompleted = state.artwork?.isCompleted == true
                                        DropdownMenuItem(
                                            text = { Text(if (isCompleted) "Marcar en progreso" else "Marcar como terminado") },
                                            leadingIcon = {
                                                Icon(
                                                    if (isCompleted) Icons.Default.CheckCircle else Icons.Outlined.CheckCircle,
                                                    contentDescription = null,
                                                    tint = if (isCompleted) StudioGold else InkSecondary
                                                )
                                            },
                                            onClick = { overflowExpanded = false; onToggleCompleted() }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Rotar lienzo 90°") },
                                            leadingIcon = { Icon(Icons.Default.Rotate90DegreesCw, contentDescription = null, tint = StylusTeal) },
                                            onClick = {
                                                overflowExpanded = false
                                                canvasViewRef?.rotateByDegrees(90f)
                                                showGestureFeedback("Rotado +90°")
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { TelemetryFlipLabel(stylusTelemetry) },
                                            leadingIcon = { Icon(Icons.Default.Flip, contentDescription = null, tint = StylusTeal) },
                                            onClick = {
                                                overflowExpanded = false
                                                canvasViewRef?.toggleFlipHorizontal()
                                                showGestureFeedback("Vista espejo horizontal")
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Ajustar lienzo y orientación (0°)") },
                                            leadingIcon = { Icon(Icons.Default.CenterFocusStrong, contentDescription = null, tint = InkSecondary) },
                                            onClick = { overflowExpanded = false; canvasViewRef?.resetViewport() }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Gestos táctiles (2/3/4 dedos)") },
                                            leadingIcon = { Icon(Icons.Default.TouchApp, contentDescription = null, tint = StudioAccent) },
                                            onClick = { overflowExpanded = false; showGesturesDialog = true }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Monitor de memoria (${state.memoryTelemetry?.usedHeapMb ?: 0} MB)") },
                                            leadingIcon = { Icon(Icons.Default.Memory, contentDescription = null, tint = StylusTeal) },
                                            onClick = {
                                                overflowExpanded = false
                                                onRefreshMemory()
                                                showMemoryDialog = true
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Live Multi-Touch Gesture Feedback Pill (top-center, auto-hides)
                androidx.compose.animation.AnimatedVisibility(
                    visible = gestureFeedbackText != null,
                    enter = fadeIn() + slideInVertically { -it / 2 },
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 62.dp)
                ) {
                    StudioGlassPanel(cornerRadius = 99.dp, borderColor = StylusTeal.copy(alpha = 0.5f)) {
                        Text(
                            text = gestureFeedbackText ?: "",
                            style = MaterialTheme.typography.labelMedium,
                            color = InkPrimary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }

                // 2. Left Floating Tapered Procreate/Fresco Precision Rail
                androidx.compose.animation.AnimatedVisibility(
                    visible = !isFocusFullscreen,
                    enter = slideInHorizontally { -it } + fadeIn(),
                    exit = slideOutHorizontally { -it } + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        StudioGlassPanel(cornerRadius = 16.dp) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp)
                            ) {
                                Text(
                                    text = "${state.activeBrush.baseSizePx.toInt()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkSecondary
                                )
                                StudioVerticalSlider(
                                    value = state.activeBrush.baseSizePx,
                                    valueRange = 2f..180f,
                                    onValueChange = onBrushSizeChange,
                                    accentColor = StudioAccent,
                                    isTaperedSizeTrack = true,
                                    onDraggingChanged = { isDraggingSize = it },
                                    modifier = Modifier.testTag("vertical_size_slider")
                                )

                                Spacer(Modifier.height(2.dp))

                                Text(
                                    text = "${(state.activeBrush.opacity * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkSecondary
                                )
                                StudioVerticalSlider(
                                    value = state.activeBrush.opacity,
                                    valueRange = 0.05f..1f,
                                    onValueChange = onBrushOpacityChange,
                                    accentColor = StylusTeal,
                                    liveColor = Color(state.activeColorArgb),
                                    isTaperedSizeTrack = false,
                                    onDraggingChanged = { isDraggingOpacity = it },
                                    modifier = Modifier.testTag("vertical_opacity_slider")
                                )

                                HorizontalDivider(
                                    color = StudioBorderSubtle,
                                    modifier = Modifier.width(24.dp).padding(vertical = 4.dp)
                                )

                                StudioToolIconButton(
                                    icon = Icons.Default.Draw,
                                    contentDescription = stringResource(R.string.cd_spen_toggle),
                                    active = state.stylusOnlyMode,
                                    activeContainer = StylusTealContainer,
                                    activeTint = StylusTeal,
                                    size = 34.dp,
                                    modifier = Modifier.testTag("canvas_spen_toggle"),
                                    onClick = onToggleStylusOnly
                                )

                                StudioToolIconButton(
                                    icon = Icons.AutoMirrored.Filled.Undo,
                                    contentDescription = stringResource(R.string.cd_undo),
                                    enabled = state.canUndo,
                                    inactiveTint = InkPrimary,
                                    size = 34.dp,
                                    modifier = Modifier.testTag("canvas_undo_button"),
                                    onClick = onUndo
                                )

                                StudioToolIconButton(
                                    icon = Icons.AutoMirrored.Filled.Redo,
                                    contentDescription = stringResource(R.string.cd_redo),
                                    enabled = state.canRedo,
                                    inactiveTint = InkPrimary,
                                    size = 34.dp,
                                    modifier = Modifier.testTag("canvas_redo_button"),
                                    onClick = onRedo
                                )
                            }
                        }

                        // Live Precision HUD Loupe while dragging Size or Opacity
                        androidx.compose.animation.AnimatedVisibility(
                            visible = isDraggingSize || isDraggingOpacity,
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            StudioGlassPanel(cornerRadius = 16.dp) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(14.dp)
                                ) {
                                    val visualDp = (state.activeBrush.baseSizePx * 0.42f).coerceIn(10f, 68f).dp
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(72.dp)) {
                                        Canvas(modifier = Modifier.size(visualDp)) {
                                            drawCircle(
                                                color = Color(state.activeColorArgb).copy(alpha = state.activeBrush.opacity),
                                                radius = size.minDimension / 2f
                                            )
                                            drawCircle(
                                                color = Color.White.copy(alpha = 0.72f),
                                                radius = size.minDimension / 2f,
                                                style = Stroke(width = 1.2.dp.toPx())
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (isDraggingSize) "${state.activeBrush.baseSizePx.toInt()} px"
                                        else "Opacidad ${(state.activeBrush.opacity * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isDraggingSize) InkPrimary else StylusTeal
                                    )
                                }
                            }
                        }
                    }
                }

                // Phone Floating Popovers (anchored neatly beneath Top-Right Glass Pill)
                if (!isTabletWorkspace) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !isFocusFullscreen && activePopover != ActiveCanvasPopover.NONE,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(top = 60.dp, end = 10.dp)
                    ) {
                        when (activePopover) {
                            ActiveCanvasPopover.BRUSHES -> FloatingBrushPopover(
                                brushes = brushes,
                                activeBrushId = state.activeBrush.id,
                                isEraserMode = state.isEraserMode,
                                onSelectBrush = { brush ->
                                    onSelectBrush(brush)
                                    activePopover = ActiveCanvasPopover.NONE
                                },
                                onOpenBrushStudio = onOpenBrushStudio,
                                onDismiss = { activePopover = ActiveCanvasPopover.NONE }
                            )

                            ActiveCanvasPopover.COLOR -> FloatingColorPopover(
                                currentColorArgb = state.activeColorArgb,
                                recentColors = state.recentColors,
                                onSelectColor = onSelectColor,
                                onDismiss = { activePopover = ActiveCanvasPopover.NONE }
                            )

                            ActiveCanvasPopover.LAYERS -> FloatingLayersPopover(
                                layers = project.layers,
                                activeLayerId = state.activeLayerId,
                                backgroundColorArgb = project.backgroundColorArgb,
                                onSelectLayer = onSelectLayer,
                                onAddLayer = onAddLayer,
                                onToggleVisibility = onToggleLayerVisibility,
                                onOpacityChange = onLayerOpacityChange,
                                onDeleteLayer = onDeleteLayer,
                                onBackgroundChange = onBackgroundChange,
                                onDismiss = { activePopover = ActiveCanvasPopover.NONE },
                                fillReferenceMode = state.fillReferenceMode,
                                onFillReferenceMode = onFillReferenceMode
                            )

                            ActiveCanvasPopover.NONE -> Unit
                        }
                    }
                }

                // 3. Ultra-Slim Bottom-Center Quick-Access Capsule (Active Brush + 4 Quick Swatches + S-Pen Telemetry)
                androidx.compose.animation.AnimatedVisibility(
                    visible = !isFocusFullscreen,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 12.dp, start = 12.dp, end = 60.dp)
                ) {
                    StudioGlassPanel(cornerRadius = 14.dp) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            // Tap active brush name to open Brush library immediately
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .clickable {
                                        if (isTabletWorkspace) {
                                            tabletDockVisible = true
                                            tabletDockTab = TabletDockTab.BRUSHES
                                        } else {
                                            activePopover = if (activePopover == ActiveCanvasPopover.BRUSHES) ActiveCanvasPopover.NONE else ActiveCanvasPopover.BRUSHES
                                        }
                                    }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (state.stylusOnlyMode) StylusTeal else StudioAccent)
                                )
                                Text(
                                    text = if (state.isEraserMode) "Borrador Alpha" else state.activeBrush.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkPrimary,
                                    maxLines = 1
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(14.dp)
                                    .background(StudioBorderSubtle)
                            )

                            // 4 Quick Recent Color Dots for 1-tap switching
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                state.recentColors.take(4).forEach { argb ->
                                    val isCurrent = argb == state.activeColorArgb && !state.isEraserMode
                                    Box(
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(Color(argb))
                                            .border(
                                                width = if (isCurrent) 2.dp else 0.8.dp,
                                                color = if (isCurrent) Color.White else Color.White.copy(alpha = 0.28f),
                                                shape = CircleShape
                                            )
                                            .clickable { onSelectColor(argb) }
                                    )
                                }
                            }

                            TelemetryStylusLabel(
                                telemetry = stylusTelemetry,
                                stylusOnlyMode = state.stylusOnlyMode
                            )
                        }
                    }
                }

                // 4. Minimal Bottom-Right Fullscreen Focus Toggle
                StudioGlassPanel(
                    cornerRadius = 20.dp,
                    backgroundAlpha = if (isFocusFullscreen) 0.55f else 0.88f,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 12.dp, bottom = 10.dp)
                        .size(40.dp)
                        .clickable {
                            activePopover = ActiveCanvasPopover.NONE
                            isFocusFullscreen = !isFocusFullscreen
                        }
                        .testTag("canvas_fullscreen_toggle")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = if (isFocusFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                            contentDescription = if (isFocusFullscreen) "Mostrar herramientas" else "Modo pantalla completa",
                            tint = InkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // 5. Dedicated Tablet Docked Right Inspector Sidebar (MediBang / Clip Studio style)
            AnimatedVisibility(
                visible = isTabletWorkspace && tabletDockVisible && !isFocusFullscreen,
                enter = slideInHorizontally { it } + fadeIn(),
                exit = slideOutHorizontally { it } + fadeOut()
            ) {
                Row(modifier = Modifier.fillMaxHeight()) {
                    VerticalDivider(color = StudioBorderSubtle, thickness = 1.dp)
                    Column(
                        modifier = Modifier
                            .width(308.dp)
                            .fillMaxHeight()
                            .background(StudioSurface)
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            TabletDockTab.entries.forEach { tab ->
                                val selected = tabletDockTab == tab
                                Surface(
                                    onClick = { tabletDockTab = tab },
                                    color = if (selected) StudioAccentSoft else Color.Transparent,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, if (selected) StudioAccent else StudioBorderSubtle),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(vertical = 8.dp)
                                    ) {
                                        val icon = when (tab) {
                                            TabletDockTab.COLOR -> Icons.Default.Palette
                                            TabletDockTab.BRUSHES -> Icons.Default.Brush
                                            TabletDockTab.LAYERS -> Icons.Default.Layers
                                        }
                                        Icon(icon, contentDescription = null, tint = if (selected) StudioAccent else InkMuted, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(tab.label, style = MaterialTheme.typography.labelSmall, color = if (selected) OnStudioAccentSoft else InkSecondary)
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = StudioBorderSubtle)

                        Box(
                            contentAlignment = Alignment.TopCenter,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(8.dp)
                        ) {
                            when (tabletDockTab) {
                                TabletDockTab.COLOR -> FloatingColorPopover(
                                    currentColorArgb = state.activeColorArgb,
                                    recentColors = state.recentColors,
                                    onSelectColor = onSelectColor,
                                    onDismiss = { tabletDockVisible = false },
                                    modifier = Modifier.fillMaxWidth()
                                )

                                TabletDockTab.BRUSHES -> FloatingBrushPopover(
                                    brushes = brushes,
                                    activeBrushId = state.activeBrush.id,
                                    isEraserMode = state.isEraserMode,
                                    onSelectBrush = onSelectBrush,
                                    onOpenBrushStudio = onOpenBrushStudio,
                                    onDismiss = { tabletDockVisible = false },
                                    modifier = Modifier.fillMaxWidth()
                                )

                                TabletDockTab.LAYERS -> FloatingLayersPopover(
                                    layers = project.layers,
                                    activeLayerId = state.activeLayerId,
                                    backgroundColorArgb = project.backgroundColorArgb,
                                    onSelectLayer = onSelectLayer,
                                    onAddLayer = onAddLayer,
                                    onToggleVisibility = onToggleLayerVisibility,
                                    onOpacityChange = onLayerOpacityChange,
                                    onDeleteLayer = onDeleteLayer,
                                    onBackgroundChange = onBackgroundChange,
                                    onDismiss = { tabletDockVisible = false },
                                    fillReferenceMode = state.fillReferenceMode,
                                    onFillReferenceMode = onFillReferenceMode,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    state.saveError?.let { message ->
        LaunchedEffect(message) { snackbarHostState.showSnackbar(message) }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
        )
        bucketDragPosition?.takeIf { isBucketDragging }?.let { position ->
            val halfSizePx = with(density) { 24.dp.roundToPx() }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .offset { IntOffset(position.x.roundToInt() - halfSizePx, position.y.roundToInt() - halfSizePx) }
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(StudioSurfaceHigh)
                    .border(2.dp, Color.White, CircleShape)
                    .zIndex(10f)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color(state.activeColorArgb))
                )
                Icon(
                    imageVector = Icons.Default.FormatColorFill,
                    contentDescription = "Color de relleno",
                    tint = if (Color(state.activeColorArgb).luminance() > 0.55f) Color.Black else Color.White,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
        if (state.isFillingBucket) {
            Surface(
                color = StudioSurface.copy(alpha = 0.94f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    CircularProgressIndicator(color = StudioAccent, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text("Rellenando región…", color = InkPrimary, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }

    if (showMemoryDialog && state.project != null) {
        MemoryHealthDialog(
            telemetry = state.memoryTelemetry,
            nativeWidth = state.project.widthPx,
            nativeHeight = state.project.heightPx,
            strokeCount = state.project.strokes.size,
            onDismiss = { showMemoryDialog = false }
        )
    }

    if (showGesturesDialog) {
        CanvasGesturesDialog(
            settings = state.gestureSettings,
            onSettingsChange = onGestureSettingsChange,
            onDismiss = { showGesturesDialog = false }
        )
    }
}

@Composable
private fun TelemetryZoomLabel(telemetry: StateFlow<StylusTelemetry>) {
    val sample by telemetry.collectAsStateWithLifecycle()
    Text(
        text = "${sample.zoomPercent}%",
        style = MaterialTheme.typography.labelSmall,
        color = InkSecondary,
        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
    )
}

@Composable
private fun TelemetryRotationChip(
    telemetry: StateFlow<StylusTelemetry>,
    onClick: () -> Unit
) {
    val sample by telemetry.collectAsStateWithLifecycle()
    if (sample.rotationDeg == 0 && !sample.isFlippedHorizontal) return
    Surface(
        onClick = onClick,
        color = StylusTealContainer.copy(alpha = 0.55f),
        shape = RoundedCornerShape(7.dp),
        border = BorderStroke(0.8.dp, StylusTeal.copy(alpha = 0.45f)),
        modifier = Modifier.testTag("canvas_reset_rotation")
    ) {
        val rotLabel = buildString {
            if (sample.rotationDeg != 0) append("${sample.rotationDeg}°")
            if (sample.isFlippedHorizontal) {
                if (isNotEmpty()) append(" ")
                append("⇄")
            }
        }
        Text(
            text = rotLabel,
            style = MaterialTheme.typography.labelSmall,
            color = StylusTeal,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun TelemetryFlipLabel(telemetry: StateFlow<StylusTelemetry>) {
    val sample by telemetry.collectAsStateWithLifecycle()
    Text(if (sample.isFlippedHorizontal) "Quitar espejo horizontal" else "Voltear lienzo (Espejo H)")
}

@Composable
private fun TelemetryStylusLabel(
    telemetry: StateFlow<StylusTelemetry>,
    stylusOnlyMode: Boolean
) {
    val sample by telemetry.collectAsStateWithLifecycle()
    if (!stylusOnlyMode && !(sample.isStylusDetected && sample.pressure > 0f)) return
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(14.dp)
            .background(StudioBorderSubtle)
    )
    Text(
        text = if (sample.pressure > 0f) {
            "S-PEN ${(sample.pressure * 100).toInt()}%"
        } else {
            "S-PEN"
        },
        style = MaterialTheme.typography.labelSmall,
        color = StylusTeal
    )
}
