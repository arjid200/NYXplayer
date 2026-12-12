package com.nyxplayer.app.ui

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private object ArtworkBitmapCache {
    private val cache = object : LruCache<String, ImageBitmap>(48) {}

    fun get(path: String): ImageBitmap? = cache.get(path)

    fun put(path: String, bitmap: ImageBitmap) {
        cache.put(path, bitmap)
    }
}

@Composable
fun ArtworkBackdrop(
    artworkPath: String?,
    fallbackColors: List<Color>,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    verticalGradientFallback: Boolean = false
) {
    val cached = artworkPath?.let { ArtworkBitmapCache.get(it) }
    val loadedBitmap by produceState<ImageBitmap?>(initialValue = cached, key1 = artworkPath) {
        if (artworkPath.isNullOrBlank()) {
            value = null
            return@produceState
        }
        val fromCache = ArtworkBitmapCache.get(artworkPath)
        if (fromCache != null) {
            value = fromCache
            return@produceState
        }
        val decoded = withContext(Dispatchers.IO) {
            decodeSampledBitmap(artworkPath, maxDim = 800)
        }
        if (decoded != null) {
            ArtworkBitmapCache.put(artworkPath, decoded)
        }
        value = decoded
    }

    val fallbackBrush = if (verticalGradientFallback) {
        Brush.verticalGradient(fallbackColors)
    } else {
        Brush.linearGradient(fallbackColors)
    }

    Box(modifier = modifier.background(fallbackBrush)) {
        Crossfade(
            targetState = loadedBitmap,
            animationSpec = tween(durationMillis = 260),
            label = "artworkCrossfade"
        ) { bitmap ->
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

private fun decodeSampledBitmap(path: String, maxDim: Int): ImageBitmap? {
    val file = File(path)
    if (!file.exists() || file.length() <= 0L) return null

    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        var sampleSize = 1
        while (rawW / sampleSize > maxDim * 2 || rawH / sampleSize > maxDim * 2) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
        }
        BitmapFactory.decodeFile(path, decodeOpts)?.asImageBitmap()
    }.getOrNull()
}
