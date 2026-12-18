package com.trazo

import android.os.Bundle
import android.view.Window
import androidx.core.view.WindowCompat
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.trazo.data.db.ArtworkEntity
import com.trazo.ui.brushes.BrushStudioScreen
import com.trazo.ui.canvas.CanvasScreen
import com.trazo.ui.export.ExportPngModalSheet
import com.trazo.ui.gallery.GalleryScreen
import com.trazo.ui.theme.TrazoStudioTheme
import com.trazo.ui.timelapse.TimelapseScreen
import com.trazo.viewmodel.StudioViewModel

private object TrazoRoutes {
    const val GALLERY = "gallery"
    const val CANVAS = "canvas/{artworkId}"
    const val BRUSH_STUDIO = "brush_studio"
    const val TIMELAPSE = "timelapse/{artworkId}"

    fun canvas(artworkId: String) = "canvas/$artworkId"
    fun timelapse(artworkId: String) = "timelapse/$artworkId"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            TrazoStudioTheme {
                TrazoStudioApp(window)
            }
        }
    }
}

@Composable
private fun TrazoStudioApp(
    window: Window,
    viewModel: StudioViewModel = viewModel()
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route
    val lightSurfaceRoute = route == TrazoRoutes.GALLERY ||
        route == TrazoRoutes.BRUSH_STUDIO ||
        route == TrazoRoutes.TIMELAPSE

    SideEffect {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.isAppearanceLightStatusBars = lightSurfaceRoute
        bars.isAppearanceLightNavigationBars = lightSurfaceRoute
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    var exportingArtwork by remember { mutableStateOf<ArtworkEntity?>(null) }

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) viewModel.saveNow()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    NavHost(
        navController = navController,
        startDestination = TrazoRoutes.GALLERY
    ) {
        composable(TrazoRoutes.GALLERY) {
            val galleryState by viewModel.galleryState.collectAsStateWithLifecycle()
            val sketchImportProgress by viewModel.sketchImportProgress.collectAsStateWithLifecycle()
            GalleryScreen(
                state = galleryState,
                sketchImportProgress = sketchImportProgress,
                onSearchChange = viewModel::setSearchQuery,
                onStatusFilterChange = viewModel::setStatusFilter,
                onTagClick = viewModel::selectTag,
                onOpenArtwork = { artworkId ->
                    navController.navigate(TrazoRoutes.canvas(artworkId))
                },
                onOpenTimelapse = { artworkId ->
                    navController.navigate(TrazoRoutes.timelapse(artworkId))
                },
                onOpenExport = { artwork ->
                    viewModel.clearExportResult()
                    exportingArtwork = artwork
                },
                onOpenBrushStudio = {
                    navController.navigate(TrazoRoutes.BRUSH_STUDIO)
                },
                onImportSketchDocuments = viewModel::importSketchDocuments,
                onImportSketchFolder = viewModel::importSketchFolder,
                onClearSketchImport = viewModel::clearSketchImportProgress,
                onCreateArtwork = { title, w, h, bgArgb, tags ->
                    viewModel.createAndOpenArtwork(title, w, h, bgArgb, tags) { newId ->
                        navController.navigate(TrazoRoutes.canvas(newId))
                    }
                },
                onUpdateMetadata = viewModel::updateArtworkMetadata,
                onDuplicateArtwork = viewModel::duplicateArtwork,
                onDeleteArtwork = viewModel::deleteArtwork
            )
        }

        composable(
            route = TrazoRoutes.CANVAS,
            arguments = listOf(navArgument("artworkId") { type = NavType.StringType })
        ) { backStackEntry ->
            val artworkId = backStackEntry.arguments?.getString("artworkId") ?: return@composable
            val canvasState by viewModel.canvasState.collectAsStateWithLifecycle()
            val brushes by viewModel.brushes.collectAsStateWithLifecycle()

            LaunchedEffect(artworkId) {
                viewModel.openArtwork(artworkId)
            }

            CanvasScreen(
                state = canvasState,
                brushes = brushes,
                stylusTelemetry = viewModel.stylusTelemetry,
                onBack = {
                    viewModel.saveNow {
                        navController.popBackStack()
                    }
                },
                onStrokeCommitted = viewModel::commitStroke,
                onUndo = viewModel::undo,
                onRedo = viewModel::redo,
                onSelectBrush = viewModel::selectBrush,
                onBrushSizeChange = viewModel::updateActiveBrushSize,
                onBrushOpacityChange = viewModel::updateActiveBrushOpacity,
                onSelectColor = viewModel::setActiveColor,
                onToggleEraser = viewModel::toggleEraserMode,
                onToggleStylusOnly = viewModel::toggleStylusOnlyMode,
                onGestureSettingsChange = viewModel::updateGestureSettings,
                onTelemetryUpdate = viewModel::updateStylusTelemetry,
                onSelectLayer = viewModel::selectLayer,
                onAddLayer = viewModel::addLayer,
                onToggleLayerVisibility = viewModel::toggleLayerVisibility,
                onLayerOpacityChange = viewModel::updateLayerOpacity,
                onDeleteLayer = viewModel::deleteLayer,
                onBackgroundChange = viewModel::setCanvasBackgroundColor,
                onToggleCompleted = viewModel::toggleCurrentArtworkCompleted,
                onOpenBrushStudio = {
                    navController.navigate(TrazoRoutes.BRUSH_STUDIO)
                },
                onOpenTimelapse = {
                    viewModel.saveNow {
                        navController.navigate(TrazoRoutes.timelapse(artworkId))
                    }
                },
                onOpenExport = {
                    viewModel.saveNow {
                        viewModel.clearExportResult()
                        exportingArtwork = canvasState.artwork
                    }
                },
                onBucketFillRequested = viewModel::fillCanvasAt,
                onFillReferenceMode = viewModel::setFillReferenceMode,
                onRefreshMemory = viewModel::refreshMemoryTelemetry
            )
        }

        composable(TrazoRoutes.BRUSH_STUDIO) {
            val brushes by viewModel.brushes.collectAsStateWithLifecycle()
            val canvasState by viewModel.canvasState.collectAsStateWithLifecycle()
            BrushStudioScreen(
                brushes = brushes,
                activeBrushId = canvasState.activeBrush.id,
                onBack = { navController.popBackStack() },
                onSelectBrush = viewModel::selectBrush,
                onSaveBrush = { brush -> viewModel.saveBrush(brush, selectAsActive = true) },
                onDeleteCustomBrush = viewModel::deleteCustomBrush
            )
        }

        composable(
            route = TrazoRoutes.TIMELAPSE,
            arguments = listOf(navArgument("artworkId") { type = NavType.StringType })
        ) { backStackEntry ->
            val artworkId = backStackEntry.arguments?.getString("artworkId") ?: return@composable
            val exportResult by viewModel.lastExportResult.collectAsStateWithLifecycle()
            val mp4ExportProgress by viewModel.mp4ExportProgress.collectAsStateWithLifecycle()

            TimelapseScreen(
                artworkId = artworkId,
                loadProject = viewModel::loadProjectForViewer,
                exportResult = exportResult,
                mp4Progress = mp4ExportProgress,
                onExportFramePng = { id, maxStrokes, transparent ->
                    viewModel.exportPngToGallery(
                        artworkId = id,
                        scale = 1f,
                        transparentBackground = transparent,
                        maxStrokes = maxStrokes
                    )
                },
                onExportMp4 = viewModel::exportTimelapseMp4,
                onClearExportResult = viewModel::clearExportResult,
                onClearMp4Progress = viewModel::clearMp4ExportProgress,
                onBack = { navController.popBackStack() }
            )
        }
    }

    exportingArtwork?.let { target ->
        val isExporting by viewModel.exporting.collectAsStateWithLifecycle()
        val exportResult by viewModel.lastExportResult.collectAsStateWithLifecycle()
        ExportPngModalSheet(
            artwork = target,
            isExporting = isExporting,
            exportResult = exportResult,
            onExportToGallery = { scale, transparent ->
                viewModel.exportPngToGallery(target.id, scale, transparent)
            },
            onExportForShare = { scale, transparent, onReady ->
                viewModel.exportPngForShare(target.id, scale, transparent, onReady)
            },
            onDismiss = {
                exportingArtwork = null
                viewModel.clearExportResult()
            }
        )
    }
}
