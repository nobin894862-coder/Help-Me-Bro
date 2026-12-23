package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.WakeWordStateHolder

private val HelpMeBroLightColorScheme = lightColorScheme(
    primary = CobaltPrimary,
    onPrimary = OnCobaltPrimary,
    primaryContainer = CobaltContainer,
    onPrimaryContainer = CobaltPrimary,
    secondary = EmeraldSafe,
    onSecondary = Color.White,
    secondaryContainer = EmeraldSafeContainer,
    onSecondaryContainer = EmeraldSafe,
    tertiary = AmberCaution,
    onTertiary = Color.White,
    tertiaryContainer = AmberCautionContainer,
    onTertiaryContainer = AmberCaution,
    error = CrimsonStop,
    onError = Color.White,
    errorContainer = CrimsonStopContainer,
    onErrorContainer = CrimsonStop,
    background = PureWhiteCanvas,
    onBackground = InkPrimary,
    surface = PureWhiteSurface,
    onSurface = InkPrimary,
    surfaceVariant = SoftSlateSurface,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = PureWhiteSurface,
    surfaceContainerLow = PureWhiteCanvas,
    surfaceContainer = SoftSlateSurface,
    surfaceContainerHigh = ElevatedSlateSurface,
    surfaceContainerHighest = ElevatedSlateSurface,
    outline = HairlineSlateBorder,
    outlineVariant = HairlineSlateBorder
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
    val wakeState by WakeWordStateHolder.uiState.collectAsStateWithLifecycle()
    val appStrings = appStringsFor(wakeState.selectedLanguage)

    CompositionLocalProvider(LocalAppStrings provides appStrings) {
        MaterialTheme(
            colorScheme = HelpMeBroLightColorScheme,
            typography = AppTypography,
            shapes = HelpMeBroShapes,
            content = content
        )
    }
}
