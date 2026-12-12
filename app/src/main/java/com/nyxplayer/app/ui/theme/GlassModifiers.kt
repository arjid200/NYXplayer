package com.nyxplayer.app.ui.theme

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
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
 * 1. Clear see-through dark refractive tint (28% opacity on API 31+)
 * 2. Diagonal glass sheen + inner luminance highlight
 * 3. Crisp 1.dp top-and-bottom specular glass rim
 */
fun Modifier.liquidGlass(
    shape: Shape = CircleShape,
    tintAlpha: Float = 0.28f,
    elevation: Dp = 0.dp,
    backgroundColor: Color? = null,
    borderWidth: Dp = 1.dp
): Modifier {
    val resolvedTint = backgroundColor ?: Color(0xFF1C1C1E).copy(
        alpha = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) tintAlpha else 0.44f
    )
    return this
        .clip(shape)
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val strokeWidthPx = borderWidth.toPx()
            val diagonalSheenBrush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.20f),
                    Color.White.copy(alpha = 0.04f),
                    Color.White.copy(alpha = 0.12f)
                ),
                start = Offset.Zero,
                end = Offset(size.width, size.height)
            )
            val specularBorderBrush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.62f),
                    Color.White.copy(alpha = 0.14f),
                    Color.White.copy(alpha = 0.34f)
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
