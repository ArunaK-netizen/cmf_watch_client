package com.cmfwatch.companion.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class CmfPalette(
    val background: Color,
    val surface: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val outlineVariant: Color,
    val surfaceLowest: Color,
    val surfaceLow: Color,
    val surfaceContainer: Color,
    val surfaceHigh: Color,
    val surfaceHighest: Color,
    val primary: Color,
    val primaryContainer: Color,
    val primaryFixed: Color,
    val onPrimary: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val secondaryContainer: Color,
    val secondaryFixed: Color,
    val secondaryFixedDim: Color,
    val onSecondary: Color,
    val tertiary: Color,
    val tertiaryContainer: Color,
    val tertiaryFixed: Color,
    val onTertiary: Color,
    val onTertiaryFixed: Color,
    val onErrorContainer: Color,
    val onSecondaryFixedVariant: Color,
    val error: Color,
    val errorContainer: Color,
    val textMuted: Color,
    val cardBorder: Color,
    val ringGreenBg: Color,
    val ringOrangeBg: Color,
    val ringBlueBg: Color,
    val sleepPurpleBg: Color,
    val sleepDeep: Color,
    val sleepRem: Color
)

val LightCmfPalette = CmfPalette(
    background = Color(0xFFF3F3F6),
    surface = Color(0xFFF3F3F6),
    onSurface = Color(0xFF1A1C1E),
    onSurfaceVariant = Color(0xFF5B4039),
    outline = Color(0xFF907067),
    outlineVariant = Color(0xFFE4BEB4),
    surfaceLowest = Color(0xFFFFFFFF),
    surfaceLow = Color(0xFFF3F3F6),
    surfaceContainer = Color(0xFFEEEEF0),
    surfaceHigh = Color(0xFFE8E8EA),
    surfaceHighest = Color(0xFFE2E2E5),
    primary = Color(0xFFB02F00),
    primaryContainer = Color(0xFFFF5722),
    primaryFixed = Color(0xFFFFDBD1),
    onPrimary = Color(0xFFFFFFFF),
    onPrimaryContainer = Color(0xFF541200),
    secondary = Color(0xFF4C4ACA),
    secondaryContainer = Color(0xFF6664E4),
    secondaryFixed = Color(0xFFE2DFFF),
    secondaryFixedDim = Color(0xFFC2C1FF),
    onSecondary = Color(0xFFFFFFFF),
    tertiary = Color(0xFF006B27),
    tertiaryContainer = Color(0xFF008733),
    tertiaryFixed = Color(0xFF72FE88),
    onTertiary = Color(0xFFFFFFFF),
    onTertiaryFixed = Color(0xFF002107),
    onErrorContainer = Color(0xFF93000A),
    onSecondaryFixedVariant = Color(0xFF3631B4),
    error = Color(0xFFBA1A1A),
    errorContainer = Color(0xFFFFDAD6),
    textMuted = Color(0xFF907067),
    cardBorder = Color(0x141A1C1E),
    ringGreenBg = Color(0x1A008733),
    ringOrangeBg = Color(0x1AFF5722),
    ringBlueBg = Color(0x1A6664E4),
    sleepPurpleBg = Color(0x1A4C4ACA),
    sleepDeep = Color(0xFF3631B4),
    sleepRem = Color(0xFFC2C1FF)
)

val DarkCmfPalette = CmfPalette(
    background = Color(0xFF0C0D10),
    surface = Color(0xFF0C0D10),
    onSurface = Color(0xFFF2F3F5),
    onSurfaceVariant = Color(0xFFA8AEB8),
    outline = Color(0xFF6B7280),
    outlineVariant = Color(0xFF2D323B),
    surfaceLowest = Color(0xFF15171C),
    surfaceLow = Color(0xFF1C1F26),
    surfaceContainer = Color(0xFF22262E),
    surfaceHigh = Color(0xFF2A2E38),
    surfaceHighest = Color(0xFF323743),
    primary = Color(0xFFFF7A50),
    primaryContainer = Color(0xFFFF5722),
    primaryFixed = Color(0xFF3D1D14),
    onPrimary = Color(0xFFFFFFFF),
    onPrimaryContainer = Color(0xFFFFDBD1),
    secondary = Color(0xFF9C9BFF),
    secondaryContainer = Color(0xFF6664E4),
    secondaryFixed = Color(0xFF25244E),
    secondaryFixedDim = Color(0xFF4C49B0),
    onSecondary = Color(0xFFFFFFFF),
    tertiary = Color(0xFF4ADE80),
    tertiaryContainer = Color(0xFF16A34A),
    tertiaryFixed = Color(0xFF143B23),
    onTertiary = Color(0xFFFFFFFF),
    onTertiaryFixed = Color(0xFF9CF8B0),
    onErrorContainer = Color(0xFFFFDAD6),
    onSecondaryFixedVariant = Color(0xFFC8C7FF),
    error = Color(0xFFFF6B6B),
    errorContainer = Color(0xFF4A1818),
    textMuted = Color(0xFF8B92A0),
    cardBorder = Color(0x1EFFFFFF),
    ringGreenBg = Color(0x244ADE80),
    ringOrangeBg = Color(0x24FF5722),
    ringBlueBg = Color(0x249C9BFF),
    sleepPurpleBg = Color(0x249C9BFF),
    sleepDeep = Color(0xFF5A56E6),
    sleepRem = Color(0xFFB3B2FF)
)

val LocalCmfPalette = staticCompositionLocalOf { LightCmfPalette }
val LocalCmfDarkTheme = staticCompositionLocalOf { false }

// CMF Watch Pro — adaptive design tokens
val CmfBackground: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.background
val CmfSurface: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.surface
val CmfOnSurface: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.onSurface
val CmfOnSurfaceVariant: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.onSurfaceVariant
val CmfOutline: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.outline
val CmfOutlineVariant: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.outlineVariant

val CmfSurfaceLowest: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.surfaceLowest
val CmfSurfaceLow: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.surfaceLow
val CmfSurfaceContainer: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.surfaceContainer
val CmfSurfaceHigh: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.surfaceHigh
val CmfSurfaceHighest: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.surfaceHighest

val CmfPrimary: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.primary
val CmfPrimaryContainer: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.primaryContainer
val CmfPrimaryFixed: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.primaryFixed
val CmfOnPrimary: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.onPrimary
val CmfOnPrimaryContainer: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.onPrimaryContainer

val CmfSecondary: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.secondary
val CmfSecondaryContainer: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.secondaryContainer
val CmfSecondaryFixed: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.secondaryFixed
val CmfSecondaryFixedDim: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.secondaryFixedDim
val CmfOnSecondary: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.onSecondary

val CmfTertiary: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.tertiary
val CmfTertiaryContainer: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.tertiaryContainer
val CmfTertiaryFixed: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.tertiaryFixed
val CmfOnTertiary: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.onTertiary
val CmfOnTertiaryFixed: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.onTertiaryFixed
val CmfOnErrorContainer: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.onErrorContainer
val CmfOnSecondaryFixedVariant: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.onSecondaryFixedVariant

val CmfError: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.error
val CmfErrorContainer: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.errorContainer

// Legacy aliases — mapped onto the adaptive palette
val LightBackground: Color @Composable @ReadOnlyComposable get() = CmfBackground
val BlackBackground: Color @Composable @ReadOnlyComposable get() = CmfBackground

val SurfaceWhite: Color @Composable @ReadOnlyComposable get() = CmfSurfaceLowest
val SurfaceCard: Color @Composable @ReadOnlyComposable get() = CmfSurfaceLowest
val SurfaceCardAlt: Color @Composable @ReadOnlyComposable get() = CmfSurfaceLow
val DarkCardSurface: Color @Composable @ReadOnlyComposable get() = CmfSurfaceLowest
val DarkCardVariant: Color @Composable @ReadOnlyComposable get() = CmfSurfaceLow

val TextPrimary: Color @Composable @ReadOnlyComposable get() = CmfOnSurface
val TextSecondary: Color @Composable @ReadOnlyComposable get() = CmfOnSurfaceVariant
val TextMuted: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.textMuted
val DividerColor: Color @Composable @ReadOnlyComposable get() = CmfOutlineVariant

val RingGreen: Color @Composable @ReadOnlyComposable get() = CmfTertiaryContainer
val RingGreenBg: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.ringGreenBg
val RingOrange: Color @Composable @ReadOnlyComposable get() = CmfPrimaryContainer
val RingOrangeBg: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.ringOrangeBg
val RingBlue: Color @Composable @ReadOnlyComposable get() = CmfSecondaryContainer
val RingBlueBg: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.ringBlueBg

val HeartRateRed: Color @Composable @ReadOnlyComposable get() = CmfError
val HeartRateBg: Color @Composable @ReadOnlyComposable get() = CmfErrorContainer
val SleepPurple: Color @Composable @ReadOnlyComposable get() = CmfSecondary
val SleepPurpleBg: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.sleepPurpleBg
val SleepDeep: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.sleepDeep
val SleepCore: Color @Composable @ReadOnlyComposable get() = CmfSecondaryContainer
val SleepREM: Color @Composable @ReadOnlyComposable get() = LocalCmfPalette.current.sleepRem

val SpO2Red: Color @Composable @ReadOnlyComposable get() = CmfSecondaryContainer
val RespBlue: Color @Composable @ReadOnlyComposable get() = CmfSecondaryContainer
val StressGreen: Color @Composable @ReadOnlyComposable get() = CmfTertiary

val AccentRed: Color @Composable @ReadOnlyComposable get() = CmfPrimaryContainer
val AccentActivity: Color @Composable @ReadOnlyComposable get() = CmfTertiaryContainer
val AccentStressLow: Color @Composable @ReadOnlyComposable get() = CmfTertiary
val AccentSpO2: Color @Composable @ReadOnlyComposable get() = CmfSecondaryContainer
val AccentSleepREM: Color @Composable @ReadOnlyComposable get() = SleepREM
val AccentSleepLight: Color @Composable @ReadOnlyComposable get() = SleepCore
val AccentSleepDeep: Color @Composable @ReadOnlyComposable get() = SleepDeep
val AccentHeartRate: Color @Composable @ReadOnlyComposable get() = HeartRateRed
val AccentSleepAwake: Color @Composable @ReadOnlyComposable get() = CmfPrimaryContainer
