package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

enum class SurfaceStyle(val label: String, val background: Color) {
    PURE_AMOLED("Pure AMOLED", AmoledBlack),
    SOFT_OBSIDIAN("Soft Obsidian", SoftObsidian),
}

private fun azureusDarkColorScheme(backgroundColor: Color) = darkColorScheme(
    primary = SapphireBlue,
    onPrimary = TextPrimary,
    primaryContainer = SapphireBlueContainer,
    onPrimaryContainer = SapphireBlueOnContainer,
    secondary = TextSecondary,
    onSecondary = AmoledBlack,
    secondaryContainer = SurfaceElevated,
    onSecondaryContainer = TextPrimary,
    tertiary = SapphireBlueLight,
    onTertiary = AmoledBlack,
    background = backgroundColor,
    onBackground = TextPrimary,
    surface = backgroundColor,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceCard,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = backgroundColor,
    surfaceContainerLow = SurfaceCard,
    surfaceContainer = SurfaceCard,
    surfaceContainerHigh = SurfaceElevated,
    surfaceContainerHighest = SurfaceHover,
    outline = SurfaceBorderStrong,
    outlineVariant = SurfaceHairline,
)

@Composable
fun AzureusTheme(
    surfaceStyle: SurfaceStyle = SurfaceStyle.PURE_AMOLED,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = azureusDarkColorScheme(surfaceStyle.background),
        typography = AzureusTypography,
        shapes = AzureusShapes,
        content = content,
    )
}
