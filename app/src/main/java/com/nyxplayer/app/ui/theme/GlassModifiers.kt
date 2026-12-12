package com.nyxplayer.app.ui.theme

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Multi-layer Apple iOS Liquid Glass surface modifier:
 * 1. Translucent dark refractive tint (48% opacity on API 31+)
 * 2. Diagonal luminance sheen
 * 3. Crisp 1.dp top-and-bottom specular glass edge
 */
fun Modifier.liquidGlass(
    shape: Shape = CircleShape,
    tintAlpha: Float = 0.48f,
    elevation: Dp = 12.dp,
    backgroundColor: Color? = null,
    borderWidth: Dp = 1.dp
): Modifier {
    val resolvedTint = backgroundColor ?: Color(0xFF161618).copy(
        alpha = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) tintAlpha else 0.82f
    )
    return this
        .shadow(elevation = elevation, shape = shape, clip = false)
        .clip(shape)
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val strokeWidthPx = borderWidth.toPx()
            val diagonalSheenBrush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.16f),
                    Color.Transparent,
                    Color.White.copy(alpha = 0.06f)
                ),
                start = Offset.Zero,
                end = Offset(size.width, size.height)
            )
            val specularBorderBrush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.45f),
                    Color.White.copy(alpha = 0.08f),
                    Color.White.copy(alpha = 0.22f)
                )
            )
            onDrawBehind {
                drawOutline(outline = outline, color = resolvedTint)
                drawOutline(outline = outline, brush = diagonalSheenBrush)
                drawOutline(
                    outline = outline,
                    brush = specularBorderBrush,
                    style = Stroke(width = strokeWidthPx)
                )
            }
        }
}

/**
 * Applies real-time Android 12+ RenderEffect backdrop blur ONLY on dedicated
 * floating navigation bar and floating top popover backdrop layers.
 */
fun Modifier.liquidBackdropBlur(
    enabled: Boolean = true,
    radiusPx: Float = 36f
): Modifier = if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    this.graphicsLayer {
        renderEffect = RenderEffect.createBlurEffect(
            radiusPx,
            radiusPx,
            Shader.TileMode.CLAMP
        ).asComposeRenderEffect()
    }
} else {
    this
}
