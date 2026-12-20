package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val SwingPulseDarkScheme = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = ObsidianBg,
    primaryContainer = EmeraldDim,
    onPrimaryContainer = EmeraldBright,
    secondary = CyanSecondary,
    onSecondary = ObsidianBg,
    secondaryContainer = CyanDim,
    onSecondaryContainer = TextPrimary,
    tertiary = AmberCaution,
    onTertiary = ObsidianBg,
    tertiaryContainer = AmberDim,
    onTertiaryContainer = TextPrimary,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = SurfaceCard,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = SurfaceCard,
    surfaceContainer = SurfaceCard,
    surfaceContainerHigh = SurfaceElevated,
    surfaceContainerHighest = SurfaceHighest,
    outline = BorderHairline,
    outlineVariant = BorderHairline,
    error = CrimsonRisk,
    onError = TextPrimary,
    errorContainer = CrimsonDim,
    onErrorContainer = TextPrimary
)

val SwingPulseShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun SwingPulseTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SwingPulseDarkScheme,
        typography = SwingPulseTypography,
        shapes = SwingPulseShapes,
        content = content
    )
}
