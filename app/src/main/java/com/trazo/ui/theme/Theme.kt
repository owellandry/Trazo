package com.trazo.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val StudioColorScheme = lightColorScheme(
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
    surfaceContainerLowest = StudioSurface,
    surfaceContainerLow = StudioSurface,
    surfaceContainer = StudioSurfaceElevated,
    surfaceContainerHigh = StudioSurfaceHigh,
    surfaceContainerHighest = StudioSurfaceHigh,
    outline = StudioBorder,
    outlineVariant = StudioBorderSubtle,
    error = StudioError,
    onError = Color.White,
    errorContainer = StudioErrorContainer,
    onErrorContainer = StudioError
)

private val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun TrazoStudioTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = StudioColorScheme,
        typography = TrazoTypography,
        shapes = StudioShapes,
        content = content
    )
}
