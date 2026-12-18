package com.trazo.ui.gallery

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.trazo.data.storage.SketchImportProgress
import com.trazo.ui.components.StudioSectionHeader
import com.trazo.ui.theme.InkMuted
import com.trazo.ui.theme.InkPrimary
import com.trazo.ui.theme.InkSecondary
import com.trazo.ui.theme.StudioBorder
import com.trazo.ui.theme.StudioBorderSubtle
import com.trazo.ui.theme.StudioAccent
import com.trazo.ui.theme.StudioSuccess
import com.trazo.ui.theme.StudioSurface
import com.trazo.ui.theme.StudioSurfaceElevated
import com.trazo.ui.theme.StudioSurfaceHigh
import com.trazo.ui.theme.StylusTeal
import com.trazo.ui.theme.StylusTealContainer

/**
 * Dedicated Sony Sketch (`.sktz`, `.sketch`, `.zip`, PNG/JPG & full folder) import sheet.
 * Uses Play-Policy-compliant Storage Access Framework (OpenMultipleDocuments & OpenDocumentTree)
 * so zero broad storage permissions are needed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportSketchModalSheet(
    progress: SketchImportProgress,
    onImportDocuments: (List<Uri>) -> Unit,
    onImportFolderTree: (Uri) -> Unit,
    onDismiss: () -> Unit
) {
    val multiFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onImportDocuments(uris)
        }
    }

    val folderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            onImportFolderTree(treeUri)
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!progress.isImporting) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = StudioSurface
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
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
                    Text("Importar desde Sketch", style = MaterialTheme.typography.headlineSmall, color = InkPrimary)
                    Text(
                        "Compatible con Sony Sketch (.sktz / .sketch), respaldos .zip y galería PNG/JPG",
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
                        text = ".SKTZ",
                        style = MaterialTheme.typography.labelSmall,
                        color = StylusTeal,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // What gets preserved info card
            val infoShape = RoundedCornerShape(14.dp)
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(infoShape)
                    .background(StudioSurfaceElevated)
                    .border(1.dp, StudioBorderSubtle, infoShape)
                    .padding(14.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(StylusTeal.copy(alpha = 0.16f))
                ) {
                    Icon(Icons.Default.Layers, contentDescription = null, tint = StylusTeal, modifier = Modifier.size(18.dp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                    Text("Conserva capas separadas y transparencia", style = MaterialTheme.typography.titleSmall, color = InkPrimary)
                    Text(
                        "Al importar archivos .sktz o un .zip con tus dibujos de Sony Sketch, Trazo Studio extrae cada capa PNG individual, su orden, visibilidad y opacidad para que sigas dibujando con S-Pen y los organiza automáticamente con #Sketch.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary
                    )
                }
            }

            if (progress.isImporting) {
                Surface(
                    color = StudioSurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StudioAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = progress.currentFileName.ifBlank { "Importando dibujos…" },
                                style = MaterialTheme.typography.labelLarge,
                                color = InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (progress.totalCount > 0) {
                                Text(
                                    text = "${progress.processedCount}/${progress.totalCount}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StylusTeal
                                )
                            }
                        }
                        if (progress.totalCount > 0) {
                            LinearProgressIndicator(
                                progress = { (progress.processedCount.toFloat() / progress.totalCount.toFloat()).coerceIn(0f, 1f) },
                                color = StudioAccent,
                                trackColor = StudioSurfaceHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(99.dp))
                            )
                        } else {
                            LinearProgressIndicator(
                                color = StudioAccent,
                                trackColor = StudioSurfaceHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(99.dp))
                            )
                        }
                        Text(
                            text = "${progress.importedArtworks} obras · ${progress.importedLayers} capas extraídas",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkMuted
                        )
                    }
                }
            } else if (progress.summaryMessage != null) {
                Surface(
                    color = StylusTealContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StudioSuccess.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(13.dp)
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = StudioSuccess, modifier = Modifier.size(20.dp))
                        Text(progress.summaryMessage, style = MaterialTheme.typography.bodySmall, color = InkPrimary)
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StudioSectionHeader("Elige cómo importar tus dibujos")

                StudioPrimaryGradientButton(
                    text = "Seleccionar archivos (.sktz, .sketch, .zip, PNG)",
                    icon = Icons.Default.FileUpload,
                    onClick = {
                        if (!progress.isImporting) {
                            multiFileLauncher.launch(arrayOf("*/*"))
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("import_sketch_files_button")
                )

                val folderBtnShape = RoundedCornerShape(12.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(folderBtnShape)
                        .background(StudioSurfaceElevated)
                        .border(1.dp, StudioBorder, folderBtnShape)
                        .clickable(enabled = !progress.isImporting) {
                            folderLauncher.launch(null)
                        }
                        .testTag("import_sketch_folder_button")
                        .padding(horizontal = 16.dp)
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, tint = StylusTeal, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Importar carpeta completa de Sketch",
                        style = MaterialTheme.typography.labelLarge,
                        color = InkPrimary
                    )
                }
            }
        }
    }
}
