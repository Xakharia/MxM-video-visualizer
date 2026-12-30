package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ClubDarkColorScheme = darkColorScheme(
    primary = NeonCyan,
    onPrimary = ClubBlack,
    primaryContainer = ClubSurfaceVariant,
    onPrimaryContainer = NeonCyan,
    secondary = NeonMagenta,
    onSecondary = TextPrimary,
    secondaryContainer = ClubSurfaceVariant,
    onSecondaryContainer = NeonMagenta,
    tertiary = NeonViolet,
    onTertiary = TextPrimary,
    background = ClubBlack,
    onBackground = TextPrimary,
    surface = ClubSurface,
    onSurface = TextPrimary,
    surfaceVariant = ClubSurfaceVariant,
    onSurfaceVariant = TextSecondary,
    outline = ClubBorder,
    error = NeonOrange,
    onError = TextPrimary,
)

private val ClubShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun ClubMusicVisualizerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ClubDarkColorScheme,
        typography = ClubTypography,
        shapes = ClubShapes,
        content = content
    )
}
