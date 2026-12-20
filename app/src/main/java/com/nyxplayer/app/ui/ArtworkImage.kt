package com.nyxplayer.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.memory.MemoryCache
import coil.request.ImageRequest
import com.nyxplayer.app.util.DeviceProfile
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
            key(artworkPath) {
                val resolvedCacheKey = artworkPath
                val isInMemoryCache = remember(resolvedCacheKey, context) {
                    context.imageLoader.memoryCache?.get(MemoryCache.Key(resolvedCacheKey)) != null
                }
                val modelData: Any = remember(artworkPath) {
                    if (artworkPath.startsWith("http://", ignoreCase = true) ||
                        artworkPath.startsWith("https://", ignoreCase = true)
                    ) {
                        artworkPath
                    } else {
                        File(artworkPath)
                    }
                }
                val lowRamOrTv = remember(context) { DeviceProfile.isLowRamOrTv(context) }
                val allowHw = remember { DeviceProfile.supportsHardwareBitmaps() }
                val imageRequest = remember(modelData, resolvedCacheKey, isInMemoryCache, context, lowRamOrTv) {
                    ImageRequest.Builder(context)
                        .data(modelData)
                        .memoryCacheKey(resolvedCacheKey)
                        .diskCacheKey(resolvedCacheKey)
                        .placeholderMemoryCacheKey(resolvedCacheKey)
                        .crossfade(if (isInMemoryCache || lowRamOrTv) 0 else 80)
                        .size(if (lowRamOrTv) 240 else 342, if (lowRamOrTv) 360 else 513)
                        .allowRgb565(lowRamOrTv)
                        .allowHardware(allowHw)
                        .build()
                }
                AsyncImage(
                    model = imageRequest,
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF141418).copy(alpha = 0.72f))
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Movie,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.size(28.dp)
                )
                if (!contentDescription.isNullOrBlank()) {
                    Text(
                        text = contentDescription,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
    }
}
