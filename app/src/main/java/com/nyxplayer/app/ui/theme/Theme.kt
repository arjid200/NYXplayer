package com.nyxplayer.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily

object NyxColors {
    // Matte Charcoal Surfaces
    val Surface = Color(0xFF16171B)
    val SurfaceDim = Color(0xFF121316)
    val SurfaceContainer = Color(0xFF1E1E22)
    val SurfaceContainerHigh = Color(0xFF28282E)
    val SurfaceContainerHighest = Color(0xFF32333D)
    val OutlineVariant = Color(0xFF343642)
    val Outline = Color(0xFF5C5D6D)

    // Cobalt & Periwinkle
    val Cobalt = Color(0xFF445EE5)
    val CobaltPrimary = Color(0xFF344FD7)
    val CobaltBright = Color(0xFF7187FF)
    val CobaltSoft = Color(0xFF96A5FF)
    val PrimaryContainer = Color(0xFF1A2459)
    val OnPrimaryContainer = Color(0xFFDEE0FF)

    // Sky Azure
    val Azure = Color(0xFF2DB7F2)
    val AzureBright = Color(0xFF7BD0FF)
    val SecondaryContainer = Color(0xFF002B3D)

    // Mint Teal
    val Mint = Color(0xFF3CDDC7)
    val Teal = Color(0xFF00A392)
    val TertiaryContainer = Color(0xFF00312B)
    val OnTertiaryContainer = Color(0xFF62FAE3)

    // Warm Amber
    val AmberTag = Color(0xFFF59E0B)
    val AmberContainer = Color(0xFF332200)
    val OnAmberContainer = Color(0xFFFDE68A)

    // Text & Error
    val TextPrimary = Color(0xFFF3F4F8)
    val TextSecondary = Color(0xFFA9AABB)
    val ErrorRed = Color(0xFFDE3730)
    val ErrorContainer = Color(0xFF410002)
    val OnErrorContainer = Color(0xFFFFDAD6)
}

object NyxTextStyles {
    val TabularMono = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontFeatureSettings = "tnum"
    )
}

private val StitchCobaltColorScheme = darkColorScheme(
    primary = NyxColors.CobaltPrimary,
    onPrimary = Color.White,
    primaryContainer = NyxColors.PrimaryContainer,
    onPrimaryContainer = NyxColors.OnPrimaryContainer,
    secondary = NyxColors.Azure,
    onSecondary = Color(0xFF001E2B),
    secondaryContainer = NyxColors.SecondaryContainer,
    onSecondaryContainer = NyxColors.AzureBright,
    tertiary = NyxColors.Mint,
    onTertiary = Color(0xFF00201C),
    tertiaryContainer = NyxColors.TertiaryContainer,
    onTertiaryContainer = NyxColors.OnTertiaryContainer,
    background = NyxColors.Surface,
    onBackground = NyxColors.TextPrimary,
    surface = NyxColors.Surface,
    onSurface = NyxColors.TextPrimary,
    surfaceVariant = NyxColors.SurfaceContainer,
    onSurfaceVariant = NyxColors.TextSecondary,
    outline = NyxColors.Outline,
    outlineVariant = NyxColors.OutlineVariant,
    error = NyxColors.ErrorRed,
    onError = Color.White,
    errorContainer = NyxColors.ErrorContainer,
    onErrorContainer = NyxColors.OnErrorContainer
)

@Composable
fun NyxTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = StitchCobaltColorScheme,
        content = content
    )
}
