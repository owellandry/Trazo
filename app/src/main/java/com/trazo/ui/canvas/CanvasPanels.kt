package com.trazo.ui.canvas

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import java.io.File
import com.trazo.data.model.BackgroundChoice
import com.trazo.data.model.BrushConfig
import com.trazo.data.model.DrawingLayer
import com.trazo.engine.MemoryTelemetry
import com.trazo.ui.brushes.BrushStrokePreviewStrip
import com.trazo.ui.components.StudioGlassPanel
import com.trazo.ui.components.StudioSectionHeader
import com.trazo.ui.components.StudioSlimSlider
import com.trazo.ui.gallery.AlphaCheckerboard
import com.trazo.ui.theme.InkMuted
import com.trazo.ui.theme.InkPrimary
import com.trazo.ui.theme.InkSecondary
import com.trazo.ui.theme.StudioAccent
import com.trazo.ui.theme.StudioAccentSoft
import com.trazo.ui.theme.StudioBorder
import com.trazo.ui.theme.StudioBorderSubtle
import com.trazo.ui.theme.StudioError
import com.trazo.ui.theme.StudioSuccess
import com.trazo.ui.theme.StudioSurfaceElevated
import com.trazo.ui.theme.StudioSurfaceHigh
import com.trazo.ui.theme.StylusTeal
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private data class ArtistPaletteSet(val name: String, val colors: List<Int>)

private val ProArtistPalettes = listOf(
    ArtistPaletteSet(
        "Estudio",
        listOf(
            0xFFF5F5F7.toInt(), 0xFF141418.toInt(), 0xFFE63946.toInt(), 0xFFFF6B4A.toInt(),
            0xFFF4A261.toInt(), 0xFFFFD166.toInt(), 0xFF52B788.toInt(), 0xFF2EC4B6.toInt(),
            0xFF389BFF.toInt(), 0xFF5E60CE.toInt(), 0xFF9B5DE5.toInt(), 0xFFF15BB5.toInt(),
            0xFF8D5B4C.toInt(), 0xFFE0B190.toInt(), 0xFF7B8194.toInt(), 0xFF2B2E3B.toInt()
        )
    ),
    ArtistPaletteSet(
        "Retrato",
        listOf(
            0xFFFFF1E6.toInt(), 0xFFFDE2CF.toInt(), 0xFFF5CBA7.toInt(), 0xFFE8B490.toInt(),
            0xFFD49A74.toInt(), 0xFFB87B56.toInt(), 0xFF8E583B.toInt(), 0xFF593424.toInt(),
            0xFFE29587.toInt(), 0xFFC96F69.toInt(), 0xFFA44A4A.toInt(), 0xFF6B2D38.toInt(),
            0xFF3D3439.toInt(), 0xFF635963.toInt(), 0xFF9EA7B8.toInt(), 0xFFE8ECF5.toInt()
        )
    ),
    ArtistPaletteSet(
        "Manga",
        listOf(
            0xFF0A0A0C.toInt(), 0xFF1E1F24.toInt(), 0xFF3A3C45.toInt(), 0xFF5E616E.toInt(),
            0xFF888C9B.toInt(), 0xFFB5B9C7.toInt(), 0xFFDFE2EC.toInt(), 0xFFFFFFFF.toInt(),
            0xFFD92B3A.toInt(), 0xFFFF5964.toInt(), 0xFF2A62FF.toInt(), 0xFF00C2D1.toInt(),
            0xFFFFC857.toInt(), 0xFF23CE6B.toInt(), 0xFF8F3DFF.toInt(), 0xFFFF70A6.toInt()
        )
    ),
    ArtistPaletteSet(
        "Cyber",
        listOf(
            0xFF090B1A.toInt(), 0xFF181A36.toInt(), 0xFF2E2252.toInt(), 0xFF541675.toInt(),
            0xFF9D177D.toInt(), 0xFFFF2A85.toInt(), 0xFFFF6B9D.toInt(), 0xFFFFB8D1.toInt(),
            0xFF00F5D4.toInt(), 0xFF00BBF9.toInt(), 0xFF3A86FF.toInt(), 0xFF8338EC.toInt(),
            0xFFFEE440.toInt(), 0xFFFF9F1C.toInt(), 0xFFCBF3F0.toInt(), 0xFFFFFFFF.toInt()
        )
    )
)

/**
 * Floating Machined-Glass Brush Library Popover with active left accent indicator.
 */
@Composable
fun FloatingBrushPopover(
    brushes: List<BrushConfig>,
    activeBrushId: String,
    isEraserMode: Boolean,
    onSelectBrush: (BrushConfig) -> Unit,
    onOpenBrushStudio: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedCat by remember { mutableStateOf("Todos") }
    val categories = remember(brushes) { listOf("Todos") + brushes.map { it.category }.distinct() }
    val filtered = remember(brushes, selectedCat) {
        if (selectedCat == "Todos") brushes else brushes.filter { it.category == selectedCat }
    }

    StudioGlassPanel(
        cornerRadius = 16.dp,
        modifier = modifier
            .width(302.dp)
            .heightIn(max = 445.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Biblioteca de pinceles", style = MaterialTheme.typography.titleSmall, color = InkPrimary)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        onClick = {
                            onDismiss()
                            onOpenBrushStudio()
                        },
                        color = StudioAccentSoft,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, StudioAccent.copy(alpha = 0.55f)),
                        modifier = Modifier.testTag("popover_create_brush_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = StudioAccent, modifier = Modifier.size(13.dp))
                            Text("Nuevo", style = MaterialTheme.typography.labelSmall, color = Color.White)
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = InkSecondary, modifier = Modifier.size(15.dp))
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(categories) { cat ->
                    val active = cat == selectedCat
                    Surface(
                        onClick = { selectedCat = cat },
                        color = if (active) StudioSurfaceHigh else Color.Transparent,
                        shape = RoundedCornerShape(7.dp),
                        border = BorderStroke(1.dp, if (active) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                    ) {
                        Text(
                            text = cat,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) InkPrimary else InkMuted,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = StudioBorderSubtle)
            Spacer(Modifier.height(8.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.weight(1f, fill = false)
            ) {
                items(filtered, key = { it.id }) { brush ->
                    val selected = (!isEraserMode && activeBrushId == brush.id) || (isEraserMode && brush.isEraser)
                    Surface(
                        onClick = { onSelectBrush(brush) },
                        color = if (selected) StudioAccentSoft.copy(alpha = 0.6f) else Color(0xFF1A1B20),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (selected) StudioAccent else Color.White.copy(alpha = 0.06f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("popover_brush_${brush.id}")
                    ) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            if (selected) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(64.dp)
                                        .background(StudioAccent)
                                )
                            }
                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = brush.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (selected) Color.White else InkPrimary
                                    )
                                    Text(
                                        text = "${brush.baseSizePx.toInt()}px",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) StudioAccent else InkMuted
                                    )
                                }
                                BrushStrokePreviewStrip(
                                    brush = brush,
                                    strokeColorArgb = if (brush.isEraser) AndroidColor.parseColor("#36D1DC") else AndroidColor.parseColor("#F5F5F7"),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(28.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF111216))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Pro HSV Hue Wheel + Inner SV Square with Previous-vs-Current comparison pill and Curated Palettes.
 */
@Composable
fun FloatingColorPopover(
    currentColorArgb: Int,
    recentColors: List<Int>,
    onSelectColor: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val initialColor = remember { currentColorArgb }
    val hsvInit = remember(currentColorArgb) {
        FloatArray(3).also { AndroidColor.colorToHSV(currentColorArgb, it) }
    }
    var hue by remember(currentColorArgb) { mutableFloatStateOf(hsvInit[0]) }
    var sat by remember(currentColorArgb) { mutableFloatStateOf(hsvInit[1]) }
    var value by remember(currentColorArgb) { mutableFloatStateOf(hsvInit[2]) }
    var selectedPaletteIndex by remember { mutableIntStateOf(0) }

    val previewArgb = AndroidColor.HSVToColor(floatArrayOf(hue, sat, value))
    val hexString = remember(previewArgb) { String.format(Locale.US, "#%06X", 0xFFFFFF and previewArgb) }

    StudioGlassPanel(
        cornerRadius = 16.dp,
        modifier = modifier.width(296.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .padding(14.dp)
                .verticalScroll(rememberScrollState())
        ) {
            // Header with Procreate/Photoshop Dual Previous-vs-Active Color Comparison Pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .height(24.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(7.dp))
                    ) {
                        Box(
                            modifier = Modifier
                                .width(22.dp)
                                .fillMaxHeight()
                                .background(Color(initialColor))
                                .clickable {
                                    val arr = FloatArray(3)
                                    AndroidColor.colorToHSV(initialColor, arr)
                                    hue = arr[0]; sat = arr[1]; value = arr[2]
                                    onSelectColor(initialColor)
                                }
                        )
                        Box(
                            modifier = Modifier
                                .width(26.dp)
                                .fillMaxHeight()
                                .background(Color(previewArgb))
                        )
                    }
                    Surface(
                        color = StudioSurfaceHigh,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.08f))
                    ) {
                        Text(
                            text = hexString,
                            style = MaterialTheme.typography.labelSmall,
                            color = InkPrimary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Cerrar color", tint = InkSecondary, modifier = Modifier.size(15.dp))
                }
            }

            // Iconic Pro HSV Hue Wheel + Inner SV Square
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(206.dp)
            ) {
                val ringThicknessDp = 20.dp
                Canvas(
                    modifier = Modifier
                        .size(204.dp)
                        .pointerInput(Unit) {
                            fun updateHue(pos: Offset) {
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val dx = pos.x - cx
                                val dy = pos.y - cy
                                val dist = hypot(dx, dy)
                                val outerR = size.width / 2f
                                val innerR = outerR - ringThicknessDp.toPx() - 10.dp.toPx()
                                if (dist >= innerR) {
                                    var deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                                    if (deg < 0f) deg += 360f
                                    hue = deg
                                    onSelectColor(AndroidColor.HSVToColor(floatArrayOf(hue, sat, value)))
                                }
                            }
                            detectTapGestures { updateHue(it) }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures { change, _ ->
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val dx = change.position.x - cx
                                val dy = change.position.y - cy
                                val dist = hypot(dx, dy)
                                val outerR = size.width / 2f
                                val innerR = outerR - ringThicknessDp.toPx() - 12.dp.toPx()
                                if (dist >= innerR) {
                                    change.consume()
                                    var deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                                    if (deg < 0f) deg += 360f
                                    hue = deg
                                    onSelectColor(AndroidColor.HSVToColor(floatArrayOf(hue, sat, value)))
                                }
                            }
                        }
                ) {
                    val strokePx = ringThicknessDp.toPx()
                    val r = (size.minDimension - strokePx) / 2f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val sweepColors = listOf(
                        Color.Red, Color.Yellow, Color.Green,
                        Color.Cyan, Color.Blue, Color.Magenta, Color.Red
                    )
                    drawCircle(
                        brush = Brush.sweepGradient(sweepColors, center),
                        radius = r,
                        center = center,
                        style = Stroke(width = strokePx)
                    )
                    // Subtle outer & inner specular rim lines
                    drawCircle(
                        color = Color.White.copy(alpha = 0.14f),
                        radius = r + strokePx * 0.5f,
                        center = center,
                        style = Stroke(width = 0.8.dp.toPx())
                    )
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.35f),
                        radius = r - strokePx * 0.5f,
                        center = center,
                        style = Stroke(width = 0.8.dp.toPx())
                    )
                    val rad = (hue * PI / 180.0).toFloat()
                    val marker = Offset(center.x + cos(rad) * r, center.y + sin(rad) * r)
                    drawCircle(Color.White, radius = strokePx * 0.44f, center = marker, style = Stroke(width = 2.5.dp.toPx()))
                    drawCircle(Color.Black.copy(alpha = 0.55f), radius = strokePx * 0.30f, center = marker, style = Stroke(width = 1.dp.toPx()))
                }

                // Inner Saturation/Value Square
                val pureHue = Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))
                Box(
                    modifier = Modifier
                        .size(106.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(Brush.horizontalGradient(listOf(Color.White, pureHue)))
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                        .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(7.dp))
                        .pointerInput(hue) {
                            detectTapGestures { offset ->
                                sat = (offset.x / size.width).coerceIn(0f, 1f)
                                value = (1f - offset.y / size.height).coerceIn(0f, 1f)
                                onSelectColor(AndroidColor.HSVToColor(floatArrayOf(hue, sat, value)))
                            }
                        }
                        .pointerInput(hue) {
                            detectDragGestures { change, _ ->
                                change.consume()
                                sat = (change.position.x / size.width).coerceIn(0f, 1f)
                                value = (1f - change.position.y / size.height).coerceIn(0f, 1f)
                                onSelectColor(AndroidColor.HSVToColor(floatArrayOf(hue, sat, value)))
                            }
                        }
                ) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val cx = sat * size.width
                        val cy = (1f - value) * size.height
                        drawCircle(Color.White, radius = 7.dp.toPx(), center = Offset(cx, cy), style = Stroke(width = 2.2.dp.toPx()))
                        drawCircle(Color.Black, radius = 5.dp.toPx(), center = Offset(cx, cy), style = Stroke(width = 1.dp.toPx()))
                    }
                }
            }

            if (recentColors.isNotEmpty()) {
                StudioSectionHeader("Recientes")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(recentColors.take(8)) { argb ->
                        SwatchTile(argb = argb, selected = argb == previewArgb) {
                            val arr = FloatArray(3)
                            AndroidColor.colorToHSV(argb, arr)
                            hue = arr[0]; sat = arr[1]; value = arr[2]
                            onSelectColor(argb)
                        }
                    }
                }
            }

            // Palette Collection Switcher (Estudio / Retrato / Manga / Cyber)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                ProArtistPalettes.forEachIndexed { idx, pal ->
                    val active = idx == selectedPaletteIndex
                    Surface(
                        onClick = { selectedPaletteIndex = idx },
                        color = if (active) StudioSurfaceHigh else Color.Transparent,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(0.8.dp, if (active) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                    ) {
                        Text(
                            text = pal.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) InkPrimary else InkMuted,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            val currentSwatches = ProArtistPalettes[selectedPaletteIndex].colors
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                currentSwatches.chunked(8).forEach { row ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        row.forEach { argb ->
                            SwatchTile(
                                argb = argb,
                                selected = argb == previewArgb,
                                modifier = Modifier.weight(1f)
                            ) {
                                val arr = FloatArray(3)
                                AndroidColor.colorToHSV(argb, arr)
                                hue = arr[0]; sat = arr[1]; value = arr[2]
                                onSelectColor(argb)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwatchTile(
    argb: Int,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(26.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(argb))
            .border(
                width = if (selected) 2.dp else 0.8.dp,
                color = if (selected) Color.White else Color.White.copy(alpha = 0.14f),
                shape = RoundedCornerShape(6.dp)
            )
            .clickable(onClick = onClick)
    ) {
        if (selected) {
            val luma = (0.299 * AndroidColor.red(argb) + 0.587 * AndroidColor.green(argb) + 0.114 * AndroidColor.blue(argb))
            Icon(
                Icons.Default.Check,
                contentDescription = null,
                tint = if (luma > 160) Color.Black else Color.White,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}

/**
 * Procreate / MediBang style Floating Layers Panel with miniature preview tiles & active side accent bar.
 */
@Composable
fun FloatingLayersPopover(
    layers: List<DrawingLayer>,
    activeLayerId: String,
    backgroundColorArgb: Int,
    onSelectLayer: (String) -> Unit,
    onAddLayer: () -> Unit,
    onToggleVisibility: (String) -> Unit,
    onOpacityChange: (String, Float) -> Unit,
    onDeleteLayer: (String) -> Unit,
    onBackgroundChange: (Int) -> Unit,
    onDismiss: () -> Unit,
    fillReferenceMode: com.trazo.engine.FillReferenceMode = com.trazo.engine.FillReferenceMode.VISIBLE_LAYERS,
    onFillReferenceMode: (com.trazo.engine.FillReferenceMode) -> Unit = {},
    modifier: Modifier = Modifier
) {
    StudioGlassPanel(
        cornerRadius = 16.dp,
        modifier = modifier
            .width(296.dp)
            .heightIn(max = 460.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .padding(14.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Layers, contentDescription = null, tint = StudioAccent, modifier = Modifier.size(17.dp))
                    Text("Capas", style = MaterialTheme.typography.titleSmall, color = InkPrimary)
                    Surface(color = StudioSurfaceHigh, shape = RoundedCornerShape(5.dp)) {
                        Text(
                            text = "${layers.size}/16",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSecondary,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        onClick = onAddLayer,
                        enabled = layers.size < 16,
                        color = StudioAccentSoft,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, StudioAccent.copy(alpha = 0.5f)),
                        modifier = Modifier.testTag("popover_add_layer")
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = "Añadir capa",
                            tint = if (layers.size < 16) Color.White else InkMuted,
                            modifier = Modifier.padding(6.dp).size(15.dp)
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar capas", tint = InkSecondary, modifier = Modifier.size(15.dp))
                    }
                }
            }

            HorizontalDivider(color = StudioBorderSubtle)

            Text("Referencia del relleno", style = MaterialTheme.typography.labelSmall, color = InkMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(
                    com.trazo.engine.FillReferenceMode.VISIBLE_LAYERS to "Visibles",
                    com.trazo.engine.FillReferenceMode.CURRENT_LAYER to "Actual",
                    com.trazo.engine.FillReferenceMode.DESTINATION_LAYER to "Destino"
                ).forEach { (mode, label) ->
                    val selected = mode == fillReferenceMode
                    Surface(
                        onClick = { onFillReferenceMode(mode) },
                        color = if (selected) StudioAccentSoft else Color(0xFF1A1B20),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (selected) StudioAccent else Color.White.copy(alpha = 0.08f))
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) Color.White else InkSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            layers.reversed().forEach { layer ->
                val isSelected = layer.id == activeLayerId
                Surface(
                    onClick = { onSelectLayer(layer.id) },
                    color = if (isSelected) StudioAccentSoft.copy(alpha = 0.52f) else Color(0xFF1A1B20),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (isSelected) StudioAccent else Color.White.copy(alpha = 0.06f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(82.dp)
                                    .background(StudioAccent)
                            )
                        }
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    // Miniature Layer Preview Box
                                    Box(
                                        modifier = Modifier
                                            .size(width = 30.dp, height = 24.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .border(0.8.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(4.dp))
                                    ) {
                                        AlphaCheckerboard(modifier = Modifier.matchParentSize())
                                        val rasterFile = layer.rasterImagePath?.let { File(it) }
                                        if (rasterFile != null && rasterFile.exists()) {
                                            AsyncImage(
                                                model = rasterFile,
                                                contentDescription = "Miniatura de ${layer.name}",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.matchParentSize()
                                            )
                                        }
                                    }
                                    Column {
                                        Text(
                                            text = layer.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (isSelected) Color.White else InkPrimary
                                        )
                                        Text(
                                            text = buildList {
                                                add(if (layer.isVisible) {
                                                    "${layer.blendMode.replaceFirstChar { it.uppercase() }} · ${(layer.opacity * 100).toInt()}%"
                                                } else "Oculta")
                                                if (layer.isLocked) add("Bloqueada")
                                            }.joinToString(" · "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (layer.isVisible) InkMuted else StudioError.copy(alpha = 0.8f)
                                        )
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { onToggleVisibility(layer.id) },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (layer.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                            contentDescription = "Visibilidad de capa",
                                            tint = if (layer.isVisible) InkPrimary else InkMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    if (layers.size > 1) {
                                        IconButton(
                                            onClick = { onDeleteLayer(layer.id) },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Eliminar capa",
                                                tint = StudioError,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            StudioSlimSlider(
                                label = "Opacidad",
                                valueText = "${(layer.opacity * 100).toInt()}%",
                                value = layer.opacity,
                                valueRange = 0.05f..1f,
                                onValueChange = { onOpacityChange(layer.id, it) }
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = StudioBorderSubtle)
            StudioSectionHeader("Papel / Transparencia")

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                BackgroundChoice.entries.forEach { bg ->
                    val active = bg.argb == backgroundColorArgb
                    Surface(
                        onClick = { onBackgroundChange(bg.argb) },
                        color = if (active) StudioAccentSoft else Color(0xFF1A1B20),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (active) StudioAccent else Color.White.copy(alpha = 0.08f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(vertical = 7.dp, horizontal = 2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, StudioBorder, CircleShape)
                            ) {
                                if (bg == BackgroundChoice.TRANSPARENT) {
                                    AlphaCheckerboard(modifier = Modifier.size(22.dp))
                                } else {
                                    Box(modifier = Modifier.size(22.dp).background(Color(bg.argb)))
                                }
                            }
                            Text(
                                text = when (bg) {
                                    BackgroundChoice.TRANSPARENT -> "Alpha"
                                    BackgroundChoice.WHITE -> "Blanco"
                                    BackgroundChoice.WARM_PAPER -> "Crema"
                                    BackgroundChoice.GRAPHITE -> "Oscuro"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) Color.White else InkSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MemoryHealthDialog(
    telemetry: MemoryTelemetry?,
    nativeWidth: Int,
    nativeHeight: Int,
    strokeCount: Int,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        icon = { Icon(Icons.Default.Memory, contentDescription = null, tint = StylusTeal) },
        title = { Text("Motor de memoria y formato", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Los trazos se almacenan en formato vectorial comprimido (.trazo.gz) y el búfer activo se adapta a la RAM para soportar formatos 4K sin cierres inesperados.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )

                if (telemetry != null) {
                    Surface(
                        color = StudioSurfaceElevated,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, StudioBorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Heap RAM activa", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    "${telemetry.usedHeapMb} / ${telemetry.maxHeapMb} MB",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = StudioSuccess
                                )
                            }
                            LinearProgressIndicator(
                                progress = { telemetry.heapUsageFraction },
                                color = if (telemetry.heapUsageFraction > 0.78f) StudioError else StylusTeal,
                                trackColor = StudioSurfaceHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        }
                    }

                    MetricRow("Exportación nativa", "$nativeWidth × $nativeHeight px")
                    MetricRow(
                        "Búfer interactivo",
                        "${telemetry.workingSpec.bufferWidth}×${telemetry.workingSpec.bufferHeight} (${String.format(Locale.US, "%.1f", telemetry.workingSpec.estimatedBufferMb)} MB)"
                    )
                    MetricRow(
                        "RAM sin comprimir evitada",
                        String.format(Locale.US, "%.1f MB/capa", telemetry.workingSpec.nativeUncompressedMb)
                    )
                    MetricRow(
                        "Archivo en disco (.trazo.gz)",
                        String.format(Locale.US, "%.1f KB · %d trazos", telemetry.journalSizeKb, strokeCount)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cerrar", color = StudioAccent)
            }
        }
    )
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = InkSecondary, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelMedium, color = InkPrimary)
    }
}
