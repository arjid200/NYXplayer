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
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Subtitles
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
import com.nyxplayer.app.data.UserCredentials
import com.nyxplayer.app.tdlib.ConnectionState
import com.nyxplayer.app.ui.formatFileSize
import com.nyxplayer.app.ui.theme.AppleTvColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File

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
    val subtitlePrefs by (credentialsRepository?.subtitleAppearanceFlow
        ?: remember { MutableStateFlow(SubtitleAppearancePrefs()) })
        .collectAsStateWithLifecycle(initialValue = SubtitleAppearancePrefs())

    var cacheBytes by remember {
        mutableStateOf(
            File(context.cacheDir, "tdlib_files").let { dir ->
                if (dir.exists()) dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } else 0L
            }
        )
    }
    var confirmReset by remember { mutableStateOf(false) }
    val internalFocusRequester = remember { FocusRequester() }
    val firstFocusRequester = externalFirstFocusRequester ?: internalFocusRequester

    LaunchedEffect(embeddedInTabs) {
        if (!embeddedInTabs) {
            runCatching { firstFocusRequester.requestFocus() }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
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
                    is ConnectionState.Connected -> "Connected • API ID ${credentials.apiId}"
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
                val nextSize = when {
                    subtitlePrefs.fontSizeSp < 20f -> 22f
                    subtitlePrefs.fontSizeSp < 24f -> 26f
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
                val nextBg = when (subtitlePrefs.bgStyle) {
                    SubtitleBgStyle.FROSTED_GLASS -> SubtitleBgStyle.SOLID_DARK
                    SubtitleBgStyle.SOLID_DARK -> SubtitleBgStyle.TRANSPARENT
                    else -> SubtitleBgStyle.FROSTED_GLASS
                }
                TvSettingsRow(
                    icon = Icons.Rounded.Subtitles,
                    title = "Subtitle Background Style",
                    subtitle = "Cycle between Frosted Glass, Solid Dark, and Transparent",
                    actionLabel = subtitlePrefs.bgStyle.name.replace('_', ' '),
                    onClick = {
                        coroutineScope.launch {
                            credentialsRepository?.setSubtitleBgStyle(nextBg)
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
                    icon = Icons.Rounded.DeleteOutline,
                    title = if (confirmReset) "Confirm Sign Out & Reset Database?" else "Sign Out & Reset Database",
                    subtitle = "NyxPlayer v${BuildConfig.VERSION_NAME} • Fire TV Edition",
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
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = if (isFocused) Color.White.copy(alpha = 0.20f) else Color(0xFF18181C)
    val borderColor = if (isFocused) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.12f)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(if (isFocused) 2.dp else 0.75.dp, borderColor, RoundedCornerShape(14.dp))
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
