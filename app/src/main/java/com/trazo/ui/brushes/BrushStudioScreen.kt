package com.trazo.ui.brushes

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.trazo.R
import com.trazo.data.model.BrushConfig
import com.trazo.data.model.BrushNibShape
import com.trazo.data.model.DrawingStroke
import com.trazo.data.model.ResponseCurve
import com.trazo.data.model.StrokePoint
import com.trazo.engine.BrushStrokeRenderer
import com.trazo.engine.BrushTipLibrary
import com.trazo.ui.components.StudioSectionHeader
import com.trazo.ui.components.StudioSlimSlider
import com.trazo.ui.components.StudioToolIconButton
import com.trazo.ui.gallery.StudioPrimaryGradientButton
import com.trazo.ui.theme.InkMuted
import com.trazo.ui.theme.InkPrimary
import com.trazo.ui.theme.InkSecondary
import com.trazo.ui.theme.StudioAccent
import com.trazo.ui.theme.StudioAccentSoft
import com.trazo.ui.theme.StudioBorderSubtle
import com.trazo.ui.theme.StudioCanvasBackdrop
import com.trazo.ui.theme.StudioError
import com.trazo.ui.theme.StudioSurface
import com.trazo.ui.theme.StudioVoid
import com.trazo.ui.theme.StylusTeal
import java.util.UUID
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun BrushStudioScreen(
    brushes: List<BrushConfig>,
    activeBrushId: String?,
    onBack: () -> Unit,
    onSelectBrush: (BrushConfig) -> Unit,
    onSaveBrush: (BrushConfig) -> Unit,
    onDeleteCustomBrush: (String) -> Unit
) {
    var editingBrush by remember { mutableStateOf<BrushConfig?>(null) }
    var selectedCategory by remember { mutableStateOf("Todos") }

    if (editingBrush != null) {
        BrushEditorScreen(
            initialBrush = editingBrush!!,
            onCancel = { editingBrush = null },
            onSave = { updated ->
                onSaveBrush(updated)
                editingBrush = null
            },
            onDelete = if (!editingBrush!!.isBuiltIn) {
                {
                    onDeleteCustomBrush(editingBrush!!.id)
                    editingBrush = null
                }
            } else null
        )
        return
    }

    val categories = remember(brushes) {
        listOf("Todos") + brushes.map { it.category }.distinct()
    }
    val visibleBrushes = remember(brushes, selectedCategory) {
        if (selectedCategory == "Todos") brushes else brushes.filter { it.category == selectedCategory }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioVoid)
    ) {
        // Machined Studio Header Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(listOf(ComposeColor(0xFF1D1E24), ComposeColor(0xFF16171C)))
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
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StudioToolIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Volver",
                        inactiveTint = InkPrimary,
                        size = 38.dp,
                        iconSize = 20.dp,
                        modifier = Modifier.testTag("brush_studio_back"),
                        onClick = onBack
                    )
                    Column {
                        Text(stringResource(R.string.brush_studio_title), style = MaterialTheme.typography.titleLarge, color = InkPrimary)
                        Text(
                            "${brushes.size} pinceles · ${brushes.count { !it.isBuiltIn }} personalizados",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkMuted
                        )
                    }
                }

                StudioPrimaryGradientButton(
                    text = "Crear",
                    icon = Icons.Default.Add,
                    compact = true,
                    onClick = {
                        editingBrush = BrushConfig(
                            id = "custom_${UUID.randomUUID()}",
                            name = "Mi Pincel ${brushes.count { !it.isBuiltIn } + 1}",
                            category = "Personalizado",
                            nibShape = BrushNibShape.ROUND,
                            baseSizePx = 28f,
                            opacity = 0.92f,
                            hardness = 0.78f,
                            spacing = 0.14f,
                            pressureSizeSensitivity = 0.75f,
                            pressureOpacitySensitivity = 0.3f,
                            tiltSensitivity = 0.45f,
                            smoothing = 0.45f,
                            scatter = 0.05f,
                            taper = 0.55f,
                            nibAngleDeg = 15f,
                            isEraser = false,
                            isBuiltIn = false
                        )
                    },
                    modifier = Modifier.testTag("fab_create_brush")
                )
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 11.dp)
            ) {
                items(categories) { cat ->
                    val active = selectedCategory == cat
                    Surface(
                        onClick = { selectedCategory = cat },
                        color = if (active) ComposeColor(0xFF282A33) else ComposeColor.Transparent,
                        shape = RoundedCornerShape(9.dp),
                        border = BorderStroke(
                            1.dp,
                            if (active) ComposeColor.White.copy(alpha = 0.14f) else ComposeColor.Transparent
                        )
                    ) {
                        Text(
                            text = cat,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (active) InkPrimary else InkMuted,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.5.dp)
                        )
                    }
                }
            }
            HorizontalDivider(color = ComposeColor.White.copy(alpha = 0.07f))
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            items(visibleBrushes, key = { it.id }) { brush ->
                val isSelected = brush.id == activeBrushId
                StudioBrushCard(
                    brush = brush,
                    isSelected = isSelected,
                    onUse = {
                        onSelectBrush(brush)
                        onBack()
                    },
                    onEdit = { editingBrush = brush },
                    onDuplicate = {
                        editingBrush = brush.copy(
                            id = "custom_${UUID.randomUUID()}",
                            name = "${brush.name} (Copia)",
                            category = "Personalizado",
                            isBuiltIn = false
                        )
                    },
                    onDelete = if (!brush.isBuiltIn) {
                        { onDeleteCustomBrush(brush.id) }
                    } else null
                )
            }
        }
    }
}

@Composable
private fun StudioBrushCard(
    brush: BrushConfig,
    isSelected: Boolean,
    onUse: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val cardShape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(if (isSelected) StudioAccentSoft else StudioSurface)
            .border(
                width = 1.dp,
                color = if (isSelected) StudioAccent else com.trazo.ui.theme.StudioBorder,
                shape = cardShape
            )
            .clickable(onClick = onUse)
            .testTag("brush_card_${brush.id}")
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .padding(vertical = 12.dp, horizontal = 3.dp)
                        .width(3.dp)
                        .height(82.dp)
                        .clip(CircleShape)
                        .background(StudioAccent)
                )
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(9.dp),
                modifier = Modifier
                    .weight(1f)
                    .padding(13.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(brush.name, style = MaterialTheme.typography.titleMedium, color = InkPrimary)
                            Surface(
                                color = if (isSelected) StudioAccent.copy(alpha = 0.22f) else ComposeColor(0xFF252730),
                                shape = RoundedCornerShape(5.dp)
                            ) {
                                Text(
                                    text = brush.nibShape.labelEs,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) StudioAccent else InkSecondary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "${brush.baseSizePx.toInt()}px · ${(brush.opacity * 100).toInt()}% opacidad · Presión ${(brush.pressureSizeSensitivity * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkMuted
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        StudioToolIconButton(
                            icon = Icons.Default.ContentCopy,
                            contentDescription = "Duplicar",
                            size = 34.dp,
                            iconSize = 16.dp,
                            onClick = onDuplicate
                        )
                        StudioToolIconButton(
                            icon = Icons.Default.Edit,
                            contentDescription = "Editar",
                            size = 34.dp,
                            iconSize = 16.dp,
                            onClick = onEdit
                        )
                        if (onDelete != null) {
                            StudioToolIconButton(
                                icon = Icons.Default.Delete,
                                contentDescription = "Eliminar",
                                inactiveTint = StudioError,
                                size = 34.dp,
                                iconSize = 16.dp,
                                onClick = onDelete
                            )
                        }
                    }
                }

                BrushStrokePreviewStrip(
                    brush = brush,
                    strokeColorArgb = if (brush.isEraser) Color.parseColor("#36D1DC") else Color.parseColor("#F5F5F7"),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(ComposeColor(0xFF101115))
                        .border(1.dp, ComposeColor.White.copy(alpha = 0.06f), RoundedCornerShape(9.dp))
                )
            }
        }
    }
}

@Composable
fun BrushStrokePreviewStrip(
    brush: BrushConfig,
    strokeColorArgb: Int,
    modifier: Modifier = Modifier,
    showResponseSamples: Boolean = false
) {
    AndroidView(
        factory = { ctx -> BrushPreviewStripView(ctx) },
        update = { view ->
            view.brush = brush
            view.strokeColor = strokeColorArgb
            view.showResponseSamples = showResponseSamples
            view.invalidate()
        },
        modifier = modifier
    )
}

private class BrushPreviewStripView(context: Context) : View(context) {
    var brush: BrushConfig? = null
    var strokeColor: Int = Color.WHITE
    var showResponseSamples: Boolean = false
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(24, 255, 255, 255)
        strokeWidth = 1.5f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val b = brush ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Subtle horizontal drafting baseline behind stroke preview
        canvas.drawLine(w * 0.05f, h * 0.5f, w * 0.95f, h * 0.5f, guidePaint)

        val previewBrush = b.copy(
            baseSizePx = b.baseSizePx.coerceIn(5f, if (showResponseSamples) 16f else 22f),
            isEraser = false
        )
        if (!showResponseSamples) {
            drawSampleStroke(canvas, previewBrush, w, h * 0.5f, h * 0.25f, pressureMode = 1, speed = 1f)
            return
        }
        drawSampleStroke(canvas, previewBrush, w, h * 0.22f, h * 0.08f, pressureMode = 0, speed = 1f)
        drawSampleStroke(canvas, previewBrush, w, h * 0.5f, h * 0.08f, pressureMode = 2, speed = 1f)
        drawSampleStroke(canvas, previewBrush, w, h * 0.78f, h * 0.08f, pressureMode = 1, speed = 4f)
    }

    private fun drawSampleStroke(
        canvas: Canvas,
        previewBrush: BrushConfig,
        width: Float,
        centerY: Float,
        amplitude: Float,
        pressureMode: Int,
        speed: Float
    ) {
        val padX = width * 0.07f
        val count = 36
        val pts = ArrayList<StrokePoint>(count)
        for (i in 0 until count) {
            val t = i / (count - 1f)
            val x = padX + (width - padX * 2f) * t
            val y = centerY + sin(t * 2f * PI).toFloat() * amplitude
            val pressure = when (pressureMode) {
                0 -> 0.18f
                2 -> 0.92f
                else -> (0.16f + 0.84f * sin(t * PI).toFloat()).coerceIn(0.14f, 1f)
            }
            val tilt = 0.15f + if (pressureMode == 2) 0.9f * t else 0.25f * t
            pts.add(
                StrokePoint(
                    x = x,
                    y = y,
                    pressure = pressure,
                    tilt = tilt,
                    orientation = 0.4f + t,
                    timeNs = (i * (8_000_000L / speed.toLong().coerceAtLeast(1L)))
                )
            )
        }
        BrushStrokeRenderer.renderStroke(
            canvas,
            DrawingStroke(
                id = "preview_${previewBrush.id}_$pressureMode",
                layerId = "preview",
                brush = previewBrush,
                colorArgb = strokeColor,
                isEraser = false,
                points = pts,
                rendererVersion = BrushStrokeRenderer.RENDERER_VERSION,
                textureSeed = previewBrush.id.hashCode().let { if (it == 0) 1 else it }
            ),
            scale = 1f
        )
    }
}

@Composable
private fun BrushEditorScreen(
    initialBrush: BrushConfig,
    onCancel: () -> Unit,
    onSave: (BrushConfig) -> Unit,
    onDelete: (() -> Unit)?
) {
    var draft by remember(initialBrush.id) { mutableStateOf(initialBrush) }
    var testPadClearVersion by remember { mutableIntStateOf(0) }
    var livePressure by remember { mutableFloatStateOf(0f) }
    var liveStylusActive by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioVoid)
    ) {
        // Machined Brush Editor Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(listOf(ComposeColor(0xFF1D1E24), ComposeColor(0xFF16171C)))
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
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StudioToolIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Cancelar",
                        inactiveTint = InkPrimary,
                        size = 38.dp,
                        iconSize = 20.dp,
                        onClick = onCancel
                    )
                    Column {
                        Text(
                            text = if (initialBrush.isBuiltIn) initialBrush.name else "Editor de pincel",
                            style = MaterialTheme.typography.titleLarge,
                            color = InkPrimary
                        )
                        Text(
                            text = draft.nibShape.labelEs,
                            style = MaterialTheme.typography.labelSmall,
                            color = StylusTeal
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioToolIconButton(
                        icon = Icons.Default.Refresh,
                        contentDescription = "Limpiar prueba",
                        size = 38.dp,
                        iconSize = 19.dp,
                        onClick = { testPadClearVersion++ }
                    )
                    StudioPrimaryGradientButton(
                        text = "Guardar",
                        icon = Icons.Default.Check,
                        compact = true,
                        onClick = { onSave(draft.copy(name = draft.name.ifBlank { "Pincel personalizado" })) },
                        modifier = Modifier.testTag("save_brush_button")
                    )
                }
            }
            HorizontalDivider(color = ComposeColor.White.copy(alpha = 0.07f))
        }

        val testPadContent: @Composable (Modifier) -> Unit = { padModifier ->
            val padShape = RoundedCornerShape(16.dp)
            Box(
                modifier = padModifier
                    .shadow(10.dp, padShape, ambientColor = ComposeColor.Black.copy(alpha = 0.65f))
                    .clip(padShape)
                    .background(ComposeColor(0xFF101115))
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            listOf(ComposeColor.White.copy(alpha = 0.14f), ComposeColor.White.copy(alpha = 0.04f))
                        ),
                        shape = padShape
                    )
            ) {
                AndroidView(
                    factory = { ctx ->
                        BrushTestPadView(ctx).apply {
                            onTelemetryChange = { p, isStylus ->
                                livePressure = p
                                liveStylusActive = isStylus
                            }
                        }
                    },
                    update = { pad ->
                        pad.brush = draft
                        pad.clearIfVersionChanged(testPadClearVersion)
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("brush_test_pad")
                )

                Text(
                    text = "ÁREA DE PRUEBA · S-PEN / TÁCTIL",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted.copy(alpha = 0.75f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                )

                // Live S-Pen / Touch Pressure Telemetry HUD
                Surface(
                    color = ComposeColor(0xCC14151B),
                    shape = RoundedCornerShape(99.dp),
                    border = BorderStroke(
                        1.dp,
                        if (liveStylusActive) StylusTeal.copy(alpha = 0.55f) else ComposeColor.White.copy(alpha = 0.10f)
                    ),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (livePressure > 0f) StylusTeal else InkMuted)
                        )
                        Box(
                            modifier = Modifier
                                .width(34.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(ComposeColor(0xFF282B36))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(livePressure.coerceIn(0f, 1f))
                                    .clip(CircleShape)
                                    .background(if (liveStylusActive) StylusTeal else StudioAccent)
                            )
                        }
                        Text(
                            text = "${(livePressure * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (livePressure > 0f) InkPrimary else InkMuted
                        )
                    }
                }
            }
        }

        val controlsContent: @Composable () -> Unit = {
            BrushStrokePreviewStrip(
                brush = draft,
                strokeColorArgb = Color.parseColor("#F5F5F7"),
                showResponseSamples = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(ComposeColor(0xFF101115))
            )
            // Name & Category
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = { draft = draft.copy(name = it) },
                    label = { Text("Nombre") },
                    singleLine = true,
                    shape = RoundedCornerShape(11.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = StudioSurface,
                        unfocusedContainerColor = StudioSurface,
                        focusedBorderColor = StudioAccent,
                        unfocusedBorderColor = ComposeColor.White.copy(alpha = 0.08f)
                    ),
                    modifier = Modifier
                        .weight(1.4f)
                        .testTag("brush_name_input")
                )
                OutlinedTextField(
                    value = draft.category,
                    onValueChange = { draft = draft.copy(category = it) },
                    label = { Text("Categoría") },
                    singleLine = true,
                    shape = RoundedCornerShape(11.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = StudioSurface,
                        unfocusedContainerColor = StudioSurface,
                        focusedBorderColor = StudioAccent,
                        unfocusedBorderColor = ComposeColor.White.copy(alpha = 0.08f)
                    ),
                    modifier = Modifier.weight(1f)
                )
            }

            // Nib shape selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioSectionHeader("Punta del pincel (Nib)")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    items(BrushNibShape.entries) { nib ->
                        val active = draft.nibShape == nib
                        Surface(
                            onClick = { draft = draft.copy(nibShape = nib) },
                            color = if (active) StudioAccentSoft else ComposeColor(0xFF1D1E24),
                            shape = RoundedCornerShape(9.dp),
                            border = BorderStroke(
                                1.dp,
                                if (active) StudioAccent else ComposeColor.White.copy(alpha = 0.08f)
                            )
                        ) {
                            Text(
                                text = nib.labelEs,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (active) ComposeColor.White else InkSecondary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.5.dp)
                            )
                        }
                    }
                }
                Text(draft.nibShape.descriptionEs, style = MaterialTheme.typography.bodySmall, color = InkMuted)
            }

            // Grouped Pro Controls Card 1: Stroke & Flow
            BrushParameterCard(title = "Trazo y flujo") {
                StudioSlimSlider(
                    label = "Tamaño base",
                    valueText = "${draft.baseSizePx.toInt()} px",
                    value = draft.baseSizePx,
                    valueRange = 2f..180f,
                    onValueChange = { draft = draft.copy(baseSizePx = it) }
                )
                StudioSlimSlider(
                    label = "Opacidad",
                    valueText = "${(draft.opacity * 100).toInt()}%",
                    value = draft.opacity,
                    valueRange = 0.05f..1f,
                    onValueChange = { draft = draft.copy(opacity = it) }
                )
                StudioSlimSlider(
                    label = "Dureza",
                    valueText = "${(draft.hardness * 100).toInt()}%",
                    value = draft.hardness,
                    valueRange = 0f..1f,
                    onValueChange = { draft = draft.copy(hardness = it) }
                )
                StudioSlimSlider(
                    label = "Espaciado",
                    valueText = "${(draft.spacing * 100).toInt()}%",
                    value = draft.spacing,
                    valueRange = 0.05f..0.8f,
                    onValueChange = { draft = draft.copy(spacing = it) }
                )
            }

            // Grouped Pro Controls Card 2: S-Pen Dynamics
            BrushParameterCard(title = "Dinámica S-Pen y textura") {
                StudioSlimSlider(
                    label = "Presión → Grosor",
                    valueText = "${(draft.pressureSizeSensitivity * 100).toInt()}%",
                    value = draft.pressureSizeSensitivity,
                    valueRange = 0f..1f,
                    accentColor = StylusTeal,
                    onValueChange = { draft = draft.copy(pressureSizeSensitivity = it) }
                )
                StudioSlimSlider(
                    label = "Presión → Opacidad",
                    valueText = "${(draft.pressureOpacitySensitivity * 100).toInt()}%",
                    value = draft.pressureOpacitySensitivity,
                    valueRange = 0f..1f,
                    accentColor = StylusTeal,
                    onValueChange = { draft = draft.copy(pressureOpacitySensitivity = it) }
                )
                StudioSlimSlider(
                    label = "Inclinación (Tilt)",
                    valueText = "${(draft.tiltSensitivity * 100).toInt()}%",
                    value = draft.tiltSensitivity,
                    valueRange = 0f..1f,
                    accentColor = StylusTeal,
                    onValueChange = { draft = draft.copy(tiltSensitivity = it) }
                )
                StudioSlimSlider(
                    label = "Estabilizador",
                    valueText = "${(draft.smoothing * 100).toInt()}%",
                    value = draft.smoothing,
                    valueRange = 0f..0.95f,
                    onValueChange = { draft = draft.copy(smoothing = it) }
                )
                StudioSlimSlider(
                    label = "Dispersión (Scatter)",
                    valueText = "${(draft.scatter * 100).toInt()}%",
                    value = draft.scatter,
                    valueRange = 0f..1f,
                    onValueChange = { draft = draft.copy(scatter = it) }
                )
                StudioSlimSlider(
                    label = "Afinado en puntas (Taper)",
                    valueText = "${(draft.taper * 100).toInt()}%",
                    value = draft.taper,
                    valueRange = 0f..1f,
                    onValueChange = { draft = draft.copy(taper = it) }
                )
                StudioSlimSlider(
                    label = "Flujo",
                    valueText = "${(draft.flow * 100).toInt()}%",
                    value = draft.flow,
                    valueRange = 0.05f..1f,
                    onValueChange = { draft = draft.copy(flow = it) }
                )
                ResponseCurvePicker(
                    label = "Curva de presión",
                    value = draft.pressureCurve,
                    onValueChange = { draft = draft.copy(pressureCurve = it) }
                )
                ResponseCurvePicker(
                    label = "Curva de grosor",
                    value = draft.sizeCurve,
                    onValueChange = { draft = draft.copy(sizeCurve = it) }
                )
                ResponseCurvePicker(
                    label = "Curva de opacidad",
                    value = draft.opacityCurve,
                    onValueChange = { draft = draft.copy(opacityCurve = it) }
                )
                ResponseCurvePicker(
                    label = "Curva de flujo",
                    value = draft.flowCurve,
                    onValueChange = { draft = draft.copy(flowCurve = it) }
                )
                StudioSlimSlider(
                    label = "Estabilización del gesto",
                    valueText = "${(draft.stabilization * 100).toInt()}%",
                    value = draft.stabilization,
                    valueRange = 0f..1f,
                    onValueChange = { draft = draft.copy(stabilization = it) }
                )
                StudioSlimSlider(
                    label = "Velocidad → grosor",
                    valueText = "${(draft.velocitySize * 100).toInt()}%",
                    value = draft.velocitySize,
                    valueRange = 0f..1f,
                    accentColor = StylusTeal,
                    onValueChange = { draft = draft.copy(velocitySize = it) }
                )
                StudioSlimSlider(
                    label = "Velocidad → opacidad",
                    valueText = "${(draft.velocityOpacity * 100).toInt()}%",
                    value = draft.velocityOpacity,
                    valueRange = 0f..1f,
                    accentColor = StylusTeal,
                    onValueChange = { draft = draft.copy(velocityOpacity = it) }
                )
                StudioSlimSlider(
                    label = "Velocidad → flujo",
                    valueText = "${(draft.velocityFlow * 100).toInt()}%",
                    value = draft.velocityFlow,
                    valueRange = 0f..1f,
                    accentColor = StylusTeal,
                    onValueChange = { draft = draft.copy(velocityFlow = it) }
                )
                val usesContinuousRibbon = draft.scatter <= 0.01f &&
                    (draft.isEraser || (draft.nibShape == BrushNibShape.ROUND && draft.hardness >= 0.70f))
                if (usesContinuousRibbon) {
                    Text(
                        text = "La separación por velocidad no aplica a esta cinta continua.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                } else {
                    StudioSlimSlider(
                        label = if (draft.nibShape == BrushNibShape.BRISTLE) {
                            "Velocidad → separación de cerdas"
                        } else {
                            "Velocidad → separación"
                        },
                        valueText = "${(draft.velocitySpacing * 100).toInt()}%",
                        value = draft.velocitySpacing,
                        valueRange = 0f..1f,
                        accentColor = StylusTeal,
                        onValueChange = { draft = draft.copy(velocitySpacing = it) }
                    )
                }
                StudioSlimSlider(
                    label = "Rotación aleatoria",
                    valueText = "${(draft.rotationJitter * 100).toInt()}%",
                    value = draft.rotationJitter,
                    valueRange = 0f..1f,
                    onValueChange = { draft = draft.copy(rotationJitter = it) }
                )
                StudioSlimSlider(
                    label = "Mezcla húmeda",
                    valueText = "${(draft.wetMix * 100).toInt()}%",
                    value = draft.wetMix,
                    valueRange = 0f..1f,
                    onValueChange = { draft = draft.copy(wetMix = it) }
                )
                StudioSlimSlider(
                    label = "Ángulo de bisel",
                    valueText = "${draft.nibAngleDeg.toInt()}°",
                    value = draft.nibAngleDeg,
                    valueRange = 0f..180f,
                    onValueChange = { draft = draft.copy(nibAngleDeg = it) }
                )
                BrushImagePicker(
                    label = "Punta",
                    value = draft.tipImageId,
                    options = listOf(
                        "" to "Ninguna",
                        BrushTipLibrary.TIP_ROUND to "Redonda",
                        BrushTipLibrary.TIP_CHISEL to "Bisel",
                        BrushTipLibrary.TIP_BRISTLE to "Cerdas"
                    ),
                    onValueChange = { draft = draft.copy(tipImageId = it) }
                )
                BrushImagePicker(
                    label = "Grano",
                    value = draft.grainImageId,
                    options = listOf(
                        "" to "Ninguno",
                        BrushTipLibrary.GRAIN_PAPER to "Papel",
                        BrushTipLibrary.GRAIN_CHARCOAL to "Carbón"
                    ),
                    onValueChange = { draft = draft.copy(grainImageId = it) }
                )
            }

            Surface(
                color = ComposeColor(0xFF1B1C22),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, ComposeColor.White.copy(alpha = 0.08f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                ) {
                    Column {
                        Text("Modo Borrador Alpha", style = MaterialTheme.typography.titleSmall, color = InkPrimary)
                        Text("Recorta canal transparente sin pintar color", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                    }
                    Switch(checked = draft.isEraser, onCheckedChange = { draft = draft.copy(isEraser = it) })
                }
            }

            if (onDelete != null) {
                OutlinedButton(
                    onClick = onDelete,
                    border = BorderStroke(1.dp, StudioError.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = StudioError, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Eliminar pincel personalizado", color = StudioError)
                }
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            if (maxWidth >= 680.dp) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                        .navigationBarsPadding()
                ) {
                    testPadContent(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                    Column(
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier
                            .weight(1.1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 16.dp)
                    ) {
                        controlsContent()
                    }
                }
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .navigationBarsPadding()
                        .padding(bottom = 24.dp)
                ) {
                    testPadContent(
                        Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                    )
                    controlsContent()
                }
            }
        }
    }
}

@Composable
private fun BrushParameterCard(
    title: String,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(15.dp)
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(listOf(ComposeColor(0xFF1F2027), ComposeColor(0xFF17181E)))
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(ComposeColor.White.copy(alpha = 0.11f), ComposeColor.White.copy(alpha = 0.03f))
                ),
                shape = shape
            )
            .padding(14.dp)
    ) {
        StudioSectionHeader(title)
        content()
    }
}

private class BrushTestPadView(context: Context) : View(context) {
    var brush: BrushConfig? = null
    var onTelemetryChange: ((pressure: Float, isStylus: Boolean) -> Unit)? = null

    private val strokes = mutableListOf<DrawingStroke>()
    private val activePts = mutableListOf<StrokePoint>()
    private var activeId = ""
    private var lastClearVersion = 0
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(38, 160, 160, 175)
    }

    fun clearIfVersionChanged(version: Int) {
        if (version != lastClearVersion) {
            lastClearVersion = version
            strokes.clear()
            activePts.clear()
            invalidate()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val b = brush ?: return false
        val isStylus = event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS
        val pressure = if (isStylus) event.getPressure(0).coerceIn(0.05f, 1f) else 0.72f
        val tilt = if (isStylus) event.getAxisValue(MotionEvent.AXIS_TILT, 0) else 0.25f
        val orient = if (isStylus) event.getAxisValue(MotionEvent.AXIS_ORIENTATION, 0) else 0f

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                onTelemetryChange?.invoke(pressure, isStylus)
                activeId = UUID.randomUUID().toString()
                activePts.clear()
                activePts.add(StrokePoint(event.x, event.y, pressure, tilt, orient, timeNs = event.eventTime * 1_000_000L))
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                onTelemetryChange?.invoke(pressure, isStylus)
                for (h in 0 until event.historySize) {
                    val hp = if (isStylus) event.getHistoricalPressure(0, h).coerceIn(0.05f, 1f) else 0.72f
                    activePts.add(
                        StrokePoint(
                            event.getHistoricalX(0, h),
                            event.getHistoricalY(0, h),
                            hp,
                            tilt,
                            orient,
                            timeNs = event.getHistoricalEventTime(h) * 1_000_000L
                        )
                    )
                }
                activePts.add(StrokePoint(event.x, event.y, pressure, tilt, orient, timeNs = event.eventTime * 1_000_000L))
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                onTelemetryChange?.invoke(0f, isStylus)
                if (activePts.isNotEmpty()) {
                    strokes.add(
                        DrawingStroke(
                            id = activeId,
                            layerId = "pad",
                            brush = b.copy(isEraser = false),
                            colorArgb = Color.parseColor("#F5F5F7"),
                            isEraser = false,
                            points = ArrayList(activePts),
                            rendererVersion = BrushStrokeRenderer.RENDERER_VERSION,
                            textureSeed = BrushStrokeRenderer.seedFromId(activeId)
                        )
                    )
                    if (strokes.size > 16) strokes.removeAt(0)
                }
                activePts.clear()
                parent?.requestDisallowInterceptTouchEvent(false)
                invalidate()
            }
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        // Subtle studio blueprint dot matrix on test pad
        val step = 36f
        var y = step
        while (y < height) {
            var x = step
            while (x < width) {
                canvas.drawCircle(x, y, 1.5f, dotPaint)
                x += step
            }
            y += step
        }

        for (s in strokes) {
            BrushStrokeRenderer.renderStroke(canvas, s, scale = 1f)
        }
        val b = brush
        if (b != null && activePts.isNotEmpty()) {
            BrushStrokeRenderer.renderStroke(
                canvas,
                DrawingStroke(
                    id = activeId,
                    layerId = "pad",
                    brush = b.copy(isEraser = false),
                    colorArgb = Color.parseColor("#F5F5F7"),
                    isEraser = false,
                    points = activePts,
                    rendererVersion = BrushStrokeRenderer.RENDERER_VERSION,
                    textureSeed = BrushStrokeRenderer.seedFromId(activeId.ifBlank { "pad" })
                ),
                scale = 1f
            )
        }
    }
}

@Composable
private fun ResponseCurvePicker(
    label: String,
    value: ResponseCurve,
    onValueChange: (ResponseCurve) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = InkMuted)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .padding(top = 6.dp)
                .horizontalScroll(rememberScrollState())
        ) {
            ResponseCurve.entries.forEach { curve ->
                val selected = curve == value
                Surface(
                    color = if (selected) StudioAccent else ComposeColor.White.copy(alpha = 0.06f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.clickable { onValueChange(curve) }
                ) {
                    Text(
                        text = curve.labelEs(),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        color = if (selected) ComposeColor.White else InkPrimary,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}

@Composable
private fun BrushImagePicker(
    label: String,
    value: String,
    options: List<Pair<String, String>>,
    onValueChange: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = InkMuted)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .padding(top = 6.dp)
                .horizontalScroll(rememberScrollState())
        ) {
            options.forEach { (id, title) ->
                val selected = id == value
                Surface(
                    color = if (selected) StudioAccent else ComposeColor.White.copy(alpha = 0.06f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.clickable { onValueChange(id) }
                ) {
                    Text(
                        text = title,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        color = if (selected) ComposeColor.White else InkPrimary,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}

private fun ResponseCurve.labelEs(): String = when (this) {
    ResponseCurve.LEGACY -> "Clásica"
    ResponseCurve.LINEAR -> "Lineal"
    ResponseCurve.SOFT -> "Suave"
    ResponseCurve.FIRM -> "Firme"
}
