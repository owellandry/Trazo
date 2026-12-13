package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val StudioDarkColorScheme = darkColorScheme(
    primary = StudioAccent,
    onPrimary = OnStudioAccent,
    primaryContainer = StudioAccentSoft,
    onPrimaryContainer = OnStudioAccentSoft,
    secondary = StylusTeal,
    onSecondary = OnStylusTeal,
    secondaryContainer = StylusTealContainer,
    onSecondaryContainer = OnStylusTealContainer,
    tertiary = StudioGold,
    onTertiary = OnStudioGold,
    tertiaryContainer = StudioGoldContainer,
    onTertiaryContainer = OnStudioGoldContainer,
    background = StudioVoid,
    onBackground = InkPrimary,
    surface = StudioSurface,
    onSurface = InkPrimary,
    surfaceVariant = StudioSurfaceElevated,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = StudioCanvasBackdrop,
    surfaceContainerLow = StudioSurface,
    surfaceContainer = StudioSurfaceElevated,
    surfaceContainerHigh = StudioSurfaceHigh,
    surfaceContainerHighest = Color(0xFF34343B),
    outline = StudioBorder,
    outlineVariant = StudioBorderSubtle,
    error = StudioError,
    onError = Color.White,
    errorContainer = StudioErrorContainer,
    onErrorContainer = Color(0xFFFFD8DC)
)

private val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp)
)

@Composable
fun TrazoStudioTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = StudioDarkColorScheme,
        typography = TrazoTypography,
        shapes = StudioShapes,
        content = content
    )
}
