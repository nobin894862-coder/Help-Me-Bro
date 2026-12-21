package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val HelpMeBroColorScheme = darkColorScheme(
    primary = NeonCyan,
    onPrimary = OnNeonCyan,
    primaryContainer = NeonCyanContainer,
    onPrimaryContainer = NeonCyan,
    secondary = DemoSafeGreen,
    onSecondary = ObsidianBg,
    secondaryContainer = DemoSafeContainer,
    onSecondaryContainer = DemoSafeGreen,
    tertiary = UncertainAmber,
    onTertiary = ObsidianBg,
    tertiaryContainer = UncertainContainer,
    onTertiaryContainer = UncertainAmber,
    error = KillSwitchCrimson,
    onError = TextPrimary,
    errorContainer = KillSwitchContainer,
    onErrorContainer = KillSwitchCrimson,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceElevated,
    surfaceContainerHigh = ObsidianSurfaceHighest,
    surfaceContainerHighest = ObsidianSurfaceHighest,
    outline = ObsidianBorder,
    outlineVariant = ObsidianBorder
)

val HelpMeBroShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun HelpMeBroTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = HelpMeBroColorScheme,
        typography = AppTypography,
        shapes = HelpMeBroShapes,
        content = content
    )
}
