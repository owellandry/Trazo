package com.example.ui.export

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.ArtworkEntity
import com.example.engine.ExportResult
import com.example.engine.MemoryBudgetManager
import com.example.ui.components.StudioSectionHeader
import com.example.ui.gallery.AlphaCheckerboard
import com.example.ui.gallery.formatCompactBytes
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.StudioAccent
import com.example.ui.theme.StudioAccentSoft
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioErrorContainer
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StylusTeal
import com.example.ui.theme.StylusTealContainer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportPngModalSheet(
    artwork: ArtworkEntity,
    isExporting: Boolean,
    exportResult: ExportResult?,
    onExportToGallery: (scale: Float, transparentBackground: Boolean) -> Unit,
    onExportForShare: (scale: Float, transparentBackground: Boolean, onReady: (ExportResult) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var transparentBg by remember(artwork.id) { mutableStateOf(true) }
    var selectedScale by remember(artwork.id) { mutableFloatStateOf(1f) }

    val safeScale = remember(artwork.widthPx, artwork.heightPx, selectedScale) {
        MemoryBudgetManager.computeMaxSafeExportScale(artwork.widthPx, artwork.heightPx, selectedScale)
    }
    val outW = (artwork.widthPx * safeScale).toInt()
    val outH = (artwork.heightPx * safeScale).toInt()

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
                    Text(stringResource(R.string.export_title), style = MaterialTheme.typography.headlineSmall, color = InkPrimary)
                    Text(
                        "${artwork.title} · PNG 32-bit RGBA sin pérdida",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                }
                Surface(
                    color = StylusTealContainer.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, StylusTeal.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = "ARGB_8888",
                        style = MaterialTheme.typography.labelSmall,
                        color = StylusTeal,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Visual Alpha Channel Preview Card
            val alphaCardShape = RoundedCornerShape(14.dp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(alphaCardShape)
                    .background(
                        Brush.verticalGradient(listOf(Color(0xFF21222A), Color(0xFF191A20)))
                    )
                    .border(
                        width = 1.dp,
                        color = if (transparentBg) StudioAccent.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.08f),
                        shape = alphaCardShape
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                ) {
                    if (transparentBg) {
                        AlphaCheckerboard(modifier = Modifier.size(40.dp))
                    } else {
                        val bg = artwork.backgroundColorArgb
                        val isBgAlpha = ((bg ushr 24) and 0xFF) == 0
                        if (isBgAlpha) {
                            AlphaCheckerboard(modifier = Modifier.size(40.dp))
                        } else {
                            Box(modifier = Modifier.size(40.dp).background(Color(bg)))
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.export_transparent_label), style = MaterialTheme.typography.titleSmall, color = InkPrimary)
                    Text(
                        if (transparentBg) "Sin fondo de papel · Canal Alpha limpio"
                        else "Incluye el color de papel del lienzo",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary
                    )
                }
                Switch(
                    checked = transparentBg,
                    onCheckedChange = { transparentBg = it },
                    modifier = Modifier.testTag("export_transparent_switch")
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioSectionHeader("Resolución de salida")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(1f to "1× Nativo", 1.5f to "1.5× HD+", 2f to "2× Ultra").forEach { (scale, label) ->
                        val active = selectedScale == scale
                        Surface(
                            onClick = { selectedScale = scale },
                            color = if (active) StudioAccentSoft else StudioSurfaceElevated,
                            shape = RoundedCornerShape(11.dp),
                            border = BorderStroke(
                                1.dp,
                                if (active) StudioAccent else Color.White.copy(alpha = 0.08f)
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 11.dp, horizontal = 8.dp)) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (active) Color.White else InkSecondary
                                )
                            }
                        }
                    }
                }
                Text(
                    text = "Salida final segura: $outW × $outH px",
                    style = MaterialTheme.typography.labelMedium,
                    color = StylusTeal
                )
            }

            if (exportResult != null) {
                Surface(
                    color = if (exportResult.success) StylusTealContainer.copy(alpha = 0.7f) else StudioErrorContainer,
                    shape = RoundedCornerShape(11.dp),
                    border = BorderStroke(
                        1.dp,
                        if (exportResult.success) StudioSuccess.copy(alpha = 0.4f) else Color.White.copy(alpha = 0.1f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        if (exportResult.success) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = StudioSuccess)
                        }
                        Text(
                            text = if (exportResult.success) {
                                "Guardado: ${exportResult.outputWidth}×${exportResult.outputHeight} px (${formatCompactBytes(exportResult.fileSizeBytes)})"
                            } else {
                                exportResult.errorMessage ?: "Error al exportar"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = InkPrimary
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val primaryShape = RoundedCornerShape(12.dp)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1.25f)
                        .height(50.dp)
                        .shadow(
                            elevation = 8.dp,
                            shape = primaryShape,
                            ambientColor = StudioAccent.copy(alpha = 0.45f),
                            spotColor = StudioAccent.copy(alpha = 0.55f)
                        )
                        .clip(primaryShape)
                        .background(
                            if (isExporting) {
                                Brush.verticalGradient(listOf(StudioAccent.copy(alpha = 0.55f), Color(0xFF1C5AA6)))
                            } else {
                                Brush.verticalGradient(listOf(Color(0xFF4BA8FF), Color(0xFF217CE6)))
                            }
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.30f), primaryShape)
                        .clickable(enabled = !isExporting) {
                            onExportToGallery(selectedScale, transparentBg)
                        }
                        .testTag("export_save_gallery_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isExporting) {
                            CircularProgressIndicator(strokeWidth = 2.dp, color = Color.White, modifier = Modifier.size(18.dp))
                        } else {
                            Icon(Icons.Default.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        Text(
                            text = stringResource(R.string.export_save_gallery),
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        onExportForShare(selectedScale, transparentBg) { res ->
                            if (res.success && res.shareUri != null) {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "image/png"
                                    putExtra(Intent.EXTRA_STREAM, res.shareUri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(intent, "Compartir PNG de alta resolución"))
                            }
                        }
                    },
                    enabled = !isExporting,
                    border = BorderStroke(1.dp, StudioBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("export_share_button")
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.export_share), color = InkPrimary)
                }
            }
        }
    }
}
