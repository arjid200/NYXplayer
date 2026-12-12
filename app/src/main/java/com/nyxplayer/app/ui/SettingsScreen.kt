package com.nyxplayer.app.ui

import android.content.ClipData
import android.content.ClipboardManager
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nyxplayer.app.BuildConfig
import com.nyxplayer.app.data.UserCredentials
import com.nyxplayer.app.share.ApkSharer
import com.nyxplayer.app.tdlib.ConnectionState
import com.nyxplayer.app.ui.theme.NyxColors
import com.nyxplayer.app.ui.theme.NyxTextStyles
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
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
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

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

    var isIgnoringBattery by remember {
        mutableStateOf(
            (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
                .isIgnoringBatteryOptimizations(context.packageName)
        )
    }
    var copiedGuide by remember { mutableStateOf(false) }

    val apkSizeLabel = remember {
        val bytes = runCatching { File(context.applicationInfo.sourceDir).length() }.getOrDefault(0L)
        if (bytes > 0L) "(${formatFileSize(bytes)})" else ""
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isIgnoringBattery = (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
                    .isIgnoringBatteryOptimizations(context.packageName)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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
                            text = "Settings & Share",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                },
                navigationIcon = {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = NyxColors.SurfaceContainerHigh,
                        border = BorderStroke(1.dp, NyxColors.OutlineVariant),
                        modifier = Modifier
                            .padding(start = 12.dp, end = 6.dp)
                            .size(36.dp)
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to Home Feed",
                                tint = NyxColors.TextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                actions = {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = NyxColors.SurfaceContainerHigh,
                        border = BorderStroke(1.dp, NyxColors.OutlineVariant),
                        modifier = Modifier.padding(end = 12.dp)
                    ) {
                        Text(
                            text = "v${BuildConfig.VERSION_NAME}",
                            style = NyxTextStyles.TabularMono.copy(
                                fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                color = NyxColors.TextSecondary
                            ),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Active Bot & Credentials Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = NyxColors.SurfaceContainer),
                border = BorderStroke(1.dp, NyxColors.OutlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = NyxColors.TertiaryContainer,
                                border = BorderStroke(1.dp, NyxColors.Mint.copy(alpha = 0.4f)),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.SmartToy,
                                        contentDescription = null,
                                        tint = NyxColors.OnTertiaryContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = "TDLib Bot Client",
                                    style = NyxTextStyles.TabularMono.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        color = NyxColors.TextPrimary
                                    )
                                )
                                Text(
                                    text = "Local MTProto • Encrypted",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = NyxColors.TextSecondary
                                )
                            }
                        }

                        val isActive = connectionState is ConnectionState.Connected
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (isActive) NyxColors.TertiaryContainer else NyxColors.SecondaryContainer,
                            border = BorderStroke(
                                1.dp,
                                if (isActive) NyxColors.Mint.copy(alpha = 0.4f) else NyxColors.Azure.copy(alpha = 0.4f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (isActive) NyxColors.Mint else NyxColors.Azure)
                                )
                                Text(
                                    text = if (isActive) "Active" else "Connecting",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isActive) NyxColors.OnTertiaryContainer else NyxColors.AzureBright
                                )
                            }
                        }
                    }

                    // Masked Credentials Rows
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = NyxColors.SurfaceDim,
                        border = BorderStroke(1.dp, NyxColors.OutlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MaskedCredRow(label = "API ID", value = maskApiId(credentials.apiId))
                            HorizontalDivider(color = NyxColors.OutlineVariant)
                            MaskedCredRow(label = "API Hash", value = maskToken(credentials.apiHash))
                            HorizontalDivider(color = NyxColors.OutlineVariant)
                            MaskedCredRow(label = "Bot Token", value = maskBotToken(credentials.botToken))
                            HorizontalDivider(color = NyxColors.OutlineVariant)
                            MaskedCredRow(
                                label = "User Lock",
                                value = if (credentials.allowedUserId != 0L) {
                                    "ID ${credentials.allowedUserId}"
                                } else {
                                    "Any Sender"
                                },
                                valueColor = if (credentials.allowedUserId != 0L) {
                                    NyxColors.AzureBright
                                } else {
                                    NyxColors.TextSecondary
                                }
                            )
                        }
                    }

                    // Edit Keys & Reset Database Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = onEditKeys,
                            shape = RoundedCornerShape(12.dp),
                            color = NyxColors.SurfaceContainerHighest,
                            border = BorderStroke(1.dp, NyxColors.OutlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = null,
                                    tint = NyxColors.TextPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Edit Keys",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = NyxColors.TextPrimary
                                )
                            }
                        }

                        Surface(
                            onClick = onResetDatabase,
                            shape = RoundedCornerShape(12.dp),
                            color = NyxColors.ErrorContainer.copy(alpha = 0.75f),
                            border = BorderStroke(1.dp, NyxColors.ErrorRed.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = null,
                                    tint = NyxColors.OnErrorContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Reset Database",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = NyxColors.OnErrorContainer
                                )
                            }
                        }
                    }
                }
            }

            // Background Downloads / Battery Optimization Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = NyxColors.SurfaceContainer),
                border = BorderStroke(1.dp, NyxColors.OutlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = NyxColors.AmberContainer,
                        border = BorderStroke(1.dp, NyxColors.AmberTag.copy(alpha = 0.4f)),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.BatteryChargingFull,
                                contentDescription = null,
                                tint = NyxColors.AmberTag,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Background Downloads",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = NyxColors.TextPrimary
                        )
                        Text(
                            text = if (isIgnoringBattery) {
                                "Unrestricted background downloads enabled"
                            } else {
                                "Keep large downloads fast in background — Allow Battery Optimization"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = NyxColors.TextSecondary
                        )
                    }
                    Surface(
                        onClick = {
                            if (!isIgnoringBattery) {
                                val intent = Intent(
                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:${context.packageName}")
                                )
                                context.startActivity(intent)
                            }
                        },
                        shape = RoundedCornerShape(50),
                        color = if (isIgnoringBattery) NyxColors.TertiaryContainer else NyxColors.CobaltPrimary,
                        border = BorderStroke(
                            1.dp,
                            if (isIgnoringBattery) NyxColors.Mint.copy(alpha = 0.45f) else NyxColors.CobaltBright.copy(alpha = 0.45f)
                        )
                    ) {
                        Text(
                            text = if (isIgnoringBattery) "Enabled" else "Enable",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isIgnoringBattery) NyxColors.OnTertiaryContainer else Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // App Library & Download Folder Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = NyxColors.SurfaceContainer),
                border = BorderStroke(1.dp, NyxColors.OutlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = NyxColors.PrimaryContainer,
                            border = BorderStroke(1.dp, NyxColors.CobaltBright.copy(alpha = 0.4f)),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.FolderOpen,
                                    contentDescription = null,
                                    tint = NyxColors.CobaltSoft,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "App Library Folder",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = NyxColors.TextPrimary
                            )
                            Text(
                                text = currentFolderLabel,
                                style = NyxTextStyles.TabularMono.copy(
                                    fontSize = MaterialTheme.typography.bodySmall.fontSize,
                                    color = NyxColors.AzureBright
                                )
                            )
                        }
                    }

                    Text(
                        text = "All downloads, renames, deletes, and library sync happen inside this folder.",
                        style = MaterialTheme.typography.bodySmall,
                        color = NyxColors.TextSecondary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { folderPickerLauncher.launch(null) },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, NyxColors.CobaltBright.copy(alpha = 0.5f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = null,
                                tint = NyxColors.AzureBright,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Choose Folder", color = NyxColors.TextPrimary)
                        }

                        if (isCustomFolder) {
                            OutlinedButton(
                                onClick = onResetFolder,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, NyxColors.OutlineVariant)
                            ) {
                                Text("Reset Default", color = NyxColors.TextSecondary)
                            }
                        }
                    }
                }
            }

            // Share NyxPlayer with Friends Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = NyxColors.SurfaceContainerHigh),
                border = BorderStroke(1.dp, NyxColors.OutlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Share NyxPlayer with Friends",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = NyxColors.TextPrimary
                            )
                            Text(
                                text = "Send the universal Android APK directly — zero Play Store or account required.",
                                style = MaterialTheme.typography.bodySmall,
                                color = NyxColors.TextSecondary
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.Android,
                            contentDescription = null,
                            tint = NyxColors.Mint,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Button(
                        onClick = { ApkSharer.shareInstalledApk(context) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NyxColors.CobaltPrimary,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, NyxColors.CobaltBright.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Share Universal APK", fontWeight = FontWeight.SemiBold)
                        if (apkSizeLabel.isNotBlank()) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = apkSizeLabel,
                                style = NyxTextStyles.TabularMono.copy(
                                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                    color = NyxColors.OnPrimaryContainer
                                )
                            )
                        }
                    }

                    // 3-Step Quick Guide Card
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = NyxColors.SurfaceDim,
                        border = BorderStroke(1.dp, NyxColors.OutlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "FRIEND SETUP GUIDE • 3 STEPS",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = NyxColors.CobaltSoft
                            )

                            SettingsStepRow(
                                number = "1",
                                bg = NyxColors.PrimaryContainer,
                                border = NyxColors.CobaltBright.copy(alpha = 0.5f),
                                textColor = NyxColors.OnPrimaryContainer,
                                text = "Message @BotFather on Telegram and send /newbot, then tap Start in your new bot's chat."
                            )
                            SettingsStepRow(
                                number = "2",
                                bg = NyxColors.SecondaryContainer,
                                border = NyxColors.Azure.copy(alpha = 0.5f),
                                textColor = NyxColors.AzureBright,
                                text = "Copy your personal HTTP API Token and API ID / Hash from my.telegram.org."
                            )
                            SettingsStepRow(
                                number = "3",
                                bg = NyxColors.TertiaryContainer,
                                border = NyxColors.Mint.copy(alpha = 0.5f),
                                textColor = NyxColors.OnTertiaryContainer,
                                text = "Paste keys into NyxPlayer, forward any video to your bot, and stream instantly."
                            )

                            OutlinedButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(
                                        ClipData.newPlainText(
                                            "NyxPlayer Setup Guide",
                                            ApkSharer.buildFriendQuickStartGuide()
                                        )
                                    )
                                    copiedGuide = true
                                    Toast.makeText(
                                        context,
                                        "Setup guide copied to clipboard",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, NyxColors.OutlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = if (copiedGuide) Icons.Default.Check else Icons.Default.ContentCopy,
                                    contentDescription = null,
                                    tint = if (copiedGuide) NyxColors.Mint else NyxColors.AzureBright,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (copiedGuide) "Guide Copied!" else "Copy Guide Text",
                                    color = if (copiedGuide) NyxColors.Mint else NyxColors.TextPrimary
                                )
                            }
                        }
                    }
                }
            }

            // Compact Creator & About Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = NyxColors.SurfaceContainer),
                border = BorderStroke(1.dp, NyxColors.OutlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Created by Nyx",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = NyxColors.TextPrimary
                        )
                        Text(
                            text = "v${BuildConfig.VERSION_NAME}",
                            style = NyxTextStyles.TabularMono.copy(
                                fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                color = NyxColors.AzureBright
                            )
                        )
                    }
                    Text(
                        text = "Private, zero-server Telegram media downloader and progressive streamer powered by your own API keys.",
                        style = MaterialTheme.typography.bodySmall,
                        color = NyxColors.TextSecondary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Jetpack Compose", "TDLib", "Media3 ExoPlayer", "Google Tink", "DataStore").forEach { tech ->
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = NyxColors.SurfaceDim,
                                border = BorderStroke(1.dp, NyxColors.OutlineVariant)
                            ) {
                                Text(
                                    text = tech,
                                    style = NyxTextStyles.TabularMono.copy(
                                        fontSize = MaterialTheme.typography.labelSmall.fontSize,
                                        color = NyxColors.CobaltSoft
                                    ),
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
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
private fun MaskedCredRow(
    label: String,
    value: String,
    valueColor: Color = NyxColors.TextPrimary
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = NyxColors.TextSecondary
        )
        Text(
            text = value,
            style = NyxTextStyles.TabularMono.copy(
                fontSize = MaterialTheme.typography.labelSmall.fontSize,
                color = valueColor
            )
        )
    }
}

@Composable
private fun SettingsStepRow(
    number: String,
    bg: Color,
    border: Color,
    textColor: Color,
    text: String
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            shape = CircleShape,
            color = bg,
            border = BorderStroke(1.dp, border),
            modifier = Modifier.size(20.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = number,
                    style = NyxTextStyles.TabularMono.copy(
                        fontSize = MaterialTheme.typography.labelSmall.fontSize,
                        color = textColor
                    )
                )
            }
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = NyxColors.TextSecondary
        )
    }
}

private fun maskApiId(apiId: Int): String {
    val s = apiId.toString()
    return if (s.length <= 4) "••••" else "${s.take(4)}••••"
}

private fun maskToken(value: String): String {
    return if (value.length <= 8) "••••••••" else "${value.take(4)}••••••••${value.takeLast(4)}"
}

private fun maskBotToken(token: String): String {
    val parts = token.split(":")
    if (parts.size != 2) return maskToken(token)
    val idPart = if (parts[0].length <= 4) "••••" else "${parts[0].take(4)}••••"
    val secret = parts[1]
    val secretPart = if (secret.length <= 4) "••••" else "${secret.take(3)}••••${secret.takeLast(1)}"
    return "$idPart:$secretPart"
}
