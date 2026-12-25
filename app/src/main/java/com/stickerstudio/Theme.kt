package com.stickerstudio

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
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp

object StudioType {
    val DisplayHero =
        TextStyle(
            fontSize = 32.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.8).sp,
            fontFeatureSettings = "tnum",
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle =
                LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.Both,
                ),
        )
    val TitleNav =
        TextStyle(
            fontSize = 17.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.2).sp,
        )
    val SectionTitle =
        TextStyle(
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.1).sp,
            fontFeatureSettings = "tnum",
        )
    val RowTitle =
        TextStyle(
            fontSize = 14.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.sp,
            fontFeatureSettings = "tnum",
        )
    val Body =
        TextStyle(
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Normal,
            letterSpacing = 0.sp,
        )
    val Caption =
        TextStyle(
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Normal,
            letterSpacing = 0.1.sp,
            fontFeatureSettings = "tnum",
        )
    val Micro =
        TextStyle(
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.2.sp,
            fontFeatureSettings = "tnum",
        )
}

private val StudioTypography =
    Typography(
        titleLarge = StudioType.TitleNav,
        titleMedium = StudioType.SectionTitle,
        bodyLarge = StudioType.RowTitle,
        bodyMedium = StudioType.Body,
        bodySmall = StudioType.Caption,
        labelLarge = StudioType.RowTitle,
        labelMedium = StudioType.Caption,
        labelSmall = StudioType.Micro,
    )

@Immutable
data class StudioColors(
    val isDark: Boolean,
    val bg: Color,
    val surfaceLow: Color,
    val surfaceCard: Color,
    val surfaceHigh: Color,
    val floatingPillBg: Color,
    val divider: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    val accentSolid: Color,
    val onAccentSolid: Color,
    val accentSoft: Color,
    val accentOnSoft: Color,
    val neutralBadgeBg: Color,
    val neutralBadgeFg: Color,
    val amber: Color,
    val amberSoft: Color,
    val coral: Color,
    val coralSoft: Color,
)

private val AmoledPalette =
    StudioColors(
        isDark = true,
        bg = Color(0xFF000000),
        surfaceLow = Color(0xFF080A0C),
        surfaceCard = Color(0xFF0F1215),
        surfaceHigh = Color(0xFF171B20),
        floatingPillBg = Color(0xFF1A1D21).copy(alpha = 0.96f),
        divider = Color.White.copy(alpha = 0.08f),
        textPrimary = Color(0xFFF5F5F7),
        textSecondary = Color(0xFF949BA3),
        textTertiary = Color(0xFF6E7680),
        accent = Color(0xFF34D399),
        accentSolid = Color(0xFF10B981),
        onAccentSolid = Color(0xFF002116),
        accentSoft = Color(0xFF0A2A20),
        accentOnSoft = Color(0xFFD1FAE5),
        neutralBadgeBg = Color(0xFF1D2228),
        neutralBadgeFg = Color(0xFFB6BDC6),
        amber = Color(0xFFF59E0B),
        amberSoft = Color(0xFF291D06),
        coral = Color(0xFFFB7185),
        coralSoft = Color(0xFF2D0F16),
    )

private val LightPalette =
    StudioColors(
        isDark = false,
        bg = Color(0xFFF5F5F7),
        surfaceLow = Color(0xFFFBFBFC),
        surfaceCard = Color(0xFFFFFFFF),
        surfaceHigh = Color(0xFFEFEFF3),
        floatingPillBg = Color(0xFFFFFFFF).copy(alpha = 0.96f),
        divider = Color.Black.copy(alpha = 0.08f),
        textPrimary = Color(0xFF111113),
        textSecondary = Color(0xFF63636A),
        textTertiary = Color(0xFF76767D),
        accent = Color(0xFF059669),
        accentSolid = Color(0xFF059669),
        onAccentSolid = Color(0xFFFFFFFF),
        accentSoft = Color(0xFFE6F7F0),
        accentOnSoft = Color(0xFF065F46),
        neutralBadgeBg = Color(0xFFEAEAEE),
        neutralBadgeFg = Color(0xFF4F4F56),
        amber = Color(0xFFD97706),
        amberSoft = Color(0xFFFEF3C7),
        coral = Color(0xFFE11D48),
        coralSoft = Color(0xFFFFE4E6),
    )

private val DarkColorScheme =
    darkColorScheme(
        primary = Color(0xFF34D399),
        onPrimary = Color(0xFF002116),
        primaryContainer = Color(0xFF0A2A20),
        onPrimaryContainer = Color(0xFFD1FAE5),
        secondary = Color(0xFF34D399),
        onSecondary = Color(0xFF002116),
        secondaryContainer = Color(0xFF171B20),
        onSecondaryContainer = Color(0xFFF5F5F7),
        background = Color(0xFF000000),
        onBackground = Color(0xFFF5F5F7),
        surface = Color(0xFF000000),
        onSurface = Color(0xFFF5F5F7),
        surfaceVariant = Color(0xFF171B20),
        onSurfaceVariant = Color(0xFF949BA3),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = Color(0xFF080A0C),
        surfaceContainer = Color(0xFF0F1215),
        surfaceContainerHigh = Color(0xFF171B20),
        surfaceContainerHighest = Color(0xFF20252C),
        outline = Color(0x29FFFFFF),
        outlineVariant = Color(0x14FFFFFF),
        error = Color(0xFFFB7185),
        onError = Color(0xFF3B080A),
    )

private val LightColorScheme =
    lightColorScheme(
        primary = Color(0xFF059669),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE6F7F0),
        onPrimaryContainer = Color(0xFF065F46),
        secondary = Color(0xFF059669),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFEFEFF3),
        onSecondaryContainer = Color(0xFF111113),
        background = Color(0xFFF5F5F7),
        onBackground = Color(0xFF111113),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF111113),
        surfaceVariant = Color(0xFFEFEFF3),
        onSurfaceVariant = Color(0xFF63636A),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFBFBFC),
        surfaceContainer = Color(0xFFFFFFFF),
        surfaceContainerHigh = Color(0xFFEFEFF3),
        surfaceContainerHighest = Color(0xFFE5E5EA),
        outline = Color(0x29000000),
        outlineVariant = Color(0x14000000),
        error = Color(0xFFE11D48),
        onError = Color(0xFFFFFFFF),
    )

val LocalStudioColors = staticCompositionLocalOf { AmoledPalette }

object StudioTheme {
    val colors: StudioColors
        @Composable @ReadOnlyComposable get() = LocalStudioColors.current
}

@Composable
fun StudioTheme(darkAmoled: Boolean, content: @Composable () -> Unit) {
    val customColors = if (darkAmoled) AmoledPalette else LightPalette
    val scheme = if (darkAmoled) DarkColorScheme else LightColorScheme

    CompositionLocalProvider(LocalStudioColors provides customColors) {
        MaterialTheme(
            colorScheme = scheme,
            typography = StudioTypography,
            content = content,
        )
    }
}
