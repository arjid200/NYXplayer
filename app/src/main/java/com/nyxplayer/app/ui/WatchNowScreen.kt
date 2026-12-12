package com.nyxplayer.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyxplayer.app.download.DownloadStatus
import com.nyxplayer.app.download.DownloadTaskState
import com.nyxplayer.app.download.EtaFormatter
import com.nyxplayer.app.media.GroupedMediaLibrary
import com.nyxplayer.app.media.MediaGroupingEngine
import com.nyxplayer.app.media.MediaLibraryEntry
import com.nyxplayer.app.media.MovieEntry
import com.nyxplayer.app.media.ParsedMediaKind
import com.nyxplayer.app.media.SeriesFolder
import com.nyxplayer.app.tdlib.ConnectionState
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.ui.theme.AppleTvColors
import com.nyxplayer.app.ui.theme.NyxTextStyles
import java.util.Locale

@Composable
fun WatchNowScreen(
    groupedLibrary: GroupedMediaLibrary,
    catalogDownloads: Map<String, DownloadTaskState>,
    activeDownloadTasks: List<Pair<ForwardedMediaItem, DownloadTaskState>>,
    continueWatchingItems: List<Pair<ForwardedMediaItem, DownloadTaskState>>,
    connectionState: ConnectionState,
    allowedUserId: Long,
    showBatteryBanner: Boolean,
    onDismissBatteryBanner: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDetail: (MediaLibraryEntry, Int?) -> Unit,
    onPlayItem: (ForwardedMediaItem) -> Unit,
    onStartOrResumeDownload: (ForwardedMediaItem) -> Unit,
    onPauseDownload: (String) -> Unit,
    onEnqueueBatch: (List<ForwardedMediaItem>) -> Unit,
    bottomBarPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val heroEntries = remember(groupedLibrary.allEntries) {
        groupedLibrary.allEntries.take(5)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AppleTvColors.Background)
    ) {
        if (groupedLibrary.allEntries.isEmpty()) {
            Column(modifier = Modifier.fillMaxSize()) {
                AppleTvWatchNowHeader(
                    connectionState = connectionState,
                    allowedUserId = allowedUserId,
                    onOpenSettings = onOpenSettings
                )
                AppleTvEmptyState(
                    title = "No Media Yet",
                    subtitle = "Forward any movie or TV series episode to your Telegram bot to populate your Apple TV library.",
                    actionLabel = if (allowedUserId <= 0L) "Open Settings & Lock Bot" else null,
                    onAction = onOpenSettings
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomBarPadding.calculateBottomPadding() + 24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                // Full-Bleed Apple TV Hero Pager
                if (heroEntries.isNotEmpty()) {
                    item(key = "apple_hero_pager", contentType = "hero_pager") {
                        AppleTvHeroPager(
                            entries = heroEntries,
                            downloads = catalogDownloads,
                            onPlayEntry = { entry ->
                                firstPlayableItem(entry)?.let(onPlayItem)
                            },
                            onDownloadOrToggleEntry = { entry ->
                                when (entry) {
                                    is SeriesFolder -> {
                                        val remaining = entry.seasons
                                            .flatMap { it.episodes }
                                            .map { it.item }
                                            .filter { catalogDownloads[it.itemKey]?.status !is DownloadStatus.Completed }
                                        if (remaining.isNotEmpty()) onEnqueueBatch(remaining)
                                    }
                                    is MovieEntry -> {
                                        val st = catalogDownloads[entry.item.itemKey]?.status
                                        if (st is DownloadStatus.Downloading || st is DownloadStatus.Reconnecting || st is DownloadStatus.FloodWait) {
                                            onPauseDownload(entry.item.itemKey)
                                        } else if (st !is DownloadStatus.Completed) {
                                            onStartOrResumeDownload(entry.item)
                                        }
                                    }
                                }
                            },
                            onOpenDetails = { entry -> onOpenDetail(entry, null) }
                        )
                    }
                }

                // Optional subtle Apple-style safety / battery banners
                if (allowedUserId <= 0L || showBatteryBanner) {
                    item(key = "watch_now_banners", contentType = "banners") {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (allowedUserId <= 0L) {
                                Surface(
                                    onClick = onOpenSettings,
                                    shape = RoundedCornerShape(12.dp),
                                    color = AppleTvColors.CardSurface,
                                    border = BorderStroke(0.5.dp, AppleTvColors.Amber.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .bounceClick(targetScale = 0.98f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Lock,
                                            contentDescription = null,
                                            tint = AppleTvColors.Amber,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Bot unlocked — tap Settings to lock your Telegram User ID",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AppleTvColors.Amber
                                        )
                                    }
                                }
                            }
                            if (showBatteryBanner) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = AppleTvColors.CardSurface,
                                    border = BorderStroke(0.5.dp, AppleTvColors.FrostedBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val intent = Intent(
                                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                                    Uri.parse("package:${context.packageName}")
                                                )
                                                context.startActivity(intent)
                                            }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Allow unrestricted battery for 2+ GB downloads",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AppleTvColors.TextPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = onDismissBatteryBanner,
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Dismiss",
                                                tint = AppleTvColors.TextSecondary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Shelf 1: Continue Watching (16:9 Wide Cards, 220.dp x 124.dp)
                if (continueWatchingItems.isNotEmpty()) {
                    item(key = "shelf_continue", contentType = "shelf") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            AppleTvSectionHeader(title = "Continue Watching")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(
                                    items = continueWatchingItems,
                                    key = { "cw_${it.first.itemKey}" },
                                    contentType = { "cw_card" }
                                ) { (item, task) ->
                                    val openDetails = {
                                        val (entry, season) = MediaGroupingEngine.resolveEntryAndSeason(item, groupedLibrary)
                                        onOpenDetail(entry, season)
                                    }
                                    ContinueWatchingCard(
                                        item = item,
                                        taskState = task,
                                        onClick = { onPlayItem(item) },
                                        onLongClick = openDetails,
                                        modifier = Modifier.animateItem(
                                            placementSpec = spring(stiffness = Spring.StiffnessMediumLow)
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                // Shelf 2: Active Downloads (16:9 Cards with Live Pill)
                if (activeDownloadTasks.isNotEmpty()) {
                    item(key = "shelf_active_downloads", contentType = "shelf") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            AppleTvSectionHeader(title = "Active Downloads")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(
                                    items = activeDownloadTasks,
                                    key = { "ad_${it.first.itemKey}" },
                                    contentType = { "ad_card" }
                                ) { (item, task) ->
                                    ActiveDownloadLandscapeCard(
                                        item = item,
                                        taskState = task,
                                        onClick = {
                                            val (entry, season) = MediaGroupingEngine.resolveEntryAndSeason(item, groupedLibrary)
                                            onOpenDetail(entry, season)
                                        },
                                        modifier = Modifier.animateItem(
                                            placementSpec = spring(stiffness = Spring.StiffnessMediumLow)
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                // Shelf 3: Recently Added TV Series
                if (groupedLibrary.seriesFolders.isNotEmpty()) {
                    item(key = "shelf_tv_series", contentType = "shelf") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            AppleTvSectionHeader(title = "TV Series")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(
                                    items = groupedLibrary.seriesFolders,
                                    key = { "series_${it.seriesTitle}" },
                                    contentType = { "series_card" }
                                ) { folder ->
                                    AppleTvLandscapeCard(
                                        title = folder.seriesTitle,
                                        subtitle = "${folder.seasons.size} Seasons • ${folder.totalEpisodes} Episodes",
                                        badgeText = "SERIES",
                                        artworkPath = folder.posterPath,
                                        onClick = { onOpenDetail(folder, null) },
                                        modifier = Modifier
                                            .width(220.dp)
                                            .animateItem(
                                                placementSpec = spring(stiffness = Spring.StiffnessMediumLow)
                                            )
                                    )
                                }
                            }
                        }
                    }
                }

                // Shelf 4: Recently Added Movies
                if (groupedLibrary.movies.isNotEmpty()) {
                    item(key = "shelf_movies", contentType = "shelf") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            AppleTvSectionHeader(title = "Recently Added Movies")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(
                                    items = groupedLibrary.movies,
                                    key = { "movie_${it.item.itemKey}" },
                                    contentType = { "movie_card" }
                                ) { movie ->
                                    val tags = remember(movie.item.fileName) {
                                        EtaFormatter.extractTechnicalTags(movie.item.fileName)
                                    }
                                    val badge = tags.firstOrNull()
                                    val subtitle = buildList {
                                        tags.getOrNull(1)?.let { add(it) }
                                        add(formatFileSize(movie.item.fileSize))
                                    }.joinToString(" • ")
                                    val progress = catalogDownloads[movie.item.itemKey]
                                        ?.takeIf { it.status is DownloadStatus.Downloading || it.status is DownloadStatus.Paused }
                                        ?.progress
                                    AppleTvLandscapeCard(
                                        title = movie.cleanTitle,
                                        subtitle = subtitle,
                                        badgeText = badge,
                                        artworkPath = MediaGroupingEngine.resolveArtworkPath(movie.item),
                                        progressFraction = progress,
                                        isSaved = catalogDownloads[movie.item.itemKey]?.status is DownloadStatus.Completed,
                                        onClick = { onOpenDetail(movie, null) },
                                        modifier = Modifier
                                            .width(220.dp)
                                            .animateItem(
                                                placementSpec = spring(stiffness = Spring.StiffnessMediumLow)
                                            )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Translucent Top Header Overlay
            AppleTvWatchNowHeader(
                connectionState = connectionState,
                allowedUserId = allowedUserId,
                onOpenSettings = onOpenSettings
            )
        }
    }
}

@Composable
private fun AppleTvWatchNowHeader(
    connectionState: ConnectionState,
    allowedUserId: Long,
    onOpenSettings: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                )
            )
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Watch Now",
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = AppleTvColors.TextPrimary
            )

            Box {
                Surface(
                    onClick = onOpenSettings,
                    shape = CircleShape,
                    color = AppleTvColors.FrostedGlass,
                    border = BorderStroke(0.5.dp, AppleTvColors.FrostedBorder),
                    modifier = Modifier
                        .size(34.dp)
                        .bounceClick(targetScale = 0.92f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = "Settings & Bot Profile",
                            tint = AppleTvColors.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                val dotColor = when {
                    connectionState is ConnectionState.Connected && allowedUserId > 0L -> AppleTvColors.Emerald
                    connectionState is ConnectionState.Connected -> AppleTvColors.Amber
                    connectionState is ConnectionState.Error -> AppleTvColors.ErrorRed
                    else -> AppleTvColors.TextSecondary
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(AppleTvColors.Background)
                        .padding(1.5.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
        }
    }
}

@Composable
private fun AppleTvHeroPager(
    entries: List<MediaLibraryEntry>,
    downloads: Map<String, DownloadTaskState>,
    onPlayEntry: (MediaLibraryEntry) -> Unit,
    onDownloadOrToggleEntry: (MediaLibraryEntry) -> Unit,
    onOpenDetails: (MediaLibraryEntry) -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { entries.size })

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .height(460.dp)
        ) { page ->
            val entry = entries[page]
            val title = when (entry) {
                is MovieEntry -> entry.cleanTitle
                is SeriesFolder -> entry.seriesTitle
            }
            val metadataLine = remember(entry) {
                when (entry) {
                    is MovieEntry -> {
                        val tags = EtaFormatter.extractTechnicalTags(entry.item.fileName)
                        (listOf("Movie") + tags.take(2) + formatFileSize(entry.item.fileSize))
                            .joinToString(" • ")
                    }
                    is SeriesFolder -> {
                        "TV Series • ${entry.seasons.size} Seasons • ${entry.totalEpisodes} Episodes"
                    }
                }
            }
            val artworkPath = remember(entry) {
                when (entry) {
                    is MovieEntry -> MediaGroupingEngine.resolveArtworkPath(entry.item)
                    is SeriesFolder -> entry.posterPath
                }
            }
            val palette = remember(title) { posterPaletteForTitle(title) }

            val isSaved = when (entry) {
                is MovieEntry -> downloads[entry.item.itemKey]?.status is DownloadStatus.Completed
                is SeriesFolder -> {
                    val eps = entry.seasons.flatMap { it.episodes }.map { it.item }
                    eps.isNotEmpty() && eps.all { downloads[it.itemKey]?.status is DownloadStatus.Completed }
                }
            }
            val isDownloading = when (entry) {
                is MovieEntry -> {
                    val st = downloads[entry.item.itemKey]?.status
                    st is DownloadStatus.Downloading || st is DownloadStatus.Reconnecting || st is DownloadStatus.FloodWait
                }
                is SeriesFolder -> {
                    entry.seasons.flatMap { it.episodes }.any {
                        val st = downloads[it.item.itemKey]?.status
                        st is DownloadStatus.Downloading || st is DownloadStatus.Reconnecting
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { onOpenDetails(entry) }
            ) {
                ArtworkBackdrop(
                    artworkPath = artworkPath,
                    fallbackColors = palette,
                    contentDescription = title,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.25f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.72f),
                                    AppleTvColors.Background
                                )
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = title,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppleTvColors.TextPrimary,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = metadataLine,
                        style = NyxTextStyles.TabularMono.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppleTvColors.TextSecondary
                        ),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { onPlayEntry(entry) },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AppleTvColors.TextPrimary,
                                contentColor = AppleTvColors.Background
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .bounceClick(targetScale = 0.96f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isSaved) "Play" else "Stream",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Surface(
                            onClick = {
                                if (isSaved) onOpenDetails(entry) else onDownloadOrToggleEntry(entry)
                            },
                            shape = CircleShape,
                            color = AppleTvColors.GlassButtonBg,
                            border = BorderStroke(0.5.dp, AppleTvColors.FrostedBorder),
                            modifier = Modifier
                                .size(46.dp)
                                .bounceClick(targetScale = 0.94f)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = when {
                                        isSaved -> Icons.Rounded.Check
                                        isDownloading -> Icons.Rounded.Pause
                                        entry is SeriesFolder -> Icons.Rounded.Add
                                        else -> Icons.Rounded.Download
                                    },
                                    contentDescription = if (isSaved) "Downloaded" else "Download",
                                    tint = if (isSaved) AppleTvColors.Emerald else AppleTvColors.TextPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (entries.size > 1) {
            Row(
                modifier = Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(entries.size) { idx ->
                    val active = pagerState.currentPage == idx
                    Box(
                        modifier = Modifier
                            .size(if (active) 6.dp else 5.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) AppleTvColors.TextPrimary
                                else AppleTvColors.TextPrimary.copy(alpha = 0.35f)
                            )
                    )
                }
            }
        }
    }
}

@Composable
internal fun AppleTvSectionHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = title,
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold,
        color = AppleTvColors.TextPrimary,
        modifier = modifier.padding(horizontal = 16.dp)
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinueWatchingCard(
    item: ForwardedMediaItem,
    taskState: DownloadTaskState,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val parsed = remember(item.fileName) { MediaGroupingEngine.parseFilename(item.fileName) }
    val title = when (parsed) {
        is ParsedMediaKind.SeriesEpisode -> parsed.seriesTitle
        is ParsedMediaKind.Movie -> parsed.cleanTitle
    }
    val caption = when (parsed) {
        is ParsedMediaKind.SeriesEpisode -> "S${parsed.seasonNumber}, E${parsed.episodeNumber} • ${formatFileSize(item.fileSize)}"
        is ParsedMediaKind.Movie -> "Ready • ${formatFileSize(item.fileSize)}"
    }
    val palette = remember(title) { posterPaletteForTitle(title) }
    val artworkPath = remember(item) { MediaGroupingEngine.resolveArtworkPath(item) }
    val progress = if (taskState.status is DownloadStatus.Completed) 1f else taskState.progress

    Column(
        modifier = modifier
            .width(220.dp)
            .bounceClick(targetScale = 0.96f)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .width(220.dp)
                .height(124.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(AppleTvColors.CardSurface)
        ) {
            ArtworkBackdrop(
                artworkPath = artworkPath,
                fallbackColors = palette,
                contentDescription = title,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                        )
                    )
            )
            Surface(
                shape = CircleShape,
                color = AppleTvColors.FrostedGlass,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 10.dp, bottom = 12.dp)
                    .size(28.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = AppleTvColors.TextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                color = AppleTvColors.TextPrimary,
                trackColor = AppleTvColors.TextPrimary.copy(alpha = 0.30f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.dp)
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppleTvColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = caption,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = AppleTvColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ActiveDownloadLandscapeCard(
    item: ForwardedMediaItem,
    taskState: DownloadTaskState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cleanTitle = remember(item.fileName) {
        when (val parsed = MediaGroupingEngine.parseFilename(item.fileName)) {
            is ParsedMediaKind.SeriesEpisode -> "${parsed.seriesTitle} • S${parsed.seasonNumber}E${parsed.episodeNumber}"
            is ParsedMediaKind.Movie -> parsed.cleanTitle
        }
    }
    val palette = remember(cleanTitle) { posterPaletteForTitle(cleanTitle) }
    val artworkPath = remember(item) { MediaGroupingEngine.resolveArtworkPath(item) }

    Column(
        modifier = modifier
            .width(220.dp)
            .bounceClick(targetScale = 0.96f)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .width(220.dp)
                .height(124.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(AppleTvColors.CardSurface)
        ) {
            ArtworkBackdrop(
                artworkPath = artworkPath,
                fallbackColors = palette,
                contentDescription = cleanTitle,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                        )
                    )
            )
            ActivePosterSpeedBadge(
                taskState = taskState,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
            )
            LinearProgressIndicator(
                progress = { taskState.progress },
                color = AppleTvColors.TextPrimary,
                trackColor = AppleTvColors.TextPrimary.copy(alpha = 0.30f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.dp)
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = cleanTitle,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppleTvColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            ActiveDownloadSubCaption(totalBytes = item.fileSize, taskState = taskState)
        }
    }
}

@Composable
private fun ActiveDownloadSubCaption(
    totalBytes: Long,
    taskState: DownloadTaskState
) {
    val pct = (taskState.progress * 100f).toInt().coerceIn(0, 100)
    val label = when (val st = taskState.status) {
        is DownloadStatus.Paused -> "$pct% • Paused"
        is DownloadStatus.Reconnecting -> "$pct% • Reconnecting stream..."
        is DownloadStatus.SavingToFolder -> "Saving to folder..."
        is DownloadStatus.FloodWait -> {
            val sec = ((st.resumeAtEpochMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(1L)
            "$pct% • Rate limited (${sec}s)"
        }
        else -> {
            val eta = EtaFormatter.formatEta(totalBytes, taskState.downloadedBytes, taskState.speedBytesPerSec)
            "$pct% • $eta"
        }
    }
    Text(
        text = label,
        style = NyxTextStyles.TabularMono.copy(
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = AppleTvColors.TextSecondary
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun ActivePosterSpeedBadge(
    taskState: DownloadTaskState,
    modifier: Modifier = Modifier
) {
    val speedMb = taskState.speedBytesPerSec / (1024.0 * 1024.0)
    Surface(
        shape = RoundedCornerShape(50),
        color = AppleTvColors.FrostedGlass,
        border = BorderStroke(0.5.dp, AppleTvColors.FrostedBorder),
        modifier = modifier
    ) {
        Text(
            text = when (taskState.status) {
                is DownloadStatus.Paused -> "Paused"
                is DownloadStatus.Reconnecting -> "Reconnecting..."
                is DownloadStatus.SavingToFolder -> "Saving..."
                else -> String.format(Locale.US, "%.1f MB/s", speedMb)
            },
            style = NyxTextStyles.TabularMono.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppleTvColors.TextPrimary
            ),
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@Composable
internal fun AppleTvLandscapeCard(
    title: String,
    subtitle: String,
    badgeText: String?,
    artworkPath: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    progressFraction: Float? = null,
    isSaved: Boolean = false
) {
    val palette = remember(title) { posterPaletteForTitle(title) }

    Column(
        modifier = modifier
            .bounceClick(targetScale = 0.96f)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(AppleTvColors.CardSurface)
        ) {
            ArtworkBackdrop(
                artworkPath = artworkPath,
                fallbackColors = palette,
                contentDescription = title,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f))
                        )
                    )
            )
            if (!badgeText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = AppleTvColors.FrostedGlass,
                    border = BorderStroke(0.5.dp, AppleTvColors.FrostedBorder),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = badgeText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppleTvColors.TextPrimary,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
            if (isSaved) {
                Surface(
                    shape = CircleShape,
                    color = AppleTvColors.FrostedGlass,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(22.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Downloaded",
                            tint = AppleTvColors.Emerald,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
            if (progressFraction != null) {
                LinearProgressIndicator(
                    progress = { progressFraction },
                    color = AppleTvColors.TextPrimary,
                    trackColor = AppleTvColors.TextPrimary.copy(alpha = 0.30f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppleTvColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = NyxTextStyles.TabularMono.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = AppleTvColors.TextSecondary
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun AppleTvEmptyState(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = AppleTvColors.TextPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                fontSize = 14.sp,
                color = AppleTvColors.TextSecondary,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Button(
                    onClick = onAction,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AppleTvColors.TextPrimary,
                        contentColor = AppleTvColors.Background
                    ),
                    modifier = Modifier.bounceClick(targetScale = 0.96f)
                ) {
                    Text(actionLabel, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
