package com.nyxplayer.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nyxplayer.app.download.DownloadStatus
import com.nyxplayer.app.download.DownloadTaskState
import com.nyxplayer.app.media.EpisodeItem
import com.nyxplayer.app.media.MediaGroupingEngine
import com.nyxplayer.app.media.MediaLibraryEntry
import com.nyxplayer.app.media.MovieEntry
import com.nyxplayer.app.media.SeasonGroup
import com.nyxplayer.app.media.SeriesFolder
import com.nyxplayer.app.tdlib.ConnectionState
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.ui.theme.NyxColors
import com.nyxplayer.app.ui.theme.NyxTextStyles
import java.util.Locale

private enum class MediaFilter(val label: String) {
    ALL("All"),
    MOVIES("Movies"),
    SERIES("Series")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    mediaItems: List<ForwardedMediaItem>,
    downloads: Map<String, DownloadTaskState>,
    connectionState: ConnectionState,
    allowedUserId: Long,
    batteryBannerDismissed: Boolean,
    onDismissBatteryBanner: () -> Unit,
    onStartOrResumeDownload: (ForwardedMediaItem) -> Unit,
    onPauseDownload: (String) -> Unit,
    onPlayMedia: (ForwardedMediaItem) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isIgnoringBattery by rememberSaveable {
        mutableStateOf(isIgnoringBatteryOptimizations(context))
    }
    var selectedFilter by rememberSaveable { mutableStateOf(MediaFilter.ALL) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isIgnoringBattery = isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val groupedLibrary = remember(mediaItems) {
        MediaGroupingEngine.groupMedia(mediaItems)
    }

    val visibleEntries: List<MediaLibraryEntry> = when (selectedFilter) {
        MediaFilter.ALL -> groupedLibrary.allEntries
        MediaFilter.MOVIES -> groupedLibrary.movies
        MediaFilter.SERIES -> groupedLibrary.seriesFolders
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = NyxColors.Surface,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = NyxColors.Surface,
                    titleContentColor = NyxColors.TextPrimary
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "NyxPlayer",
                            fontWeight = FontWeight.SemiBold
                        )
                        ConnectionStatusPill(
                            connectionState = connectionState,
                            onClick = onOpenSettings
                        )
                    }
                },
                actions = {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = NyxColors.SurfaceContainerHigh,
                        border = BorderStroke(1.dp, NyxColors.OutlineVariant),
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .size(36.dp)
                    ) {
                        IconButton(onClick = onOpenSettings) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Settings",
                                tint = NyxColors.TextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (!isIgnoringBattery && !batteryBannerDismissed) {
                BatteryOptimizationBanner(
                    onRequestIgnore = {
                        val intent = Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:${context.packageName}")
                        )
                        context.startActivity(intent)
                    },
                    onDismiss = onDismissBatteryBanner,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            // 3 Stitch Filter Chips: All, Movies, Series
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MediaFilter.entries.forEach { filter ->
                    val selected = selectedFilter == filter
                    val count = when (filter) {
                        MediaFilter.ALL -> groupedLibrary.allEntries.size
                        MediaFilter.MOVIES -> groupedLibrary.movies.size
                        MediaFilter.SERIES -> groupedLibrary.seriesFolders.size
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (selected) NyxColors.Cobalt else NyxColors.SurfaceContainerHigh,
                        border = if (selected) null else BorderStroke(1.dp, NyxColors.OutlineVariant),
                        modifier = Modifier.clickable { selectedFilter = filter }
                    ) {
                        Text(
                            text = "${filter.label} ($count)",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) Color.White else NyxColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            if (visibleEntries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Movie,
                            contentDescription = null,
                            modifier = Modifier.size(56.dp),
                            tint = NyxColors.CobaltBright
                        )
                        Text(
                            text = if (mediaItems.isEmpty()) {
                                "Bot is Ready"
                            } else {
                                "No ${selectedFilter.label} Found"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = NyxColors.TextPrimary
                        )
                        Text(
                            text = if (mediaItems.isEmpty()) {
                                "Forward a video or document to your Telegram bot to see it appear here in real time."
                            } else {
                                "Switch filter chips or forward more media to your bot."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = NyxColors.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        if (allowedUserId != 0L) {
                            AssistChip(
                                onClick = onOpenSettings,
                                label = { Text("Locked to User ID: $allowedUserId") }
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = visibleEntries,
                        key = { entry ->
                            when (entry) {
                                is MovieEntry -> "movie_${entry.item.itemKey}"
                                is SeriesFolder -> "series_${entry.seriesTitle}"
                            }
                        }
                    ) { entry ->
                        when (entry) {
                            is MovieEntry -> {
                                MovieItemCard(
                                    movie = entry,
                                    taskState = downloads[entry.item.itemKey],
                                    onStartOrResume = { onStartOrResumeDownload(entry.item) },
                                    onPause = { onPauseDownload(entry.item.itemKey) },
                                    onPlay = { onPlayMedia(entry.item) }
                                )
                            }

                            is SeriesFolder -> {
                                SeriesFolderCard(
                                    folder = entry,
                                    downloads = downloads,
                                    onStartOrResume = onStartOrResumeDownload,
                                    onPause = onPauseDownload,
                                    onPlay = onPlayMedia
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
private fun ConnectionStatusPill(
    connectionState: ConnectionState,
    onClick: () -> Unit
) {
    val (bg, border, dot, textColor, label) = when (connectionState) {
        is ConnectionState.Connected -> listOf(
            NyxColors.TertiaryContainer,
            NyxColors.Mint.copy(alpha = 0.4f),
            NyxColors.Mint,
            NyxColors.OnTertiaryContainer,
            "Connected"
        )
        is ConnectionState.Connecting -> listOf(
            NyxColors.SecondaryContainer,
            NyxColors.Azure.copy(alpha = 0.4f),
            NyxColors.Azure,
            NyxColors.AzureBright,
            "Connecting"
        )
        is ConnectionState.Error -> listOf(
            NyxColors.ErrorContainer,
            NyxColors.ErrorRed.copy(alpha = 0.5f),
            NyxColors.ErrorRed,
            NyxColors.OnErrorContainer,
            "Auth Error"
        )
        is ConnectionState.NoCredentials -> listOf(
            NyxColors.SurfaceContainerHigh,
            NyxColors.OutlineVariant,
            NyxColors.TextSecondary,
            NyxColors.TextSecondary,
            "Offline"
        )
    }

    Surface(
        color = bg as Color,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, border as Color),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dot as Color)
            )
            Text(
                text = label as String,
                style = MaterialTheme.typography.labelSmall,
                color = textColor as Color
            )
        }
    }
}

@Composable
private fun BatteryOptimizationBanner(
    onRequestIgnore: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = NyxColors.AmberContainer),
        border = BorderStroke(1.dp, NyxColors.AmberTag.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.BatteryAlert,
                contentDescription = null,
                tint = NyxColors.AmberTag
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Allow Unrestricted Background Downloads",
                    style = MaterialTheme.typography.labelLarge,
                    color = NyxColors.OnAmberContainer
                )
                Text(
                    text = "Prevents battery savers from killing large 2–4 GB downloads.",
                    style = MaterialTheme.typography.bodySmall,
                    color = NyxColors.OnAmberContainer.copy(alpha = 0.85f)
                )
            }
            TextButton(onClick = onRequestIgnore) {
                Text("Allow", color = NyxColors.AmberTag, fontWeight = FontWeight.SemiBold)
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss",
                    modifier = Modifier.size(16.dp),
                    tint = NyxColors.OnAmberContainer
                )
            }
        }
    }
}

@Composable
private fun SeriesFolderCard(
    folder: SeriesFolder,
    downloads: Map<String, DownloadTaskState>,
    onStartOrResume: (ForwardedMediaItem) -> Unit,
    onPause: (String) -> Unit,
    onPlay: (ForwardedMediaItem) -> Unit
) {
    var folderExpanded by rememberSaveable(folder.seriesTitle) { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = NyxColors.SurfaceContainer),
        border = BorderStroke(1.dp, NyxColors.OutlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Series Folder Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { folderExpanded = !folderExpanded }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = NyxColors.PrimaryContainer,
                    border = BorderStroke(1.dp, NyxColors.CobaltBright.copy(alpha = 0.35f)),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            tint = NyxColors.CobaltBright,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = folder.seriesTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = NyxColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = NyxColors.PrimaryContainer.copy(alpha = 0.8f)
                        ) {
                            Text(
                                text = "SERIES",
                                style = MaterialTheme.typography.labelSmall,
                                color = NyxColors.CobaltSoft,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }

                    val seasonText = if (folder.seasons.size == 1) "1 Season" else "${folder.seasons.size} Seasons"
                    val epText = if (folder.totalEpisodes == 1) "1 Episode" else "${folder.totalEpisodes} Episodes"
                    Text(
                        text = "$seasonText • $epText • ${formatFileSize(folder.totalSizeBytes)}",
                        style = NyxTextStyles.TabularMono.copy(
                            fontSize = MaterialTheme.typography.bodySmall.fontSize,
                            color = NyxColors.TextSecondary
                        )
                    )
                }

                Icon(
                    imageVector = if (folderExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (folderExpanded) "Collapse series" else "Expand series",
                    tint = NyxColors.TextSecondary
                )
            }

            // Expandable Seasons List
            AnimatedVisibility(visible = folderExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(color = NyxColors.OutlineVariant)
                    folder.seasons.forEach { season ->
                        SeasonAccordionSection(
                            seriesTitle = folder.seriesTitle,
                            season = season,
                            downloads = downloads,
                            onStartOrResume = onStartOrResume,
                            onPause = onPause,
                            onPlay = onPlay
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SeasonAccordionSection(
    seriesTitle: String,
    season: SeasonGroup,
    downloads: Map<String, DownloadTaskState>,
    onStartOrResume: (ForwardedMediaItem) -> Unit,
    onPause: (String) -> Unit,
    onPlay: (ForwardedMediaItem) -> Unit
) {
    var seasonExpanded by rememberSaveable("${seriesTitle}_s${season.seasonNumber}") {
        mutableStateOf(false)
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = NyxColors.SurfaceDim,
        border = BorderStroke(1.dp, NyxColors.OutlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { seasonExpanded = !seasonExpanded }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Season ${season.seasonNumber}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = NyxColors.TextPrimary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val countLabel = if (season.episodes.size == 1) {
                        "1 ep"
                    } else {
                        "${season.episodes.size} eps"
                    }
                    Text(
                        text = countLabel,
                        style = NyxTextStyles.TabularMono.copy(
                            fontSize = MaterialTheme.typography.labelSmall.fontSize,
                            color = NyxColors.AzureBright
                        )
                    )
                    Icon(
                        imageVector = if (seasonExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (seasonExpanded) "Collapse season" else "Expand season",
                        tint = NyxColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            AnimatedVisibility(visible = seasonExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    season.episodes.forEach { episode ->
                        EpisodeRow(
                            episode = episode,
                            taskState = downloads[episode.item.itemKey],
                            onStartOrResume = { onStartOrResume(episode.item) },
                            onPause = { onPause(episode.item.itemKey) },
                            onPlay = { onPlay(episode.item) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EpisodeRow(
    episode: EpisodeItem,
    taskState: DownloadTaskState?,
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onPlay: () -> Unit
) {
    val item = episode.item
    val status = taskState?.status ?: DownloadStatus.Idle

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = NyxColors.SurfaceContainer,
        border = BorderStroke(1.dp, NyxColors.OutlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = episode.episodeTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = NyxColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = formatFileSize(item.fileSize),
                        style = NyxTextStyles.TabularMono.copy(
                            fontSize = MaterialTheme.typography.labelSmall.fontSize,
                            color = NyxColors.TextSecondary
                        )
                    )
                }
                MediaStatusBadge(status = status, speedBytesPerSec = taskState?.speedBytesPerSec ?: 0L)
            }

            MediaProgressAndErrors(item = item, taskState = taskState)
            MediaActionRow(
                status = status,
                onStartOrResume = onStartOrResume,
                onPause = onPause,
                onPlay = onPlay
            )
        }
    }
}

@Composable
private fun MovieItemCard(
    movie: MovieEntry,
    taskState: DownloadTaskState?,
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onPlay: () -> Unit
) {
    val item = movie.item
    val status = taskState?.status ?: DownloadStatus.Idle
    val speedBytesPerSec = taskState?.speedBytesPerSec ?: 0L
    val ext = item.fileName.substringAfterLast('.', "").uppercase(Locale.US)
    val metaLine = buildString {
        append(formatFileSize(item.fileSize))
        if (ext.isNotBlank()) append(" • $ext")
    }

    val cardBg = if (status is DownloadStatus.Completed) {
        NyxColors.SurfaceContainerHigh
    } else {
        NyxColors.SurfaceContainer
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = BorderStroke(1.dp, NyxColors.OutlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = movie.cleanTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = NyxColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = metaLine,
                        style = NyxTextStyles.TabularMono.copy(
                            fontSize = MaterialTheme.typography.bodySmall.fontSize,
                            color = NyxColors.TextSecondary
                        )
                    )
                    MediaStatusBadge(status = status, speedBytesPerSec = speedBytesPerSec)
                }
            }

            MediaProgressAndErrors(item = item, taskState = taskState)
            MediaActionRow(
                status = status,
                onStartOrResume = onStartOrResume,
                onPause = onPause,
                onPlay = onPlay
            )
        }
    }
}

@Composable
private fun MediaStatusBadge(
    status: DownloadStatus,
    speedBytesPerSec: Long
) {
    when (status) {
        is DownloadStatus.Downloading -> {
            val mbPerSec = speedBytesPerSec / (1024.0 * 1024.0)
            Surface(
                shape = RoundedCornerShape(50),
                color = NyxColors.SecondaryContainer,
                border = BorderStroke(1.dp, NyxColors.Azure.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Bolt,
                        contentDescription = null,
                        tint = NyxColors.AzureBright,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f MB/s", mbPerSec),
                        style = NyxTextStyles.TabularMono.copy(
                            fontSize = MaterialTheme.typography.labelSmall.fontSize,
                            color = NyxColors.AzureBright
                        )
                    )
                }
            }
        }

        is DownloadStatus.FloodWait -> {
            val waitSec = ((status.resumeAtEpochMs - System.currentTimeMillis()) / 1000L)
                .coerceAtLeast(1L)
            Surface(
                shape = RoundedCornerShape(50),
                color = NyxColors.AmberContainer,
                border = BorderStroke(1.dp, NyxColors.AmberTag.copy(alpha = 0.4f))
            ) {
                Text(
                    text = "FloodWait ${waitSec}s",
                    style = NyxTextStyles.TabularMono.copy(
                        fontSize = MaterialTheme.typography.labelSmall.fontSize,
                        color = NyxColors.OnAmberContainer
                    ),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        is DownloadStatus.Completed -> {
            Surface(
                color = NyxColors.TertiaryContainer,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, NyxColors.Mint.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = NyxColors.OnTertiaryContainer
                    )
                    Text(
                        text = "Saved to Downloads",
                        style = MaterialTheme.typography.labelSmall,
                        color = NyxColors.OnTertiaryContainer
                    )
                }
            }
        }

        is DownloadStatus.Paused -> {
            Surface(
                color = NyxColors.PrimaryContainer,
                shape = RoundedCornerShape(50)
            ) {
                Text(
                    text = "Paused",
                    style = MaterialTheme.typography.labelSmall,
                    color = NyxColors.CobaltSoft,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        is DownloadStatus.Idle -> {
            Surface(
                color = NyxColors.PrimaryContainer.copy(alpha = 0.7f),
                shape = RoundedCornerShape(50)
            ) {
                Text(
                    text = "Forwarded • Ready",
                    style = MaterialTheme.typography.labelSmall,
                    color = NyxColors.CobaltSoft,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        is DownloadStatus.Error -> Unit
    }
}

@Composable
private fun MediaProgressAndErrors(
    item: ForwardedMediaItem,
    taskState: DownloadTaskState?
) {
    val status = taskState?.status ?: DownloadStatus.Idle
    val downloadedBytes = taskState?.downloadedBytes ?: 0L

    if (status is DownloadStatus.Downloading ||
        status is DownloadStatus.Paused ||
        status is DownloadStatus.FloodWait
    ) {
        val progress = taskState?.progress ?: 0f
        val pct = (progress * 100f).toInt().coerceIn(0, 100)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(NyxColors.SurfaceDim)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .background(
                            Brush.horizontalGradient(
                                listOf(NyxColors.Cobalt, NyxColors.Azure)
                            )
                        )
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "$pct%",
                    style = NyxTextStyles.TabularMono.copy(
                        fontSize = MaterialTheme.typography.labelSmall.fontSize,
                        color = NyxColors.AzureBright
                    )
                )
                Text(
                    text = "${formatFileSize(downloadedBytes)} / ${formatFileSize(item.fileSize)}",
                    style = NyxTextStyles.TabularMono.copy(
                        fontSize = MaterialTheme.typography.labelSmall.fontSize,
                        color = NyxColors.TextSecondary
                    )
                )
            }
        }
    }

    if (status is DownloadStatus.Error) {
        Text(
            text = status.message,
            style = MaterialTheme.typography.bodySmall,
            color = NyxColors.ErrorRed
        )
    }
}

@Composable
private fun MediaActionRow(
    status: DownloadStatus,
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onPlay: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        when (status) {
            is DownloadStatus.Downloading, is DownloadStatus.FloodWait -> {
                Surface(
                    onClick = onPause,
                    shape = RoundedCornerShape(12.dp),
                    color = NyxColors.SurfaceContainerHigh,
                    border = BorderStroke(1.dp, NyxColors.OutlineVariant),
                    modifier = Modifier.size(width = 44.dp, height = 40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Pause,
                            contentDescription = "Pause download",
                            tint = NyxColors.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Button(
                    onClick = onPlay,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NyxColors.CobaltPrimary,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, NyxColors.CobaltBright.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Stream Now", fontWeight = FontWeight.SemiBold)
                }
            }

            is DownloadStatus.Paused -> {
                Surface(
                    onClick = onStartOrResume,
                    shape = RoundedCornerShape(12.dp),
                    color = NyxColors.SurfaceContainerHighest,
                    border = BorderStroke(1.dp, NyxColors.OutlineVariant),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = null,
                            tint = NyxColors.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Resume",
                            style = MaterialTheme.typography.labelLarge,
                            color = NyxColors.TextPrimary
                        )
                    }
                }
                Button(
                    onClick = onPlay,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NyxColors.CobaltPrimary,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, NyxColors.CobaltBright.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Stream", fontWeight = FontWeight.SemiBold)
                }
            }

            is DownloadStatus.Completed -> {
                Button(
                    onClick = onPlay,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NyxColors.CobaltPrimary,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, NyxColors.CobaltBright.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Play", fontWeight = FontWeight.SemiBold)
                }
            }

            is DownloadStatus.Idle, is DownloadStatus.Error -> {
                Surface(
                    onClick = onStartOrResume,
                    shape = RoundedCornerShape(12.dp),
                    color = NyxColors.SurfaceContainerHighest,
                    border = BorderStroke(1.dp, NyxColors.OutlineVariant),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = null,
                            tint = NyxColors.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (status is DownloadStatus.Error) "Retry" else "Download",
                            style = MaterialTheme.typography.labelLarge,
                            color = NyxColors.TextPrimary
                        )
                    }
                }
                Button(
                    onClick = onPlay,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NyxColors.CobaltPrimary,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, NyxColors.CobaltBright.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Stream", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

internal fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}
