package com.nyxplayer.app.ui.theme

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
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
 * Apple tvOS / iOS Ultra-Thin Matte Frosted Glass surface modifier:
 * 1. Neutral milky-dark frost tint: Color(0xFF242428).copy(alpha = 0.56f) on API 31+ (0.78f fallback)
 *    with a subtle Color.White.copy(alpha = 0.08f) interior luminance lift
 * 2. Ultra-subtle uniform 0.75.dp hairline border (Color.White.copy(alpha = 0.13f))
 * 3. Soft ambient elevation (8.dp default) with zero liquid-warp or glossy specular streaks
 */
fun Modifier.frostedGlass(
    shape: Shape = CircleShape,
    tintAlpha: Float = 0.56f,
    elevation: Dp = 8.dp,
    backgroundColor: Color? = null,
    borderWidth: Dp = 0.75.dp
): Modifier {
    val isApi31Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val resolvedTint = backgroundColor ?: if (isApi31Plus) {
        Color(0xFF242428).copy(alpha = tintAlpha)
    } else {
        Color(0xFF1E1E22).copy(alpha = 0.88f)
    }
    val base = if (elevation > 0.dp && isApi31Plus) {
        this.shadow(
            elevation = elevation,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = 0.45f),
            spotColor = Color.Black.copy(alpha = 0.45f)
        )
    } else {
        this
    }
    return base
        .clip(shape)
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val strokeWidthPx = (if (isApi31Plus) borderWidth else 1.dp).toPx()
            val hairlineColor = Color.White.copy(alpha = if (isApi31Plus) 0.13f else 0.16f)
            val luminanceBrush = if (isApi31Plus && backgroundColor == null) {
                Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.08f),
                        Color.Transparent
                    )
                )
            } else {
                null
            }
            onDrawBehind {
                drawOutline(outline = outline, color = resolvedTint)
                if (luminanceBrush != null) {
                    drawOutline(outline = outline, brush = luminanceBrush)
                }
                drawOutline(
                    outline = outline,
                    color = hairlineColor,
                    style = Stroke(width = strokeWidthPx)
                )
            }
        }
}

fun Modifier.liquidGlass(
    shape: Shape = CircleShape,
    tintColor: Color = Color(0xFF1A2233).copy(alpha = 0.44f),
    elevation: Dp = 10.dp,
    borderWidth: Dp = 1.dp,
    focused: Boolean = false
): Modifier {
    val base = if (elevation > 0.dp && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        this.shadow(
            elevation = elevation,
            shape = shape,
            clip = false,
            ambientColor = Color(0xFF64D2FF).copy(alpha = if (focused) 0.24f else 0.10f),
            spotColor = Color.Black.copy(alpha = 0.55f)
        )
    } else {
        this
    }
    return base
        .clip(shape)
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val strokePx = borderWidth.toPx()
            val innerSheen = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (focused) 0.26f else 0.15f),
                    Color(0xFF7CE8FF).copy(alpha = 0.04f),
                    Color.Transparent,
                    Color.White.copy(alpha = 0.05f)
                )
            )
            val rimBrush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (focused) 0.85f else 0.38f),
                    Color.White.copy(alpha = if (focused) 0.35f else 0.08f),
                    Color.White.copy(alpha = if (focused) 0.65f else 0.22f)
                )
            )
            onDrawBehind {
                drawOutline(outline = outline, color = tintColor)
                drawOutline(outline = outline, brush = innerSheen)
                drawOutline(
                    outline = outline,
                    brush = rimBrush,
                    style = Stroke(width = strokePx)
                )
            }
        }
}

/**
 * Applies real-time Android 12+ RenderEffect backdrop blur (22.dp radius)
 * on dedicated floating navigation bar and floating popover backdrop layers.
 */
fun Modifier.frostedBackdropBlur(
    enabled: Boolean = true,
    radiusPx: Float = 56f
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
