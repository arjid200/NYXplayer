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
import androidx.compose.runtime.rememberCoroutineScope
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
import com.nyxplayer.app.NyxApplication
import com.nyxplayer.app.download.DownloadStatus
import com.nyxplayer.app.download.DownloadTaskState
import com.nyxplayer.app.media.EpisodeItem
import com.nyxplayer.app.media.FanartApiService
import com.nyxplayer.app.media.MediaLibraryEntry
import com.nyxplayer.app.media.MovieEntry
import com.nyxplayer.app.media.SeriesFolder
import com.nyxplayer.app.media.TmdbDetailInfo
import com.nyxplayer.app.player.PlaybackPositionStore
import com.nyxplayer.app.player.PlaybackProgress
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.ui.ArtworkBackdrop
import com.nyxplayer.app.ui.formatFileSize
import com.nyxplayer.app.ui.theme.AppleTvColors
import com.nyxplayer.app.ui.theme.LocalLiquidGlassEnabled
import com.nyxplayer.app.ui.theme.liquidGlass
import com.nyxplayer.app.util.DeviceProfile
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.LinearProgressIndicator
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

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
    val app = remember(context) { context.applicationContext as? NyxApplication }
    val coroutineScope = rememberCoroutineScope()
    val progressMap by (app?.playbackPositionStore?.progressMap
        ?: remember { MutableStateFlow(emptyMap()) })
        .collectAsStateWithLifecycle()
    val watchedKeys by (app?.credentialsRepository?.watchedKeysFlow
        ?: remember { MutableStateFlow(emptySet()) })
        .collectAsStateWithLifecycle(initialValue = emptySet())
    val allowHw = remember { DeviceProfile.supportsHardwareBitmaps() }
    val playFocusRequester = remember { FocusRequester() }
    var confirmRemove by remember { mutableStateOf(false) }

    val tmdbId = remember(entry) {
        when (entry) {
            is MovieEntry -> entry.item.tmdbId
            is SeriesFolder -> entry.seasons.firstOrNull()?.episodes?.firstOrNull()?.item?.tmdbId
        }
    }
    var tmdbInfo by remember(tmdbId) { mutableStateOf<TmdbDetailInfo?>(null) }
    LaunchedEffect(tmdbId, entry) {
        if (tmdbId != null && tmdbId > 0) {
            tmdbInfo = withContext(Dispatchers.IO) {
                val client = app?.sharedArtworkHttpClient ?: FanartApiService.buildDoHHttpClient()
                FanartApiService(client).fetchTmdbDetailInfo(tmdbId, entry is SeriesFolder)
            }
        }
    }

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

    val primaryEpisodeMatch = remember(entry, progressMap, watchedKeys) {
        if (entry is SeriesFolder) {
            val allEps = entry.seasons.flatMap { s -> s.episodes.map { s.seasonNumber to it } }
            val inProgress = allEps.firstOrNull { (_, ep) ->
                val p = progressMap[PlaybackPositionStore.keyFor(ep.item)]
                p != null && p.positionMs >= 5_000L && !p.completed
            }
            inProgress ?: allEps.firstOrNull { (_, ep) ->
                val p = progressMap[PlaybackPositionStore.keyFor(ep.item)]
                val epKey = "ep_${ep.item.itemKey}"
                p?.completed != true && epKey !in watchedKeys
            } ?: allEps.firstOrNull()
        } else null
    }
    val primaryItem = remember(entry, primaryEpisodeMatch) {
        when (entry) {
            is MovieEntry -> entry.item
            is SeriesFolder -> primaryEpisodeMatch?.second?.item
        }
    }
    val primaryProgress = remember(primaryItem, progressMap) {
        primaryItem?.let { progressMap[PlaybackPositionStore.keyFor(it)] }
    }
    val canResumePrimary = primaryProgress != null &&
        primaryProgress.positionMs >= 5_000L &&
        !primaryProgress.completed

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

                        val metaParts = buildList {
                            when (entry) {
                                is MovieEntry -> {
                                    add("Movie")
                                    tmdbInfo?.releaseYear?.takeIf { it.isNotBlank() }?.let { add(it) }
                                    tmdbInfo?.runtimeMinutes?.takeIf { it > 0 }?.let { add("${it}m") }
                                    add(formatFileSize(entry.item.fileSize))
                                }
                                is SeriesFolder -> {
                                    add("${entry.seasons.size} Seasons")
                                    add("${entry.totalEpisodes} Episodes")
                                    tmdbInfo?.releaseYear?.takeIf { it.isNotBlank() }?.let { add(it) }
                                }
                            }
                            tmdbInfo?.rating?.takeIf { it > 0.0 }?.let {
                                add("★ ${String.format(Locale.US, "%.1f", it)}")
                            }
                        }
                        Text(
                            text = metaParts.joinToString("  •  "),
                            color = AppleTvColors.MetadataLight.copy(alpha = 0.88f),
                            fontSize = 13.sp
                        )

                        tmdbInfo?.genres?.takeIf { it.isNotEmpty() }?.let { g ->
                            Text(
                                text = g.take(4).joinToString(" • "),
                                color = AppleTvColors.TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        tmdbInfo?.overview?.takeIf { it.isNotBlank() }?.let { overview ->
                            Text(
                                text = overview,
                                color = Color.White.copy(alpha = 0.82f),
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (entry is MovieEntry) {
                            Text(
                                text = entry.item.fileName,
                                color = AppleTvColors.TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (canResumePrimary && primaryProgress != null) {
                            LinearProgressIndicator(
                                progress = { primaryProgress.watchedFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp)),
                                color = Color.White,
                                trackColor = Color.White.copy(alpha = 0.2f)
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
                        val playLabel = when {
                            canResumePrimary && primaryProgress != null -> {
                                val mins = primaryProgress.positionMs / 60_000L
                                val secs = (primaryProgress.positionMs / 1_000L) % 60L
                                val timeStr = String.format(Locale.US, "%d:%02d", mins, secs)
                                if (entry is SeriesFolder && primaryEpisodeMatch != null) {
                                    "Resume S${primaryEpisodeMatch.first}E${primaryEpisodeMatch.second.episodeNumber} ($timeStr)"
                                } else {
                                    "Resume ($timeStr)"
                                }
                            }
                            entry is SeriesFolder && primaryEpisodeMatch != null -> {
                                "Play S${primaryEpisodeMatch.first}E${primaryEpisodeMatch.second.episodeNumber}"
                            }
                            else -> "Play"
                        }
                        TvFrostedPillButton(
                            label = playLabel,
                            icon = Icons.Rounded.PlayArrow,
                            isPrimary = true,
                            onClick = {
                                isLaunchingPlayback = true
                                onPlayMedia(primaryItem)
                            },
                            focusRequester = playFocusRequester
                        )
                        if (canResumePrimary) {
                            TvFrostedPillButton(
                                label = "Restart",
                                icon = Icons.Rounded.RestartAlt,
                                onClick = {
                                    app?.playbackPositionStore?.clearProgress(primaryItem)
                                    isLaunchingPlayback = true
                                    onPlayMedia(primaryItem)
                                }
                            )
                        }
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(entry.seasons, key = { it.seasonNumber }) { season ->
                            val active = season.seasonNumber == currentSeasonGroup?.seasonNumber
                            TvFrostedPillButton(
                                label = "Season ${season.seasonNumber}",
                                isPrimary = active,
                                onClick = { selectedSeason = season.seasonNumber }
                            )
                        }
                        if (currentSeasonGroup != null) {
                            item(key = "mark_season_watched") {
                                val seasonEps = currentSeasonGroup.episodes
                                val allWatched = seasonEps.isNotEmpty() && seasonEps.all {
                                    "ep_${it.item.itemKey}" in watchedKeys ||
                                        progressMap[PlaybackPositionStore.keyFor(it.item)]?.completed == true
                                }
                                TvFrostedPillButton(
                                    label = if (allWatched) "Unwatch Season" else "Mark Season Watched",
                                    icon = if (allWatched) Icons.Rounded.RadioButtonUnchecked else Icons.Rounded.CheckCircle,
                                    onClick = {
                                        coroutineScope.launch {
                                            seasonEps.forEach { ep ->
                                                app?.credentialsRepository?.setWatched("ep_${ep.item.itemKey}", !allWatched)
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val episodes = currentSeasonGroup?.episodes.orEmpty()
                        items(episodes, key = { it.item.itemKey }) { ep ->
                            val epProgress = progressMap[PlaybackPositionStore.keyFor(ep.item)]
                            val epWatched = "ep_${ep.item.itemKey}" in watchedKeys || epProgress?.completed == true
                            TvEpisodeRow(
                                episode = ep,
                                downloadTask = downloads[ep.item.itemKey],
                                progress = epProgress,
                                isWatched = epWatched,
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
    progress: PlaybackProgress?,
    isWatched: Boolean,
    onPlay: () -> Unit
) {
    val useLiquidGlass = LocalLiquidGlassEnabled.current
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = if (isFocused) Color.White.copy(alpha = 0.20f) else Color(0xFF1A1A1E)
    val borderColor = if (isFocused) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.12f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (useLiquidGlass) {
                    Modifier.liquidGlass(
                        shape = RoundedCornerShape(12.dp),
                        tintColor = if (isFocused) Color(0xFF28344B).copy(alpha = 0.62f) else Color(0xFF1A2233).copy(alpha = 0.42f),
                        focused = isFocused,
                        borderWidth = if (isFocused) 2.dp else 1.dp
                    )
                } else {
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(bgColor)
                        .border(2.dp, borderColor, RoundedCornerShape(12.dp))
                }
            )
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
        if (!episode.item.episodeStillUrl.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .width(84.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(8.dp))
            ) {
                ArtworkBackdrop(
                    artworkPath = episode.item.episodeStillUrl,
                    fallbackColors = listOf(Color(0xFF1C1F26), Color(0xFF0E1014)),
                    contentDescription = episode.episodeTitle,
                    modifier = Modifier.fillMaxSize()
                )
            }
        } else {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "Play",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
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
            if (progress != null && progress.positionMs >= 5_000L && !progress.completed) {
                LinearProgressIndicator(
                    progress = { progress.watchedFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = Color.White.copy(alpha = 0.85f),
                    trackColor = Color.White.copy(alpha = 0.16f)
                )
            }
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
        if (isWatched) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "Watched",
                tint = Color.White.copy(alpha = 0.88f),
                modifier = Modifier.size(18.dp)
            )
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
