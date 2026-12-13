package com.nyxplayer.app.ui

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * 120–165 FPS fluid progress bar that interpolates discrete telemetry updates
 * on the GPU layer via [graphicsLayer] scaleX without layout passes or stepping.
 */
@Composable
fun FluidDownloadProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    trackColor: Color = Color.White.copy(alpha = 0.25f),
    shape: Shape = RoundedCornerShape(50.dp)
) {
    val clampedTarget = progress.coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = clampedTarget,
        animationSpec = tween(
            durationMillis = 380,
            easing = LinearOutSlowInEasing
        ),
        label = "fluidDownloadProgress"
    )

    Box(
        modifier = modifier
            .clip(shape)
            .background(trackColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = animatedProgress
                    transformOrigin = TransformOrigin(0f, 0.5f)
                }
                .background(color)
        )
    }
}
