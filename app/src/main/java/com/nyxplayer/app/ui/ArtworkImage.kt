package com.nyxplayer.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import java.io.File

@Composable
fun ArtworkBackdrop(
    artworkPath: String?,
    fallbackColors: List<Color>,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    verticalGradientFallback: Boolean = false,
    cacheKey: String? = null
) {
    val context = LocalContext.current
    val fallbackBrush = remember(fallbackColors, verticalGradientFallback) {
        if (verticalGradientFallback) {
            Brush.verticalGradient(fallbackColors)
        } else {
            Brush.linearGradient(fallbackColors)
        }
    }

    Box(modifier = modifier.background(fallbackBrush)) {
        if (!artworkPath.isNullOrBlank()) {
            val resolvedCacheKey = remember(artworkPath, cacheKey) {
                if (!cacheKey.isNullOrBlank()) "poster_${cacheKey}_${artworkPath}" else "poster_${artworkPath}"
            }
            val imageRequest = remember(artworkPath, resolvedCacheKey, context) {
                ImageRequest.Builder(context)
                    .data(File(artworkPath))
                    .memoryCacheKey(resolvedCacheKey)
                    .diskCacheKey(resolvedCacheKey)
                    .crossfade(150)
                    .size(400, 600)
                    .allowHardware(true)
                    .build()
            }
            AsyncImage(
                model = imageRequest,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
