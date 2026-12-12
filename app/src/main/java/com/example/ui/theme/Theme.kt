package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

enum class ThemeMode(val label: String) {
    DARK("Dark Studio"),
    LIGHT("Light"),
    SYSTEM("System")
}

private val StudioDarkColorScheme = darkColorScheme(
    primary = StudioIndigo,
    onPrimary = StudioTextPrimary,
    primaryContainer = StudioIndigoContainer,
    onPrimaryContainer = StudioTextPrimary,
    secondary = StudioCyan,
    onSecondary = StudioObsidian,
    secondaryContainer = StudioCyanContainer,
    onSecondaryContainer = StudioTextPrimary,
    tertiary = StudioViolet,
    onTertiary = StudioTextPrimary,
    background = StudioObsidian,
    onBackground = StudioTextPrimary,
    surface = StudioCharcoal,
    onSurface = StudioTextPrimary,
    surfaceVariant = StudioSurface,
    onSurfaceVariant = StudioTextSecondary,
    surfaceContainerLow = StudioCharcoal,
    surfaceContainer = StudioSurface,
    surfaceContainerHigh = StudioSurfaceElevated,
    surfaceContainerHighest = StudioSurfaceHighest,
    outline = StudioBorder,
    outlineVariant = StudioSurfaceHighest,
    error = StudioRose,
    onError = StudioTextPrimary
)

private val ColorPaletteLightPrimaryContainer = androidx.compose.ui.graphics.Color(0xFFE0E7FF)

private val StudioLightColorScheme = lightColorScheme(
    primary = LightStudioIndigo,
    onPrimary = LightStudioSurface,
    primaryContainer = ColorPaletteLightPrimaryContainer,
    onPrimaryContainer = LightStudioTextPrimary,
    secondary = StudioCyan,
    onSecondary = LightStudioTextPrimary,
    tertiary = StudioViolet,
    background = LightStudioBg,
    onBackground = LightStudioTextPrimary,
    surface = LightStudioSurface,
    onSurface = LightStudioTextPrimary,
    surfaceVariant = LightStudioSurfaceVariant,
    onSurfaceVariant = LightStudioTextSecondary,
    error = StudioRose
)

val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun DocuMakerTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDarkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    MaterialTheme(
        colorScheme = if (useDarkTheme) StudioDarkColorScheme else StudioLightColorScheme,
        typography = StudioTypography,
        shapes = StudioShapes,
        content = content
    )
}
