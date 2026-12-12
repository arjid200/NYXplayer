package com.nyxplayer.app.ui.theme

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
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
 * Reusable Apple TV iOS Liquid Glass surface modifier with refractive inner luminance
 * and top-lit specular rim highlight.
 */
fun Modifier.liquidGlass(
    shape: Shape = CircleShape,
    tintAlpha: Float = 0.68f,
    elevation: Dp = 12.dp,
    backgroundColor: Color? = null,
    borderWidth: Dp = 0.85.dp
): Modifier {
    val resolvedTint = backgroundColor ?: Color(0xFF1E1E22).copy(
        alpha = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) tintAlpha else 0.84f
    )
    return this
        .shadow(elevation = elevation, shape = shape, clip = false)
        .clip(shape)
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val strokeWidthPx = borderWidth.toPx()
            val innerLuminanceBrush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.10f),
                    Color.Transparent,
                    Color.White.copy(alpha = 0.03f)
                )
            )
            val specularBorderBrush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.36f),
                    Color.White.copy(alpha = 0.08f),
                    Color.White.copy(alpha = 0.18f)
                )
            )
            onDrawBehind {
                drawOutline(outline = outline, color = resolvedTint)
                drawOutline(outline = outline, brush = innerLuminanceBrush)
                drawOutline(
                    outline = outline,
                    brush = specularBorderBrush,
                    style = Stroke(width = strokeWidthPx)
                )
            }
        }
}

/**
 * Applies real-time Android 12+ RenderEffect backdrop blur on dedicated background/scrim layers
 * without blurring foreground text or icons.
 */
fun Modifier.liquidBackdropBlur(
    enabled: Boolean = true,
    radiusPx: Float = 28f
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
