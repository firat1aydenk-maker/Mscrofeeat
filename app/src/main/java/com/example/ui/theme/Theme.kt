package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val MacroHarlerDarkColorScheme = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = OnEmerald,
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = EmeraldBright,
    secondary = TealSecondary,
    onSecondary = OnEmerald,
    secondaryContainer = TealContainer,
    onSecondaryContainer = TealBright,
    tertiary = AmberWarning,
    onTertiary = OnEmerald,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = AmberWarning,
    error = RoseError,
    onError = TextPrimary,
    errorContainer = RoseContainer,
    onErrorContainer = RoseError,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceHigh,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    surfaceContainerHighest = ObsidianBorder,
    outline = ObsidianBorder,
    outlineVariant = ObsidianBorderStrong
)

val MacroHarlerShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun MacroHarlerTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = MacroHarlerDarkColorScheme,
        typography = MacroHarlerTypography,
        shapes = MacroHarlerShapes,
        content = content
    )
}
