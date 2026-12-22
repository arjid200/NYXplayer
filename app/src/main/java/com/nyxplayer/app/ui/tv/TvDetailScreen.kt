package com.nyxplayer.app.ui.tv

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nyxplayer.app.download.DownloadStatus
import com.nyxplayer.app.download.DownloadTaskState
import com.nyxplayer.app.media.EpisodeItem
import com.nyxplayer.app.media.MediaLibraryEntry
import com.nyxplayer.app.media.MovieEntry
import com.nyxplayer.app.media.SeriesFolder
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.ui.ArtworkBackdrop
import com.nyxplayer.app.ui.formatFileSize
import com.nyxplayer.app.ui.theme.AppleTvColors
import com.nyxplayer.app.util.DeviceProfile
import kotlinx.coroutines.launch

@Composable
fun TvDetailScreen(
    entry: MediaLibraryEntry,
    downloads: Map<String, DownloadTaskState>,
    initialSeasonNumber: Int? = null,
    onBack: () -> Unit,
    onStartOrResumeDownload: (ForwardedMediaItem) -> Unit,
    onPauseDownload: (String) -> Unit,
    onRemoveCatalogItems: (List<ForwardedMediaItem>, Boolean) -> Unit,
    onPlayMedia: (ForwardedMediaItem) -> Unit,
    isFavorite: Boolean = false,
    isWatched: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    onToggleWatched: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val allowHw = remember { DeviceProfile.supportsHardwareBitmaps() }
    val playFocusRequester = remember { FocusRequester() }
    var confirmRemove by remember { mutableStateOf(false) }

    LaunchedEffect(entry) {
        runCatching { playFocusRequester.requestFocus() }
    }

    val title = when (entry) {
        is MovieEntry -> entry.cleanTitle
        is SeriesFolder -> entry.seriesTitle
    }
    val posterUrl = when (entry) {
        is MovieEntry -> entry.item.posterPath
        is SeriesFolder -> entry.posterPath
    }
    val clearLogoUrl = when (entry) {
        is MovieEntry -> entry.item.clearLogoUrl
        is SeriesFolder -> entry.clearLogoUrl
    }

    val allItems = remember(entry) {
        when (entry) {
            is MovieEntry -> listOf(entry.item)
            is SeriesFolder -> entry.seasons.flatMap { s -> s.episodes.map { it.item } }
        }
    }

    val primaryItem = remember(entry) {
        when (entry) {
            is MovieEntry -> entry.item
            is SeriesFolder -> entry.seasons.firstOrNull()?.episodes?.firstOrNull()?.item
        }
    }

    val primaryTask = primaryItem?.let { downloads[it.itemKey] }
    val isPrimaryCompleted = primaryTask?.status is DownloadStatus.Completed ||
        !primaryItem?.localSavedUri.isNullOrBlank()
    var isLaunchingPlayback by remember(primaryItem?.itemKey) { mutableStateOf(false) }

    DisposableEffect(primaryItem?.itemKey, isPrimaryCompleted) {
        val tdlib = (context.applicationContext as? com.nyxplayer.app.NyxApplication)?.tdlibManager
        var preWarmedFid = 0
        val job = if (primaryItem != null && tdlib != null && !isPrimaryCompleted) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                preWarmedFid = tdlib.preWarmStream(primaryItem) ?: 0
            }
        } else {
            null
        }
        onDispose {
            job?.cancel()
            if (preWarmedFid > 0 && !isLaunchingPlayback) {
                tdlib?.cancelStreamPreWarm(preWarmedFid)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(horizontal = TvMetrics.SafeHorizontal, vertical = TvMetrics.SafeVertical)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(28.dp)
        ) {
            // Left summary column
            Column(
                modifier = Modifier
                    .width(if (entry is SeriesFolder) 330.dp else 460.dp)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TvFrostedPillButton(
                    label = "Back",
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    isPrimary = false,
                    onClick = onBack
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .width(132.dp)
                            .height(198.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .border(0.75.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
                    ) {
                        ArtworkBackdrop(
                            artworkPath = posterUrl,
                            fallbackColors = listOf(Color(0xFF1D2028), Color(0xFF0E1014)),
                            contentDescription = title,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!clearLogoUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(clearLogoUrl)
                                    .size(260, 88)
                                    .allowHardware(allowHw)
                                    .build(),
                                contentDescription = title,
                                contentScale = ContentScale.Fit,
                                alignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .height(48.dp)
                                    .fillMaxWidth()
                            )
                        } else {
                            Text(
                                text = title,
                                color = Color.White,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        val metaText = when (entry) {
                            is MovieEntry -> {
                                val sizeStr = formatFileSize(entry.item.fileSize)
                                "Movie  •  $sizeStr"
                            }
                            is SeriesFolder -> {
                                "${entry.seasons.size} Seasons  •  ${entry.totalEpisodes} Episodes"
                            }
                        }
                        Text(
                            text = metaText,
                            color = AppleTvColors.MetadataLight.copy(alpha = 0.8f),
                            fontSize = 13.sp
                        )

                        if (entry is MovieEntry) {
                            Text(
                                text = entry.item.fileName,
                                color = AppleTvColors.TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (primaryItem != null) {
                        TvFrostedPillButton(
                            label = if (entry is SeriesFolder) "Play Ep 1" else "Play",
                            icon = Icons.Rounded.PlayArrow,
                            isPrimary = true,
                            onClick = {
                                isLaunchingPlayback = true
                                onPlayMedia(primaryItem)
                            },
                            focusRequester = playFocusRequester
                        )
                    }
                    TvFrostedPillButton(
                        label = if (isFavorite) "Saved" else "Watchlist",
                        icon = if (isFavorite) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        onClick = onToggleFavorite
                    )
                    TvFrostedPillButton(
                        label = if (isWatched) "Watched" else "Unwatched",
                        icon = if (isWatched) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        onClick = onToggleWatched
                    )
                }

                if (!confirmRemove) {
                    TvFrostedPillButton(
                        label = "Remove from Catalog",
                        icon = Icons.Rounded.DeleteOutline,
                        onClick = { confirmRemove = true }
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvFrostedPillButton(
                            label = "Confirm Remove",
                            icon = Icons.Rounded.DeleteOutline,
                            onClick = {
                                onRemoveCatalogItems(allItems, false)
                                onBack()
                            }
                        )
                        TvFrostedPillButton(
                            label = "Cancel",
                            onClick = { confirmRemove = false }
                        )
                    }
                }
            }

            // Right column: Seasons & Episodes for Series
            if (entry is SeriesFolder) {
                var selectedSeason by remember(entry, initialSeasonNumber) {
                    mutableIntStateOf(
                        initialSeasonNumber?.takeIf { sNum ->
                            entry.seasons.any { it.seasonNumber == sNum }
                        } ?: entry.seasons.firstOrNull()?.seasonNumber ?: 1
                    )
                }
                val currentSeasonGroup = entry.seasons.firstOrNull { it.seasonNumber == selectedSeason }
                    ?: entry.seasons.firstOrNull()

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(entry.seasons, key = { it.seasonNumber }) { season ->
                            val active = season.seasonNumber == currentSeasonGroup?.seasonNumber
                            TvFrostedPillButton(
                                label = "Season ${season.seasonNumber}",
                                isPrimary = active,
                                onClick = { selectedSeason = season.seasonNumber }
                            )
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val episodes = currentSeasonGroup?.episodes.orEmpty()
                        items(episodes, key = { it.item.itemKey }) { ep ->
                            TvEpisodeRow(
                                episode = ep,
                                downloadTask = downloads[ep.item.itemKey],
                                onPlay = {
                                    isLaunchingPlayback = true
                                    onPlayMedia(ep.item)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvEpisodeRow(
    episode: EpisodeItem,
    downloadTask: DownloadTaskState?,
    onPlay: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = if (isFocused) Color.White.copy(alpha = 0.20f) else Color(0xFF1A1A1E)
    val borderColor = if (isFocused) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.12f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .border(2.dp, borderColor, RoundedCornerShape(12.dp))
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp &&
                    (event.key.nativeKeyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                        event.key.nativeKeyCode == android.view.KeyEvent.KEYCODE_ENTER)
                ) {
                    onPlay()
                    true
                } else {
                    false
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onPlay
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = "Play",
            tint = Color.White,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = episode.episodeTitle,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = formatFileSize(episode.item.fileSize),
                color = AppleTvColors.TextSecondary,
                fontSize = 12.sp
            )
            if (downloadTask != null && downloadTask.status is DownloadStatus.Downloading) {
                LinearProgressIndicator(
                    progress = { downloadTask.progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.2f)
                )
            }
        }
        if (downloadTask?.status is DownloadStatus.Completed) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "Downloaded",
                tint = AppleTvColors.Emerald,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
