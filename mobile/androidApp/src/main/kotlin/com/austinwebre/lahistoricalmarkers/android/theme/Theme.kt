package com.austinwebre.lahistoricalmarkers.android.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.austinwebre.lahistoricalmarkers.model.MarkerType

@Immutable
data class LahmPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceSecondary: Color,
    val primary: Color,
    val primaryDark: Color,
    val onPrimary: Color,
    val accent: Color,
    val onAccent: Color,
    val secondaryPin: Color,
    val goGreen: Color,
    val onGoGreen: Color,
    val alert: Color,
    val onAlert: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val divider: Color,
    val borderSubtle: Color,
    val dockBg: Color,
    val dockActivePill: Color,
    val pinOfficial: Color,
    val pinOther: Color,
    val plaqueRim: Color,
    val plaqueBrass: Color,
    val badgeBg: Color,
    val badgeText: Color,
    val tonalButtonBg: Color,
    val tonalButtonText: Color,
    val warning: Color,
    val disabledBg: Color,
    val disabledText: Color,
    val toastBg: Color,
    val toastText: Color,
) {
    fun markerPinColor(type: MarkerType): Color = when (type) {
        MarkerType.OFFICIAL -> pinOfficial
        MarkerType.OTHER -> pinOther
    }
}

val LightLahmPalette = LahmPalette(
    isDark = false,
    background = Color(0xFFF0E7DA),
    surface = Color(0xFFFAF6F0),
    surfaceSecondary = Color(0xFFF3ECE0),
    primary = Color(0xFF5C3A1E),
    primaryDark = Color(0xFF432812),
    onPrimary = Color(0xFFFAF6F0),
    accent = Color(0xFFC89B54),
    onAccent = Color(0xFF231911),
    secondaryPin = Color(0xFF1E6B3A),
    goGreen = Color(0xFF1E6B3A),
    onGoGreen = Color(0xFFFAF6F0),
    alert = Color(0xFFC0483A),
    onAlert = Color(0xFFFAF6F0),
    textPrimary = Color(0xFF231911),
    textSecondary = Color(0xFF6E5C4C),
    divider = Color(0x245C3A1E),
    borderSubtle = Color(0x2E5C3A1E),
    dockBg = Color(0xFFF6EFE4),
    dockActivePill = Color(0x47C89B54),
    pinOfficial = Color(0xFF432812),
    pinOther = Color(0xFF1E6B3A),
    plaqueRim = Color(0xFFF5E9D3),
    plaqueBrass = Color(0xFFD8A962),
    badgeBg = Color(0x33C89B54),
    badgeText = Color(0xFF5C3A1E),
    tonalButtonBg = Color(0xFFEBE1D2),
    tonalButtonText = Color(0xFF432812),
    warning = Color(0xFFD99B26),
    disabledBg = Color(0xFFDDD3C5),
    disabledText = Color(0xFF8C7B6B),
    toastBg = Color(0xFF2E2015),
    toastText = Color(0xFFFAF6F0),
)

val DarkLahmPalette = LahmPalette(
    isDark = true,
    background = Color(0xFF17120D),
    surface = Color(0xFF231B14),
    surfaceSecondary = Color(0xFF2E241B),
    primary = Color(0xFFD8A962),
    primaryDark = Color(0xFFB88642),
    onPrimary = Color(0xFF1C130B),
    accent = Color(0xFFD8A962),
    onAccent = Color(0xFF1C130B),
    secondaryPin = Color(0xFF45A366),
    goGreen = Color(0xFF45A366),
    onGoGreen = Color(0xFF0D1E13),
    alert = Color(0xFFE26D60),
    onAlert = Color(0xFF1F0D0B),
    textPrimary = Color(0xFFF5EDE3),
    textSecondary = Color(0xFFB3A18F),
    divider = Color(0x1FF5EDE3),
    borderSubtle = Color(0x2BF5EDE3),
    dockBg = Color(0xFF271E16),
    dockActivePill = Color(0x38D8A962),
    pinOfficial = Color(0xFF432812),
    pinOther = Color(0xFF1E6B3A),
    plaqueRim = Color(0xFFF5E9D3),
    plaqueBrass = Color(0xFFE2B770),
    badgeBg = Color(0x33D8A962),
    badgeText = Color(0xFFE8C486),
    tonalButtonBg = Color(0xFF352A20),
    tonalButtonText = Color(0xFFF5EDE3),
    warning = Color(0xFFE5AE42),
    disabledBg = Color(0xFF3A2F26),
    disabledText = Color(0xFF807060),
    toastBg = Color(0xFFF5EDE3),
    toastText = Color(0xFF1C130B),
)

val LocalLahmPalette = staticCompositionLocalOf { LightLahmPalette }

val lahmPalette: LahmPalette
    @Composable
    @ReadOnlyComposable
    get() = LocalLahmPalette.current

/**
 * Static reference tokens for non-composable contexts (e.g., native map bitmaps).
 */
object LahmColors {
    val PinOfficial = Color(0xFF432812)
    val PinOther = Color(0xFF1E6B3A)
    val PinAlert = Color(0xFFC0483A)
    val PlaqueRim = Color(0xFFF5E9D3)
    val PlaqueBrass = Color(0xFFD8A962)
    val UserDotBlue = Color(0xFF2B7DE9)

    fun markerColor(type: MarkerType): Color = when (type) {
        MarkerType.OFFICIAL -> PinOfficial
        MarkerType.OTHER -> PinOther
    }
}

private val LahmLightScheme = lightColorScheme(
    primary = LightLahmPalette.primary,
    onPrimary = LightLahmPalette.onPrimary,
    primaryContainer = LightLahmPalette.badgeBg,
    onPrimaryContainer = LightLahmPalette.primaryDark,
    secondary = LightLahmPalette.accent,
    onSecondary = LightLahmPalette.onAccent,
    secondaryContainer = LightLahmPalette.surfaceSecondary,
    onSecondaryContainer = LightLahmPalette.textPrimary,
    tertiary = LightLahmPalette.goGreen,
    onTertiary = LightLahmPalette.onGoGreen,
    background = LightLahmPalette.background,
    onBackground = LightLahmPalette.textPrimary,
    surface = LightLahmPalette.surface,
    onSurface = LightLahmPalette.textPrimary,
    surfaceVariant = LightLahmPalette.surfaceSecondary,
    onSurfaceVariant = LightLahmPalette.textSecondary,
    outline = LightLahmPalette.borderSubtle,
    outlineVariant = LightLahmPalette.divider,
    error = LightLahmPalette.alert,
    onError = LightLahmPalette.onAlert,
)

private val LahmDarkScheme = darkColorScheme(
    primary = DarkLahmPalette.primary,
    onPrimary = DarkLahmPalette.onPrimary,
    primaryContainer = DarkLahmPalette.badgeBg,
    onPrimaryContainer = DarkLahmPalette.badgeText,
    secondary = DarkLahmPalette.accent,
    onSecondary = DarkLahmPalette.onAccent,
    secondaryContainer = DarkLahmPalette.surfaceSecondary,
    onSecondaryContainer = DarkLahmPalette.textPrimary,
    tertiary = DarkLahmPalette.goGreen,
    onTertiary = DarkLahmPalette.onGoGreen,
    background = DarkLahmPalette.background,
    onBackground = DarkLahmPalette.textPrimary,
    surface = DarkLahmPalette.surface,
    onSurface = DarkLahmPalette.textPrimary,
    surfaceVariant = DarkLahmPalette.surfaceSecondary,
    onSurfaceVariant = DarkLahmPalette.textSecondary,
    outline = DarkLahmPalette.borderSubtle,
    outlineVariant = DarkLahmPalette.divider,
    error = DarkLahmPalette.alert,
    onError = DarkLahmPalette.onAlert,
)

val LahmTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.25).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.15).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 23.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.2.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 1.2.sp,
    ),
)

@Composable
fun LahmTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val palette = if (darkTheme) DarkLahmPalette else LightLahmPalette
    val colorScheme = if (darkTheme) LahmDarkScheme else LahmLightScheme

    CompositionLocalProvider(LocalLahmPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LahmTypography,
            content = content,
        )
    }
}
