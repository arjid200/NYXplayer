package com.nyxplayer.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import com.nyxplayer.app.data.SubtitleAppearancePrefs
import com.nyxplayer.app.data.SubtitleBgStyle
import com.nyxplayer.app.data.SubtitlePriority
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyxplayer.app.NyxApplication
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nyxplayer.app.BuildConfig
import com.nyxplayer.app.data.UserCredentials
import com.nyxplayer.app.share.ApkSharer
import com.nyxplayer.app.tdlib.ConnectionState
import com.nyxplayer.app.ui.theme.AppleTvColors
import com.nyxplayer.app.ui.theme.frostedGlass
import java.io.File

@Composable
fun SettingsScreen(
    credentials: UserCredentials,
    connectionState: ConnectionState,
    currentFolderLabel: String,
    isCustomFolder: Boolean,
    onSelectFolder: (Uri) -> Unit,
    onResetFolder: () -> Unit,
    onBack: () -> Unit,
    onEditKeys: () -> Unit,
    onResetDatabase: () -> Unit,
    modifier: Modifier = Modifier,
    onRefreshAllMetadata: () -> Unit = {}
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val app = remember(context) { context.applicationContext as? NyxApplication }
    val streamCacheManager = app?.streamCacheManager
    val credentialsRepository = app?.credentialsRepository
    val autoClearWatchedStreams by (credentialsRepository?.autoClearWatchedStreamsFlow
        ?: remember { MutableStateFlow(true) })
        .collectAsStateWithLifecycle(initialValue = true)
    val subtitleAppearance by (credentialsRepository?.subtitleAppearanceFlow
        ?: remember { MutableStateFlow(SubtitleAppearancePrefs()) })
        .collectAsStateWithLifecycle(initialValue = SubtitleAppearancePrefs())

    var showShareGuide by rememberSaveable { mutableStateOf(false) }

    var streamCacheBytes by remember { mutableLongStateOf(computeStreamCacheBytes(context)) }
    LaunchedEffect(streamCacheManager) {
        streamCacheBytes = streamCacheManager?.computeTemporaryCacheBytes() ?: computeStreamCacheBytes(context)
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            onSelectFolder(treeUri)
        }
    }

    var isIgnoringBattery by remember { mutableStateOf(checkBatteryIgnored(context)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isIgnoringBattery = checkBatteryIgnored(context)
                coroutineScope.launch {
                    streamCacheBytes = streamCacheManager?.computeTemporaryCacheBytes()
                        ?: computeStreamCacheBytes(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AppleTvColors.Background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .frostedGlass(CircleShape)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = AppleTvColors.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = "Settings",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppleTvColors.TextPrimary
                )
            }

            // Section 1: TELEGRAM BOT & SECURITY
            AppleTvSettingsGroup(title = "TELEGRAM BOT & SECURITY") {
                val maskedToken = remember(credentials.botToken) {
                    val t = credentials.botToken
                    if (t.length > 10) "${t.take(6)}••••${t.takeLast(4)}" else "••••••••"
                }
                AppleTvSettingsSummaryRow(
                    label = "Bot Token",
                    value = maskedToken,
                    statusDot = if (connectionState is ConnectionState.Connected) AppleTvColors.Emerald else AppleTvColors.Amber
                )
                AppleTvHairline()
                AppleTvSettingsSummaryRow(
                    label = "API ID",
                    value = credentials.apiId.toString()
                )
                AppleTvHairline()
                AppleTvSettingsSummaryRow(
                    label = "Allowed User IDs",
                    value = if (credentials.isLockedToUser) {
                        val allIds = (listOf(credentials.allowedUserId) + credentials.secondaryAllowedUserIds)
                            .filter { it > 0L }
                            .joinToString(", ")
                        "Locked ($allIds)"
                    } else {
                        "Unlocked"
                    },
                    badgeColor = if (credentials.isLockedToUser) AppleTvColors.Emerald else AppleTvColors.Amber
                )
                AppleTvHairline()
                AppleTvActionRow(
                    icon = Icons.Rounded.Lock,
                    title = "Edit Bot Keys & User ID Lock",
                    onClick = onEditKeys
                )
            }

            // Section 2: APPEARANCE & ARTWORK
            AppleTvSettingsGroup(title = "APPEARANCE & ARTWORK") {
                val liquidGlassEnabled by (credentialsRepository?.liquidGlassEnabledFlow
                    ?: remember { MutableStateFlow(false) })
                    .collectAsStateWithLifecycle(initialValue = false)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Apple Liquid Glass",
                            color = AppleTvColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Translucent specular glass surfaces",
                            color = AppleTvColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = liquidGlassEnabled,
                        onCheckedChange = { enabled ->
                            coroutineScope.launch {
                                credentialsRepository?.setLiquidGlassEnabled(enabled)
                            }
                        }
                    )
                }
                AppleTvHairline()
                AppleTvSettingsSummaryRow(
                    label = "Artwork Engine",
                    value = "Built-In (TMDB + Fanart.tv)",
                    statusDot = AppleTvColors.Emerald
                )
                AppleTvHairline()
                AppleTvActionRow(
                    icon = Icons.Rounded.Refresh,
                    title = "Refresh Artwork Metadata",
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onRefreshAllMetadata()
                        Toast.makeText(context, "Refreshing metadata & artwork...", Toast.LENGTH_SHORT).show()
                    }
                )
            }

            // Section 3: DOWNLOADS & STORAGE
            AppleTvSettingsGroup(title = "DOWNLOADS & STORAGE") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { folderPickerLauncher.launch(null) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = AppleTvColors.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "Download Folder",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = AppleTvColors.TextPrimary
                            )
                            Text(
                                text = currentFolderLabel,
                                fontSize = 12.sp,
                                color = AppleTvColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (isCustomFolder) "Change" else "Default",
                            fontSize = 13.sp,
                            color = AppleTvColors.TextSecondary
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = AppleTvColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (isCustomFolder) {
                    AppleTvHairline()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onResetFolder()
                            }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Reset to Downloads/NyxPlayer",
                            fontSize = 14.sp,
                            color = AppleTvColors.CyanAccent
                        )
                    }
                }
                AppleTvHairline()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            coroutineScope.launch {
                                streamCacheBytes = streamCacheManager?.clearAllTemporaryStreamCache()
                                    ?: run {
                                        clearStreamCache(context)
                                        computeStreamCacheBytes(context)
                                    }
                                Toast.makeText(context, "Stream cache cleared", Toast.LENGTH_SHORT).show()
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CleaningServices,
                            contentDescription = null,
                            tint = AppleTvColors.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Clear Stream Cache",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppleTvColors.TextPrimary
                        )
                    }
                    Text(
                        text = formatFileSize(streamCacheBytes),
                        fontSize = 13.sp,
                        color = AppleTvColors.TextSecondary
                    )
                }
                AppleTvHairline()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Auto-Clear Watched Streams",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppleTvColors.TextPrimary
                        )
                        Text(
                            text = "Purge finished stream chunks (≥ 90%) while keeping downloads",
                            fontSize = 12.sp,
                            color = AppleTvColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = autoClearWatchedStreams,
                        onCheckedChange = { enabled ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            coroutineScope.launch {
                                credentialsRepository?.setAutoClearWatchedStreams(enabled)
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = AppleTvColors.Emerald,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = Color(0xFF39393D),
                            uncheckedBorderColor = Color.Transparent
                        )
                    )
                }
                AppleTvHairline()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BatteryChargingFull,
                            contentDescription = null,
                            tint = AppleTvColors.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Unrestricted Battery",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppleTvColors.TextPrimary
                        )
                    }
                    Switch(
                        checked = isIgnoringBattery,
                        onCheckedChange = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val intent = Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:${context.packageName}")
                            )
                            context.startActivity(intent)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = AppleTvColors.Emerald,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = Color(0xFF39393D),
                            uncheckedBorderColor = Color.Transparent
                        )
                    )
                }
                AppleTvHairline()
                AppleTvActionRow(
                    icon = Icons.Rounded.Share,
                    title = "Friend Setup Guide & Share APK",
                    onClick = { showShareGuide = true }
                )
            }

            // Subtitles Group
            AppleTvSettingsGroup(title = "SUBTITLES") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Preferred Language",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = AppleTvColors.TextPrimary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "en" to "English"
                        ).forEach { (code, label) ->
                            val selected = subtitleAppearance.preferredSubtitleLanguage == code
                            Surface(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    coroutineScope.launch {
                                        credentialsRepository?.setPreferredSubtitleLanguage(code)
                                    }
                                },
                                shape = CircleShape,
                                color = if (selected) AppleTvColors.TextPrimary else Color.White.copy(alpha = 0.08f),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) AppleTvColors.Background else AppleTvColors.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
                AppleTvHairline()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Auto-Select From File (No Download)",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppleTvColors.TextPrimary
                        )
                        Text(
                            text = "Select embedded subtitle in preferred language automatically",
                            fontSize = 12.sp,
                            color = AppleTvColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = subtitleAppearance.autoSelectEmbeddedSubtitles,
                        onCheckedChange = { enabled ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            coroutineScope.launch {
                                credentialsRepository?.setAutoSelectEmbeddedSubtitles(enabled)
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = AppleTvColors.Emerald,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = Color(0xFF39393D),
                            uncheckedBorderColor = Color.Transparent
                        )
                    )
                }
                AppleTvHairline()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Auto-Sync Subtitles",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppleTvColors.TextPrimary
                        )
                        Text(
                            text = "Automatically align downloaded or external subtitles to speech",
                            fontSize = 12.sp,
                            color = AppleTvColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = subtitleAppearance.autoSyncSubtitles,
                        onCheckedChange = { enabled ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            coroutineScope.launch {
                                credentialsRepository?.setAutoSyncSubtitles(enabled)
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = AppleTvColors.Emerald,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = Color(0xFF39393D),
                            uncheckedBorderColor = Color.Transparent
                        )
                    )
                }
                AppleTvHairline()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Auto-Download Online Subtitles",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppleTvColors.TextPrimary
                        )
                        Text(
                            text = "Search and download online subtitles in preferred language",
                            fontSize = 12.sp,
                            color = AppleTvColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = subtitleAppearance.autoDownloadOnlineSubtitles,
                        onCheckedChange = { enabled ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            coroutineScope.launch {
                                credentialsRepository?.setAutoDownloadOnlineSubtitles(enabled)
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = AppleTvColors.Emerald,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = Color(0xFF39393D),
                            uncheckedBorderColor = Color.Transparent
                        )
                    )
                }
                if (subtitleAppearance.autoSelectEmbeddedSubtitles && subtitleAppearance.autoDownloadOnlineSubtitles) {
                    AppleTvHairline()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Priority Order",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppleTvColors.TextPrimary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                SubtitlePriority.EMBEDDED_FIRST to "File First",
                                SubtitlePriority.ONLINE_FIRST to "Online First"
                            ).forEach { (prio, label) ->
                                val selected = subtitleAppearance.subtitleSourcePriority == prio
                                Surface(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        coroutineScope.launch {
                                            credentialsRepository?.setSubtitleSourcePriority(prio)
                                        }
                                    },
                                    shape = CircleShape,
                                    color = if (selected) AppleTvColors.TextPrimary else Color.White.copy(alpha = 0.08f),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = label,
                                        color = if (selected) AppleTvColors.Background else AppleTvColors.TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        modifier = Modifier.padding(vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                AppleTvHairline()
                // Live Mini-Preview & Default Appearance Controls
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Default Subtitle Appearance",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = AppleTvColors.TextPrimary
                    )
                    // Live 16:9 Mini-Player Preview Frame
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xFF1A2230), Color(0xFF101319), Color(0xFF231D2B))
                                )
                            )
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        val previewBg = when (subtitleAppearance.bgStyle) {
                            SubtitleBgStyle.TRANSPARENT -> Modifier
                            SubtitleBgStyle.FROSTED_GLASS -> Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color(0xFF3A3A42).copy(alpha = 0.46f),
                                            Color(0xFF26262C).copy(alpha = 0.54f)
                                        )
                                    )
                                )
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(0.75.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
                            SubtitleBgStyle.LIQUID_GLASS -> Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.24f),
                                            Color(0xFF2A2A32).copy(alpha = 0.34f),
                                            Color.White.copy(alpha = 0.14f)
                                        )
                                    )
                                )
                                .border(
                                    width = 1.dp,
                                    brush = Brush.verticalGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.55f),
                                            Color.White.copy(alpha = 0.15f),
                                            Color.White.copy(alpha = 0.38f)
                                        )
                                    ),
                                    shape = RoundedCornerShape(16.dp)
                                )
                            SubtitleBgStyle.SOLID_DARK -> Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black.copy(alpha = 0.85f))
                        }
                        Box(
                            modifier = Modifier
                                .padding(bottom = (subtitleAppearance.bottomPaddingDp * 0.48f).dp)
                                .then(previewBg)
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = "Sample subtitle appearance",
                                color = Color(subtitleAppearance.textColor),
                                fontSize = subtitleAppearance.fontSizeSp.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                style = if (subtitleAppearance.bgStyle == SubtitleBgStyle.TRANSPARENT) {
                                    TextStyle(
                                        shadow = Shadow(
                                            color = Color.Black,
                                            offset = Offset(1.5f, 1.5f),
                                            blurRadius = 4f
                                        )
                                    )
                                } else {
                                    TextStyle.Default
                                }
                            )
                        }
                    }

                    // Font Size Stepper + Slider (12sp..40sp)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Font Size",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = AppleTvColors.TextPrimary
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    onClick = {
                                        coroutineScope.launch {
                                            credentialsRepository?.setSubtitleFontSizeSp(
                                                (subtitleAppearance.fontSizeSp - 2f).coerceIn(12f, 40f)
                                            )
                                        }
                                    },
                                    shape = CircleShape,
                                    color = Color.White.copy(alpha = 0.12f)
                                ) {
                                    Text(
                                        text = "-",
                                        color = AppleTvColors.TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }
                                Text(
                                    text = "${subtitleAppearance.fontSizeSp.toInt()}sp",
                                    color = AppleTvColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                                Surface(
                                    onClick = {
                                        coroutineScope.launch {
                                            credentialsRepository?.setSubtitleFontSizeSp(
                                                (subtitleAppearance.fontSizeSp + 2f).coerceIn(12f, 40f)
                                            )
                                        }
                                    },
                                    shape = CircleShape,
                                    color = Color.White.copy(alpha = 0.12f)
                                ) {
                                    Text(
                                        text = "+",
                                        color = AppleTvColors.TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                        Slider(
                            value = subtitleAppearance.fontSizeSp,
                            onValueChange = { newVal ->
                                coroutineScope.launch {
                                    credentialsRepository?.setSubtitleFontSizeSp(newVal)
                                }
                            },
                            valueRange = 12f..40f,
                            colors = SliderDefaults.colors(
                                thumbColor = AppleTvColors.TextPrimary,
                                activeTrackColor = AppleTvColors.CyanAccent,
                                inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                            )
                        )
                    }

                    // Background Style Pills
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "Transparent" to SubtitleBgStyle.TRANSPARENT,
                            "Frosted" to SubtitleBgStyle.FROSTED_GLASS,
                            "Liquid" to SubtitleBgStyle.LIQUID_GLASS,
                            "Dark" to SubtitleBgStyle.SOLID_DARK
                        ).forEach { (label, styleVal) ->
                            val selected = subtitleAppearance.bgStyle == styleVal
                            Surface(
                                onClick = {
                                    coroutineScope.launch {
                                        credentialsRepository?.setSubtitleBgStyle(styleVal)
                                    }
                                },
                                shape = CircleShape,
                                color = if (selected) AppleTvColors.TextPrimary else Color.White.copy(alpha = 0.08f),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) AppleTvColors.Background else AppleTvColors.TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    // Text Color Swatches
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Text Color",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppleTvColors.TextPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(
                                0xFFFFFFFFL,
                                0xFFFFD60AL,
                                0xFF64D2FFL,
                                0xFF30D158L
                            ).forEach { colorArgb ->
                                val selected = subtitleAppearance.textColor == colorArgb
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(Color(colorArgb))
                                        .border(
                                            width = if (selected) 2.5.dp else 1.dp,
                                            color = if (selected) AppleTvColors.CyanAccent else Color.White.copy(alpha = 0.25f),
                                            shape = CircleShape
                                        )
                                        .clickable {
                                            coroutineScope.launch {
                                                credentialsRepository?.setSubtitleTextColor(colorArgb)
                                            }
                                        }
                                )
                            }
                        }
                    }

                    // Vertical Position Control
                    val posDp = subtitleAppearance.bottomPaddingDp.toInt()
                    val posLabel = when {
                        posDp <= 22 -> "Low (${posDp}dp)"
                        posDp in 32..40 -> "Default (${posDp}dp)"
                        posDp >= 80 -> "High (${posDp}dp)"
                        else -> "${posDp}dp"
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Vertical Position",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = AppleTvColors.TextPrimary
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    onClick = {
                                        coroutineScope.launch {
                                            credentialsRepository?.setSubtitleBottomPaddingDp(
                                                (subtitleAppearance.bottomPaddingDp - 4f).coerceIn(12f, 140f)
                                            )
                                        }
                                    },
                                    shape = CircleShape,
                                    color = Color.White.copy(alpha = 0.12f)
                                ) {
                                    Text(
                                        text = "-",
                                        color = AppleTvColors.TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                    )
                                }
                                Text(
                                    text = posLabel,
                                    color = AppleTvColors.TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                                Surface(
                                    onClick = {
                                        coroutineScope.launch {
                                            credentialsRepository?.setSubtitleBottomPaddingDp(
                                                (subtitleAppearance.bottomPaddingDp + 4f).coerceIn(12f, 140f)
                                            )
                                        }
                                    },
                                    shape = CircleShape,
                                    color = Color.White.copy(alpha = 0.12f)
                                ) {
                                    Text(
                                        text = "+",
                                        color = AppleTvColors.TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                        Slider(
                            value = subtitleAppearance.bottomPaddingDp,
                            onValueChange = { newVal ->
                                coroutineScope.launch {
                                    credentialsRepository?.setSubtitleBottomPaddingDp(newVal)
                                }
                            },
                            valueRange = 12f..140f,
                            colors = SliderDefaults.colors(
                                thumbColor = AppleTvColors.TextPrimary,
                                activeTrackColor = AppleTvColors.CyanAccent,
                                inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                            )
                        )
                    }

                    // Reset to Default
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Surface(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                coroutineScope.launch {
                                    credentialsRepository?.resetSubtitleAppearanceDefaults()
                                }
                            },
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.08f)
                        ) {
                            Text(
                                text = "Reset to Default",
                                color = AppleTvColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            // Destructive Reset Group
            Surface(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onResetDatabase()
                },
                shape = RoundedCornerShape(16.dp),
                color = AppleTvColors.CardSurface,
                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.10f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = AppleTvColors.ErrorRed,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Reset Database & Credentials",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppleTvColors.ErrorRed
                    )
                }
            }

            // Compact Creator Footer
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "NyxPlayer v${BuildConfig.VERSION_NAME}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppleTvColors.TextSecondary
                )
                Text(
                    text = "Created by Nyx • Private Telegram Streamer (TDLib + Media3 + Tink)",
                    fontSize = 11.sp,
                    color = AppleTvColors.TextSecondary.copy(alpha = 0.75f)
                )
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showShareGuide) {
        ShareGuideSheet(onDismiss = { showShareGuide = false })
    }
}

@Composable
private fun AppleTvSettingsGroup(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = AppleTvColors.TextSecondary,
            letterSpacing = 0.6.sp,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = AppleTvColors.CardSurface,
            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.10f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column { content() }
        }
    }
}

@Composable
private fun AppleTvSettingsSummaryRow(
    label: String,
    value: String,
    statusDot: Color? = null,
    badgeColor: Color? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = AppleTvColors.TextPrimary
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (statusDot != null) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusDot)
                )
            }
            Text(
                text = value,
                fontSize = 14.sp,
                color = badgeColor ?: AppleTvColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AppleTvActionRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = AppleTvColors.TextPrimary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = AppleTvColors.TextPrimary
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = AppleTvColors.TextSecondary,
            modifier = Modifier.size(18.dp)
        )
    }
}

private fun checkBatteryIgnored(context: Context): Boolean {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.M) return true
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

private fun computeStreamCacheBytes(context: Context): Long {
    val dir = File(context.cacheDir, "tdlib_files")
    if (!dir.exists()) return 0L
    return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}

private fun clearStreamCache(context: Context) {
    val dir = File(context.cacheDir, "tdlib_files")
    if (dir.exists()) {
        dir.listFiles()?.forEach { it.deleteRecursively() }
    }
}
