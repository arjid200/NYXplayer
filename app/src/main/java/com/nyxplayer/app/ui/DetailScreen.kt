package com.nyxplayer.app.ui

import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import com.nyxplayer.app.ui.theme.frostedBackdropBlur
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp as lerpFloat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyxplayer.app.download.ChunkDownloadManager
import com.nyxplayer.app.download.DownloadStatus
import com.nyxplayer.app.download.DownloadTaskState
import com.nyxplayer.app.download.EtaFormatter
import com.nyxplayer.app.media.EpisodeItem
import com.nyxplayer.app.media.MediaGroupingEngine
import com.nyxplayer.app.media.MediaLibraryEntry
import com.nyxplayer.app.media.MovieEntry
import com.nyxplayer.app.media.SeriesFolder
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.ui.theme.AppleTvColors
import com.nyxplayer.app.ui.theme.NyxTextStyles
import com.nyxplayer.app.ui.theme.frostedGlass
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    entry: MediaLibraryEntry,
    folderLabel: String,
    allowedUserId: Long,
    downloads: Map<String, DownloadTaskState>,
    initialSeasonNumber: Int? = null,
    onBack: () -> Unit,
    onStartOrResumeDownload: (ForwardedMediaItem) -> Unit,
    onPauseDownload: (String) -> Unit,
    onCancelDownload: (String) -> Unit = {},
    onEnqueueBatch: (List<ForwardedMediaItem>) -> Unit,
    onPauseQueue: () -> Unit,
    onCancelQueue: () -> Unit,
    onRefreshSeriesMetadata: (List<ForwardedMediaItem>) -> Unit = {},
    onRemoveCatalogItems: (List<ForwardedMediaItem>, Boolean) -> Unit = { _, _ -> },
    onRenameLocalFile: (Uri, String) -> Unit,
    onDeleteLocalFile: (Uri, String, ForwardedMediaItem?) -> Unit,
    onRescanFolder: () -> Unit,
    onPlayMedia: (ForwardedMediaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    var menuExpanded by remember { mutableStateOf(false) }
    var pendingDeleteRequest by remember { mutableStateOf<Pair<String, List<ForwardedMediaItem>>?>(null) }

    var dismissDragOffsetY by remember { mutableFloatStateOf(0f) }
    val animatedDismissY by animateFloatAsState(
        targetValue = dismissDragOffsetY,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
        label = "detailSwipeDownDismiss"
    )

    val seriesEntry = entry as? SeriesFolder
    val initialSeasonIdx = remember(seriesEntry?.seriesTitle, initialSeasonNumber) {
        if (seriesEntry == null || initialSeasonNumber == null) 0
        else seriesEntry.seasons.indexOfFirst { it.seasonNumber == initialSeasonNumber }.coerceAtLeast(0)
    }
    var selectedSeasonIndex by remember(seriesEntry?.seriesTitle, initialSeasonNumber) {
        mutableIntStateOf(initialSeasonIdx)
    }
    val activeSeriesSeason = seriesEntry?.seasons?.getOrNull(
        selectedSeasonIndex.coerceIn(0, (seriesEntry.seasons.size - 1).coerceAtLeast(0))
    )

    val preWarmContext = androidx.compose.ui.platform.LocalContext.current
    val preWarmItem = remember(entry, activeSeriesSeason) {
        when (entry) {
            is MovieEntry -> entry.item
            is SeriesFolder -> activeSeriesSeason?.episodes?.firstOrNull()?.item
        }
    }
    val preWarmTaskState = preWarmItem?.let { ChunkDownloadManager.lookupTaskState(downloads, it) }
    val isPreWarmCompleted = preWarmTaskState?.status is DownloadStatus.Completed ||
        !preWarmItem?.localSavedUri.isNullOrBlank()
    var isLaunchingPlayback by remember(preWarmItem?.itemKey) { mutableStateOf(false) }
    DisposableEffect(preWarmItem?.itemKey, isPreWarmCompleted) {
        val tdlib = (preWarmContext.applicationContext as? com.nyxplayer.app.NyxApplication)?.tdlibManager
        var preWarmedFid = 0
        val job = if (preWarmItem != null && tdlib != null && !isPreWarmCompleted) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                preWarmedFid = tdlib.preWarmStream(preWarmItem) ?: 0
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
    val remainingInActiveSeason = activeSeriesSeason?.episodes
        ?.map { it.item }
        ?.filter { ChunkDownloadManager.lookupTaskState(downloads, it)?.status !is DownloadStatus.Completed }
        ?: emptyList()
    val anySeriesActive = seriesEntry?.seasons
        ?.flatMap { it.episodes }
        ?.any {
            val st = ChunkDownloadManager.lookupTaskState(downloads, it.item)?.status
            st is DownloadStatus.Downloading || st is DownloadStatus.Queued || st is DownloadStatus.Reconnecting
        } == true

    val primaryItem: ForwardedMediaItem? = when (entry) {
        is MovieEntry -> entry.item
        is SeriesFolder -> entry.seasons.firstOrNull()?.episodes?.firstOrNull()?.item
    }
    val primaryStatus = primaryItem?.let { ChunkDownloadManager.lookupTaskState(downloads, it)?.status }
    val savedUri = remember(primaryStatus) {
        val loc = (primaryStatus as? DownloadStatus.Completed)?.savedLocation
        if (loc != null && (loc.startsWith("content://") || loc.startsWith("file://"))) {
            Uri.parse(loc)
        } else {
            null
        }
    }

    val thresholdPx = with(density) { 110.dp.toPx() }
    val nestedDismissConnection = remember(scrollState, thresholdPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && scrollState.value == 0) {
                    if (available.y > 0f) {
                        dismissDragOffsetY = (dismissDragOffsetY + available.y).coerceAtLeast(0f)
                        return Offset(0f, available.y)
                    } else if (dismissDragOffsetY > 0f) {
                        val consumedY = available.y.coerceAtLeast(-dismissDragOffsetY)
                        dismissDragOffsetY = (dismissDragOffsetY + consumedY).coerceAtLeast(0f)
                        return Offset(0f, consumedY)
                    }
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (dismissDragOffsetY > 0f) {
                    val shouldDismiss = dismissDragOffsetY >= thresholdPx || available.y > 1_200f
                    dismissDragOffsetY = 0f
                    if (shouldDismiss) onBack()
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    val dragProgress = (animatedDismissY / 360f).coerceIn(0f, 1f)
    val backdropProgress = (animatedDismissY / 900f).coerceIn(0f, 1f)
    val cardCornerRadius = lerp(0.dp, 32.dp, (dragProgress * 1.4f).coerceIn(0f, 1f))
    val cardShape = RoundedCornerShape(cardCornerRadius)
    val shadowElevationPx = with(LocalDensity.current) { 24.dp.toPx() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = lerpFloat(0.92f, 0.25f, backdropProgress)))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = animatedDismissY
                    val scale = 1f - (animatedDismissY / 600f).coerceIn(0f, 0.14f)
                    scaleX = scale
                    scaleY = scale
                    shape = cardShape
                    clip = true
                    shadowElevation = if (dragProgress > 0.01f) shadowElevationPx else 0f
                }
                .background(AppleTvColors.Background)
                .then(
                    if (dragProgress > 0.01f) {
                        Modifier.border(
                            width = 1.dp,
                            color = Color.White.copy(alpha = 0.16f * dragProgress),
                            shape = cardShape
                        )
                    } else {
                        Modifier
                    }
                )
                .nestedScroll(nestedDismissConnection)
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .navigationBarsPadding()
        ) {
            when (entry) {
                is MovieEntry -> {
                    val item = entry.item
                    val taskState = ChunkDownloadManager.lookupTaskState(downloads, item)
                    val status = taskState?.status ?: DownloadStatus.Idle
                    val tags = remember(item.fileName, item.fileSize) {
                        EtaFormatter.extractTechnicalTags(item.fileName) + formatFileSize(item.fileSize)
                    }

                    AppleTvDetailBackdrop(
                        title = entry.cleanTitle,
                        metadataLine = tags.joinToString(" • "),
                        artworkPath = item.backdropUrl?.takeIf(String::isNotBlank)
                            ?: MediaGroupingEngine.resolveArtworkPath(item),
                        clearLogoUrl = item.clearLogoUrl,
                        cacheKey = item.uniqueFileId.ifBlank { item.itemKey }
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = {
                                isLaunchingPlayback = true
                                onPlayMedia(item)
                            },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AppleTvColors.TextPrimary,
                                contentColor = AppleTvColors.Background
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .bounceClick(targetScale = 0.97f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (status is DownloadStatus.Completed) "Play" else "Stream",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        AppleTvDownloadActionPill(
                            item = item,
                            taskState = taskState,
                            onStartOrResume = { onStartOrResumeDownload(item) },
                            onPause = { onPauseDownload(item.itemKey) },
                            onCancel = { onCancelDownload(item.itemKey) }
                        )

                        if (status is DownloadStatus.Error) {
                            Text(
                                text = status.message,
                                fontSize = 12.sp,
                                color = AppleTvColors.ErrorRed,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        AppleTvInformationSection(
                            item = item,
                            folderLabel = folderLabel,
                            allowedUserId = allowedUserId
                        )
                    }
                }

                is SeriesFolder -> {
                    var seasonDropdownExpanded by remember { mutableStateOf(false) }

                    val selectedSeason = entry.seasons.getOrNull(
                        selectedSeasonIndex.coerceIn(0, (entry.seasons.size - 1).coerceAtLeast(0))
                    )
                    val firstEp = selectedSeason?.episodes?.firstOrNull()?.item ?: primaryItem
                    val seasonPoster = selectedSeason?.episodes?.firstNotNullOfOrNull {
                        it.item.seasonPosterUrl?.takeIf(String::isNotBlank)
                    }
                    val heroArtwork = seasonPoster
                        ?: entry.backdropUrl?.takeIf(String::isNotBlank)
                        ?: entry.posterPath
                    val heroCacheKey = if (seasonPoster != null) {
                        "series_${entry.seriesTitle}_s${selectedSeason?.seasonNumber ?: 0}_${seasonPoster.hashCode()}"
                    } else {
                        "series_${entry.seriesTitle}"
                    }

                    AppleTvDetailBackdrop(
                        title = entry.seriesTitle,
                        metadataLine = "TV Series • ${entry.seasons.size} Seasons • ${entry.totalEpisodes} Episodes • ${formatFileSize(entry.totalSizeBytes)}",
                        artworkPath = heroArtwork,
                        clearLogoUrl = entry.clearLogoUrl,
                        cacheKey = heroCacheKey
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (firstEp != null) {
                            Button(
                                onClick = {
                                    isLaunchingPlayback = true
                                    onPlayMedia(firstEp)
                                },
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AppleTvColors.TextPrimary,
                                    contentColor = AppleTvColors.Background
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .bounceClick(targetScale = 0.97f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Play S${selectedSeason?.seasonNumber ?: 1}, E1",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        // Season Selector Dropdown + Download Season / All
                        if (selectedSeason != null) {
                            val remainingInSeason = selectedSeason.episodes
                                .map { it.item }
                                .filter { ChunkDownloadManager.lookupTaskState(downloads, it)?.status !is DownloadStatus.Completed }

                            val activeInSeries = entry.seasons.flatMap { it.episodes }.map { it.item }.filter { ep ->
                                val st = ChunkDownloadManager.lookupTaskState(downloads, ep)?.status
                                st is DownloadStatus.Downloading || st is DownloadStatus.Reconnecting || st is DownloadStatus.Queued
                            }

                            if (activeInSeries.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = AppleTvColors.CardSurface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Queue: ${activeInSeries.size} remaining",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = AppleTvColors.TextPrimary
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            Text(
                                                text = "Pause",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = AppleTvColors.TextSecondary,
                                                modifier = Modifier.clickable(onClick = onPauseQueue)
                                            )
                                            Text(
                                                text = "Cancel",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = AppleTvColors.ErrorRed,
                                                modifier = Modifier.clickable(onClick = onCancelQueue)
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box {
                                    Surface(
                                        onClick = { seasonDropdownExpanded = true },
                                        shape = RoundedCornerShape(50),
                                        color = AppleTvColors.CardSurface,
                                        border = BorderStroke(0.5.dp, AppleTvColors.FrostedBorder)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = "Season ${selectedSeason.seasonNumber}",
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = AppleTvColors.TextPrimary
                                            )
                                            Icon(
                                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                                contentDescription = "Select Season",
                                                tint = AppleTvColors.TextPrimary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    DropdownMenu(
                                        expanded = seasonDropdownExpanded,
                                        onDismissRequest = { seasonDropdownExpanded = false },
                                        containerColor = AppleTvColors.CardSurface
                                    ) {
                                        entry.seasons.forEachIndexed { idx, season ->
                                            val isSelectedSeason = idx == selectedSeasonIndex
                                            DropdownMenuItem(
                                                text = {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = "Season ${season.seasonNumber} (${season.episodes.size} Eps)",
                                                            color = if (isSelectedSeason) {
                                                                AppleTvColors.TextPrimary
                                                            } else {
                                                                AppleTvColors.TextSecondary
                                                            },
                                                            fontWeight = if (isSelectedSeason) FontWeight.Bold else FontWeight.Normal
                                                        )
                                                        if (isSelectedSeason) {
                                                            Spacer(Modifier.width(12.dp))
                                                            Icon(
                                                                imageVector = Icons.Rounded.Check,
                                                                contentDescription = "Selected",
                                                                tint = AppleTvColors.TextPrimary,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                        }
                                                    }
                                                },
                                                onClick = {
                                                    selectedSeasonIndex = idx
                                                    seasonDropdownExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }

                                if (remainingInSeason.isEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = AppleTvColors.CardSurface,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(40.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = AppleTvColors.Emerald,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Season Downloaded",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = AppleTvColors.Emerald
                                            )
                                        }
                                    }
                                } else {
                                    Surface(
                                        onClick = { onEnqueueBatch(remainingInSeason) },
                                        shape = RoundedCornerShape(50),
                                        color = AppleTvColors.GlassButtonBg,
                                        border = BorderStroke(0.5.dp, AppleTvColors.FrostedBorder),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(40.dp)
                                            .bounceClick(targetScale = 0.96f)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Download,
                                                contentDescription = null,
                                                tint = AppleTvColors.TextPrimary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Download Season (${remainingInSeason.size})",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = AppleTvColors.TextPrimary,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            selectedSeason.episodes.forEach { ep ->
                                AppleTvEpisodeRow(
                                    episode = ep,
                                    taskState = ChunkDownloadManager.lookupTaskState(downloads, ep.item),
                                    onPlay = {
                                        isLaunchingPlayback = true
                                        onPlayMedia(ep.item)
                                    },
                                    onStartOrResume = { onStartOrResumeDownload(ep.item) },
                                    onPause = { onPauseDownload(ep.item.itemKey) },
                                    onDeleteClick = {
                                        pendingDeleteRequest =
                                            "Delete S${selectedSeason.seasonNumber} E${ep.episodeNumber}?" to listOf(ep.item)
                                    }
                                )
                            }
                        }

                        if (firstEp != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            AppleTvInformationSection(
                                item = firstEp,
                                folderLabel = folderLabel,
                                allowedUserId = allowedUserId
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(36.dp))
        }

        // Top Drag Indicator Pill + Top-Left Back Button + Top-Right ... Menu
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .pointerInput(thresholdPx) {
                    detectVerticalDragGestures(
                        onVerticalDrag = { _, dragAmount ->
                            if (dragAmount > 0f || dismissDragOffsetY > 0f) {
                                dismissDragOffsetY = (dismissDragOffsetY + dragAmount).coerceAtLeast(0f)
                            }
                        },
                        onDragEnd = {
                            if (dismissDragOffsetY >= thresholdPx) {
                                dismissDragOffsetY = 0f
                                onBack()
                            } else {
                                dismissDragOffsetY = 0f
                            }
                        },
                        onDragCancel = { dismissDragOffsetY = 0f }
                    )
                }
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.35f))
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .frostedGlass(CircleShape)
                    .clickable(onClick = onBack)
                    .bounceClick(targetScale = 0.92f),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = AppleTvColors.TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }

            Box {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .frostedGlass(CircleShape)
                        .clickable { menuExpanded = true }
                        .bounceClick(targetScale = 0.92f),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "More options",
                        tint = AppleTvColors.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = AppleTvColors.CardSurface
                ) {
                    if (seriesEntry != null) {
                        if (remainingInActiveSeason.isNotEmpty() && activeSeriesSeason != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Download All Episodes (Season ${activeSeriesSeason.seasonNumber})",
                                        color = AppleTvColors.TextPrimary
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onEnqueueBatch(remainingInActiveSeason)
                                }
                            )
                        }
                        if (anySeriesActive) {
                            DropdownMenuItem(
                                text = { Text("Pause All Downloads", color = AppleTvColors.TextPrimary) },
                                onClick = {
                                    menuExpanded = false
                                    onPauseQueue()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Cancel All Downloads", color = AppleTvColors.ErrorRed) },
                                onClick = {
                                    menuExpanded = false
                                    onCancelQueue()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Refresh Series Metadata", color = AppleTvColors.TextPrimary) },
                            onClick = {
                                menuExpanded = false
                                onRefreshSeriesMetadata(
                                    seriesEntry.seasons.flatMap { it.episodes }.map { it.item }
                                )
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Rescan Folder", color = AppleTvColors.TextPrimary) },
                        onClick = {
                            menuExpanded = false
                            onRescanFolder()
                        }
                    )
                    if (savedUri != null && primaryItem != null) {
                        DropdownMenuItem(
                            text = { Text("Rename File", color = AppleTvColors.TextPrimary) },
                            onClick = {
                                menuExpanded = false
                                onRenameLocalFile(savedUri, primaryItem.fileName)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete from Device", color = AppleTvColors.ErrorRed) },
                            onClick = {
                                menuExpanded = false
                                onDeleteLocalFile(savedUri, primaryItem.fileName, primaryItem)
                            }
                        )
                    }
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (seriesEntry != null) "Delete Entire Series" else "Delete Movie",
                                color = AppleTvColors.ErrorRed,
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            val allItems = when (entry) {
                                is MovieEntry -> listOf(entry.item)
                                is SeriesFolder -> entry.seasons.flatMap { it.episodes }.map { it.item }
                            }
                            val label = if (entry is SeriesFolder) {
                                "Delete \"${entry.seriesTitle}\" (${allItems.size} Episodes)?"
                            } else {
                                "Delete \"${(entry as MovieEntry).cleanTitle}\"?"
                            }
                            pendingDeleteRequest = label to allItems
                        }
                    )
                }
            }
        }
        }

        pendingDeleteRequest?.let { (sheetTitle, targetItems) ->
            val anyLocal = remember(targetItems, downloads) {
                targetItems.any { item ->
                    ChunkDownloadManager.lookupTaskState(downloads, item)?.status is DownloadStatus.Completed ||
                        !item.localSavedUri.isNullOrBlank()
                }
            }
            val totalEntryItems = when (entry) {
                is MovieEntry -> 1
                is SeriesFolder -> entry.totalEpisodes
            }
            val removesWholeEntry = targetItems.size >= totalEntryItems
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { pendingDeleteRequest = null },
                sheetState = sheetState,
                containerColor = AppleTvColors.CardSurface,
                contentColor = AppleTvColors.TextPrimary,
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                dragHandle = null
            ) {
                AppleTvDeleteConfirmationSheetContent(
                    title = sheetTitle,
                    hasLocalFiles = anyLocal,
                    onRemoveFromCatalog = {
                        pendingDeleteRequest = null
                        onRemoveCatalogItems(targetItems, false)
                        if (removesWholeEntry) onBack()
                    },
                    onDeleteFilesAndRemove = {
                        pendingDeleteRequest = null
                        onRemoveCatalogItems(targetItems, true)
                        if (removesWholeEntry) onBack()
                    },
                    onCancel = { pendingDeleteRequest = null }
                )
            }
        }
    }
    }
}

@Composable
private fun AppleTvDetailBackdrop(
    title: String,
    metadataLine: String,
    artworkPath: String?,
    clearLogoUrl: String? = null,
    cacheKey: String = title
) {
    val palette = remember(title) { posterPaletteForTitle(title) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(380.dp)
    ) {
        ArtworkBackdrop(
            artworkPath = artworkPath,
            fallbackColors = palette,
            contentDescription = title,
            cacheKey = cacheKey,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.25f),
                        0.35f to Color.Transparent,
                        0.72f to Color.Black.copy(alpha = 0.78f),
                        1.0f to Color.Black
                    )
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ClearLogoOrTitle(
                title = title,
                clearLogoUrl = clearLogoUrl,
                cacheKey = cacheKey,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                maxLogoHeight = 72.dp
            )
            Text(
                text = metadataLine,
                style = NyxTextStyles.TabularMono.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = AppleTvColors.TextSecondary
                ),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AppleTvDownloadActionPill(
    item: ForwardedMediaItem,
    taskState: DownloadTaskState?,
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onCancel: () -> Unit
) {
    val status = taskState?.status ?: DownloadStatus.Idle
    when {
        status is DownloadStatus.Completed -> {
            Surface(
                shape = RoundedCornerShape(50),
                color = AppleTvColors.CardSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = AppleTvColors.Emerald,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Downloaded",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppleTvColors.Emerald
                    )
                }
            }
        }

        status is DownloadStatus.Downloading ||
            status is DownloadStatus.Reconnecting ||
            status is DownloadStatus.SavingToFolder ||
            status is DownloadStatus.FloodWait ||
            status is DownloadStatus.Paused ||
            (status is DownloadStatus.Error && (taskState?.downloadedBytes ?: 0L) > 0L) -> {
            val isActive = status is DownloadStatus.Downloading ||
                status is DownloadStatus.Reconnecting ||
                status is DownloadStatus.SavingToFolder ||
                status is DownloadStatus.FloodWait
            var showCancelConfirm by remember { mutableStateOf(false) }
            if (showCancelConfirm) {
                CancelDownloadConfirmDialog(
                    fileName = item.fileName,
                    onConfirm = {
                        showCancelConfirm = false
                        onCancel()
                    },
                    onDismiss = { showCancelConfirm = false }
                )
            }
            val pct = ((taskState?.progress ?: 0f) * 100f).toInt().coerceIn(0, 100)
            val speedMb = (taskState?.speedBytesPerSec ?: 0L) / (1024.0 * 1024.0)
            val label = when (status) {
                is DownloadStatus.Paused -> "$pct% • Paused"
                is DownloadStatus.Error -> "$pct% • Paused"
                is DownloadStatus.Reconnecting -> "$pct% • Reconnecting..."
                is DownloadStatus.SavingToFolder -> "Saving to Folder..."
                is DownloadStatus.FloodWait -> "Rate Limited"
                else -> if (!taskState?.statusLabel.isNullOrBlank()) {
                    if ((taskState?.downloadedBytes ?: 0L) == 0L) {
                        taskState?.statusLabel ?: "Connecting..."
                    } else {
                        "$pct% • ${taskState?.statusLabel}"
                    }
                } else {
                    String.format(Locale.US, "%d%% • %.1f MB/s", pct, speedMb)
                }
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AppleTvColors.CardSurface,
                border = BorderStroke(0.5.dp, AppleTvColors.FrostedBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            style = NyxTextStyles.TabularMono.copy(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppleTvColors.TextPrimary
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = { if (isActive) onPause() else onStartOrResume() },
                                shape = CircleShape,
                                color = if (isActive) AppleTvColors.GlassButtonBg else AppleTvColors.CyanAccent.copy(alpha = 0.22f),
                                border = BorderStroke(
                                    0.5.dp,
                                    if (isActive) AppleTvColors.FrostedBorder else AppleTvColors.CyanAccent.copy(alpha = 0.55f)
                                ),
                                modifier = Modifier
                                    .size(34.dp)
                                    .bounceClick(targetScale = 0.92f)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isActive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (isActive) "Pause" else "Resume",
                                        tint = if (isActive) AppleTvColors.TextPrimary else AppleTvColors.CyanAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Surface(
                                onClick = { showCancelConfirm = true },
                                enabled = !isActive,
                                shape = CircleShape,
                                color = if (isActive) Color.White.copy(alpha = 0.04f) else AppleTvColors.ErrorRed.copy(alpha = 0.16f),
                                border = BorderStroke(
                                    0.5.dp,
                                    if (isActive) Color.White.copy(alpha = 0.08f) else AppleTvColors.ErrorRed.copy(alpha = 0.45f)
                                ),
                                modifier = Modifier
                                    .size(34.dp)
                                    .then(if (isActive) Modifier else Modifier.bounceClick(targetScale = 0.92f))
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Cancel",
                                        tint = if (isActive) AppleTvColors.TextSecondary.copy(alpha = 0.35f) else AppleTvColors.ErrorRed,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                    androidx.compose.runtime.key(item.itemKey) {
                        FluidDownloadProgressBar(
                            progress = taskState?.progress ?: 0f,
                            color = if (isActive) AppleTvColors.TextPrimary else AppleTvColors.TextSecondary,
                            trackColor = AppleTvColors.TextPrimary.copy(alpha = 0.25f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                        )
                    }
                }
            }
        }

        else -> {
            Surface(
                onClick = onStartOrResume,
                shape = RoundedCornerShape(50),
                color = AppleTvColors.GlassButtonBg,
                border = BorderStroke(0.5.dp, AppleTvColors.FrostedBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .bounceClick(targetScale = 0.97f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = AppleTvColors.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Download (${formatFileSize(item.fileSize)})",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppleTvColors.TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun AppleTvEpisodeRow(
    episode: EpisodeItem,
    taskState: DownloadTaskState?,
    onPlay: () -> Unit,
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val item = episode.item
    val status = taskState?.status ?: DownloadStatus.Idle
    val palette = remember(episode.episodeTitle) { posterPaletteForTitle(episode.episodeTitle) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onPlay)
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 112.dp, height = 68.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AppleTvColors.CardSurface)
            ) {
                val epArtwork = item.episodeStillUrl?.takeIf { it.isNotBlank() }
                    ?: item.seasonPosterUrl?.takeIf { it.isNotBlank() }
                    ?: MediaGroupingEngine.resolveArtworkPath(item)
                val epCacheKey = if (!item.episodeStillUrl.isNullOrBlank()) {
                    "ep_still_${item.uniqueFileId.ifBlank { item.itemKey }}_${item.episodeStillUrl.hashCode()}"
                } else if (!item.seasonPosterUrl.isNullOrBlank()) {
                    "ep_season_${item.uniqueFileId.ifBlank { item.itemKey }}_${item.seasonPosterUrl.hashCode()}"
                } else {
                    item.uniqueFileId.ifBlank { item.itemKey }
                }
                ArtworkBackdrop(
                    artworkPath = epArtwork,
                    fallbackColors = palette,
                    contentDescription = episode.episodeTitle,
                    cacheKey = epCacheKey,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.28f))
                )
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = AppleTvColors.FrostedGlass,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                ) {
                    Text(
                        text = String.format(Locale.US, "E%02d", episode.episodeNumber),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppleTvColors.TextPrimary,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "${episode.episodeNumber}. ${episode.episodeTitle}",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppleTvColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = formatFileSize(item.fileSize),
                    style = NyxTextStyles.TabularMono.copy(
                        fontSize = 12.sp,
                        color = AppleTvColors.TextSecondary
                    )
                )
            }

            when (status) {
                is DownloadStatus.Completed -> {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Downloaded",
                        tint = AppleTvColors.Emerald,
                        modifier = Modifier.size(20.dp)
                    )
                }
                is DownloadStatus.Downloading, is DownloadStatus.Reconnecting, is DownloadStatus.FloodWait -> {
                    IconButton(onClick = onPause) {
                        Icon(
                            imageVector = Icons.Rounded.Pause,
                            contentDescription = "Pause",
                            tint = AppleTvColors.TextPrimary
                        )
                    }
                }
                is DownloadStatus.Queued -> {
                    Text(
                        text = "#${status.position}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppleTvColors.TextSecondary
                    )
                }
                else -> {
                    IconButton(onClick = onStartOrResume) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = "Download",
                            tint = AppleTvColors.TextSecondary
                        )
                    }
                }
            }
            IconButton(
                onClick = onDeleteClick,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete Episode",
                    tint = AppleTvColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (status is DownloadStatus.Downloading || status is DownloadStatus.Paused || status is DownloadStatus.Reconnecting) {
            androidx.compose.runtime.key(item.itemKey) {
                FluidDownloadProgressBar(
                    progress = taskState?.progress ?: 0f,
                    color = AppleTvColors.TextPrimary,
                    trackColor = AppleTvColors.TextPrimary.copy(alpha = 0.25f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                )
            }
        }

        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
    }
}

@Composable
private fun AppleTvInformationSection(
    item: ForwardedMediaItem,
    folderLabel: String,
    allowedUserId: Long
) {
    val tags = remember(item.fileName) {
        EtaFormatter.extractTechnicalTags(item.fileName).joinToString(" • ").ifBlank { item.mimeType }
    }
    val lockLabel = if (allowedUserId > 0L) {
        "${item.senderUserId} (Locked)"
    } else {
        "${item.senderUserId} (Unlocked)"
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Information",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = AppleTvColors.TextPrimary
        )
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = AppleTvColors.CardSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                InfoTableRow("Original Filename", item.fileName)
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                InfoTableRow("Format / Codec", tags)
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                InfoTableRow("File Size", formatFileSize(item.fileSize))
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                InfoTableRow("Telegram Sender ID", lockLabel)
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                InfoTableRow("Storage Destination", folderLabel)
            }
        }
    }
}

@Composable
private fun InfoTableRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = AppleTvColors.TextSecondary,
            modifier = Modifier.weight(0.42f)
        )
        Text(
            text = value,
            style = NyxTextStyles.TabularMono.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = AppleTvColors.TextPrimary
            ),
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.58f)
        )
    }
}
