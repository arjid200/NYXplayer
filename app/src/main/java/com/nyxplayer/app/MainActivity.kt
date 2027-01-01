package com.nyxplayer.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Display
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyxplayer.app.data.CredentialsLoadState
import com.nyxplayer.app.media.MediaGroupingEngine
import com.nyxplayer.app.storage.FileOpResult
import com.nyxplayer.app.storage.LocalMediaFile
import com.nyxplayer.app.tdlib.AuthPromptState
import com.nyxplayer.app.tdlib.ConnectionState
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.tv.TvWatchNextManager
import com.nyxplayer.app.ui.DeleteFileDialog
import com.nyxplayer.app.ui.DuplicateDownloadDialog
import com.nyxplayer.app.ui.MainNavigation
import com.nyxplayer.app.ui.PlayerScreen
import com.nyxplayer.app.ui.RenameFileDialog
import com.nyxplayer.app.ui.SettingsScreen
import com.nyxplayer.app.ui.SetupScreen
import com.nyxplayer.app.ui.theme.NyxColors
import com.nyxplayer.app.ui.theme.NyxTheme
import com.nyxplayer.app.ui.tv.TvMainScreen
import com.nyxplayer.app.ui.tv.TvSettingsScreen
import com.nyxplayer.app.util.DeviceProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as NyxApplication
        val isTvDevice = DeviceProfile.isTelevision(this)
        if (!isTvDevice) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            enableEdgeToEdge()
            unlockMaxRefreshRate()
        }

        setContent {
            val liquidGlassEnabled by app.credentialsRepository.liquidGlassEnabledFlow
                .collectAsStateWithLifecycle(initialValue = false)
            NyxTheme(liquidGlassEnabled = liquidGlassEnabled) {
                val credentialsLoadState by app.credentialsRepository.credentialsLoadStateFlow
                    .collectAsStateWithLifecycle(initialValue = CredentialsLoadState.Loading)
                val connectionState by app.tdlibManager.connectionState
                    .collectAsStateWithLifecycle()
                val authPromptState by app.tdlibManager.authPromptState
                    .collectAsStateWithLifecycle()
                val mediaItems by app.tdlibManager.mediaItems
                    .collectAsStateWithLifecycle()
                val localFiles by app.localLibraryManager.localFiles
                    .collectAsStateWithLifecycle()
                val downloads by app.chunkDownloadManager.downloads
                    .collectAsStateWithLifecycle()
                val batteryBannerDismissed by app.credentialsRepository.batteryBannerDismissedFlow
                    .collectAsStateWithLifecycle(initialValue = true)
                val libraryFolderUri by app.credentialsRepository.libraryFolderUriFlow
                    .collectAsStateWithLifecycle(initialValue = null)
                val scope = rememberCoroutineScope()

                var isShowingSettings by rememberSaveable { mutableStateOf(false) }
                var isEditingSettings by rememberSaveable { mutableStateOf(false) }
                var activePlayerItemKey by rememberSaveable {
                    mutableStateOf<String?>(
                        intent?.data?.takeIf { it.scheme == "nyxplayer" && it.host == "play" }
                            ?.getQueryParameter("key")
                    )
                }
                var activeLocalFileUri by rememberSaveable {
                    mutableStateOf<String?>(
                        if (intent?.action == Intent.ACTION_VIEW &&
                            intent?.data != null &&
                            intent?.data?.scheme != "nyxplayer"
                        ) {
                            intent?.data?.toString()
                        } else null
                    )
                }

                var pendingDuplicateItem by remember { mutableStateOf<ForwardedMediaItem?>(null) }
                var pendingRenameTarget by remember { mutableStateOf<Pair<Uri, String>?>(null) }
                var pendingDeleteTarget by remember {
                    mutableStateOf<Triple<Uri, String, ForwardedMediaItem?>?>(null)
                }
                var pendingRetryAction by remember { mutableStateOf<(suspend () -> Unit)?>(null) }

                val recoverableLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartIntentSenderForResult()
                ) { result ->
                    if (result.resultCode == Activity.RESULT_OK) {
                        val retry = pendingRetryAction
                        pendingRetryAction = null
                        if (retry != null) {
                            scope.launch { retry() }
                        }
                    } else {
                        pendingRetryAction = null
                    }
                }

                fun performRename(uri: Uri, originalName: String, newName: String) {
                    scope.launch {
                        when (val res = app.localLibraryManager.renameFile(uri, originalName, newName)) {
                            is FileOpResult.Success -> {
                                Toast.makeText(this@MainActivity, "Renamed", Toast.LENGTH_SHORT).show()
                            }
                            is FileOpResult.NeedsPermission -> {
                                pendingRetryAction = {
                                    app.localLibraryManager.renameFile(uri, originalName, newName)
                                }
                                recoverableLauncher.launch(
                                    IntentSenderRequest.Builder(res.intentSender).build()
                                )
                            }
                            is FileOpResult.Error -> {
                                Toast.makeText(this@MainActivity, res.message, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }

                fun performDelete(uri: Uri, linkedItem: ForwardedMediaItem?) {
                    scope.launch {
                        when (val res = app.localLibraryManager.deleteFile(uri)) {
                            is FileOpResult.Success -> {
                                if (linkedItem != null) {
                                    app.chunkDownloadManager.deleteCachedTask(linkedItem)
                                }
                                Toast.makeText(this@MainActivity, "File deleted", Toast.LENGTH_SHORT).show()
                            }
                            is FileOpResult.NeedsPermission -> {
                                pendingRetryAction = {
                                    if (app.localLibraryManager.deleteFile(uri) is FileOpResult.Success &&
                                        linkedItem != null
                                    ) {
                                        app.chunkDownloadManager.deleteCachedTask(linkedItem)
                                    }
                                }
                                recoverableLauncher.launch(
                                    IntentSenderRequest.Builder(res.intentSender).build()
                                )
                            }
                            is FileOpResult.Error -> {
                                Toast.makeText(this@MainActivity, res.message, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }

                LaunchedEffect(connectionState) {
                    if (connectionState is ConnectionState.Connected) {
                        isEditingSettings = false
                    }
                }

                val activePlayerItem = activePlayerItemKey?.let { key ->
                    mediaItems.firstOrNull { it.itemKey == key }
                }
                val activeLocalFile: LocalMediaFile? = activeLocalFileUri?.let { uriStr ->
                    localFiles.firstOrNull { it.mediaStoreUri.toString() == uriStr }
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                val loadedCredentials = (credentialsLoadState as? CredentialsLoadState.Loaded)?.credentials
                DisposableEffect(lifecycleOwner, loadedCredentials) {
                    if (loadedCredentials == null) {
                        onDispose { }
                    } else {
                        val observer = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_START) {
                                scope.launch(Dispatchers.IO) { app.tdlibManager.ensureStarted(loadedCredentials) }
                            }
                            if (event == Lifecycle.Event.ON_RESUME) {
                                scope.launch(Dispatchers.IO) { app.localLibraryManager.scanLibrary() }
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose {
                            lifecycleOwner.lifecycle.removeObserver(observer)
                        }
                    }
                }

                LaunchedEffect(mediaItems, isTvDevice) {
                    if (isTvDevice) {
                        val progressMap = app.playbackPositionStore.progressMap.value
                        TvWatchNextManager.syncWatchNext(this@MainActivity, mediaItems, progressMap)
                    }
                }
                val watchNextProgress by app.playbackPositionStore.progressMap.collectAsStateWithLifecycle()
                LaunchedEffect(watchNextProgress, isTvDevice) {
                    if (isTvDevice && mediaItems.isNotEmpty()) {
                        TvWatchNextManager.syncWatchNext(this@MainActivity, mediaItems, watchNextProgress)
                    }
                }

                val currentRouteKey = when {
                    credentialsLoadState is CredentialsLoadState.Loading -> "loading"
                    activeLocalFileUri != null -> "player"
                    credentialsLoadState is CredentialsLoadState.Missing -> "setup_initial"
                    authPromptState !is AuthPromptState.None && !isEditingSettings -> "setup_initial"
                    activePlayerItem != null || activeLocalFile != null -> "player"
                    isEditingSettings -> "edit_keys"
                    isShowingSettings -> "settings"
                    else -> "home"
                }
                LaunchedEffect(currentRouteKey) {
                    if (currentRouteKey != "player") {
                        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                var emblemRevealed by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    emblemRevealed = true
                }
                val isHomeReady = credentialsLoadState !is CredentialsLoadState.Loading
                val startupEase = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
                val emblemAlpha by animateFloatAsState(
                    targetValue = if (emblemRevealed) 1f else 0f,
                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                    label = "startupEmblemAlpha"
                )
                val emblemScale by animateFloatAsState(
                    targetValue = if (emblemRevealed) 1f else 0.96f,
                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                    label = "startupEmblemScale"
                )
                val curtainAlpha by animateFloatAsState(
                    targetValue = if (!isHomeReady) 1f else 0f,
                    animationSpec = tween(durationMillis = 500, easing = startupEase),
                    label = "startupCurtainAlpha"
                )
                val curtainScale by animateFloatAsState(
                    targetValue = if (!isHomeReady) 1f else 1.02f,
                    animationSpec = tween(durationMillis = 500, easing = startupEase),
                    label = "startupCurtainScale"
                )

                if (currentRouteKey == "player") {
                    when {
                        activePlayerItem != null -> {
                            BackHandler { activePlayerItemKey = null }
                            val seriesEpisodes = remember(activePlayerItem.itemKey, mediaItems) {
                                MediaGroupingEngine.groupMedia(mediaItems).seriesFolders
                                    .firstOrNull { folder ->
                                        folder.seasons.any { season ->
                                            season.episodes.any { it.item.itemKey == activePlayerItem.itemKey }
                                        }
                                    }
                                    ?.seasons
                                    ?.flatMap { it.episodes }
                                    ?.map { it.item }
                                    .orEmpty()
                            }
                            val currentEpisodeIndex = seriesEpisodes.indexOfFirst {
                                it.itemKey == activePlayerItem.itemKey
                            }
                            val previousEpisode = if (currentEpisodeIndex > 0) {
                                seriesEpisodes[currentEpisodeIndex - 1]
                            } else {
                                null
                            }
                            val nextEpisode = if (currentEpisodeIndex >= 0 && currentEpisodeIndex < seriesEpisodes.lastIndex) {
                                seriesEpisodes[currentEpisodeIndex + 1]
                            } else {
                                null
                            }
                            PlayerScreen(
                                item = activePlayerItem,
                                downloadTaskState = downloads[activePlayerItem.itemKey],
                                tdlibManager = app.tdlibManager,
                                onBack = { activePlayerItemKey = null },
                                onPreviousEpisode = previousEpisode?.let { prev ->
                                    { activePlayerItemKey = prev.itemKey }
                                },
                                onNextEpisode = nextEpisode?.let { next ->
                                    { activePlayerItemKey = next.itemKey }
                                }
                            )
                        }

                        activeLocalFile != null || activeLocalFileUri != null -> {
                            val resolvedUri = activeLocalFile?.mediaStoreUri ?: Uri.parse(activeLocalFileUri!!)
                            val resolvedName = activeLocalFile?.displayName ?: run {
                                var name: String? = null
                                runCatching {
                                    contentResolver.query(resolvedUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                                        if (c.moveToFirst()) name = c.getString(0)
                                    }
                                }
                                name ?: resolvedUri.lastPathSegment ?: "Video.mp4"
                            }
                            BackHandler { activeLocalFileUri = null }
                            val syntheticItem = ForwardedMediaItem(
                                chatId = 0L,
                                messageId = activeLocalFile?.dateModifiedSec ?: 0L,
                                fileId = 0,
                                fileName = resolvedName,
                                fileSize = activeLocalFile?.sizeBytes ?: 0L,
                                mimeType = activeLocalFile?.mimeType ?: "video/*",
                                senderUserId = 0L,
                                receivedAtEpochSec = (activeLocalFile?.dateModifiedSec ?: 0L).toInt()
                            )
                            PlayerScreen(
                                item = syntheticItem,
                                downloadTaskState = null,
                                tdlibManager = app.tdlibManager,
                                directPlayUri = resolvedUri,
                                onBack = { activeLocalFileUri = null }
                            )
                        }
                    }
                } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                ) {
                AnimatedContent(
                    targetState = currentRouteKey,
                    transitionSpec = {
                        if (isTvDevice) {
                            val slideSpec = tween<IntOffset>(durationMillis = 160, easing = FastOutSlowInEasing)
                            val forward = targetState == "settings" || targetState == "edit_keys" || targetState == "player"
                            slideInHorizontally(slideSpec) { w -> if (forward) w / 4 else -w / 4 } togetherWith
                                slideOutHorizontally(slideSpec) { w -> if (forward) -w / 4 else w / 4 }
                        } else {
                            val slideSpring = spring<IntOffset>(dampingRatio = 0.82f, stiffness = 420f)
                            val fadeSpring = spring<Float>(dampingRatio = 0.82f, stiffness = 420f)
                            if (targetState == "player" || initialState == "player") {
                                fadeIn(fadeSpring) togetherWith fadeOut(fadeSpring)
                            } else if (targetState == "loading" || initialState == "loading") {
                                fadeIn(fadeSpring) togetherWith fadeOut(fadeSpring)
                            } else {
                                val forward = targetState == "settings" || targetState == "edit_keys"
                                val slideIn = slideInHorizontally(slideSpring) { w ->
                                    if (forward) w / 4 else -w / 4
                                } + fadeIn(fadeSpring)
                                val slideOut = slideOutHorizontally(slideSpring) { w ->
                                    if (forward) -w / 4 else w / 4
                                } + fadeOut(fadeSpring)
                                slideIn togetherWith slideOut
                            }
                        }
                    },
                    label = "rootNavigationTransition"
                ) { route ->
                    when (route) {
                        "loading" -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black)
                            )
                        }

                        "setup_initial" -> {
                            SetupScreen(
                                initialCredentials = loadedCredentials,
                                connectionState = connectionState,
                                canNavigateBack = false,
                                onBack = {},
                                onSaveAndConnect = { newCredentials ->
                                    scope.launch {
                                        app.saveAndConnect(newCredentials)
                                    }
                                },
                                onClearCredentials = {},
                                detectedSenderIds = app.tdlibManager.detectedSenderIds,
                                authPromptState = authPromptState,
                                onSubmitAuthCode = { code ->
                                    scope.launch { app.tdlibManager.submitAuthCode(code) }
                                },
                                onSubmitAuthPassword = { pwd ->
                                    scope.launch { app.tdlibManager.submitAuthPassword(pwd) }
                                }
                            )
                        }

                        "edit_keys" -> {
                            val creds = loadedCredentials
                            BackHandler { isEditingSettings = false }
                            SetupScreen(
                                initialCredentials = creds,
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
                                },
                                detectedSenderIds = app.tdlibManager.detectedSenderIds,
                                authPromptState = authPromptState,
                                onSubmitAuthCode = { code ->
                                    scope.launch { app.tdlibManager.submitAuthCode(code) }
                                },
                                onSubmitAuthPassword = { pwd ->
                                    scope.launch { app.tdlibManager.submitAuthPassword(pwd) }
                                }
                            )
                        }

                        "settings" -> {
                            val creds = loadedCredentials
                            if (creds != null) {
                                BackHandler { isShowingSettings = false }
                                if (isTvDevice) {
                                    TvSettingsScreen(
                                        credentials = creds,
                                        connectionState = connectionState,
                                        onBack = { isShowingSettings = false },
                                        onEditKeys = { isEditingSettings = true },
                                        onRefreshAllMetadata = { app.tdlibManager.refreshAllMetadata() },
                                        onResetDatabase = {
                                            scope.launch {
                                                TvWatchNextManager.clearAllWatchNext(this@MainActivity)
                                                app.resetCredentials()
                                                isEditingSettings = false
                                                isShowingSettings = false
                                            }
                                        }
                                    )
                                } else {
                                    val folderLabel = remember(libraryFolderUri, localFiles) {
                                        app.localLibraryManager.currentFolderDisplayLabel()
                                    }
                                    SettingsScreen(
                                        credentials = creds,
                                        connectionState = connectionState,
                                        currentFolderLabel = folderLabel,
                                        isCustomFolder = libraryFolderUri != null,
                                        onSelectFolder = { uri ->
                                            scope.launch { app.setLibraryFolderUri(uri) }
                                        },
                                        onResetFolder = {
                                            scope.launch { app.setLibraryFolderUri(null) }
                                        },
                                        onBack = { isShowingSettings = false },
                                        onEditKeys = { isEditingSettings = true },
                                        onRefreshAllMetadata = { app.tdlibManager.refreshAllMetadata() },
                                        onResetDatabase = {
                                            scope.launch {
                                                TvWatchNextManager.clearAllWatchNext(this@MainActivity)
                                                app.resetCredentials()
                                                isEditingSettings = false
                                                isShowingSettings = false
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        else -> {
                            if (isTvDevice) {
                                TvMainScreen(
                                    mediaItems = mediaItems,
                                    localFiles = localFiles,
                                    downloads = downloads,
                                    connectionState = connectionState,
                                    credentials = loadedCredentials,
                                    onStartOrResumeDownload = { item ->
                                        if (app.localLibraryManager.isDuplicate(item)) {
                                            pendingDuplicateItem = item
                                        } else {
                                            app.startOrResumeDownload(item)
                                        }
                                    },
                                    onPauseDownload = { itemKey -> app.pauseDownload(itemKey) },
                                    onRemoveCatalogItems = { items, deleteLocal ->
                                        scope.launch(Dispatchers.IO) {
                                            items.forEach { item ->
                                                app.chunkDownloadManager.cancelAndPurge(item)
                                                val matchedLocal = app.localLibraryManager.findMatch(item)
                                                val uri = matchedLocal?.mediaStoreUri
                                                    ?: item.localSavedUri?.let { Uri.parse(it) }
                                                val isPartialExport = matchedLocal != null &&
                                                    item.fileSize > 0L &&
                                                    matchedLocal.sizeBytes < item.fileSize
                                                if (uri != null && (deleteLocal || isPartialExport)) {
                                                    performDelete(uri, item)
                                                }
                                            }
                                        }
                                        app.tdlibManager.removeCatalogItems(items)
                                    },
                                    onDeleteLocalFile = { uri, name, linked ->
                                        pendingDeleteTarget = Triple(uri, name, linked)
                                    },
                                    onPlayMedia = { item -> activePlayerItemKey = item.itemKey },
                                    onPlayLocalFile = { local ->
                                        activeLocalFileUri = local.mediaStoreUri.toString()
                                    },
                                    onOpenSettings = { isShowingSettings = true },
                                    onEditKeys = { isEditingSettings = true },
                                    onRefreshAllMetadata = { app.tdlibManager.refreshAllMetadata() },
                                    onReconnectTelegram = {
                                        loadedCredentials?.let { creds ->
                                            scope.launch(Dispatchers.IO) {
                                                app.tdlibManager.ensureStarted(creds)
                                            }
                                        }
                                    },
                                    onRescanLocalLibrary = {
                                        scope.launch(Dispatchers.IO) {
                                            app.localLibraryManager.scanLibrary()
                                        }
                                    },
                                    onResetDatabase = {
                                        scope.launch {
                                            app.resetCredentials()
                                            isEditingSettings = false
                                            isShowingSettings = false
                                        }
                                    }
                                )
                            } else {
                                val folderLabel = remember(libraryFolderUri, localFiles) {
                                    app.localLibraryManager.currentFolderDisplayLabel()
                                }
                                MainNavigation(
                                    mediaItems = mediaItems,
                                    localFiles = localFiles,
                                    folderLabel = folderLabel,
                                    downloads = downloads,
                                    connectionState = connectionState,
                                    allowedUserId = loadedCredentials?.allowedUserId ?: 0L,
                                    batteryBannerDismissed = batteryBannerDismissed,
                                    onDismissBatteryBanner = {
                                        scope.launch { app.dismissBatteryBanner() }
                                    },
                                    onRescanLocalLibrary = {
                                        scope.launch(Dispatchers.IO) { app.localLibraryManager.scanLibrary() }
                                    },
                                    onStartOrResumeDownload = { item ->
                                        if (app.localLibraryManager.isDuplicate(item)) {
                                            pendingDuplicateItem = item
                                        } else {
                                            app.startOrResumeDownload(item)
                                        }
                                    },
                                    onPauseDownload = { itemKey -> app.pauseDownload(itemKey) },
                                    onCancelDownload = { itemKey -> app.chunkDownloadManager.cancelDownload(itemKey) },
                                    onEnqueueBatch = { items -> app.enqueueOrderedBatch(items) },
                                    onPauseQueue = { app.pauseAllDownloads() },
                                    onCancelQueue = { app.cancelBatchQueue() },
                                    onRefreshSeriesMetadata = { items ->
                                        scope.launch { app.tdlibManager.refreshSeriesMetadata(items) }
                                    },
                                    onRemoveCatalogItems = { items, deleteLocal ->
                                        scope.launch(Dispatchers.IO) {
                                            items.forEach { item ->
                                                app.chunkDownloadManager.cancelAndPurge(item)
                                                val matchedLocal = app.localLibraryManager.findMatch(item)
                                                val uri = matchedLocal?.mediaStoreUri
                                                    ?: item.localSavedUri?.let { Uri.parse(it) }
                                                val isPartialExport = matchedLocal != null &&
                                                    item.fileSize > 0L &&
                                                    matchedLocal.sizeBytes < item.fileSize
                                                if (uri != null && (deleteLocal || isPartialExport)) {
                                                    performDelete(uri, item)
                                                }
                                            }
                                        }
                                        app.tdlibManager.removeCatalogItems(items)
                                    },
                                    onRenameLocalFile = { uri, name -> pendingRenameTarget = uri to name },
                                    onDeleteLocalFile = { uri, name, linked ->
                                        pendingDeleteTarget = Triple(uri, name, linked)
                                    },
                                    onPlayMedia = { item -> activePlayerItemKey = item.itemKey },
                                    onPlayLocalFile = { local ->
                                        activeLocalFileUri = local.mediaStoreUri.toString()
                                    },
                                    onOpenSettings = { isShowingSettings = true },
                                    onOpenBotSetup = { isEditingSettings = true }
                                )
                            }
                        }
                    }
                }
                }

                pendingDuplicateItem?.let { dupItem ->
                    DuplicateDownloadDialog(
                        item = dupItem,
                        onPlayExisting = {
                            pendingDuplicateItem = null
                            activePlayerItemKey = dupItem.itemKey
                        },
                        onDownloadDuplicate = {
                            pendingDuplicateItem = null
                            val dupName = app.localLibraryManager.buildNextDuplicateFileName(dupItem.fileName)
                            app.startOrResumeDownload(dupItem, targetFileNameOverride = dupName)
                        },
                        onDismiss = { pendingDuplicateItem = null }
                    )
                }

                pendingRenameTarget?.let { (uri, oldName) ->
                    RenameFileDialog(
                        currentName = oldName,
                        onConfirm = { newName ->
                            pendingRenameTarget = null
                            performRename(uri, oldName, newName)
                        },
                        onDismiss = { pendingRenameTarget = null }
                    )
                }

                pendingDeleteTarget?.let { (uri, fileName, linkedItem) ->
                    DeleteFileDialog(
                        fileName = fileName,
                        onConfirm = {
                            pendingDeleteTarget = null
                            performDelete(uri, linkedItem)
                        },
                        onDismiss = { pendingDeleteTarget = null }
                    )
                }

                if (curtainAlpha > 0.005f) {
                    val shimmerTransition = rememberInfiniteTransition(label = "startupShimmer")
                    val shimmerProgress by shimmerTransition.animateFloat(
                        initialValue = -0.6f,
                        targetValue = 1.6f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 1200, easing = LinearEasing),
                            repeatMode = RepeatMode.Restart
                        ),
                        label = "startupShimmerX"
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = curtainAlpha
                                scaleX = curtainScale
                                scaleY = curtainScale
                            }
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .graphicsLayer {
                                    alpha = emblemAlpha
                                    scaleX = emblemScale
                                    scaleY = emblemScale
                                }
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color(0xFF141418).copy(alpha = 0.72f))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            Color.White.copy(alpha = 0.08f),
                                            Color.Transparent
                                        ),
                                        start = Offset(shimmerProgress * 320f - 120f, 0f),
                                        end = Offset(shimmerProgress * 320f + 120f, 120f)
                                    )
                                )
                                .padding(horizontal = 32.dp, vertical = 20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "NyxPlayer",
                                    color = Color.White,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.5).sp
                                )
                            }
                        }
                    }
                }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun unlockMaxRefreshRate() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val activeDisplay: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display
        } else {
            windowManager.defaultDisplay
        }
        val currentMode = activeDisplay?.mode ?: return
        val bestMode = activeDisplay.supportedModes
            .filter {
                it.physicalWidth == currentMode.physicalWidth &&
                    it.physicalHeight == currentMode.physicalHeight &&
                    it.refreshRate <= 165.5f
            }
            .maxByOrNull { it.refreshRate }
        if (bestMode != null && bestMode.modeId != currentMode.modeId) {
            window.attributes = window.attributes.apply {
                preferredDisplayModeId = bestMode.modeId
            }
        }
    }
}
