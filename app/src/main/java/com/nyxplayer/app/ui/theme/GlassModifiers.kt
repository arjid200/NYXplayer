package com.nyxplayer.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Reusable Apple TV iOS Liquid Glass surface modifier with top-lit specular border.
 */
fun Modifier.liquidGlass(
    shape: Shape = CircleShape,
    backgroundColor: Color = AppleTvColors.LiquidGlassBg,
    borderWidth: Dp = 0.75.dp
): Modifier = this
    .clip(shape)
    .background(backgroundColor, shape)
    .border(
        width = borderWidth,
        brush = Brush.verticalGradient(
            colors = listOf(
                AppleTvColors.LiquidGlassTopBorder,
                AppleTvColors.LiquidGlassBottomBorder
            )
        ),
        shape = shape
    )
