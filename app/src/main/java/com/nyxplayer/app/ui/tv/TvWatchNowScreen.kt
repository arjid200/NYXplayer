package com.nyxplayer.app.ui.tv

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.nyxplayer.app.media.GroupedMediaLibrary
import com.nyxplayer.app.media.MediaGroupingEngine
import com.nyxplayer.app.media.MediaLibraryEntry
import com.nyxplayer.app.media.MovieEntry
import com.nyxplayer.app.media.ParsedMediaKind
import com.nyxplayer.app.media.SeriesFolder
import com.nyxplayer.app.player.PlaybackProgress
import com.nyxplayer.app.tdlib.ConnectionState
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.ui.ArtworkBackdrop
import com.nyxplayer.app.ui.theme.AppleTvColors
import com.nyxplayer.app.util.DeviceProfile

@Composable
fun TvWatchNowScreen(
    groupedLibrary: GroupedMediaLibrary,
    continueWatchingItems: List<Pair<ForwardedMediaItem, PlaybackProgress>>,
    connectionState: ConnectionState,
    onOpenDetails: (MediaLibraryEntry) -> Unit,
    onPlayMedia: (ForwardedMediaItem) -> Unit,
    primaryFocusRequester: FocusRequester,
    upTabFocusRequester: FocusRequester,
    favoriteKeys: Set<String> = emptySet(),
    watchedKeys: Set<String> = emptySet(),
    onReconnectTelegram: () -> Unit = {},
    onEntryContextMenu: (MediaLibraryEntry) -> Unit = {},
    focusMemoryKey: String? = null,
    focusMemoryShelfId: String? = null,
    focusMemoryRequester: FocusRequester? = null,
    onRememberShelf: (String) -> Unit = {},
    scrollState: ScrollState = rememberScrollState(),
    modifier: Modifier = Modifier
) {
    val heroEntry = remember(groupedLibrary, continueWatchingItems) {
        val cwItem = continueWatchingItems.firstOrNull()?.first
        if (cwItem != null) {
            groupedLibrary.allEntries.firstOrNull { entry ->
                when (entry) {
                    is MovieEntry -> entry.item.itemKey == cwItem.itemKey
                    is SeriesFolder -> entry.seasons.any { s -> s.episodes.any { it.item.itemKey == cwItem.itemKey } }
                }
            } ?: groupedLibrary.allEntries.firstOrNull()
        } else {
            groupedLibrary.allEntries.firstOrNull()
        }
    }

    val recentlyAdded = remember(groupedLibrary) {
        groupedLibrary.allEntries
            .sortedByDescending { it.sortTimestamp }
            .take(18)
    }

    val favoriteEntries = remember(groupedLibrary, favoriteKeys) {
        if (favoriteKeys.isEmpty()) emptyList()
        else groupedLibrary.allEntries.filter { entry ->
            val key = when (entry) {
                is MovieEntry -> "m_${entry.item.itemKey}"
                is SeriesFolder -> "s_${entry.seriesTitle}"
            }
            key in favoriteKeys
        }
    }

    val unwatchedEntries = remember(groupedLibrary, watchedKeys) {
        groupedLibrary.allEntries.filter { entry ->
            val k = when (entry) {
                is MovieEntry -> "m_${entry.item.itemKey}"
                is SeriesFolder -> "s_${entry.seriesTitle}"
            }
            k !in watchedKeys
        }.take(20)
    }

    val cwFocus = remember { FocusRequester() }
    val favFocus = remember { FocusRequester() }
    val recentFocus = remember { FocusRequester() }
    val unwatchedFocus = remember { FocusRequester() }
    val moviesFocus = remember { FocusRequester() }
    val seriesFocus = remember { FocusRequester() }

    val orderedShelfFocuses = remember(
        continueWatchingItems.isNotEmpty(),
        favoriteEntries.isNotEmpty(),
        recentlyAdded.isNotEmpty(),
        unwatchedEntries.isNotEmpty(),
        groupedLibrary.movies.isNotEmpty(),
        groupedLibrary.seriesFolders.isNotEmpty()
    ) {
        buildList {
            if (continueWatchingItems.isNotEmpty()) add("cw" to cwFocus)
            if (favoriteEntries.isNotEmpty()) add("favorites" to favFocus)
            if (recentlyAdded.isNotEmpty()) add("recent" to recentFocus)
            if (unwatchedEntries.isNotEmpty()) add("unwatched" to unwatchedFocus)
            if (groupedLibrary.movies.isNotEmpty()) add("movies" to moviesFocus)
            if (groupedLibrary.seriesFolders.isNotEmpty()) add("series" to seriesFocus)
        }
    }
    fun upDownFor(id: String): Pair<FocusRequester, FocusRequester?> {
        val idx = orderedShelfFocuses.indexOfFirst { it.first == id }
        val up = if (idx > 0) orderedShelfFocuses[idx - 1].second else primaryFocusRequester
        val down = if (idx >= 0 && idx < orderedShelfFocuses.lastIndex) orderedShelfFocuses[idx + 1].second else null
        return up to down
    }
    val firstShelfFocus = orderedShelfFocuses.firstOrNull()?.second

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(
                top = TvMetrics.TopBarHeight + TvMetrics.SafeVertical + 8.dp,
                bottom = 72.dp
            ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (heroEntry != null) {
            TvHeroShowcase(
                entry = heroEntry,
                onPlay = {
                    val playItem = when (heroEntry) {
                        is MovieEntry -> heroEntry.item
                        is SeriesFolder -> heroEntry.seasons.firstOrNull()?.episodes?.firstOrNull()?.item
                    }
                    if (playItem != null) onPlayMedia(playItem)
                },
                onDetails = { onOpenDetails(heroEntry) },
                playFocusRequester = primaryFocusRequester,
                upTabFocusRequester = upTabFocusRequester,
                downShelfFocusRequester = firstShelfFocus,
                modifier = Modifier.padding(horizontal = TvMetrics.SafeHorizontal)
            )
        } else {
            TvEmptyHeroBanner(
                connectionState = connectionState,
                onReconnectTelegram = onReconnectTelegram,
                reconnectFocusRequester = primaryFocusRequester,
                upTabFocusRequester = upTabFocusRequester,
                modifier = Modifier.padding(horizontal = TvMetrics.SafeHorizontal)
            )
        }

        if (continueWatchingItems.isNotEmpty()) {
            val (upReq, downReq) = upDownFor("cw")
            val cwDisplay = remember(continueWatchingItems) {
                continueWatchingItems.map { (item, prog) ->
                    val parsed = MediaGroupingEngine.parseFilename(item.fileName)
                    val title = when (parsed) {
                        is ParsedMediaKind.SeriesEpisode -> parsed.seriesTitle
                        is ParsedMediaKind.Movie -> parsed.cleanTitle
                    }
                    val subtitle = when (parsed) {
                        is ParsedMediaKind.SeriesEpisode -> "S${parsed.seasonNumber} E${parsed.episodeNumber}"
                        is ParsedMediaKind.Movie -> null
                    }
                    val frac = if (prog.durationMs > 0L) prog.positionMs.toFloat() / prog.durationMs.toFloat() else null
                    Triple(item, title to subtitle, frac)
                }
            }
            TvPosterShelf(
                title = "Continue Watching",
                items = cwDisplay,
                keySelector = { it.first.itemKey },
                titleSelector = { it.second.first },
                subtitleSelector = { it.second.second },
                posterSelector = { it.first.posterPath },
                badgeSelector = { null },
                progressSelector = { it.third },
                shelfFirstFocusRequester = cwFocus,
                upFocusRequester = upReq,
                downFocusRequester = downReq,
                onItemClick = { onPlayMedia(it.first) }
            )
        }

        if (favoriteEntries.isNotEmpty()) {
            val (upReq, downReq) = upDownFor("favorites")
            TvEntryPosterShelf(
                shelfId = "favorites",
                title = "Watchlist",
                entries = favoriteEntries,
                watchedKeys = watchedKeys,
                shelfFirstFocusRequester = favFocus,
                upFocusRequester = upReq,
                downFocusRequester = downReq,
                focusMemoryKey = if (focusMemoryShelfId == "favorites") focusMemoryKey else null,
                focusMemoryRequester = focusMemoryRequester,
                onEntryClick = { entry ->
                    onRememberShelf("favorites")
                    onOpenDetails(entry)
                },
                onEntryContextMenu = onEntryContextMenu
            )
        }

        if (recentlyAdded.isNotEmpty()) {
            val (upReq, downReq) = upDownFor("recent")
            TvEntryPosterShelf(
                shelfId = "recent",
                title = "Recently Added",
                entries = recentlyAdded,
                watchedKeys = watchedKeys,
                shelfFirstFocusRequester = recentFocus,
                upFocusRequester = upReq,
                downFocusRequester = downReq,
                focusMemoryKey = if (focusMemoryShelfId == null || focusMemoryShelfId == "recent") focusMemoryKey else null,
                focusMemoryRequester = focusMemoryRequester,
                onEntryClick = { entry ->
                    onRememberShelf("recent")
                    onOpenDetails(entry)
                },
                onEntryContextMenu = onEntryContextMenu
            )
        }

        if (unwatchedEntries.isNotEmpty()) {
            val (upReq, downReq) = upDownFor("unwatched")
            TvEntryPosterShelf(
                shelfId = "unwatched",
                title = "Unwatched",
                entries = unwatchedEntries,
                watchedKeys = watchedKeys,
                shelfFirstFocusRequester = unwatchedFocus,
                upFocusRequester = upReq,
                downFocusRequester = downReq,
                focusMemoryKey = if (focusMemoryShelfId == "unwatched") focusMemoryKey else null,
                focusMemoryRequester = focusMemoryRequester,
                onEntryClick = { entry ->
                    onRememberShelf("unwatched")
                    onOpenDetails(entry)
                },
                onEntryContextMenu = onEntryContextMenu
            )
        }

        if (groupedLibrary.movies.isNotEmpty()) {
            val (upReq, downReq) = upDownFor("movies")
            TvEntryPosterShelf(
                shelfId = "movies",
                title = "Movies",
                entries = groupedLibrary.movies.take(20),
                watchedKeys = watchedKeys,
                shelfFirstFocusRequester = moviesFocus,
                upFocusRequester = upReq,
                downFocusRequester = downReq,
                focusMemoryKey = if (focusMemoryShelfId == "movies") focusMemoryKey else null,
                focusMemoryRequester = focusMemoryRequester,
                onEntryClick = { entry ->
                    onRememberShelf("movies")
                    onOpenDetails(entry)
                },
                onEntryContextMenu = onEntryContextMenu
            )
        }

        if (groupedLibrary.seriesFolders.isNotEmpty()) {
            val (upReq, downReq) = upDownFor("series")
            TvEntryPosterShelf(
                shelfId = "series",
                title = "TV Shows",
                entries = groupedLibrary.seriesFolders.take(20),
                watchedKeys = watchedKeys,
                shelfFirstFocusRequester = seriesFocus,
                upFocusRequester = upReq,
                downFocusRequester = downReq,
                focusMemoryKey = if (focusMemoryShelfId == "series") focusMemoryKey else null,
                focusMemoryRequester = focusMemoryRequester,
                onEntryClick = { entry ->
                    onRememberShelf("series")
                    onOpenDetails(entry)
                },
                onEntryContextMenu = onEntryContextMenu
            )
        }
    }
}

@Composable
private fun TvHeroShowcase(
    entry: MediaLibraryEntry,
    onPlay: () -> Unit,
    onDetails: () -> Unit,
    playFocusRequester: FocusRequester,
    upTabFocusRequester: FocusRequester,
    downShelfFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lowRamOrTv = remember(context) { DeviceProfile.isLowRamOrTv(context) }
    val allowHw = remember { DeviceProfile.supportsHardwareBitmaps() }

    val title = when (entry) {
        is MovieEntry -> entry.cleanTitle
        is SeriesFolder -> entry.seriesTitle
    }
    val posterUrl = when (entry) {
        is MovieEntry -> entry.item.backdropUrl?.takeIf { it.isNotBlank() } ?: entry.item.posterPath
        is SeriesFolder -> entry.backdropUrl?.takeIf { it.isNotBlank() } ?: entry.posterPath
    }
    val clearLogoUrl = when (entry) {
        is MovieEntry -> entry.item.clearLogoUrl
        is SeriesFolder -> entry.clearLogoUrl
    }
    val tags = remember(entry) {
        when (entry) {
            is MovieEntry -> {
                val yr = Regex("""\b(19\d{2}|20\d{2})\b""").find(entry.item.fileName)?.value
                val q = when {
                    entry.item.fileName.contains("2160p", true) -> "4K"
                    entry.item.fileName.contains("1080p", true) -> "1080p HD"
                    entry.item.fileName.contains("720p", true) -> "720p"
                    else -> "HD"
                }
                listOfNotNull("Movie", yr, q).joinToString("  •  ")
            }
            is SeriesFolder -> {
                val sCount = entry.seasons.size
                "TV Series  •  $sCount ${if (sCount == 1) "Season" else "Seasons"}  •  ${entry.totalEpisodes} Episodes"
            }
        }
    }

    val heroBrush = remember {
        Brush.horizontalGradient(
            0.0f to Color(0xFF0A0A0D),
            0.42f to Color(0xF00A0A0D),
            0.72f to Color(0x730A0A0D),
            1.0f to Color.Transparent
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(TvMetrics.HeroHeight)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF0E0F14))
            .border(0.75.dp, Color(0xFF282A32), RoundedCornerShape(16.dp))
    ) {
        // Landscape cover photo on the right, smoothly faded into the dark left stage
        Row(modifier = Modifier.fillMaxSize()) {
            Spacer(modifier = Modifier.weight(0.28f))
            Box(modifier = Modifier.weight(0.72f).fillMaxSize()) {
                ArtworkBackdrop(
                    artworkPath = posterUrl,
                    fallbackColors = listOf(Color(0xFF1E222D), Color(0xFF0E0F14)),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Single-pass horizontal vignette
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(heroBrush)
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(0.62f)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!clearLogoUrl.isNullOrBlank()) {
                val logoRequest = remember(clearLogoUrl, lowRamOrTv) {
                    ImageRequest.Builder(context)
                        .data(clearLogoUrl)
                        .size(280, 96)
                        .allowRgb565(false)
                        .allowHardware(allowHw)
                        .build()
                }
                AsyncImage(
                    model = logoRequest,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                    modifier = Modifier
                        .height(54.dp)
                        .fillMaxWidth(0.75f)
                )
            } else {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = tags,
                color = AppleTvColors.MetadataLight.copy(alpha = 0.85f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvFrostedPillButton(
                    label = "Play",
                    icon = Icons.Rounded.PlayArrow,
                    isPrimary = true,
                    onClick = onPlay,
                    focusRequester = playFocusRequester,
                    modifier = Modifier.focusProperties {
                        up = upTabFocusRequester
                        if (downShelfFocusRequester != null) down = downShelfFocusRequester
                    }
                )
                TvFrostedPillButton(
                    label = "Details",
                    icon = Icons.Rounded.Info,
                    isPrimary = false,
                    onClick = onDetails,
                    modifier = Modifier.focusProperties {
                        up = upTabFocusRequester
                        if (downShelfFocusRequester != null) down = downShelfFocusRequester
                    }
                )
            }
        }
    }
}

@Composable
private fun TvEmptyHeroBanner(
    connectionState: ConnectionState,
    onReconnectTelegram: () -> Unit,
    reconnectFocusRequester: FocusRequester,
    upTabFocusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    val statusText = when (connectionState) {
        is ConnectionState.Connected -> "No media yet — forward videos to your Telegram bot"
        is ConnectionState.Connecting -> "Connecting to Telegram..."
        is ConnectionState.Error -> connectionState.message
        else -> "Waiting for Telegram connection..."
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF14151A))
            .border(0.75.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
            .padding(24.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "NyxPlayer",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = statusText,
                color = AppleTvColors.TextSecondary,
                fontSize = 14.sp
            )
            if (connectionState !is ConnectionState.Connected) {
                TvFrostedPillButton(
                    label = "Reconnect Telegram",
                    icon = Icons.Rounded.Refresh,
                    isPrimary = true,
                    onClick = onReconnectTelegram,
                    focusRequester = reconnectFocusRequester,
                    modifier = Modifier.focusProperties { up = upTabFocusRequester }
                )
            }
        }
    }
}

@Composable
private fun TvEntryPosterShelf(
    shelfId: String,
    title: String,
    entries: List<MediaLibraryEntry>,
    watchedKeys: Set<String> = emptySet(),
    shelfFirstFocusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    focusMemoryKey: String? = null,
    focusMemoryRequester: FocusRequester? = null,
    onEntryClick: (MediaLibraryEntry) -> Unit,
    onEntryContextMenu: ((MediaLibraryEntry) -> Unit)? = null
) {
    TvPosterShelf(
        title = title,
        items = entries,
        keySelector = { entry ->
            when (entry) {
                is MovieEntry -> "m_${entry.item.itemKey}"
                is SeriesFolder -> "s_${entry.seriesTitle}"
            }
        },
        titleSelector = { entry ->
            when (entry) {
                is MovieEntry -> entry.cleanTitle
                is SeriesFolder -> entry.seriesTitle
            }
        },
        subtitleSelector = { entry ->
            when (entry) {
                is MovieEntry -> null
                is SeriesFolder -> "${entry.totalEpisodes} Ep"
            }
        },
        posterSelector = { entry ->
            when (entry) {
                is MovieEntry -> entry.item.posterPath
                is SeriesFolder -> entry.posterPath
            }
        },
        badgeSelector = { entry ->
            val key = when (entry) {
                is MovieEntry -> "m_${entry.item.itemKey}"
                is SeriesFolder -> "s_${entry.seriesTitle}"
            }
            val watchedPrefix = if (key in watchedKeys) "✓ " else ""
            when (entry) {
                is SeriesFolder -> "$watchedPrefix${entry.seasons.size}S"
                is MovieEntry -> if (key in watchedKeys) "✓" else null
            }
        },
        progressSelector = { null },
        shelfFirstFocusRequester = shelfFirstFocusRequester,
        upFocusRequester = upFocusRequester,
        downFocusRequester = downFocusRequester,
        focusRequesterSelector = { entry ->
            val key = when (entry) {
                is MovieEntry -> "m_${entry.item.itemKey}"
                is SeriesFolder -> "s_${entry.seriesTitle}"
            }
            if (focusMemoryKey != null && key == focusMemoryKey) focusMemoryRequester else null
        },
        onItemClick = onEntryClick,
        onItemLongClickOrMenu = onEntryContextMenu
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun <T> TvPosterShelf(
    title: String,
    items: List<T>,
    keySelector: (T) -> String,
    titleSelector: (T) -> String,
    subtitleSelector: (T) -> String?,
    posterSelector: (T) -> String?,
    badgeSelector: (T) -> String?,
    progressSelector: (T) -> Float?,
    shelfFirstFocusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    focusRequesterSelector: ((T) -> FocusRequester?)? = null,
    onItemClick: (T) -> Unit,
    onItemLongClickOrMenu: ((T) -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = TvMetrics.SafeHorizontal)
        )
        LazyRow(
            modifier = Modifier
                .focusProperties {
                    if (upFocusRequester != null) up = upFocusRequester
                    if (downFocusRequester != null) down = downFocusRequester
                }
                .focusGroup()
                .then(
                    if (shelfFirstFocusRequester != null) {
                        Modifier.focusRestorer(shelfFirstFocusRequester)
                    } else {
                        Modifier.focusRestorer()
                    }
                ),
            contentPadding = PaddingValues(horizontal = TvMetrics.SafeHorizontal, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            itemsIndexed(items = items, key = { _, item -> keySelector(item) }) { index, item ->
                val memReq = focusRequesterSelector?.invoke(item)
                val cardReq = memReq ?: if (index == 0) shelfFirstFocusRequester else null
                TvPosterCard(
                    title = titleSelector(item),
                    posterPath = posterSelector(item),
                    subtitle = subtitleSelector(item),
                    badgeText = badgeSelector(item),
                    progressFraction = progressSelector(item),
                    focusRequester = cardReq,
                    onClick = { onItemClick(item) },
                    onLongClickOrMenu = onItemLongClickOrMenu?.let { handler -> { handler(item) } },
                    modifier = Modifier
                        .focusProperties {
                            if (upFocusRequester != null) up = upFocusRequester
                            if (downFocusRequester != null) down = downFocusRequester
                        }
                        .then(
                            if (index == 0) {
                                Modifier.onPreviewKeyEvent { ev ->
                                    ev.type == KeyEventType.KeyDown &&
                                        ev.key.nativeKeyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT
                                }
                            } else {
                                Modifier
                            }
                        )
                )
            }
        }
    }
}
