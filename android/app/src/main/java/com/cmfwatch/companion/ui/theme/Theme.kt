package com.cmfwatch.companion.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import com.cmfwatch.companion.storage.AppThemeMode

private val CmfLightColorScheme = lightColorScheme(
    primary = LightCmfPalette.primary,
    onPrimary = LightCmfPalette.onPrimary,
    primaryContainer = LightCmfPalette.primaryContainer,
    onPrimaryContainer = LightCmfPalette.onPrimaryContainer,
    secondary = LightCmfPalette.secondary,
    onSecondary = LightCmfPalette.onSecondary,
    secondaryContainer = LightCmfPalette.secondaryContainer,
    tertiary = LightCmfPalette.tertiary,
    onTertiary = LightCmfPalette.onTertiary,
    tertiaryContainer = LightCmfPalette.tertiaryContainer,
    background = LightCmfPalette.background,
    onBackground = LightCmfPalette.onSurface,
    surface = LightCmfPalette.surface,
    onSurface = LightCmfPalette.onSurface,
    surfaceVariant = LightCmfPalette.surfaceHighest,
    onSurfaceVariant = LightCmfPalette.onSurfaceVariant,
    outline = LightCmfPalette.outline,
    outlineVariant = LightCmfPalette.outlineVariant,
    error = LightCmfPalette.error,
    errorContainer = LightCmfPalette.errorContainer,
    inverseSurface = Color(0xFF2F3133),
    inverseOnSurface = Color(0xFFF1F0F3),
    inversePrimary = Color(0xFFFFB5A0)
)

private val CmfDarkColorScheme = darkColorScheme(
    primary = DarkCmfPalette.primary,
    onPrimary = DarkCmfPalette.onPrimary,
    primaryContainer = DarkCmfPalette.primaryContainer,
    onPrimaryContainer = DarkCmfPalette.onPrimaryContainer,
    secondary = DarkCmfPalette.secondary,
    onSecondary = DarkCmfPalette.onSecondary,
    secondaryContainer = DarkCmfPalette.secondaryContainer,
    tertiary = DarkCmfPalette.tertiary,
    onTertiary = DarkCmfPalette.onTertiary,
    tertiaryContainer = DarkCmfPalette.tertiaryContainer,
    background = DarkCmfPalette.background,
    onBackground = DarkCmfPalette.onSurface,
    surface = DarkCmfPalette.surface,
    onSurface = DarkCmfPalette.onSurface,
    surfaceVariant = DarkCmfPalette.surfaceHighest,
    onSurfaceVariant = DarkCmfPalette.onSurfaceVariant,
    outline = DarkCmfPalette.outline,
    outlineVariant = DarkCmfPalette.outlineVariant,
    error = DarkCmfPalette.error,
    errorContainer = DarkCmfPalette.errorContainer,
    inverseSurface = Color(0xFFE2E2E5),
    inverseOnSurface = Color(0xFF1A1C1E),
    inversePrimary = Color(0xFFB02F00)
)

@Composable
fun isCmfDarkTheme(themeMode: AppThemeMode): Boolean = when (themeMode) {
    AppThemeMode.DARK -> true
    AppThemeMode.LIGHT -> false
    AppThemeMode.SYSTEM -> isSystemInDarkTheme()
}

@Composable
fun CmfWatchTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val dark = isCmfDarkTheme(themeMode)
    val palette = if (dark) DarkCmfPalette else LightCmfPalette
    val colorScheme = if (dark) CmfDarkColorScheme else CmfLightColorScheme

    CompositionLocalProvider(
        LocalCmfPalette provides palette,
        LocalCmfDarkTheme provides dark
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = cmfTypography(palette.onSurface, palette.onSurfaceVariant),
            content = content
        )
    }
}
