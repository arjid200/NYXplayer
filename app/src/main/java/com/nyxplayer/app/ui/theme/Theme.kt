package com.nyxplayer.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily

object AppleTvColors {
    val Background = Color(0xFF000000)
    val CardSurface = Color(0xFF1C1C1E)
    val SecondarySurface = Color(0xFF2C2C2E)
    val FrostedGlass = Color(0xFF242428).copy(alpha = 0.56f)
    val FrostedBorder = Color.White.copy(alpha = 0.13f)
    val BottomBarBorder = Color.White.copy(alpha = 0.13f)
    val GlassButtonBg = Color.White.copy(alpha = 0.16f)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFF8E8E93)
    val MetadataLight = Color(0xFFEBEBF5)
    val Emerald = Color(0xFF30D158)
    val Amber = Color(0xFFFFD60A)
    val ErrorRed = Color(0xFFFF453A)
    val CyanAccent = Color(0xFF64D2FF)
}

/**
 * Legacy compatibility tokens mapped onto the Apple TV OLED palette so existing
 * Setup/Settings/Share screens seamlessly inherit the pitch-black Apple TV look.
 */
object NyxColors {
    val Surface = AppleTvColors.Background
    val SurfaceDim = Color(0xFF0B0B0C)
    val SurfaceContainer = AppleTvColors.CardSurface
    val SurfaceContainerHigh = AppleTvColors.SecondarySurface
    val SurfaceContainerHighest = Color(0xFF3A3A3C)
    val OutlineVariant = AppleTvColors.FrostedBorder
    val Outline = Color(0xFF48484A)

    val Cobalt = Color(0xFF0A84FF)
    val CobaltPrimary = AppleTvColors.TextPrimary
    val CobaltBright = AppleTvColors.TextPrimary
    val CobaltSoft = AppleTvColors.TextSecondary
    val PrimaryContainer = AppleTvColors.SecondarySurface
    val OnPrimaryContainer = AppleTvColors.TextPrimary

    val Azure = AppleTvColors.CyanAccent
    val AzureBright = AppleTvColors.TextPrimary
    val SecondaryContainer = AppleTvColors.SecondarySurface

    val Mint = AppleTvColors.Emerald
    val Teal = AppleTvColors.Emerald
    val TertiaryContainer = Color(0xFF0C2B16)
    val OnTertiaryContainer = AppleTvColors.Emerald

    val AmberTag = AppleTvColors.Amber
    val AmberContainer = Color(0xFF2B2305)
    val OnAmberContainer = AppleTvColors.Amber

    val TextPrimary = AppleTvColors.TextPrimary
    val TextSecondary = AppleTvColors.TextSecondary
    val ErrorRed = AppleTvColors.ErrorRed
    val ErrorContainer = Color(0xFF3B0E0C)
    val OnErrorContainer = Color(0xFFFFB4AB)
}

object NyxTextStyles {
    val TabularMono = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontFeatureSettings = "tnum"
    )
}

private val AppleTvDarkColorScheme = darkColorScheme(
    primary = AppleTvColors.TextPrimary,
    onPrimary = AppleTvColors.Background,
    primaryContainer = AppleTvColors.SecondarySurface,
    onPrimaryContainer = AppleTvColors.TextPrimary,
    secondary = AppleTvColors.CyanAccent,
    onSecondary = AppleTvColors.Background,
    secondaryContainer = AppleTvColors.CardSurface,
    onSecondaryContainer = AppleTvColors.TextPrimary,
    tertiary = AppleTvColors.Emerald,
    onTertiary = AppleTvColors.Background,
    tertiaryContainer = Color(0xFF0C2B16),
    onTertiaryContainer = AppleTvColors.Emerald,
    background = AppleTvColors.Background,
    onBackground = AppleTvColors.TextPrimary,
    surface = AppleTvColors.Background,
    onSurface = AppleTvColors.TextPrimary,
    surfaceVariant = AppleTvColors.CardSurface,
    onSurfaceVariant = AppleTvColors.TextSecondary,
    outline = NyxColors.Outline,
    outlineVariant = AppleTvColors.FrostedBorder,
    error = AppleTvColors.ErrorRed,
    onError = AppleTvColors.TextPrimary,
    errorContainer = NyxColors.ErrorContainer,
    onErrorContainer = NyxColors.OnErrorContainer
)

val LocalLiquidGlassEnabled = compositionLocalOf { false }

@Composable
fun NyxTheme(
    liquidGlassEnabled: Boolean = false,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalLiquidGlassEnabled provides liquidGlassEnabled) {
        MaterialTheme(
            colorScheme = AppleTvDarkColorScheme,
            typography = AppleTvTypography,
            content = content
        )
    }
}
