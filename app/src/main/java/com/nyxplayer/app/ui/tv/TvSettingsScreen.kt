package com.nyxplayer.app.ui.tv

import android.widget.Toast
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyxplayer.app.BuildConfig
import com.nyxplayer.app.NyxApplication
import com.nyxplayer.app.data.SubtitleAppearancePrefs
import com.nyxplayer.app.data.SubtitleBgStyle
import com.nyxplayer.app.data.SubtitlePriority
import com.nyxplayer.app.data.UserCredentials
import com.nyxplayer.app.media.MediaGroupingEngine
import com.nyxplayer.app.tdlib.ConnectionState
import com.nyxplayer.app.ui.formatFileSize
import com.nyxplayer.app.ui.theme.AppleTvColors
import com.nyxplayer.app.ui.theme.LocalLiquidGlassEnabled
import com.nyxplayer.app.ui.theme.liquidGlass
import androidx.compose.ui.graphics.Brush
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

@Composable
fun TvSettingsScreen(
    credentials: UserCredentials,
    connectionState: ConnectionState,
    onBack: () -> Unit,
    onEditKeys: () -> Unit,
    onRefreshAllMetadata: () -> Unit,
    onResetDatabase: () -> Unit,
    modifier: Modifier = Modifier,
    embeddedInTabs: Boolean = false,
    externalFirstFocusRequester: FocusRequester? = null
) {
    if (!embeddedInTabs) {
        BackHandler(onBack = onBack)
    }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val app = remember(context) { context.applicationContext as? NyxApplication }
    val credentialsRepository = app?.credentialsRepository
    val autoClearWatched by (credentialsRepository?.autoClearWatchedStreamsFlow
        ?: remember { MutableStateFlow(true) })
        .collectAsStateWithLifecycle(initialValue = true)
    val liquidGlassEnabled by (credentialsRepository?.liquidGlassEnabledFlow
        ?: remember { MutableStateFlow(false) })
        .collectAsStateWithLifecycle(initialValue = false)
    val subtitlePrefs by (credentialsRepository?.subtitleAppearanceFlow
        ?: remember { MutableStateFlow(SubtitleAppearancePrefs()) })
        .collectAsStateWithLifecycle(initialValue = SubtitleAppearancePrefs())
    val mediaItems by (app?.tdlibManager?.mediaItems ?: remember { MutableStateFlow(emptyList()) })
        .collectAsStateWithLifecycle()
    val localFiles by (app?.localLibraryManager?.localFiles ?: remember { MutableStateFlow(emptyList()) })
        .collectAsStateWithLifecycle()
    val libraryStats = remember(mediaItems, localFiles) {
        val grouped = MediaGroupingEngine.groupMedia(mediaItems)
        "${grouped.movies.size} Movies • ${grouped.seriesFolders.size} Series • ${localFiles.size} Local Files"
    }

    var cacheBytes by remember {
        mutableStateOf(
            File(context.cacheDir, "tdlib_files").let { dir ->
                if (dir.exists()) dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } else 0L
            }
        )
    }
    var artworkCacheBytes by remember {
        mutableStateOf(
            File(context.cacheDir, "artwork_cache").let { dir ->
                if (dir.exists()) dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } else 0L
            }
        )
    }
    var updateStatus by remember { mutableStateOf("Current v${BuildConfig.VERSION_NAME}") }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    val internalFocusRequester = remember { FocusRequester() }
    val firstFocusRequester = externalFirstFocusRequester ?: internalFocusRequester

    LaunchedEffect(embeddedInTabs) {
        if (!embeddedInTabs) {
            runCatching { firstFocusRequester.requestFocus() }
        }
    }

    val useLiquidGlass = LocalLiquidGlassEnabled.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (useLiquidGlass) {
                    Modifier.background(
                        Brush.radialGradient(
                            colors = listOf(Color(0xFF0E1828), Color(0xFF060910), Color.Black)
                        )
                    )
                } else {
                    Modifier.background(Color.Black)
                }
            )
            .padding(
                start = TvMetrics.SafeHorizontal,
                end = TvMetrics.SafeHorizontal,
                top = if (embeddedInTabs) TvMetrics.TopBarHeight + TvMetrics.SafeVertical + 18.dp else TvMetrics.SafeVertical,
                bottom = TvMetrics.SafeVertical
            ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!embeddedInTabs) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                TvFrostedPillButton(
                    label = "Back",
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    onClick = onBack,
                    focusRequester = firstFocusRequester
                )
                Text(
                    text = "Settings",
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                val statusText = when (connectionState) {
                    is ConnectionState.Connected -> "Connected • API ID ${credentials.apiId} • Dedicated bot token recommended per TV"
                    is ConnectionState.Connecting -> "Connecting to Telegram..."
                    is ConnectionState.Error -> "Error: ${connectionState.message}"
                    else -> "Disconnected"
                }
                TvSettingsRow(
                    icon = Icons.Rounded.Key,
                    title = "Telegram Credentials & Connection",
                    subtitle = statusText,
                    actionLabel = "Edit Keys",
                    onClick = onEditKeys,
                    modifier = if (embeddedInTabs) Modifier.focusRequester(firstFocusRequester) else Modifier
                )
            }

            item {
                TvSettingsRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "Apple Liquid Glass",
                    subtitle = "Translucent specular glass surfaces & ambient depth across the app",
                    actionLabel = if (liquidGlassEnabled) "ON" else "OFF",
                    onClick = {
                        coroutineScope.launch {
                            credentialsRepository?.setLiquidGlassEnabled(!liquidGlassEnabled)
                        }
                    }
                )
            }

            item {
                TvSettingsRow(
                    icon = Icons.Rounded.CleaningServices,
                    title = "Auto-Clear Watched Streams",
                    subtitle = "Automatically free temporary stream cache after playback",
                    actionLabel = if (autoClearWatched) "ON" else "OFF",
                    onClick = {
                        coroutineScope.launch {
                            credentialsRepository?.setAutoClearWatchedStreams(!autoClearWatched)
                        }
                    }
                )
            }

            item {
                val previewBg = when (subtitlePrefs.bgStyle) {
                    SubtitleBgStyle.TRANSPARENT -> Color.Transparent
                    SubtitleBgStyle.SOLID_DARK -> Color.Black.copy(alpha = subtitlePrefs.bgAlpha.coerceAtLeast(0.75f))
                    SubtitleBgStyle.FROSTED_GLASS -> Color(0xFF1E222D).copy(alpha = subtitlePrefs.bgAlpha)
                    SubtitleBgStyle.LIQUID_GLASS -> Color(0xFF283044).copy(alpha = subtitlePrefs.bgAlpha)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF101218))
                        .border(0.75.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                        .padding(vertical = 14.dp, horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Sample Subtitle Preview • NyxPlayer",
                        color = Color(subtitlePrefs.textColor.toInt()),
                        fontSize = subtitlePrefs.fontSizeSp.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(previewBg)
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }

            item {
                val nextSize = when {
                    subtitlePrefs.fontSizeSp < 20f -> 20f
                    subtitlePrefs.fontSizeSp < 22f -> 22f
                    subtitlePrefs.fontSizeSp < 26f -> 26f
                    subtitlePrefs.fontSizeSp < 30f -> 30f
                    else -> 18f
                }
                TvSettingsRow(
                    icon = Icons.Rounded.Subtitles,
                    title = "Subtitle Text Size",
                    subtitle = "Current: ${subtitlePrefs.fontSizeSp.toInt()} sp",
                    actionLabel = "${subtitlePrefs.fontSizeSp.toInt()} sp",
                    onClick = {
                        coroutineScope.launch {
                            credentialsRepository?.setSubtitleFontSizeSp(nextSize)
                        }
                    }
                )
            }

            item {
                val colorOptions = listOf(
                    0xFFFFFFFFL to "White",
                    0xFFFFE066L to "Yellow",
                    0xFF7CE8FFL to "Cyan",
                    0xFF98FB98L to "Green"
                )
                val currentIdx = colorOptions.indexOfFirst { it.first == subtitlePrefs.textColor }.coerceAtLeast(0)
                val nextColor = colorOptions[(currentIdx + 1) % colorOptions.size]
                TvSettingsRow(
                    icon = Icons.Rounded.Subtitles,
                    title = "Subtitle Text Color",
                    subtitle = "Cycle between White, Yellow, Cyan, and Green",
                    actionLabel = colorOptions[currentIdx].second,
                    onClick = {
                        coroutineScope.launch {
                            credentialsRepository?.setSubtitleTextColor(nextColor.first)
                        }
                    }
                )
            }

            item {
                val nextBg = when (subtitlePrefs.bgStyle) {
                    SubtitleBgStyle.FROSTED_GLASS -> SubtitleBgStyle.LIQUID_GLASS
                    SubtitleBgStyle.LIQUID_GLASS -> SubtitleBgStyle.SOLID_DARK
                    SubtitleBgStyle.SOLID_DARK -> SubtitleBgStyle.TRANSPARENT
                    SubtitleBgStyle.TRANSPARENT -> SubtitleBgStyle.FROSTED_GLASS
                }
                TvSettingsRow(
                    icon = Icons.Rounded.Subtitles,
                    title = "Subtitle Background Style",
                    subtitle = "Cycle Frosted Glass, Liquid Glass, Solid Dark, Transparent",
                    actionLabel = subtitlePrefs.bgStyle.name.replace('_', ' '),
                    onClick = {
                        coroutineScope.launch {
                            credentialsRepository?.setSubtitleBgStyle(nextBg)
                        }
                    }
                )
            }

            item {
                val alphaSteps = listOf(0f to "0%", 0.35f to "35%", 0.58f to "58%", 0.80f to "80%")
                val currentIdx = alphaSteps.indices.minByOrNull { kotlin.math.abs(alphaSteps[it].first - subtitlePrefs.bgAlpha) } ?: 2
                val nextAlpha = alphaSteps[(currentIdx + 1) % alphaSteps.size]
                TvSettingsRow(
                    icon = Icons.Rounded.Subtitles,
                    title = "Subtitle Background Opacity",
                    subtitle = "Adjust subtitle box transparency",
                    actionLabel = alphaSteps[currentIdx].second,
                    onClick = {
                        coroutineScope.launch {
                            credentialsRepository?.setSubtitleBgAlpha(nextAlpha.first)
                        }
                    }
                )
            }

            item {
                val padSteps = listOf(24f, 36f, 48f, 64f)
                val currentIdx = padSteps.indices.minByOrNull { kotlin.math.abs(padSteps[it] - subtitlePrefs.bottomPaddingDp) } ?: 1
                val nextPad = padSteps[(currentIdx + 1) % padSteps.size]
                TvSettingsRow(
                    icon = Icons.Rounded.Subtitles,
                    title = "Subtitle Bottom Padding",
                    subtitle = "Distance from the bottom of the TV screen",
                    actionLabel = "${padSteps[currentIdx].toInt()} dp",
                    onClick = {
                        coroutineScope.launch {
                            credentialsRepository?.setSubtitleBottomPaddingDp(nextPad)
                        }
                    }
                )
            }

            item {
                TvSettingsRow(
                    icon = Icons.Rounded.Subtitles,
                    title = "Auto-Select Embedded Subtitles",
                    subtitle = "Automatically enable matching embedded track on start",
                    actionLabel = if (subtitlePrefs.autoSelectEmbeddedSubtitles) "ON" else "OFF",
                    onClick = {
                        coroutineScope.launch {
                            credentialsRepository?.setAutoSelectEmbeddedSubtitles(!subtitlePrefs.autoSelectEmbeddedSubtitles)
                        }
                    }
                )
            }

            item {
                TvSettingsRow(
                    icon = Icons.Rounded.Subtitles,
                    title = "Auto-Download Online Subtitles",
                    subtitle = "Fetch subtitles automatically when none are embedded",
                    actionLabel = if (subtitlePrefs.autoDownloadOnlineSubtitles) "ON" else "OFF",
                    onClick = {
                        coroutineScope.launch {
                            credentialsRepository?.setAutoDownloadOnlineSubtitles(!subtitlePrefs.autoDownloadOnlineSubtitles)
                        }
                    }
                )
            }

            item {
                val nextPriority = if (subtitlePrefs.subtitleSourcePriority == SubtitlePriority.EMBEDDED_FIRST) {
                    SubtitlePriority.ONLINE_FIRST
                } else {
                    SubtitlePriority.EMBEDDED_FIRST
                }
                TvSettingsRow(
                    icon = Icons.Rounded.Subtitles,
                    title = "Subtitle Source Priority",
                    subtitle = "Choose Embedded First or Online First",
                    actionLabel = if (subtitlePrefs.subtitleSourcePriority == SubtitlePriority.EMBEDDED_FIRST) {
                        "Embedded"
                    } else {
                        "Online"
                    },
                    onClick = {
                        coroutineScope.launch {
                            credentialsRepository?.setSubtitleSourcePriority(nextPriority)
                        }
                    }
                )
            }

            item {
                val langs = listOf("en", "hi", "es", "fr", "de", "ja", "ko")
                val idx = langs.indexOf(subtitlePrefs.preferredSubtitleLanguage.lowercase()).coerceAtLeast(0)
                val nextLang = langs[(idx + 1) % langs.size]
                TvSettingsRow(
                    icon = Icons.Rounded.Subtitles,
                    title = "Preferred Subtitle Language",
                    subtitle = "Used for auto-selecting embedded & online subtitles",
                    actionLabel = langs[idx].uppercase(),
                    onClick = {
                        coroutineScope.launch {
                            credentialsRepository?.setPreferredSubtitleLanguage(nextLang)
                        }
                    }
                )
            }

            item {
                TvSettingsRow(
                    icon = Icons.Rounded.Subtitles,
                    title = "Auto-Sync Subtitles",
                    subtitle = "Offline speech & embedded cue auto-alignment",
                    actionLabel = if (subtitlePrefs.autoSyncSubtitles) "ON" else "OFF",
                    onClick = {
                        coroutineScope.launch {
                            credentialsRepository?.setAutoSyncSubtitles(!subtitlePrefs.autoSyncSubtitles)
                        }
                    }
                )
            }

            item {
                TvSettingsRow(
                    icon = Icons.Rounded.Refresh,
                    title = "Library Stats",
                    subtitle = libraryStats,
                    actionLabel = "${mediaItems.size} Total",
                    onClick = {
                        onRefreshAllMetadata()
                        Toast.makeText(context, "Refreshing metadata...", Toast.LENGTH_SHORT).show()
                    }
                )
            }

            item {
                TvSettingsRow(
                    icon = Icons.Rounded.Refresh,
                    title = "Refresh All Metadata",
                    subtitle = "Re-fetch TMDB & Fanart.tv posters and ClearLogos",
                    actionLabel = "Refresh",
                    onClick = {
                        onRefreshAllMetadata()
                        Toast.makeText(context, "Refreshing metadata...", Toast.LENGTH_SHORT).show()
                    }
                )
            }

            item {
                TvSettingsRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "Apple Liquid Glass",
                    subtitle = "Translucent specular glass surfaces & ambient depth across the app",
                    actionLabel = if (liquidGlassEnabled) "ON" else "OFF",
                    onClick = {
                        coroutineScope.launch {
                            credentialsRepository?.setLiquidGlassEnabled(!liquidGlassEnabled)
                        }
                    }
                )
            }

            item {
                TvSettingsRow(
                    icon = Icons.Rounded.CleaningServices,
                    title = "Clear Stream Cache",
                    subtitle = "Currently using ${formatFileSize(cacheBytes)}",
                    actionLabel = "Clear",
                    onClick = {
                        val dir = File(context.cacheDir, "tdlib_files")
                        if (dir.exists()) {
                            dir.listFiles()?.forEach { it.deleteRecursively() }
                        }
                        cacheBytes = 0L
                        Toast.makeText(context, "Stream cache cleared", Toast.LENGTH_SHORT).show()
                    }
                )
            }

            item {
                TvSettingsRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "Apple Liquid Glass",
                    subtitle = "Translucent specular glass surfaces & ambient depth across the app",
                    actionLabel = if (liquidGlassEnabled) "ON" else "OFF",
                    onClick = {
                        coroutineScope.launch {
                            credentialsRepository?.setLiquidGlassEnabled(!liquidGlassEnabled)
                        }
                    }
                )
            }

            item {
                TvSettingsRow(
                    icon = Icons.Rounded.CleaningServices,
                    title = "Clear Artwork Cache",
                    subtitle = "Currently using ${formatFileSize(artworkCacheBytes)}",
                    actionLabel = "Clear",
                    onClick = {
                        val dir = File(context.cacheDir, "artwork_cache")
                        if (dir.exists()) {
                            dir.listFiles()?.forEach { it.deleteRecursively() }
                        }
                        artworkCacheBytes = 0L
                        Toast.makeText(context, "Artwork cache cleared", Toast.LENGTH_SHORT).show()
                    }
                )
            }

            item {
                TvSettingsRow(
                    icon = Icons.Rounded.SystemUpdate,
                    title = "Check for Updates",
                    subtitle = updateStatus,
                    actionLabel = if (isCheckingUpdate) "Checking..." else "Check",
                    onClick = {
                        if (!isCheckingUpdate) {
                            isCheckingUpdate = true
                            coroutineScope.launch {
                                val msg = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val conn = (URL("https://api.github.com/repos/arjid200/NYXplayer/releases/latest")
                                            .openConnection() as HttpURLConnection).apply {
                                            connectTimeout = 5_000
                                            readTimeout = 5_000
                                            setRequestProperty("Accept", "application/vnd.github+json")
                                        }
                                        val code = conn.responseCode
                                        if (code == 200) {
                                            val body = conn.inputStream.bufferedReader().use { it.readText() }
                                            val tag = JSONObject(body).optString("tag_name").removePrefix("v").trim()
                                            if (tag.isBlank() || tag == BuildConfig.VERSION_NAME) {
                                                "Up to date (v${BuildConfig.VERSION_NAME})"
                                            } else {
                                                "Update available: v$tag (current v${BuildConfig.VERSION_NAME})"
                                            }
                                        } else {
                                            "No published releases yet (v${BuildConfig.VERSION_NAME})"
                                        }
                                    }.getOrElse { "Update check failed: ${it.localizedMessage ?: "network error"}" }
                                }
                                updateStatus = msg
                                isCheckingUpdate = false
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                )
            }

            item {
                TvSettingsRow(
                    icon = Icons.Rounded.DeleteOutline,
                    title = if (confirmReset) "Confirm Sign Out & Reset Database?" else "Sign Out & Reset Database",
                    subtitle = "NyxPlayer v${BuildConfig.VERSION_NAME} • TV Edition",
                    actionLabel = if (confirmReset) "Confirm Reset" else "Reset",
                    isDestructive = true,
                    onClick = {
                        if (!confirmReset) {
                            confirmReset = true
                        } else {
                            onResetDatabase()
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun TvSettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val useLiquidGlass = LocalLiquidGlassEnabled.current
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = if (isFocused) Color.White.copy(alpha = 0.20f) else Color(0xFF18181C)
    val borderColor = if (isFocused) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.12f)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (useLiquidGlass) {
                    Modifier.liquidGlass(
                        shape = RoundedCornerShape(14.dp),
                        tintColor = if (isFocused) Color(0xFF28344B).copy(alpha = 0.62f) else Color(0xFF1A2233).copy(alpha = 0.42f),
                        focused = isFocused,
                        borderWidth = if (isFocused) 2.dp else 1.dp
                    )
                } else {
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(bgColor)
                        .border(if (isFocused) 2.dp else 0.75.dp, borderColor, RoundedCornerShape(14.dp))
                }
            )
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp &&
                    (event.key.nativeKeyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
                        event.key.nativeKeyCode == android.view.KeyEvent.KEYCODE_ENTER)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isDestructive) AppleTvColors.ErrorRed else Color.White,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = if (isDestructive) AppleTvColors.ErrorRed else Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = AppleTvColors.TextSecondary,
                fontSize = 12.sp
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White.copy(alpha = 0.14f))
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(
                text = actionLabel,
                color = if (isDestructive) AppleTvColors.ErrorRed else Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
