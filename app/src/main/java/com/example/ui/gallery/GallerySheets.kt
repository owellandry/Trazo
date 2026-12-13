package com.example.ui.gallery

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.ArtworkEntity
import com.example.data.model.BackgroundChoice
import com.example.data.model.CanvasPresets
import com.example.engine.MemoryBudgetManager
import com.example.ui.components.StudioSectionHeader
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.StudioAccent
import com.example.ui.theme.StudioAccentSoft
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderSubtle
import com.example.ui.theme.StudioCanvasBackdrop
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StylusTeal
import java.util.Locale

private val SuggestedTags = listOf("Boceto", "Manga", "Personaje", "Tinta", "Retrato", "Paisaje", "Concepto")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NewCanvasModalSheet(
    existingTags: List<String>,
    onDismiss: () -> Unit,
    onCreate: (title: String, widthPx: Int, heightPx: Int, bgArgb: Int, tags: List<String>) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by remember { mutableStateOf("") }
    var selectedPresetId by remember { mutableStateOf(CanvasPresets.all.first().id) }
    var useCustomSize by remember { mutableStateOf(false) }
    var customWidthText by remember { mutableStateOf("2400") }
    var customHeightText by remember { mutableStateOf("3200") }
    var selectedBg by remember { mutableStateOf(BackgroundChoice.TRANSPARENT) }
    var selectedTags by remember { mutableStateOf(setOf<String>()) }
    var customTagsText by remember { mutableStateOf("") }

    val activeWidth = if (useCustomSize) {
        customWidthText.toIntOrNull()?.coerceIn(256, 4096) ?: 2048
    } else {
        CanvasPresets.all.first { it.id == selectedPresetId }.widthPx
    }
    val activeHeight = if (useCustomSize) {
        customHeightText.toIntOrNull()?.coerceIn(256, 4096) ?: 2048
    } else {
        CanvasPresets.all.first { it.id == selectedPresetId }.heightPx
    }
    val workingSpec = remember(activeWidth, activeHeight) {
        MemoryBudgetManager.computeWorkingBuffer(activeWidth, activeHeight)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioSurface
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.new_canvas_title), style = MaterialTheme.typography.headlineSmall, color = InkPrimary)
                TextButton(onClick = { useCustomSize = !useCustomSize }) {
                    Text(if (useCustomSize) "Usar formatos" else "Tamaño manual", color = StudioAccent)
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(R.string.new_canvas_name_label)) },
                placeholder = { Text("Ej. Página 01 · Entintado", color = InkMuted) },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = StudioCanvasBackdrop,
                    unfocusedContainerColor = StudioCanvasBackdrop,
                    focusedBorderColor = StudioAccent,
                    unfocusedBorderColor = StudioBorderSubtle
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("new_canvas_title_input")
            )

            // Visual Proportional Canvas Format Cards
            if (!useCustomSize) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioSectionHeader("Formato y proporción")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(CanvasPresets.all) { preset ->
                            VisualFormatPresetCard(
                                preset = preset,
                                selected = selectedPresetId == preset.id,
                                onClick = { selectedPresetId = preset.id }
                            )
                        }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = customWidthText,
                        onValueChange = { customWidthText = it.filter(Char::isDigit).take(4) },
                        label = { Text(stringResource(R.string.new_canvas_width_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = customHeightText,
                        onValueChange = { customHeightText = it.filter(Char::isDigit).take(4) },
                        label = { Text(stringResource(R.string.new_canvas_height_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Sleek Compact Memory Safety Bar
            Surface(
                color = StudioSurfaceElevated,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, StudioBorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Icon(Icons.Default.Memory, contentDescription = null, tint = StylusTeal, modifier = Modifier.size(16.dp))
                    Text(
                        text = String.format(
                            Locale.US,
                            "Anti-OOM: %d×%d px usa %.1f MB en RAM (en vez de %.1f MB). Exportación PNG en resolución completa.",
                            activeWidth,
                            activeHeight,
                            workingSpec.estimatedBufferMb,
                            workingSpec.nativeUncompressedMb
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSecondary
                    )
                }
            }

            // Paper Background Selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioSectionHeader("Papel / Canal Alpha")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    BackgroundChoice.entries.forEach { bg ->
                        val active = selectedBg == bg
                        Surface(
                            onClick = { selectedBg = bg },
                            color = if (active) StudioAccentSoft.copy(alpha = 0.6f) else StudioSurfaceElevated,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (active) StudioAccent else StudioBorderSubtle),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("bg_choice_${bg.name.lowercase()}")
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .border(1.dp, StudioBorder, CircleShape)
                                ) {
                                    if (bg == BackgroundChoice.TRANSPARENT) {
                                        AlphaCheckerboard(modifier = Modifier.size(28.dp))
                                    } else {
                                        Box(modifier = Modifier.size(28.dp).background(Color(bg.argb)))
                                    }
                                    if (active) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = null,
                                            tint = if (bg == BackgroundChoice.WHITE || bg == BackgroundChoice.WARM_PAPER) Color.Black else Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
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
                                    color = if (active) Color.White else InkSecondary
                                )
                            }
                        }
                    }
                }
            }

            // Clean Tag Pills
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioSectionHeader("Etiquetas")
                val allSuggestions = remember(existingTags) { (existingTags + SuggestedTags).distinct() }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    allSuggestions.forEach { tag ->
                        val picked = tag in selectedTags
                        Surface(
                            onClick = { selectedTags = if (picked) selectedTags - tag else selectedTags + tag },
                            color = if (picked) StudioAccentSoft else StudioSurfaceElevated,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (picked) StudioAccent else StudioBorderSubtle)
                        ) {
                            Text(
                                text = "#$tag",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (picked) StudioAccent else InkSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = customTagsText,
                    onValueChange = { customTagsText = it },
                    placeholder = { Text("Otras etiquetas separadas por coma…", color = InkMuted) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = StudioCanvasBackdrop,
                        unfocusedContainerColor = StudioCanvasBackdrop,
                        focusedBorderColor = StudioAccent,
                        unfocusedBorderColor = StudioBorderSubtle
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            StudioPrimaryGradientButton(
                text = stringResource(R.string.new_canvas_create_button),
                icon = Icons.Default.Add,
                onClick = {
                    val extra = customTagsText.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    val finalTags = (selectedTags + extra).toList()
                    onCreate(
                        title.ifBlank { "Obra ${activeWidth}×${activeHeight}" },
                        activeWidth,
                        activeHeight,
                        selectedBg.argb,
                        finalTags
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("create_canvas_confirm_button")
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditArtworkMetadataDialog(
    artwork: ArtworkEntity,
    existingTags: List<String>,
    onDismiss: () -> Unit,
    onSave: (title: String, isCompleted: Boolean, tags: List<String>) -> Unit
) {
    var title by remember { mutableStateOf(artwork.title) }
    var isCompleted by remember { mutableStateOf(artwork.isCompleted) }
    var selectedTags by remember { mutableStateOf(artwork.tagsList().toSet()) }
    var newTagText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioSurface,
        title = { Text("Etiquetas y estado", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Surface(
                    color = StudioSurfaceElevated,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, StudioBorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = if (isCompleted) StudioGold else InkMuted,
                                modifier = Modifier.size(18.dp)
                            )
                            Text("Obra terminada", style = MaterialTheme.typography.titleSmall)
                        }
                        Switch(checked = isCompleted, onCheckedChange = { isCompleted = it })
                    }
                }

                StudioSectionHeader("Etiquetas")
                val pool = remember(existingTags, selectedTags) {
                    (selectedTags + existingTags + SuggestedTags).distinct()
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    pool.forEach { tag ->
                        val active = tag in selectedTags
                        Surface(
                            onClick = { selectedTags = if (active) selectedTags - tag else selectedTags + tag },
                            color = if (active) StudioAccentSoft else StudioSurfaceElevated,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (active) StudioAccent else StudioBorderSubtle)
                        ) {
                            Text(
                                text = "#$tag",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) StudioAccent else InkSecondary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newTagText,
                        onValueChange = { newTagText = it },
                        placeholder = { Text("Nueva etiqueta", color = InkMuted) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            val clean = newTagText.trim().removePrefix("#")
                            if (clean.isNotEmpty()) {
                                selectedTags = selectedTags + clean
                                newTagText = ""
                            }
                        }
                    ) {
                        Text("Añadir", color = StudioAccent)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val pending = newTagText.trim().removePrefix("#")
                    val finalTags = if (pending.isNotEmpty()) (selectedTags + pending).toList() else selectedTags.toList()
                    onSave(title, isCompleted, finalTags)
                },
                colors = ButtonDefaults.buttonColors(containerColor = StudioAccent, contentColor = Color.White),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), color = InkSecondary)
            }
        }
    )
}
