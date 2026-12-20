package com.nyxplayer.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Shadow
import com.nyxplayer.app.ui.theme.frostedBackdropBlur
import com.nyxplayer.app.ui.theme.frostedGlass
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import com.nyxplayer.app.download.ChunkDownloadManager
import com.nyxplayer.app.download.DownloadStatus
import com.nyxplayer.app.download.DownloadTaskState
import com.nyxplayer.app.download.EtaFormatter
import com.nyxplayer.app.media.GroupedMediaLibrary
import com.nyxplayer.app.media.MediaGroupingEngine
import com.nyxplayer.app.media.MediaLibraryEntry
import com.nyxplayer.app.media.MovieEntry
import com.nyxplayer.app.media.ParsedMediaKind
import com.nyxplayer.app.media.SeriesFolder
import com.nyxplayer.app.player.PlaybackProgress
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
    continueWatchingItems: List<Pair<ForwardedMediaItem, PlaybackProgress>>,
    connectionState: ConnectionState,
    allowedUserId: Long,
    showBatteryBanner: Boolean,
    onDismissBatteryBanner: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenBotSetup: () -> Unit,
    onOpenDetail: (MediaLibraryEntry, Int?) -> Unit,
    onPlayItem: (ForwardedMediaItem) -> Unit,
    onStartOrResumeDownload: (ForwardedMediaItem) -> Unit,
    onPauseDownload: (String) -> Unit,
    onEnqueueBatch: (List<ForwardedMediaItem>) -> Unit,
    bottomBarPadding: PaddingValues,
    modifier: Modifier = Modifier,
    isSelectionMode: Boolean = false,
    selectedEntryKeys: Set<String> = emptySet(),
    onToggleSelection: (String) -> Unit = {},
    onEnterSelection: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val heroEntries = remember(groupedLibrary.allEntries) {
        groupedLibrary.allEntries.take(5)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (groupedLibrary.allEntries.isEmpty()) {
            Column(modifier = Modifier.fillMaxSize()) {
                AppleTvWatchNowHeader(
                    connectionState = connectionState,
                    allowedUserId = allowedUserId,
                    onOpenSettings = onOpenSettings,
                    onOpenBotSetup = onOpenBotSetup
                )
                AppleTvEmptyState(
                    title = "No media",
                    subtitle = ""
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentPadding = PaddingValues(bottom = bottomBarPadding.calculateBottomPadding() + 24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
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
                                            .filter { ChunkDownloadManager.lookupTaskState(catalogDownloads, it)?.status !is DownloadStatus.Completed }
                                        if (remaining.isNotEmpty()) onEnqueueBatch(remaining)
                                    }
                                    is MovieEntry -> {
                                        val st = ChunkDownloadManager.lookupTaskState(catalogDownloads, entry.item)?.status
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
                            val cwRowState = rememberLazyListState()
                            val cwIsolation = rememberHorizontalScrollIsolation()
                            LazyRow(
                                state = cwRowState,
                                flingBehavior = rememberSnapFlingBehavior(lazyListState = cwRowState),
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.nestedScroll(cwIsolation)
                            ) {
                                items(
                                    items = continueWatchingItems,
                                    key = { "cw_${it.first.uniqueFileId.ifBlank { it.first.itemKey }}" },
                                    contentType = { "cw_card" }
                                ) { (item, progress) ->
                                    val openDetails = {
                                        val (entry, season) = MediaGroupingEngine.resolveEntryAndSeason(item, groupedLibrary)
                                        onOpenDetail(entry, season)
                                    }
                                    ContinueWatchingCard(
                                        item = item,
                                        progress = progress,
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
                            val adIsolation = rememberHorizontalScrollIsolation()
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.nestedScroll(adIsolation)
                            ) {
                                items(
                                    items = activeDownloadTasks,
                                    key = { "ad_${it.first.uniqueFileId.ifBlank { it.first.itemKey }}" },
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

                // Shelf 3: Recently Added TV Series (2:3 Portrait Posters)
                if (groupedLibrary.seriesFolders.isNotEmpty()) {
                    item(key = "shelf_tv_series", contentType = "shelf") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            AppleTvSectionHeader(title = "TV Series")
                            val tvRowState = rememberLazyListState()
                            val tvIsolation = rememberHorizontalScrollIsolation()
                            LazyRow(
                                state = tvRowState,
                                flingBehavior = rememberSnapFlingBehavior(lazyListState = tvRowState),
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.nestedScroll(tvIsolation)
                            ) {
                                items(
                                    items = groupedLibrary.seriesFolders,
                                    key = { "series_${it.seriesTitle}" },
                                    contentType = { "series_card" }
                                ) { folder ->
                                    val key = entryKey(folder)
                                    val selected = key in selectedEntryKeys
                                    AppleTvPortraitPosterCard(
                                        title = folder.seriesTitle,
                                        subtitle = "${folder.seasons.size}S • ${folder.totalEpisodes} Eps",
                                        badgeText = "SERIES",
                                        artworkPath = folder.posterPath,
                                        cacheKey = "series_${folder.seriesTitle}",
                                        isSelectionMode = isSelectionMode,
                                        isSelected = selected,
                                        onClick = {
                                            if (isSelectionMode) onToggleSelection(key)
                                            else onOpenDetail(folder, null)
                                        },
                                        onLongClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onEnterSelection(key)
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

                // Shelf 4: Recently Added Movies (2:3 Portrait Posters)
                if (groupedLibrary.movies.isNotEmpty()) {
                    item(key = "shelf_movies", contentType = "shelf") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            AppleTvSectionHeader(title = "Movies")
                            val moviesRowState = rememberLazyListState()
                            val moviesIsolation = rememberHorizontalScrollIsolation()
                            LazyRow(
                                state = moviesRowState,
                                flingBehavior = rememberSnapFlingBehavior(lazyListState = moviesRowState),
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.nestedScroll(moviesIsolation)
                            ) {
                                items(
                                    items = groupedLibrary.movies,
                                    key = { "movie_${it.item.uniqueFileId.ifBlank { it.item.itemKey }}" },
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
                                    val progress = ChunkDownloadManager.lookupTaskState(catalogDownloads, movie.item)
                                        ?.takeIf { it.status is DownloadStatus.Downloading || it.status is DownloadStatus.Paused }
                                        ?.progress
                                    val key = entryKey(movie)
                                    val selected = key in selectedEntryKeys
                                    AppleTvPortraitPosterCard(
                                        title = movie.cleanTitle,
                                        subtitle = subtitle,
                                        badgeText = badge,
                                        artworkPath = MediaGroupingEngine.resolveArtworkPath(movie.item),
                                        cacheKey = movie.item.uniqueFileId.ifBlank { movie.item.itemKey },
                                        progressFraction = progress,
                                        isSaved = ChunkDownloadManager.lookupTaskState(catalogDownloads, movie.item)?.status is DownloadStatus.Completed,
                                        isSelectionMode = isSelectionMode,
                                        isSelected = selected,
                                        onClick = {
                                            if (isSelectionMode) onToggleSelection(key)
                                            else onOpenDetail(movie, null)
                                        },
                                        onLongClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onEnterSelection(key)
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
            }

            // Minimal Frosted-Glass Top Header Overlay
            AppleTvWatchNowHeader(
                connectionState = connectionState,
                allowedUserId = allowedUserId,
                onOpenSettings = onOpenSettings,
                onOpenBotSetup = onOpenBotSetup
            )
        }
    }
}

@Composable
private fun AppleTvWatchNowHeader(
    connectionState: ConnectionState,
    allowedUserId: Long,
    onOpenSettings: () -> Unit,
    onOpenBotSetup: () -> Unit
) {
    var profileMenuExpanded by remember { mutableStateOf(false) }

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
        Text(
            text = "Home",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = AppleTvColors.TextPrimary,
            style = androidx.compose.ui.text.TextStyle(
                shadow = Shadow(
                    color = Color.Black.copy(alpha = 0.55f),
                    blurRadius = 10f
                )
            ),
            modifier = Modifier.align(Alignment.Center)
        )

        Box(modifier = Modifier.align(Alignment.CenterEnd)) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .frostedGlass(CircleShape)
                    .clickable { profileMenuExpanded = true }
                    .bounceClick(targetScale = 0.92f),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Person,
                        contentDescription = "Profile & Settings",
                        tint = AppleTvColors.TextPrimary,
                        modifier = Modifier.size(19.dp)
                    )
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

                // Apple TV Frosted-Glass Popover Menu
                if (profileMenuExpanded) {
                    val density = LocalDensity.current
                    val popupOffsetY = remember(density) { with(density) { 46.dp.roundToPx() } }
                    Popup(
                        alignment = Alignment.TopEnd,
                        offset = IntOffset(0, popupOffsetY),
                        onDismissRequest = { profileMenuExpanded = false }
                    ) {
                        Box(
                            modifier = Modifier
                                .width(232.dp)
                                .frostedGlass(
                                    shape = RoundedCornerShape(18.dp),
                                    tintAlpha = 0.62f
                                )
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                // Row 1: User Avatar + Bot/User Name + Green Active Dot
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Person,
                                            contentDescription = null,
                                            tint = AppleTvColors.TextPrimary,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (allowedUserId > 0L) "NyxUser • ID Locked" else "NyxUser • Unlocked",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = AppleTvColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = when (connectionState) {
                                                is ConnectionState.Connected -> "Telegram Bot Active"
                                                is ConnectionState.Connecting -> "Connecting..."
                                                is ConnectionState.Error -> "Connection Error"
                                                is ConnectionState.NoCredentials -> "Setup Required"
                                            },
                                            fontSize = 11.sp,
                                            color = AppleTvColors.TextSecondary,
                                            maxLines = 1
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                }

                                HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.12f))

                                // Row 2: Bot & User ID Lock
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            profileMenuExpanded = false
                                            onOpenBotSetup()
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        tint = AppleTvColors.TextPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Bot & User ID Lock",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = AppleTvColors.TextPrimary
                                    )
                                }

                                HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.12f))

                                // Row 3: App & Storage Settings
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            profileMenuExpanded = false
                                            onOpenSettings()
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Settings,
                                        contentDescription = null,
                                        tint = AppleTvColors.TextPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "App & Storage Settings",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = AppleTvColors.TextPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

@Composable
private fun rememberHorizontalScrollIsolation(): NestedScrollConnection = remember {
    object : NestedScrollConnection {
        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource
        ): Offset = Offset(x = available.x, y = 0f)

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
            Velocity(x = available.x, y = 0f)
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
    val configuration = LocalConfiguration.current
    val heroHeight = (configuration.screenHeightDp.dp * 0.62f).coerceIn(420.dp, 580.dp)
    val heroTitleSize = if (configuration.screenWidthDp < 360) 24.sp else 30.sp

    androidx.compose.runtime.LaunchedEffect(entries.size) {
        if (entries.size <= 1) return@LaunchedEffect
        while (isActive) {
            snapshotFlow { pagerState.isScrollInProgress }.first { !it }
            kotlinx.coroutines.delay(3_800L)
            if (!pagerState.isScrollInProgress) {
                val nextPage = (pagerState.currentPage + 1) % entries.size
                try {
                    pagerState.animateScrollToPage(
                        page = nextPage,
                        animationSpec = androidx.compose.animation.core.tween(
                            durationMillis = 800,
                            easing = androidx.compose.animation.core.FastOutSlowInEasing
                        )
                    )
                } catch (_: CancellationException) {
                    coroutineContext.ensureActive()
                }
            }
        }
    }

    val heroScrollIsolation = rememberHorizontalScrollIsolation()
    val parallaxPx = with(LocalDensity.current) { 16.dp.toPx() }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight)
                .clipToBounds()
        ) {
            // Stacked Cross-Dissolve + Feather-Edge Layered Hero Stage (eliminates vertical seam)
            if (entries.isNotEmpty()) {
                val currentIdx = pagerState.currentPage.coerceIn(0, entries.lastIndex)
                val offset = pagerState.currentPageOffsetFraction
                val absOffset = kotlin.math.abs(offset).coerceIn(0f, 1f)
                val adjacentIdx = when {
                    offset > 0.001f -> (currentIdx + 1).coerceAtMost(entries.lastIndex)
                    offset < -0.001f -> (currentIdx - 1).coerceAtLeast(0)
                    else -> currentIdx
                }

                if (adjacentIdx != currentIdx) {
                    val incoming = entries[adjacentIdx]
                    val inTitle = when (incoming) {
                        is MovieEntry -> incoming.cleanTitle
                        is SeriesFolder -> incoming.seriesTitle
                    }
                    val inArtwork = when (incoming) {
                        is MovieEntry -> incoming.item.backdropUrl?.takeIf(String::isNotBlank)
                            ?: MediaGroupingEngine.resolveArtworkPath(incoming.item)
                        is SeriesFolder -> incoming.backdropUrl?.takeIf(String::isNotBlank)
                            ?: incoming.posterPath
                    }
                    val inCacheKey = when (incoming) {
                        is MovieEntry -> incoming.item.uniqueFileId.ifBlank { incoming.item.itemKey }
                        is SeriesFolder -> "series_${incoming.seriesTitle}"
                    }
                    val inShift = (if (offset > 0f) 1f - absOffset else -(1f - absOffset)) * parallaxPx
                    ArtworkBackdrop(
                        artworkPath = inArtwork,
                        fallbackColors = posterPaletteForTitle(inTitle),
                        contentDescription = inTitle,
                        cacheKey = inCacheKey,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = absOffset
                                val scale = 1.04f - (0.04f * absOffset)
                                scaleX = scale
                                scaleY = scale
                                translationX = inShift
                            }
                    )
                }

                val outgoing = entries[currentIdx]
                val outTitle = when (outgoing) {
                    is MovieEntry -> outgoing.cleanTitle
                    is SeriesFolder -> outgoing.seriesTitle
                }
                val outArtwork = when (outgoing) {
                    is MovieEntry -> outgoing.item.backdropUrl?.takeIf(String::isNotBlank)
                        ?: MediaGroupingEngine.resolveArtworkPath(outgoing.item)
                    is SeriesFolder -> outgoing.backdropUrl?.takeIf(String::isNotBlank)
                        ?: outgoing.posterPath
                }
                val outCacheKey = when (outgoing) {
                    is MovieEntry -> outgoing.item.uniqueFileId.ifBlank { outgoing.item.itemKey }
                    is SeriesFolder -> "series_${outgoing.seriesTitle}"
                }
                ArtworkBackdrop(
                    artworkPath = outArtwork,
                    fallbackColors = posterPaletteForTitle(outTitle),
                    contentDescription = outTitle,
                    cacheKey = outCacheKey,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = if (adjacentIdx != currentIdx) 1f - absOffset else 1f
                            val scale = if (adjacentIdx != currentIdx) 1f + (0.04f * absOffset) else 1f
                            scaleX = scale
                            scaleY = scale
                            translationX = if (adjacentIdx != currentIdx) -offset * parallaxPx else 0f
                        }
                )

                // Soft left/right 8% edge vignette masks
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                0.0f to Color.Black.copy(alpha = 0.35f),
                                0.08f to Color.Transparent,
                                0.92f to Color.Transparent,
                                1.0f to Color.Black.copy(alpha = 0.35f)
                            )
                        )
                )
                // Deep top/bottom OLED scrim fading seamlessly into pure #000000
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Black.copy(alpha = 0.22f),
                                0.35f to Color.Transparent,
                                0.72f to Color.Black.copy(alpha = 0.90f),
                                0.90f to Color.Black,
                                1.0f to Color.Black
                            )
                        )
                )
            }

            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(heroScrollIsolation)
            ) { page ->
                val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                val pageAbsOffset = kotlin.math.abs(pageOffset).coerceIn(0f, 1f)
                val entry = entries[page]
                val title = when (entry) {
                    is MovieEntry -> entry.cleanTitle
                    is SeriesFolder -> entry.seriesTitle
                }
                val techTags = remember(entry) {
                    when (entry) {
                        is MovieEntry -> EtaFormatter.extractTechnicalTags(entry.item.fileName)
                        is SeriesFolder -> entry.seasons.firstOrNull()?.episodes?.firstOrNull()?.item?.let {
                            EtaFormatter.extractTechnicalTags(it.fileName)
                        } ?: emptyList()
                    }
                }
                val metadataLine = remember(entry, techTags) {
                    when (entry) {
                        is MovieEntry -> {
                            (listOf("Movie") + techTags.take(2)).joinToString(" • ")
                        }
                        is SeriesFolder -> {
                            val tags = listOf("TV Show") + techTags.take(2)
                            tags.joinToString(" • ")
                        }
                    }
                }
                val statusSubLine = remember(entry, page) {
                    when (entry) {
                        is MovieEntry -> "#${page + 1} in Your Library • ${formatFileSize(entry.item.fileSize)}"
                        is SeriesFolder -> "#${page + 1} in Your Library • ${entry.seasons.size} Seasons • ${entry.totalEpisodes} Eps"
                    }
                }
                val clearLogoUrl = remember(entry) {
                    when (entry) {
                        is MovieEntry -> entry.item.clearLogoUrl?.takeIf(String::isNotBlank)
                        is SeriesFolder -> entry.clearLogoUrl?.takeIf(String::isNotBlank)
                    }
                }
                val cacheKey = remember(entry) {
                    when (entry) {
                        is MovieEntry -> entry.item.uniqueFileId.ifBlank { entry.item.itemKey }
                        is SeriesFolder -> "series_${entry.seriesTitle}"
                    }
                }

                val isSaved = when (entry) {
                    is MovieEntry -> ChunkDownloadManager.lookupTaskState(downloads, entry.item)?.status is DownloadStatus.Completed
                    is SeriesFolder -> {
                        val eps = entry.seasons.flatMap { it.episodes }.map { it.item }
                        eps.isNotEmpty() && eps.all { ChunkDownloadManager.lookupTaskState(downloads, it)?.status is DownloadStatus.Completed }
                    }
                }
                val isDownloading = when (entry) {
                    is MovieEntry -> {
                        val st = ChunkDownloadManager.lookupTaskState(downloads, entry.item)?.status
                        st is DownloadStatus.Downloading || st is DownloadStatus.Reconnecting || st is DownloadStatus.FloodWait
                    }
                    is SeriesFolder -> {
                        entry.seasons.flatMap { it.episodes }.any {
                            val st = ChunkDownloadManager.lookupTaskState(downloads, it.item)?.status
                            st is DownloadStatus.Downloading || st is DownloadStatus.Reconnecting
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = (1f - (pageAbsOffset * 1.15f)).coerceIn(0f, 1f)
                        }
                        .clickable { onOpenDetails(entry) }
                ) {

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Centered "New" translucent glass pill badge
                    Box(
                        modifier = Modifier
                            .frostedGlass(CircleShape)
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "New",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppleTvColors.TextPrimary
                        )
                    }

                    // ClearLogo overlay (with bold typography fallback)
                    ClearLogoOrTitle(
                        title = title.uppercase(Locale.US),
                        clearLogoUrl = clearLogoUrl,
                        cacheKey = cacheKey,
                        fontSize = heroTitleSize,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.5.sp,
                        maxLogoHeight = 76.dp
                    )

                    // Centered metadata line: tv+ badge + Movie / TV Show • 1080p • HEVC
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.White.copy(alpha = 0.16f))
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "tv+",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = AppleTvColors.TextPrimary
                            )
                        }
                        Text(
                            text = metadataLine,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppleTvColors.MetadataLight,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text(
                        text = statusSubLine,
                        style = NyxTextStyles.TabularMono.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppleTvColors.TextSecondary
                        ),
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )

                    Spacer(Modifier.height(2.dp))

                    // Hero Action Row: Wide crisp white Play pill (170.dp x 46.dp) + 46.dp circular Liquid Glass button
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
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
                                .width(170.dp)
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
                                text = "Play",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .frostedGlass(CircleShape)
                                .clickable {
                                    if (isSaved) onOpenDetails(entry) else onDownloadOrToggleEntry(entry)
                                }
                                .bounceClick(targetScale = 0.94f),
                            contentAlignment = Alignment.Center
                        ) {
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

            // Solid pure-black bottom seal preventing any scaled hero pixel from leaking below
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .background(Color.Black)
                    .align(Alignment.BottomCenter)
            )

            // Apple TV Page Indicator Dots embedded inside the seamless bottom black gradient zone
            if (entries.size > 1) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(top = 6.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(entries.size) { idx ->
                        val active = pagerState.currentPage == idx
                        val dotWidth by animateDpAsState(
                            targetValue = if (active) 18.dp else 5.dp,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "heroDotWidth"
                        )
                        Box(
                            modifier = Modifier
                                .width(dotWidth)
                                .height(5.dp)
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
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AppleTvPortraitPosterCard(
    title: String,
    subtitle: String,
    badgeText: String?,
    artworkPath: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cacheKey: String? = null,
    progressFraction: Float? = null,
    isSaved: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    fillWidth: Boolean = false
) {
    val palette = remember(title) { posterPaletteForTitle(title) }
    val screenWidthDp = LocalConfiguration.current.screenWidthDp.dp
    val cardWidth = ((screenWidthDp - 40.dp) / 2.6f).coerceIn(112.dp, 150.dp)
    val selScale by animateFloatAsState(
        targetValue = if (isSelected) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
        label = "portraitSelScale"
    )
    Column(
        modifier = (if (fillWidth) modifier.fillMaxWidth() else modifier.width(cardWidth))
            .graphicsLayer {
                scaleX = selScale
                scaleY = selScale
            }
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .bounceClick(targetScale = 0.96f),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(16.dp))
                .background(AppleTvColors.CardSurface)
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
        ) {
            ArtworkBackdrop(
                artworkPath = artworkPath,
                fallbackColors = palette,
                contentDescription = title,
                cacheKey = cacheKey ?: title,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.20f),
                                Color.Black.copy(alpha = 0.82f)
                            )
                        )
                    )
            )
            if (badgeText != null) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.62f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = badgeText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppleTvColors.TextPrimary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            if (isSelectionMode) {
                AppleTvSelectionBadge(
                    isSelected = isSelected,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                )
            } else if (isSaved) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(AppleTvColors.Emerald),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Saved",
                        tint = AppleTvColors.Background,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppleTvColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = AppleTvColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (progressFraction != null) {
                LinearProgressIndicator(
                    progress = { progressFraction.coerceIn(0f, 1f) },
                    color = AppleTvColors.TextPrimary,
                    trackColor = Color.White.copy(alpha = 0.25f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                )
            }
        }
    }
}

@Composable
internal fun AppleTvSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = AppleTvColors.TextPrimary
        )
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppleTvColors.TextSecondary,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinueWatchingCard(
    item: ForwardedMediaItem,
    progress: PlaybackProgress,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val parsed = remember(item.fileName) { MediaGroupingEngine.parseFilename(item.fileName) }
    val title = when (parsed) {
        is ParsedMediaKind.SeriesEpisode -> parsed.seriesTitle
        is ParsedMediaKind.Movie -> parsed.cleanTitle
    }
    val remainingMin = (progress.remainingMs / 60_000L).coerceAtLeast(1L)
    val remainingLabel = if (progress.durationMs > 0L) {
        "${remainingMin}m left"
    } else {
        "Resume ${formatDurationMs(progress.positionMs)}"
    }
    val caption = when (parsed) {
        is ParsedMediaKind.SeriesEpisode -> "S${parsed.seasonNumber}, E${parsed.episodeNumber} • $remainingLabel"
        is ParsedMediaKind.Movie -> remainingLabel
    }
    val palette = remember(title) { posterPaletteForTitle(title) }
    val artworkPath = remember(item) { MediaGroupingEngine.resolveArtworkPath(item) }
    val watchedFraction = progress.watchedFraction.coerceIn(0.02f, 1f)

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
                cacheKey = title,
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
                progress = { watchedFraction },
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
                cacheKey = item.uniqueFileId.ifBlank { item.itemKey },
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
            androidx.compose.runtime.key(item.itemKey) {
                FluidDownloadProgressBar(
                    progress = taskState.progress,
                    color = AppleTvColors.TextPrimary,
                    trackColor = AppleTvColors.TextPrimary.copy(alpha = 0.30f),
                    shape = RoundedCornerShape(0.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                )
            }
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
internal fun ClearLogoOrTitle(
    title: String,
    clearLogoUrl: String?,
    cacheKey: String,
    fontSize: androidx.compose.ui.unit.TextUnit,
    fontWeight: FontWeight = FontWeight.Bold,
    letterSpacing: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    maxLogoHeight: androidx.compose.ui.unit.Dp = 72.dp
) {
    val context = LocalContext.current
    var logoFailed by remember(clearLogoUrl) { mutableStateOf(false) }

    if (!clearLogoUrl.isNullOrBlank() && !logoFailed) {
        coil.compose.AsyncImage(
            model = coil.request.ImageRequest.Builder(context)
                .data(clearLogoUrl)
                .memoryCacheKey("logo_$cacheKey")
                .diskCacheKey("logo_$cacheKey")
                .placeholderMemoryCacheKey("logo_$cacheKey")
                .crossfade(0)
                .build(),
            contentDescription = title,
            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            onError = { logoFailed = true },
            modifier = Modifier
                .fillMaxWidth(0.74f)
                .heightIn(max = maxLogoHeight)
        )
    } else {
        Text(
            text = title,
            fontSize = fontSize,
            fontWeight = fontWeight,
            letterSpacing = letterSpacing,
            color = AppleTvColors.TextPrimary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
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
                else -> if (!taskState.statusLabel.isNullOrBlank()) {
                    taskState.statusLabel
                } else {
                    String.format(Locale.US, "%.1f MB/s", speedMb)
                }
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AppleTvLandscapeCard(
    title: String,
    subtitle: String,
    badgeText: String?,
    artworkPath: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cacheKey: String? = null,
    progressFraction: Float? = null,
    isSaved: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false
) {
    val palette = remember(title) { posterPaletteForTitle(title) }
    val selScale by animateFloatAsState(
        targetValue = if (isSelected) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
        label = "landscapeSelScale"
    )

    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = selScale
                scaleY = selScale
            }
            .bounceClick(targetScale = 0.96f)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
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
                cacheKey = cacheKey ?: title,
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
            if (isSelectionMode) {
                AppleTvSelectionBadge(
                    isSelected = isSelected,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                )
            } else if (isSaved) {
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
    subtitle: String = "",
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "No media",
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White.copy(alpha = 0.55f),
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun AppleTvSelectionBadge(
    isSelected: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(
                if (isSelected) AppleTvColors.TextPrimary else Color.Black.copy(alpha = 0.55f),
                CircleShape
            )
            .border(
                width = 1.5.dp,
                color = AppleTvColors.TextPrimary,
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (isSelected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Selected",
                tint = AppleTvColors.Background,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}
