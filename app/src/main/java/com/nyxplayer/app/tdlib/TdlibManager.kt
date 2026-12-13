package com.nyxplayer.app.tdlib

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.Immutable
import java.util.concurrent.atomic.AtomicInteger
import com.nyxplayer.app.BuildConfig
import com.nyxplayer.app.data.CatalogCacheRepository
import com.nyxplayer.app.data.UserCredentials
import com.nyxplayer.app.media.PosterPairingEngine
import com.nyxplayer.app.media.PosterPhoto
import com.nyxplayer.app.security.MediaSecurityValidator
import java.util.Collections
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import kotlin.coroutines.resume

sealed interface ConnectionState {
    data object NoCredentials : ConnectionState
    data object Connecting : ConnectionState
    data object Connected : ConnectionState
    data class Error(val message: String) : ConnectionState
}

class TdException(val code: Int, override val message: String) :
    Exception("TDLib error $code: $message")

@Immutable
data class ForwardedMediaItem(
    val chatId: Long,
    val messageId: Long,
    val fileId: Int,
    val fileName: String,
    val fileSize: Long,
    val mimeType: String,
    val senderUserId: Long,
    val receivedAtEpochSec: Int,
    val thumbnailFileId: Int? = null,
    val thumbnailPath: String? = null,
    val posterPath: String? = null,
    val extractedFramePath: String? = null,
    val mediaAlbumId: Long = 0L,
    val caption: String = "",
    val localSavedUri: String? = null,
    val remoteFileId: String = "",
    val uniqueFileId: String = ""
) {
    val itemKey: String get() = "${chatId}_${messageId}"
}

class TdlibManager(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleMutex = Mutex()

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.NoCredentials)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _mediaItems = MutableStateFlow<List<ForwardedMediaItem>>(emptyList())
    val mediaItems: StateFlow<List<ForwardedMediaItem>> = _mediaItems.asStateFlow()

    private val _fileUpdates = MutableSharedFlow<TdApi.File>(extraBufferCapacity = 256)
    val fileUpdates: SharedFlow<TdApi.File> = _fileUpdates.asSharedFlow()

    private val _detectedSenderIds = MutableSharedFlow<Long>(extraBufferCapacity = 32)
    val detectedSenderIds: SharedFlow<Long> = _detectedSenderIds.asSharedFlow()

    @Volatile
    private var client: Client? = null

    @Volatile
    private var activeCredentials: UserCredentials? = null

    @Volatile
    private var closedSignal: CompletableDeferred<Unit>? = null

    private val photoLock = Any()
    private val photosByKey = LinkedHashMap<String, PosterPhoto>()
    private val requestedArtworkFileIds = Collections.synchronizedSet(HashSet<Int>())
    private val catalogCache = CatalogCacheRepository(appContext)

    private val databaseDir: File
        get() = File(appContext.filesDir, "tdlib_db")

    private val filesDir: File
        get() = File(appContext.cacheDir, "tdlib_files")

    private val connectivityManager: ConnectivityManager? =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val downloadLockCount = AtomicInteger(0)
    private val _networkGenerationId = AtomicInteger(0)
    val networkGenerationId: Int get() = _networkGenerationId.get()
    private val lastNetworkChangeAtMs = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile
    private var lastTransportSignature: String? = null
    @Volatile
    private var isTransportConnecting: Boolean = false
    private val wifiLock: WifiManager.WifiLock? by lazy {
        val wm = appContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        @Suppress("DEPRECATION")
        wm?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "NyxPlayer:DownloadWifiLock")?.apply {
            setReferenceCounted(false)
        }
    }
    private val wakeLock: PowerManager.WakeLock? by lazy {
        val pm = appContext.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NyxPlayer:DownloadWakeLock")?.apply {
            setReferenceCounted(false)
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            handleNetworkInterfaceEvent(network = network, caps = null)
        }

        override fun onLost(network: Network) {
            handleNetworkInterfaceEvent(network = null, caps = null)
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities
        ) {
            handleNetworkInterfaceEvent(network = network, caps = networkCapabilities)
        }
    }

    init {
        configureVerbosity()
        registerNetworkCallback()
        scope.launch {
            val persisted = catalogCache.loadItems()
            if (persisted.isNotEmpty()) {
                val (validated, changed) = CatalogCacheRepository.validatePersistedDownloads(
                    appContext,
                    persisted
                )
                if (changed) {
                    catalogCache.saveItems(validated)
                }
                _mediaItems.update { current ->
                    mergeMediaItems(validated, current)
                }
            }
        }
    }

    private fun updateAndPersistMediaItems(
        transform: (List<ForwardedMediaItem>) -> List<ForwardedMediaItem>
    ) {
        _mediaItems.update(transform)
        val snapshot = _mediaItems.value
        scope.launch {
            catalogCache.saveItems(snapshot)
        }
    }

    private fun registerNetworkCallback() {
        runCatching {
            connectivityManager?.registerDefaultNetworkCallback(networkCallback)
        }
    }

    private fun handleNetworkInterfaceEvent(network: Network?, caps: NetworkCapabilities?) {
        val cm = connectivityManager
        val resolvedCaps = caps ?: runCatching {
            cm?.getNetworkCapabilities(network ?: cm.activeNetwork)
        }.getOrNull()
        val hasInternet = resolvedCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val transportTag = when {
            !hasInternet -> "NONE"
            resolvedCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
            resolvedCaps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETHERNET"
            resolvedCaps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "CELLULAR"
            else -> "OTHER"
        }
        val netHandle = network?.toString() ?: cm?.activeNetwork?.toString().orEmpty()
        val signature = "$transportTag:$netHandle"
        val changed = lastTransportSignature != null && lastTransportSignature != signature
        lastTransportSignature = signature

        if (changed) {
            _networkGenerationId.incrementAndGet()
            lastNetworkChangeAtMs.set(System.currentTimeMillis())
        }

        if (hasInternet) {
            resetSocketsForNetworkChange()
        } else {
            sendNetworkType(TdApi.NetworkTypeNone())
        }
    }

    fun resetSocketsForNetworkChange() {
        val activeClient = client ?: return
        activeClient.send(TdApi.SetNetworkType(TdApi.NetworkTypeWiFi())) { /* no-op */ }
        activeClient.send(TdApi.SetOption("prefer_ipv6", TdApi.OptionValueBoolean(false))) { /* no-op */ }
        activeClient.send(TdApi.SetOption("online", TdApi.OptionValueBoolean(false))) {
            activeClient.send(TdApi.SetOption("online", TdApi.OptionValueBoolean(true))) {
                activeClient.send(TdApi.GetCurrentState()) { /* no-op */ }
            }
        }
    }

    fun isStuckConnectingAfterNetworkSwitch(nowMs: Long = System.currentTimeMillis()): Boolean {
        val changedAt = lastNetworkChangeAtMs.get()
        return changedAt > 0L && isTransportConnecting && (nowMs - changedAt) >= 8_000L
    }

    private fun sendCurrentNetworkType() {
        val cm = connectivityManager ?: return
        val caps = runCatching {
            cm.getNetworkCapabilities(cm.activeNetwork)
        }.getOrNull()
        sendNetworkType(resolveCapabilitiesToTdNetworkType(caps))
    }

    private fun sendNetworkType(networkType: TdApi.NetworkType) {
        val activeClient = client ?: return
        activeClient.send(TdApi.SetNetworkType(networkType)) { /* no-op */ }
    }

    fun acquireHighPerfDownloadLocks() {
        if (downloadLockCount.getAndIncrement() == 0) {
            runCatching {
                if (wifiLock?.isHeld == false) {
                    wifiLock?.acquire()
                }
            }
            runCatching {
                if (wakeLock?.isHeld == false) {
                    // 4-hour safety timeout per active session; released deterministically in finally
                    wakeLock?.acquire(4L * 60L * 60L * 1000L)
                }
            }
        }
    }

    fun releaseHighPerfDownloadLocks() {
        val remaining = downloadLockCount.updateAndGet { current ->
            if (current > 0) current - 1 else 0
        }
        if (remaining == 0) {
            runCatching {
                if (wifiLock?.isHeld == true) {
                    wifiLock?.release()
                }
            }
            runCatching {
                if (wakeLock?.isHeld == true) {
                    wakeLock?.release()
                }
            }
        }
    }

    suspend fun ensureReadyForDownload(timeoutMs: Long = 10_000L): Boolean {
        val ready = if (_connectionState.value is ConnectionState.Connected) {
            true
        } else {
            withTimeoutOrNull(timeoutMs) {
                _connectionState.first { it is ConnectionState.Connected }
                true
            } ?: false
        }
        if (ready) {
            sendNetworkType(TdApi.NetworkTypeWiFi())
        } else {
            sendCurrentNetworkType()
        }
        return ready
    }

    private fun resolveCapabilitiesToTdNetworkType(
        capabilities: NetworkCapabilities?
    ): TdApi.NetworkType {
        if (capabilities == null) {
            return TdApi.NetworkTypeNone()
        }
        val hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isWifiOrEthernet = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        val isCellular = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        val isRoaming = !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING)
        return resolveNetworkType(
            hasInternet = hasInternet,
            isWifiOrEthernet = isWifiOrEthernet,
            isCellular = isCellular,
            isRoaming = isRoaming
        )
    }

    fun startOrRestart(credentials: UserCredentials?, wipeDatabase: Boolean = false) {
        scope.launch {
            lifecycleMutex.withLock {
                if (credentials == null) {
                    closeExistingClientLocked(deleteDb = wipeDatabase)
                    activeCredentials = null
                    synchronized(photoLock) { photosByKey.clear() }
                    requestedArtworkFileIds.clear()
                    if (wipeDatabase) {
                        catalogCache.clear()
                        _mediaItems.value = emptyList()
                    }
                    _connectionState.value = ConnectionState.NoCredentials
                    return@withLock
                }

                val isSameCredentials = activeCredentials == credentials &&
                    client != null &&
                    !wipeDatabase &&
                    (_connectionState.value is ConnectionState.Connected ||
                        _connectionState.value is ConnectionState.Connecting)

                if (isSameCredentials) {
                    return@withLock
                }

                _connectionState.value = ConnectionState.Connecting
                val shouldWipe = wipeDatabase || activeCredentials != null
                closeExistingClientLocked(deleteDb = shouldWipe)
                synchronized(photoLock) { photosByKey.clear() }
                requestedArtworkFileIds.clear()
                if (shouldWipe) {
                    catalogCache.clear()
                    _mediaItems.value = emptyList()
                }
                activeCredentials = credentials
                createClientLocked(credentials)
            }
        }
    }

    fun disconnectAndClear() {
        startOrRestart(credentials = null, wipeDatabase = true)
    }

    fun ensureStarted(credentials: UserCredentials) {
        startOrRestart(credentials = credentials, wipeDatabase = false)
    }

    fun shutdownForTaskRemoval() {
        scope.launch {
            lifecycleMutex.withLock {
                closeExistingClientLocked(deleteDb = false)
                activeCredentials = null
                _connectionState.value = ConnectionState.NoCredentials
            }
        }
    }

    suspend fun <T : TdApi.Object> sendRequest(function: TdApi.Function<T>): Result<T> {
        val activeClient = client ?: return Result.failure(
            TdException(0, "TDLib client is not initialized")
        )
        return suspendCancellableCoroutine { continuation ->
            activeClient.send(function) { result ->
                if (!continuation.isActive) return@send
                when (result) {
                    is TdApi.Error -> {
                        continuation.resume(Result.failure(TdException(result.code, result.message)))
                    }
                    else -> {
                        @Suppress("UNCHECKED_CAST")
                        continuation.resume(Result.success(result as T))
                    }
                }
            }
        }
    }

    fun markLocalSavedUri(itemKey: String, savedUri: String) {
        updateAndPersistMediaItems { current ->
            current.map { item ->
                if (item.itemKey == itemKey) item.copy(localSavedUri = savedUri) else item
            }
        }
    }

    suspend fun resolveActiveFileId(item: ForwardedMediaItem, forceRefresh: Boolean = false): Int {
        if (!forceRefresh && item.remoteFileId.isNotBlank()) {
            val remoteResult = sendRequest(TdApi.GetRemoteFile(item.remoteFileId, null)).getOrNull()
            if (remoteResult != null && remoteResult.id > 0) {
                val freshRemoteId = remoteResult.remote?.id?.takeIf { it.isNotBlank() } ?: item.remoteFileId
                val freshUniqueId = remoteResult.remote?.uniqueId?.takeIf { it.isNotBlank() } ?: item.uniqueFileId
                updateAndPersistMediaItems { current ->
                    current.map { existing ->
                        if (existing.itemKey == item.itemKey) {
                            existing.copy(
                                fileId = remoteResult.id,
                                remoteFileId = freshRemoteId,
                                uniqueFileId = freshUniqueId
                            )
                        } else {
                            existing
                        }
                    }
                }
                return remoteResult.id
            }
        }
        return refreshFileReference(item.chatId, item.messageId) ?: item.fileId
    }

    suspend fun refreshFileReference(chatId: Long, messageId: Long): Int? {
        val message = sendRequest(TdApi.GetMessage(chatId, messageId)).getOrNull() ?: return null
        val allowedUserId = activeCredentials?.allowedUserId ?: 0L
        val secondaryIds = activeCredentials?.secondaryAllowedUserIds ?: emptySet()
        val refreshed = extractForwardedMedia(message, allowedUserId, secondaryIds) ?: return null
        updateAndPersistMediaItems { current ->
            mergeMediaItems(current, listOf(refreshed))
        }
        return refreshed.fileId
    }

    suspend fun refreshSeriesMetadata(items: List<ForwardedMediaItem>) {
        for (item in items) {
            refreshFileReference(item.chatId, item.messageId)
        }
    }

    fun refreshAllMetadata() {
        val items = _mediaItems.value
        scope.launch {
            refreshSeriesMetadata(items)
        }
    }

    fun removeCatalogItems(itemsToRemove: List<ForwardedMediaItem>) {
        if (itemsToRemove.isEmpty()) return
        val removeUids = itemsToRemove.mapNotNull { it.uniqueFileId.trim().takeIf { u -> u.isNotBlank() } }.toSet()
        val removeContentKeys = itemsToRemove.map { CatalogCacheRepository.fallbackContentKey(it) }.toSet()
        val removeItemKeys = itemsToRemove.map { it.itemKey }.toSet()

        updateAndPersistMediaItems { current ->
            current.filterNot { existing ->
                val uid = existing.uniqueFileId.trim()
                existing.itemKey in removeItemKeys ||
                    (uid.isNotBlank() && uid in removeUids) ||
                    CatalogCacheRepository.fallbackContentKey(existing) in removeContentKeys
            }
        }
        scope.launch {
            catalogCache.removeItems(itemsToRemove, addToDismissed = true)
        }
    }

    private fun loadInitialChatHistory(credentials: UserCredentials) {
        scope.launch {
            val chats = sendRequest(TdApi.GetChats(TdApi.ChatListMain(), 20)).getOrNull() ?: return@launch
            val collected = mutableListOf<ForwardedMediaItem>()
            val collectedPhotos = mutableListOf<PosterPhoto>()
            val allowedUserId = activeCredentials?.allowedUserId ?: credentials.allowedUserId
            val secondaryIds = activeCredentials?.secondaryAllowedUserIds ?: credentials.secondaryAllowedUserIds

            for (chatId in chats.chatIds) {
                val chat = sendRequest(TdApi.GetChat(chatId)).getOrNull() ?: continue
                if (chat.type !is TdApi.ChatTypePrivate) continue

                val history = sendRequest(
                    TdApi.GetChatHistory(chatId, 0L, 0, 25, false)
                ).getOrNull() ?: continue

                for (message in history.messages) {
                    extractForwardedPhoto(message, allowedUserId, secondaryIds)?.let { collectedPhotos.add(it) }
                    extractForwardedMedia(message, allowedUserId, secondaryIds)?.let { collected.add(it) }
                }
            }

            if (collectedPhotos.isNotEmpty()) {
                synchronized(photoLock) {
                    for (photo in collectedPhotos) {
                        photosByKey["${photo.chatId}_${photo.messageId}"] = photo
                    }
                }
                collectedPhotos.filter { it.localPath == null }.forEach { photo ->
                    requestArtworkDownloadIfNeeded(photo.fileId)
                }
            }

            val dismissedIds = catalogCache.loadDismissedIds()
            val filteredCollected = collected.filterNot { item ->
                val uid = item.uniqueFileId.trim()
                (uid.isNotBlank() && "uid:$uid" in dismissedIds) ||
                    CatalogCacheRepository.fallbackContentKey(item) in dismissedIds
            }

            filteredCollected.forEach { item ->
                if (item.thumbnailFileId != null && item.thumbnailPath == null) {
                    requestArtworkDownloadIfNeeded(item.thumbnailFileId)
                }
            }

            if (filteredCollected.isNotEmpty() || collectedPhotos.isNotEmpty()) {
                val photosSnapshot = snapshotPhotos()
                updateAndPersistMediaItems { current ->
                    val merged = if (filteredCollected.isNotEmpty()) mergeMediaItems(current, filteredCollected) else current
                    PosterPairingEngine.pairPosters(merged, photosSnapshot)
                }
            }
        }
    }

    private fun configureVerbosity() {
        val level = if (BuildConfig.DEBUG) 1 else 0
        runCatching {
            Client.execute(TdApi.SetLogVerbosityLevel(level))
        }
    }

    private suspend fun closeExistingClientLocked(deleteDb: Boolean) {
        val existing = client ?: run {
            if (deleteDb && databaseDir.exists()) {
                databaseDir.deleteRecursively()
            }
            return
        }

        val deferred = CompletableDeferred<Unit>()
        closedSignal = deferred
        existing.send(TdApi.Close()) { result ->
            if (result is TdApi.Error) {
                deferred.complete(Unit)
            }
        }
        withTimeoutOrNull(CLOSE_TIMEOUT_MS) {
            deferred.await()
        }
        closedSignal = null
        client = null

        if (deleteDb && databaseDir.exists()) {
            databaseDir.deleteRecursively()
        }
    }

    private fun createClientLocked(credentials: UserCredentials) {
        configureVerbosity()
        databaseDir.mkdirs()
        filesDir.mkdirs()

        val newClient = Client.create(
            { obj -> handleUpdate(obj, credentials) },
            { error ->
                _connectionState.value = ConnectionState.Error(
                    error.message ?: "TDLib update handler error"
                )
            },
            { error ->
                _connectionState.value = ConnectionState.Error(
                    error.message ?: "TDLib client error"
                )
            }
        )
        client = newClient
        sendCurrentNetworkType()
    }

    private fun handleUpdate(obj: TdApi.Object, credentials: UserCredentials) {
        when (obj) {
            is TdApi.UpdateAuthorizationState -> {
                handleAuthorizationState(obj.authorizationState, credentials)
            }

            is TdApi.UpdateConnectionState -> {
                isTransportConnecting = obj.state is TdApi.ConnectionStateConnecting ||
                    obj.state is TdApi.ConnectionStateWaitingForNetwork
            }

            is TdApi.UpdateNewMessage -> {
                val senderUserId = (obj.message.senderId as? TdApi.MessageSenderUser)?.userId ?: 0L
                if (senderUserId > 0L) {
                    _detectedSenderIds.tryEmit(senderUserId)
                }

                val allowedUserId = activeCredentials?.allowedUserId ?: credentials.allowedUserId
                val secondaryIds = activeCredentials?.secondaryAllowedUserIds ?: credentials.secondaryAllowedUserIds
                if (!isSenderAuthorized(senderUserId, allowedUserId, secondaryIds)) {
                    return
                }

                val photo = extractForwardedPhoto(obj.message, allowedUserId, secondaryIds)
                if (photo != null) {
                    synchronized(photoLock) {
                        photosByKey["${photo.chatId}_${photo.messageId}"] = photo
                    }
                    if (photo.localPath == null) {
                        requestArtworkDownloadIfNeeded(photo.fileId)
                    } else {
                        val photosSnapshot = snapshotPhotos()
                        updateAndPersistMediaItems { current ->
                            PosterPairingEngine.pairPosters(current, photosSnapshot)
                        }
                    }
                    return
                }

                val mediaItem = extractForwardedMedia(obj.message, allowedUserId, secondaryIds) ?: return
                catalogCache.unblockItem(mediaItem)
                if (mediaItem.thumbnailFileId != null && mediaItem.thumbnailPath == null) {
                    requestArtworkDownloadIfNeeded(mediaItem.thumbnailFileId)
                }
                val photosSnapshot = snapshotPhotos()
                updateAndPersistMediaItems { current ->
                    val merged = mergeMediaItems(current, listOf(mediaItem))
                    PosterPairingEngine.pairPosters(merged, photosSnapshot)
                }
            }

            is TdApi.UpdateFile -> {
                _fileUpdates.tryEmit(obj.file)
                val local = obj.file.local
                if (local != null && local.isDownloadingCompleted && local.path.isNotBlank()) {
                    onArtworkFileCompleted(obj.file.id, local.path)
                }
            }
        }
    }

    private fun handleAuthorizationState(
        state: TdApi.AuthorizationState,
        credentials: UserCredentials
    ) {
        val activeClient = client ?: return
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> {
                _connectionState.value = ConnectionState.Connecting
                val parameters = TdApi.SetTdlibParameters().apply {
                    useTestDc = false
                    databaseDirectory = databaseDir.absolutePath
                    filesDirectory = filesDir.absolutePath
                    databaseEncryptionKey = ByteArray(0)
                    useFileDatabase = true
                    useChatInfoDatabase = true
                    useMessageDatabase = true
                    useSecretChats = false
                    apiId = credentials.apiId
                    apiHash = credentials.apiHash
                    systemLanguageCode = "en"
                    deviceModel = Build.MODEL ?: "Android"
                    systemVersion = Build.VERSION.RELEASE ?: "14"
                    applicationVersion = BuildConfig.VERSION_NAME
                }
                activeClient.send(parameters) { result ->
                    if (result is TdApi.Error) {
                        _connectionState.value = ConnectionState.Error(
                            formatTdError(result)
                        )
                    }
                }
            }

            is TdApi.AuthorizationStateWaitPhoneNumber -> {
                _connectionState.value = ConnectionState.Connecting
                activeClient.send(TdApi.CheckAuthenticationBotToken(credentials.botToken)) { result ->
                    if (result is TdApi.Error) {
                        _connectionState.value = ConnectionState.Error(
                            formatTdError(result)
                        )
                    }
                }
            }

            is TdApi.AuthorizationStateReady -> {
                _connectionState.value = ConnectionState.Connected
                sendCurrentNetworkType()
                activeClient.send(
                    TdApi.SetOption("use_storage_optimizer", TdApi.OptionValueBoolean(false))
                ) { /* no-op */ }
                activeClient.send(
                    TdApi.SetOption("use_pfs", TdApi.OptionValueBoolean(true))
                ) { /* no-op */ }
                activeClient.send(
                    TdApi.SetOption("prefer_ipv6", TdApi.OptionValueBoolean(false))
                ) { /* no-op */ }
                loadInitialChatHistory(credentials)
            }

            is TdApi.AuthorizationStateClosing -> {
                // Closing in progress; wait for AuthorizationStateClosed
            }

            is TdApi.AuthorizationStateClosed -> {
                closedSignal?.complete(Unit)
            }
        }
    }

    private fun snapshotPhotos(): List<PosterPhoto> {
        return synchronized(photoLock) {
            photosByKey.values.toList()
        }
    }

    private fun requestArtworkDownloadIfNeeded(fileId: Int) {
        if (fileId <= 0) return
        if (!requestedArtworkFileIds.add(fileId)) return
        val activeClient = client ?: return
        activeClient.send(TdApi.DownloadFile(fileId, 16, 0, 0, false)) { result ->
            if (result is TdApi.File && result.local?.isDownloadingCompleted == true && result.local.path.isNotBlank()) {
                onArtworkFileCompleted(result.id, result.local.path)
            }
        }
    }

    private fun onArtworkFileCompleted(fileId: Int, localPath: String) {
        var matchedPhoto = false
        synchronized(photoLock) {
            for ((key, photo) in photosByKey) {
                if (photo.fileId == fileId && photo.localPath != localPath) {
                    photosByKey[key] = photo.copy(localPath = localPath)
                    matchedPhoto = true
                }
            }
        }

        val photosSnapshot = if (matchedPhoto) snapshotPhotos() else emptyList()
        updateAndPersistMediaItems { current ->
            var changed = false
            val withThumb = current.map { item ->
                if (item.thumbnailFileId == fileId && item.thumbnailPath != localPath) {
                    changed = true
                    item.copy(thumbnailPath = localPath)
                } else {
                    item
                }
            }
            if (matchedPhoto) {
                PosterPairingEngine.pairPosters(withThumb, photosSnapshot)
            } else if (changed) {
                withThumb
            } else {
                current
            }
        }
    }

    companion object {
        private const val CLOSE_TIMEOUT_MS = 5_000L

        internal fun formatTdError(error: TdApi.Error): String {
            return "TDLib error ${error.code}: ${error.message}"
        }

        internal fun resolveNetworkType(
            hasInternet: Boolean,
            isWifiOrEthernet: Boolean,
            isCellular: Boolean,
            isRoaming: Boolean
        ): TdApi.NetworkType {
            if (!hasInternet) return TdApi.NetworkTypeNone()
            // Always report NetworkTypeWiFi when any internet transport (Wi-Fi or 4G/5G SIM) is active
            // so TDLib's C++ core does not throttle socket buffers or MTProto concurrency.
            return if (isWifiOrEthernet || isCellular || isRoaming) {
                TdApi.NetworkTypeWiFi()
            } else {
                TdApi.NetworkTypeOther()
            }
        }

        internal fun mergeMediaItems(
            existing: List<ForwardedMediaItem>,
            incoming: List<ForwardedMediaItem>
        ): List<ForwardedMediaItem> {
            val deduplicated = CatalogCacheRepository.deduplicateMediaItems(existing + incoming)
            return deduplicated.sortedWith(
                compareByDescending<ForwardedMediaItem> { it.receivedAtEpochSec }
                    .thenByDescending { it.messageId }
            )
        }

        internal fun isSenderAuthorized(
            senderUserId: Long,
            allowedUserId: Long,
            secondaryAllowedUserIds: Set<Long> = emptySet()
        ): Boolean {
            val isLocked = allowedUserId > 0L || secondaryAllowedUserIds.isNotEmpty()
            if (!isLocked) return true
            if (senderUserId <= 0L) return false
            return senderUserId == allowedUserId || senderUserId in secondaryAllowedUserIds
        }

        internal fun extractForwardedMedia(
            message: TdApi.Message,
            allowedUserId: Long,
            secondaryAllowedUserIds: Set<Long> = emptySet()
        ): ForwardedMediaItem? {
            val senderUserId = (message.senderId as? TdApi.MessageSenderUser)?.userId ?: 0L
            if (!isSenderAuthorized(senderUserId, allowedUserId, secondaryAllowedUserIds)) {
                return null
            }

            return when (val content = message.content) {
                is TdApi.MessageVideo -> {
                    val video = content.video
                    val file = video.video
                    val rawName = video.fileName.ifBlank { "video_${message.id}.mp4" }
                    val rawMime = video.mimeType.ifBlank { "video/mp4" }
                    if (!MediaSecurityValidator.isAllowedVideoMetadata(rawName, rawMime)) {
                        return null
                    }
                    val thumbFile = video.thumbnail?.file
                    val thumbPath = thumbFile?.local
                        ?.takeIf { it.isDownloadingCompleted && it.path.isNotBlank() }
                        ?.path
                    ForwardedMediaItem(
                        chatId = message.chatId,
                        messageId = message.id,
                        fileId = file.id,
                        fileName = MediaSecurityValidator.sanitizeFileName(rawName),
                        fileSize = file.size,
                        mimeType = rawMime,
                        senderUserId = senderUserId,
                        receivedAtEpochSec = message.date,
                        thumbnailFileId = thumbFile?.id,
                        thumbnailPath = thumbPath,
                        mediaAlbumId = message.mediaAlbumId,
                        caption = content.caption?.text.orEmpty(),
                        remoteFileId = file.remote?.id.orEmpty(),
                        uniqueFileId = file.remote?.uniqueId.orEmpty()
                    )
                }

                is TdApi.MessageDocument -> {
                    val document = content.document
                    val file = document.document
                    val rawName = document.fileName.ifBlank { "document_${message.id}" }
                    val rawMime = document.mimeType.ifBlank { "application/octet-stream" }
                    if (!MediaSecurityValidator.isAllowedVideoMetadata(rawName, rawMime)) {
                        return null
                    }
                    val thumbFile = document.thumbnail?.file
                    val thumbPath = thumbFile?.local
                        ?.takeIf { it.isDownloadingCompleted && it.path.isNotBlank() }
                        ?.path
                    ForwardedMediaItem(
                        chatId = message.chatId,
                        messageId = message.id,
                        fileId = file.id,
                        fileName = MediaSecurityValidator.sanitizeFileName(rawName),
                        fileSize = file.size,
                        mimeType = rawMime,
                        senderUserId = senderUserId,
                        receivedAtEpochSec = message.date,
                        thumbnailFileId = thumbFile?.id,
                        thumbnailPath = thumbPath,
                        mediaAlbumId = message.mediaAlbumId,
                        caption = content.caption?.text.orEmpty(),
                        remoteFileId = file.remote?.id.orEmpty(),
                        uniqueFileId = file.remote?.uniqueId.orEmpty()
                    )
                }

                else -> null
            }
        }

        internal fun extractForwardedPhoto(
            message: TdApi.Message,
            allowedUserId: Long,
            secondaryAllowedUserIds: Set<Long> = emptySet()
        ): PosterPhoto? {
            val senderUserId = (message.senderId as? TdApi.MessageSenderUser)?.userId ?: 0L
            if (!isSenderAuthorized(senderUserId, allowedUserId, secondaryAllowedUserIds)) {
                return null
            }
            val content = message.content as? TdApi.MessagePhoto ?: return null
            val largestFile = content.photo.sizes.lastOrNull()?.photo ?: return null
            val localPath = largestFile.local
                ?.takeIf { it.isDownloadingCompleted && it.path.isNotBlank() }
                ?.path
            return PosterPhoto(
                chatId = message.chatId,
                messageId = message.id,
                mediaAlbumId = message.mediaAlbumId,
                receivedAtEpochSec = message.date,
                caption = content.caption?.text.orEmpty(),
                fileId = largestFile.id,
                localPath = localPath
            )
        }
    }
}
