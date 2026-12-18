package com.trazo.ui.canvas

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.trazo.ui.theme.InkMuted
import com.trazo.ui.theme.InkPrimary
import com.trazo.ui.theme.InkSecondary
import com.trazo.ui.theme.StudioAccent
import com.trazo.ui.theme.StudioBorderSubtle
import com.trazo.ui.theme.StudioAccentSoft
import com.trazo.ui.theme.StudioSurface
import com.trazo.ui.theme.StudioSurfaceElevated
import com.trazo.ui.theme.StylusTeal

@Composable
fun CanvasGesturesDialog(
    settings: CanvasGestureSettings,
    onSettingsChange: (CanvasGestureSettings) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioSurface,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Gestos táctiles y lienzo", style = MaterialTheme.typography.titleLarge, color = InkPrimary)
                Text("Atajos rápidos estilo estudio con dedos y S-Pen", style = MaterialTheme.typography.bodySmall, color = InkMuted)
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                GestureToggleRow(
                    title = "Rotación libre 360°",
                    subtitle = "Gira el lienzo en cualquier ángulo con 2 dedos al hacer zoom y paneo",
                    checked = settings.freeRotationEnabled,
                    onCheckedChange = { onSettingsChange(settings.copy(freeRotationEnabled = it)) }
                )
                GestureToggleRow(
                    title = "2 dedos (toque) · Deshacer",
                    subtitle = "Toca la pantalla brevemente con dos dedos para deshacer el último trazo",
                    checked = settings.twoFingerTapUndo,
                    onCheckedChange = { onSettingsChange(settings.copy(twoFingerTapUndo = it)) }
                )
                GestureToggleRow(
                    title = "3 dedos (toque) · Rehacer",
                    subtitle = "Toca brevemente con tres dedos para rehacer el trazo deshecho",
                    checked = settings.threeFingerTapRedo,
                    onCheckedChange = { onSettingsChange(settings.copy(threeFingerTapRedo = it)) }
                )
                GestureToggleRow(
                    title = "4 dedos (toque) · Pantalla completa",
                    subtitle = "Oculta o muestra todas las barras para dibujar sin distracciones",
                    checked = settings.fourFingerTapFullscreen,
                    onCheckedChange = { onSettingsChange(settings.copy(fourFingerTapFullscreen = it)) }
                )
                Text("Calibración de presión", style = MaterialTheme.typography.titleSmall, color = InkPrimary)
                Text(
                    "Gamma ${(settings.pressureGamma * 100).toInt() / 100f} · ganancia ${(settings.pressureGain * 100).toInt() / 100f}. 1 y 1 dejan el S-Pen igual.",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
                Slider(
                    value = settings.pressureGamma,
                    onValueChange = { onSettingsChange(settings.copy(pressureGamma = it)) },
                    valueRange = 0.35f..2.5f
                )
                Slider(
                    value = settings.pressureGain,
                    onValueChange = { onSettingsChange(settings.copy(pressureGain = it)) },
                    valueRange = 0.4f..1.8f
                )
                GestureToggleRow(
                    title = "Mantener pulsado · Cuentagotas",
                    subtitle = "Mantén el dedo sobre el lienzo para abrir la lupa y capturar el color exacto",
                    checked = settings.longPressEyedropper,
                    onCheckedChange = { onSettingsChange(settings.copy(longPressEyedropper = it)) }
                )

                Surface(
                    color = StudioAccentSoft,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, StylusTeal.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Tip S-Pen: el botón lateral del S-Pen activa el borrador al instante, y todos los gestos de 2, 3 y 4 dedos siguen funcionando aunque actives «Solo S-Pen».",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary,
                        modifier = Modifier.padding(11.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Listo", color = StudioAccent)
            }
        }
    )
}

@Composable
private fun GestureToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        color = StudioSurfaceElevated,
        shape = RoundedCornerShape(11.dp),
        border = BorderStroke(1.dp, StudioBorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = InkPrimary)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = InkMuted)
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}
