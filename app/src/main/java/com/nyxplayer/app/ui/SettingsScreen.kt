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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import com.nyxplayer.app.ui.theme.liquidGlass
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
    onSaveMetadataKeys: (String, String) -> Unit = { _, _ -> },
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

    var fanartKeyText by rememberSaveable(credentials.fanartApiKey) {
        mutableStateOf(credentials.fanartApiKey)
    }
    var tmdbKeyText by rememberSaveable(credentials.tmdbApiKey) {
        mutableStateOf(credentials.tmdbApiKey)
    }
    var showFanartKey by rememberSaveable { mutableStateOf(false) }
    var showTmdbKey by rememberSaveable { mutableStateOf(false) }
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
                        .liquidGlass(CircleShape)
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

            // Section 2: ARTWORK & METADATA APIS
            AppleTvSettingsGroup(title = "ARTWORK & METADATA APIS") {
                AppleTvInputRow(
                    label = "Fanart.tv",
                    value = fanartKeyText,
                    onValueChange = { fanartKeyText = it.trim() },
                    placeholder = "Optional API key",
                    isSecret = true,
                    revealed = showFanartKey,
                    onToggleReveal = { showFanartKey = !showFanartKey }
                )
                AppleTvHairline()
                AppleTvInputRow(
                    label = "TMDB Key",
                    value = tmdbKeyText,
                    onValueChange = { tmdbKeyText = it.trim() },
                    placeholder = "Optional API key",
                    isSecret = true,
                    revealed = showTmdbKey,
                    onToggleReveal = { showTmdbKey = !showTmdbKey }
                )
                AppleTvHairline()
                AppleTvActionRow(
                    icon = Icons.Rounded.Refresh,
                    title = "Save Keys & Refresh Artwork",
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSaveMetadataKeys(fanartKeyText, tmdbKeyText)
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
