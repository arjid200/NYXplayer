package com.nyxplayer.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyxplayer.app.data.CredentialsLoadState
import com.nyxplayer.app.tdlib.ConnectionState
import com.nyxplayer.app.ui.HomeScreen
import com.nyxplayer.app.ui.PlayerScreen
import com.nyxplayer.app.ui.SettingsScreen
import com.nyxplayer.app.ui.SetupScreen
import com.nyxplayer.app.ui.theme.NyxColors
import com.nyxplayer.app.ui.theme.NyxTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as NyxApplication

        setContent {
            NyxTheme {
                val credentialsLoadState by app.credentialsRepository.credentialsLoadStateFlow
                    .collectAsStateWithLifecycle(initialValue = CredentialsLoadState.Loading)
                val connectionState by app.tdlibManager.connectionState
                    .collectAsStateWithLifecycle()
                val mediaItems by app.tdlibManager.mediaItems
                    .collectAsStateWithLifecycle()
                val downloads by app.chunkDownloadManager.downloads
                    .collectAsStateWithLifecycle()
                val batteryBannerDismissed by app.credentialsRepository.batteryBannerDismissedFlow
                    .collectAsStateWithLifecycle(initialValue = true)
                val scope = rememberCoroutineScope()

                var isShowingSettings by rememberSaveable { mutableStateOf(false) }
                var isEditingSettings by rememberSaveable { mutableStateOf(false) }
                var activePlayerItemKey by rememberSaveable { mutableStateOf<String?>(null) }

                LaunchedEffect(connectionState) {
                    if (connectionState is ConnectionState.Connected) {
                        isEditingSettings = false
                    }
                }

                val activePlayerItem = activePlayerItemKey?.let { key ->
                    mediaItems.firstOrNull { it.itemKey == key }
                }

                when (val loadState = credentialsLoadState) {
                    is CredentialsLoadState.Loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF0A0B0F)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = NyxColors.CobaltBright,
                                modifier = Modifier.size(32.dp),
                                strokeWidth = 2.5.dp
                            )
                        }
                    }

                    is CredentialsLoadState.Missing -> {
                        SetupScreen(
                            initialCredentials = null,
                            connectionState = connectionState,
                            canNavigateBack = false,
                            onBack = {},
                            onSaveAndConnect = { newCredentials ->
                                scope.launch {
                                    app.saveAndConnect(newCredentials)
                                }
                            },
                            onClearCredentials = {}
                        )
                    }

                    is CredentialsLoadState.Loaded -> {
                        val lifecycleOwner = LocalLifecycleOwner.current
                        DisposableEffect(lifecycleOwner, loadState.credentials) {
                            val observer = LifecycleEventObserver { _, event ->
                                if (event == Lifecycle.Event.ON_START) {
                                    app.tdlibManager.ensureStarted(loadState.credentials)
                                }
                            }
                            lifecycleOwner.lifecycle.addObserver(observer)
                            onDispose {
                                lifecycleOwner.lifecycle.removeObserver(observer)
                            }
                        }

                        when {
                            activePlayerItem != null -> {
                                BackHandler { activePlayerItemKey = null }
                                PlayerScreen(
                                    item = activePlayerItem,
                                    downloadTaskState = downloads[activePlayerItem.itemKey],
                                    tdlibManager = app.tdlibManager,
                                    onBack = { activePlayerItemKey = null }
                                )
                            }

                            isEditingSettings -> {
                                BackHandler { isEditingSettings = false }
                                SetupScreen(
                                    initialCredentials = loadState.credentials,
                                    connectionState = connectionState,
                                    canNavigateBack = true,
                                    onBack = { isEditingSettings = false },
                                    onSaveAndConnect = { newCredentials ->
                                        scope.launch {
                                            app.saveAndConnect(newCredentials)
                                        }
                                    },
                                    onClearCredentials = {
                                        scope.launch {
                                            app.resetCredentials()
                                            isEditingSettings = false
                                            isShowingSettings = false
                                        }
                                    }
                                )
                            }

                            isShowingSettings -> {
                                BackHandler { isShowingSettings = false }
                                SettingsScreen(
                                    credentials = loadState.credentials,
                                    connectionState = connectionState,
                                    onBack = { isShowingSettings = false },
                                    onEditKeys = { isEditingSettings = true },
                                    onResetDatabase = {
                                        scope.launch {
                                            app.resetCredentials()
                                            isEditingSettings = false
                                            isShowingSettings = false
                                        }
                                    }
                                )
                            }

                            else -> {
                                HomeScreen(
                                    mediaItems = mediaItems,
                                    downloads = downloads,
                                    connectionState = connectionState,
                                    allowedUserId = loadState.credentials.allowedUserId,
                                    batteryBannerDismissed = batteryBannerDismissed,
                                    onDismissBatteryBanner = {
                                        scope.launch { app.dismissBatteryBanner() }
                                    },
                                    onStartOrResumeDownload = { item -> app.startOrResumeDownload(item) },
                                    onPauseDownload = { itemKey -> app.pauseDownload(itemKey) },
                                    onDeleteCached = { item -> app.chunkDownloadManager.deleteCachedTask(item) },
                                    onPlayMedia = { item -> activePlayerItemKey = item.itemKey },
                                    onOpenSettings = { isShowingSettings = true }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
