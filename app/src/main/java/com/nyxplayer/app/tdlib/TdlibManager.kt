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
import com.nyxplayer.app.data.AuthMode
import com.nyxplayer.app.data.CatalogCacheRepository
import com.nyxplayer.app.data.CredentialsRepository
import com.nyxplayer.app.data.UserCredentials
import com.nyxplayer.app.media.MetadataEnrichmentRepository
import com.nyxplayer.app.media.PosterPairingEngine
import com.nyxplayer.app.media.PosterPhoto
import com.nyxplayer.app.security.MediaSecurityValidator
import com.nyxplayer.app.security.SecurityGuard
import java.util.Collections
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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

sealed interface AuthPromptState {
    data object None : AuthPromptState
    data class WaitCode(val codeLength: Int = 5) : AuthPromptState
    data class WaitPassword(val passwordHint: String = "") : AuthPromptState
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
    val uniqueFileId: String = "",
    val backdropUrl: String? = null,
    val clearLogoUrl: String? = null,
    val seasonPosterUrl: String? = null,
    val episodeStillUrl: String? = null,
    val tmdbId: Int? = null,
    val tvdbId: Int? = null
) {
    val itemKey: String
        get() = if (chatId != 0L && messageId != 0L) {
            "${chatId}_${messageId}"
        } else {
            uniqueFileId.trim().ifBlank { "item_${chatId}_${messageId}" }
        }
}

class TdlibManager(
    context: Context,
    private val credentialsRepository: CredentialsRepository? = null
) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleMutex = Mutex()

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.NoCredentials)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _connectionStateText = MutableStateFlow("Connecting...")
    val connectionStateText: StateFlow<String> = _connectionStateText.asStateFlow()

    private val _authPromptState = MutableStateFlow<AuthPromptState>(AuthPromptState.None)
    val authPromptState: StateFlow<AuthPromptState> = _authPromptState.asStateFlow()

    val isAuthorized: Boolean
        get() = _connectionState.value is ConnectionState.Connected

    private val catalogCache = CatalogCacheRepository(appContext)
    private val metadataEnrichment = MetadataEnrichmentRepository(appContext)

    val mediaItems: StateFlow<List<ForwardedMediaItem>> = catalogCache.catalogItemsFlow

    private val _fileUpdates = MutableSharedFlow<TdApi.File>(
        extraBufferCapacity = 256,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val fileUpdates: SharedFlow<TdApi.File> = _fileUpdates.asSharedFlow()

    private val _detectedSenderIds = MutableSharedFlow<Long>(extraBufferCapacity = 32)
    val detectedSenderIds: SharedFlow<Long> = _detectedSenderIds.asSharedFlow()

    @Volatile
    var isFileTransferAuthorized: ((fileId: Int, uniqueId: String?) -> Boolean)? = null

    @Volatile
    var onFileUpdateListener: ((TdApi.File) -> Unit)? = null

    fun isArtworkDownloadActive(fileId: Int): Boolean = false

    private val preWarmFileIds = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()
    private val tailPreWarmedFileIds = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()

    fun isPreWarmActive(fileId: Int): Boolean = fileId > 0 && fileId in preWarmFileIds

    fun isTailPreWarmed(fileId: Int): Boolean = fileId > 0 && fileId in tailPreWarmedFileIds

    suspend fun preWarmStream(item: ForwardedMediaItem): Int? {
        if (item.chatId == 0L || item.messageId == 0L) return null
        val activeFile = resolveActiveFile(item, forceRefresh = false)
        val freshId = activeFile?.id?.takeIf { it > 0 }
            ?: resolveActiveFileId(item, forceRefresh = true).takeIf { it > 0 }
            ?: return null
        if (activeFile?.local?.isDownloadingCompleted == true) return freshId
        preWarmFileIds.add(freshId)
        val totalSize = maxOf(activeFile?.size ?: 0L, activeFile?.expectedSize ?: 0L, item.fileSize)
        scope.launch {
            if (com.nyxplayer.app.player.TdlibStreamingDataSource.isStreamActive(freshId)) return@launch
            sendRequest(TdApi.DownloadFile(freshId, 16, 0L, 262_144L, true))
            if (freshId in preWarmFileIds &&
                !com.nyxplayer.app.player.TdlibStreamingDataSource.isStreamActive(freshId) &&
                totalSize > 4_194_304L &&
                tailPreWarmedFileIds.add(freshId)
            ) {
                val tailOffset = (totalSize - 2_097_152L).coerceAtLeast(0L)
                sendRequest(TdApi.DownloadFile(freshId, 16, tailOffset, 2_097_152L, false))
            }
        }
        return freshId
    }

    fun cancelStreamPreWarm(fileId: Int) {
        if (fileId <= 0) return
        if (!preWarmFileIds.remove(fileId)) return
        if (isFileTransferAuthorized?.invoke(fileId, null) == true) return
        client?.send(TdApi.CancelDownloadFile(fileId, false)) { /* no-op */ }
    }

    @Volatile
    private var client: Client? = null

    @Volatile
    private var activeCredentials: UserCredentials? = null

    @Volatile
    private var activeDbEncryptionKey: ByteArray = ByteArray(0)

    @Volatile
    private var closedSignal: CompletableDeferred<Unit>? = null

    private val photoLock = Any()
    private val photosByKey = LinkedHashMap<String, PosterPhoto>()
    private val requestedArtworkFileIds = Collections.synchronizedSet(HashSet<Int>())
    val mainDcId = AtomicInteger(0)
    val speedLimitEventCount = AtomicInteger(0)

    private val databaseDir: File
        get() = SecurityGuard.enforcePrivateDirPermissions(File(appContext.filesDir, "tdlib_db"))

    private val filesDir: File
        get() = SecurityGuard.enforcePrivateDirPermissions(File(appContext.cacheDir, "tdlib_files"))

    private val connectivityManager: ConnectivityManager? =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val downloadLockCount = AtomicInteger(0)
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
            sendNetworkType(TdApi.NetworkTypeWiFi())
        }

        override fun onLost(network: Network) {
            sendCurrentNetworkType()
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities
        ) {
            sendNetworkType(resolveCapabilitiesToTdNetworkType(networkCapabilities))
        }
    }

    init {
        configureVerbosity()
        registerNetworkCallback()
        scope.launch {
            metadataEnrichment.clearStaleNegativeEntries()
            val persisted = catalogCache.loadItems()
            if (persisted.isNotEmpty()) {
                val (validated, changed) = CatalogCacheRepository.validatePersistedDownloads(
                    appContext,
                    persisted
                )
                val (dedupedPosters, postersCleaned) = CatalogCacheRepository.clearDuplicatedPosters(validated)
                if (changed || postersCleaned) {
                    catalogCache.updateCatalog { current ->
                        mergeMediaItems(dedupedPosters, current)
                    }
                }
                val missingPosters = dedupedPosters.filter {
                    it.posterPath.isNullOrBlank() || it.clearLogoUrl.isNullOrBlank()
                }
                if (missingPosters.isNotEmpty()) {
                    triggerEnrichment(missingPosters)
                }
            }
        }
    }

    private fun updateAndPersistMediaItems(
        transform: (List<ForwardedMediaItem>) -> List<ForwardedMediaItem>
    ) {
        catalogCache.updateCatalog(transform)
    }

    private fun registerNetworkCallback() {
        val cm = connectivityManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                cm.registerDefaultNetworkCallback(networkCallback)
            } else {
                val req = android.net.NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                cm.registerNetworkCallback(req, networkCallback)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun sendCurrentNetworkType() {
        val cm = connectivityManager ?: return
        val netType: TdApi.NetworkType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val caps = runCatching {
                cm.getNetworkCapabilities(cm.activeNetwork)
            }.getOrNull()
            resolveCapabilitiesToTdNetworkType(caps)
        } else {
            val info = runCatching { cm.activeNetworkInfo }.getOrNull()
            if (info != null && info.isConnected) {
                when (info.type) {
                    ConnectivityManager.TYPE_WIFI,
                    ConnectivityManager.TYPE_ETHERNET -> TdApi.NetworkTypeWiFi()
                    ConnectivityManager.TYPE_MOBILE -> {
                        if (info.isRoaming) TdApi.NetworkTypeMobileRoaming() else TdApi.NetworkTypeMobile()
                    }
                    else -> TdApi.NetworkTypeOther()
                }
            } else {
                TdApi.NetworkTypeNone()
            }
        }
        sendNetworkType(netType)
    }

    private fun sendNetworkType(networkType: TdApi.NetworkType) {
        val activeClient = client ?: return
        activeClient.send(TdApi.SetNetworkType(networkType)) { /* no-op */ }
    }

    fun wakeNetworkTransport() {
        val activeClient = client ?: return
        activeClient.send(TdApi.SetNetworkType(TdApi.NetworkTypeWiFi())) { /* no-op */ }
        activeClient.send(TdApi.GetCurrentState()) { /* no-op */ }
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
        if (isAuthorized) return true
        return withTimeoutOrNull(timeoutMs) {
            _connectionState.first { it is ConnectionState.Connected }
            true
        } ?: isAuthorized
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
                        catalogCache.replaceAll(emptyList())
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
                _authPromptState.value = AuthPromptState.None
                activeDbEncryptionKey = credentialsRepository?.getOrCreateTdlibDbKey() ?: ByteArray(0)
                val authFingerprint = computeAuthFingerprint(credentials)
                val fingerprintFile = File(databaseDir, ".auth_fingerprint")
                val previousFingerprint = runCatching {
                    if (fingerprintFile.exists()) fingerprintFile.readText().trim() else null
                }.getOrNull()
                val hasExistingTdlibDb = File(databaseDir, "td.binlog").exists()
                val fingerprintChanged = hasExistingTdlibDb && previousFingerprint != authFingerprint
                val shouldWipe = wipeDatabase || activeCredentials != null || fingerprintChanged
                closeExistingClientLocked(deleteDb = shouldWipe)
                synchronized(photoLock) { photosByKey.clear() }
                requestedArtworkFileIds.clear()
                if (shouldWipe) {
                    catalogCache.clear()
                    catalogCache.replaceAll(emptyList())
                }
                runCatching {
                    databaseDir.mkdirs()
                    fingerprintFile.writeText(authFingerprint)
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

    suspend fun submitAuthCode(code: String): Result<Unit> {
        val result = sendRequest(TdApi.CheckAuthenticationCode(code.trim()))
        return result.map { Unit }
    }

    suspend fun submitAuthPassword(password: String): Result<Unit> {
        val result = sendRequest(TdApi.CheckAuthenticationPassword(password))
        return result.map { Unit }
    }

    fun markLocalSavedUri(itemKey: String, savedUri: String) {
        updateAndPersistMediaItems { current ->
            current.map { item ->
                if (item.itemKey == itemKey) item.copy(localSavedUri = savedUri) else item
            }
        }
    }

    suspend fun resolveActiveFile(item: ForwardedMediaItem, forceRefresh: Boolean = false): TdApi.File? {
        val resolveStartMs = android.os.SystemClock.elapsedRealtime()
        if (!forceRefresh && item.fileId > 0) {
            val localFile = withTimeoutOrNull(8_000L) {
                sendRequest(TdApi.GetFile(item.fileId)).getOrNull()
            }
            val expectedUid = item.uniqueFileId.trim()
            val actualUid = localFile?.remote?.uniqueId?.trim().orEmpty()
            val uidMatches = expectedUid.isBlank() || actualUid == expectedUid
            if (localFile != null &&
                localFile.id > 0 &&
                uidMatches &&
                localFile.remote?.id?.isNotBlank() == true &&
                (localFile.local?.canBeDownloaded == true || localFile.local?.isDownloadingCompleted == true)
            ) {
                val dt = android.os.SystemClock.elapsedRealtime() - resolveStartMs
                android.util.Log.i("NyxStreamPerf", "t1_getMessage fileId=${localFile.id} cached=true elapsedMs=$dt")
                return localFile
            }
        }
        val refreshedId = refreshFileReference(item.chatId, item.messageId)
        if (refreshedId != null && refreshedId > 0) {
            val refreshedFile = withTimeoutOrNull(8_000L) {
                sendRequest(TdApi.GetFile(refreshedId)).getOrNull()
            }
            if (refreshedFile != null) {
                val dt = android.os.SystemClock.elapsedRealtime() - resolveStartMs
                android.util.Log.i("NyxStreamPerf", "t1_getMessage fileId=${refreshedFile.id} cached=false elapsedMs=$dt")
                return refreshedFile
            }
        }
        if (item.remoteFileId.isNotBlank()) {
            val remoteResult = withTimeoutOrNull(8_000L) {
                sendRequest(TdApi.GetRemoteFile(item.remoteFileId, null)).getOrNull()
            }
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
                return remoteResult
            }
        }
        return if (item.fileId > 0) {
            withTimeoutOrNull(8_000L) {
                sendRequest(TdApi.GetFile(item.fileId)).getOrNull()
            }
        } else null
    }

    suspend fun resolveActiveFileId(item: ForwardedMediaItem, forceRefresh: Boolean = false): Int {
        return resolveActiveFile(item, forceRefresh)?.id ?: item.fileId
    }

    suspend fun refreshFileReference(chatId: Long, messageId: Long): Int? {
        if (chatId == 0L || messageId == 0L) return null
        val firstMessage = withTimeoutOrNull(8_000L) {
            sendRequest(TdApi.GetMessage(chatId, messageId)).getOrNull()
        }
        val message = firstMessage ?: run {
            withTimeoutOrNull(6_000L) {
                sendRequest(TdApi.GetChat(chatId)).getOrNull()
            }
            withTimeoutOrNull(8_000L) {
                sendRequest(TdApi.GetMessage(chatId, messageId)).getOrNull()
            }
        } ?: return null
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
        val items = mediaItems.value
        scope.launch {
            refreshSeriesMetadata(items)
        }
        triggerEnrichment(items, forceRefresh = true)
    }

    private fun triggerEnrichment(items: List<ForwardedMediaItem>, forceRefresh: Boolean = false) {
        if (items.isEmpty()) return
        scope.launch {
            metadataEnrichment.enrichItems(items, forceRefresh = forceRefresh) { resolvedKey, art ->
                val current = mediaItems.value
                for (item in current) {
                    val key = item.uniqueFileId.trim().ifBlank { item.itemKey }
                    if (key != resolvedKey) continue
                    val newPoster = item.posterPath?.takeIf { it.isNotBlank() } ?: art.posterUrl
                    val newBackdrop = item.backdropUrl?.takeIf { it.isNotBlank() } ?: art.backdropUrl
                    val newLogo = art.clearLogoUrl ?: item.clearLogoUrl
                    val newSeasonPoster = art.seasonPosterUrl ?: item.seasonPosterUrl
                    val newEpisodeStill = art.episodeStillUrl ?: item.episodeStillUrl
                    val newTmdbId = art.tmdbId ?: item.tmdbId
                    val newTvdbId = art.tvdbId ?: item.tvdbId
                    if (newPoster != item.posterPath ||
                        newBackdrop != item.backdropUrl ||
                        newLogo != item.clearLogoUrl ||
                        newSeasonPoster != item.seasonPosterUrl ||
                        newEpisodeStill != item.episodeStillUrl ||
                        newTmdbId != item.tmdbId ||
                        newTvdbId != item.tvdbId
                    ) {
                        catalogCache.upsertEnrichedItem(
                            item.copy(
                                posterPath = newPoster,
                                backdropUrl = newBackdrop,
                                clearLogoUrl = newLogo,
                                seasonPosterUrl = newSeasonPoster,
                                episodeStillUrl = newEpisodeStill,
                                tmdbId = newTmdbId,
                                tvdbId = newTvdbId
                            )
                        )
                    }
                }
            }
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

    private suspend fun ingestVideoMessages(
        messages: List<TdApi.Message>,
        credentials: UserCredentials,
        unblockDismissed: Boolean = false
    ) {
        if (messages.isEmpty()) return
        val allowedUserId = activeCredentials?.allowedUserId ?: credentials.allowedUserId
        val secondaryIds = activeCredentials?.secondaryAllowedUserIds ?: credentials.secondaryAllowedUserIds
        val extracted = messages.mapNotNull { message ->
            extractForwardedMedia(message, allowedUserId, secondaryIds)
        }
        android.util.Log.e(
            "NyxTdlib",
            "ingestVideoMessages input=${messages.size} extracted=${extracted.size} unblock=$unblockDismissed"
        )
        if (extracted.isEmpty()) return

        val itemsToIngest = if (unblockDismissed) {
            extracted.forEach { catalogCache.unblockItem(it) }
            extracted
        } else {
            val dismissedIds = catalogCache.loadDismissedIds()
            extracted.filterNot { item ->
                val uid = item.uniqueFileId.trim()
                (uid.isNotBlank() && "uid:$uid" in dismissedIds) ||
                    CatalogCacheRepository.fallbackContentKey(item) in dismissedIds
            }
        }
        if (itemsToIngest.isEmpty()) return

        // 1. Immediately publish items into CatalogCacheRepository unless it's a single live UpdateNewMessage
        //    For single live arrivals, pre-warm TMDB + Coil RAM cache first (capped at 1.2s) so it paints with poster on frame 1!
        if (itemsToIngest.size == 1 && unblockDismissed) {
            val single = itemsToIngest.first()
            if (single.posterPath.isNullOrBlank()) {
                val preloaded = kotlinx.coroutines.withTimeoutOrNull(2_500L) {
                    metadataEnrichment.enrichAndPreloadBeforePublish(listOf(single))
                } ?: itemsToIngest
                updateAndPersistMediaItems { current ->
                    mergeMediaItems(current, preloaded)
                }
                val stillMissing = preloaded.filter { it.posterPath.isNullOrBlank() || it.clearLogoUrl.isNullOrBlank() }
                if (stillMissing.isNotEmpty()) {
                    triggerEnrichment(stillMissing)
                }
                return
            }
        }

        updateAndPersistMediaItems { current ->
            mergeMediaItems(current, itemsToIngest)
        }

        // 2. Launch parallel live enrichment for any item missing a poster or ClearLogo
        val currentMap = catalogCache.catalogMap.value
        val needsEnrichment = itemsToIngest.mapNotNull { item ->
            val key = item.uniqueFileId.trim().ifBlank { item.itemKey }
            val existing = currentMap[key] ?: item
            if (existing.posterPath.isNullOrBlank() || existing.clearLogoUrl.isNullOrBlank()) {
                existing
            } else {
                null
            }
        }
        if (needsEnrichment.isNotEmpty()) {
            triggerEnrichment(needsEnrichment)
        }
    }

    private fun loadInitialChatHistory(credentials: UserCredentials) {
        scope.launch {
            val chats = sendRequest(TdApi.GetChats(TdApi.ChatListMain(), 20)).getOrNull() ?: return@launch
            val collectedMessages = coroutineScope {
                chats.chatIds.map { chatId ->
                    async {
                        val chat = sendRequest(TdApi.GetChat(chatId)).getOrNull() ?: return@async emptyList()
                        if (chat.type !is TdApi.ChatTypePrivate) return@async emptyList()
                        val found = sendRequest(
                            TdApi.SearchChatMessages(
                                chatId,
                                null,
                                "",
                                null,
                                0L,
                                0,
                                100,
                                TdApi.SearchMessagesFilterVideo()
                            )
                        ).getOrNull() ?: return@async emptyList()
                        found.messages.toList()
                    }
                }.awaitAll().flatten()
            }

            ingestVideoMessages(collectedMessages, credentials, unblockDismissed = false)
        }
    }

    private fun computeAuthFingerprint(credentials: UserCredentials): String {
        val raw = "${credentials.authMode.name}:${credentials.apiId}:${credentials.botToken.trim()}:${credentials.phoneNumber.trim()}"
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun configureVerbosity() {
        runCatching {
            Client.execute(TdApi.SetLogVerbosityLevel(1))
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
        android.util.Log.e("NyxTdlib", "Creating TDLib client (apiId=${credentials.apiId}, authMode=${credentials.authMode})")

        val newClient = Client.create(
            { obj -> handleUpdate(obj, credentials) },
            { error ->
                android.util.Log.e("NyxTdlib", "TDLib update handler error: ${error.message}")
                _connectionState.value = ConnectionState.Error(
                    error.message ?: "TDLib update handler error"
                )
            },
            { error ->
                android.util.Log.e("NyxTdlib", "TDLib client error: ${error.message}")
                _connectionState.value = ConnectionState.Error(
                    error.message ?: "TDLib client error"
                )
            }
        )
        client = newClient
        newClient.send(
            TdApi.SetOption("prefer_ipv6", TdApi.OptionValueBoolean(false))
        ) { /* no-op */ }
        sendCurrentNetworkType()
    }

    private fun handleUpdate(obj: TdApi.Object, credentials: UserCredentials) {
        when (obj) {
            is TdApi.UpdateAuthorizationState -> {
                handleAuthorizationState(obj.authorizationState, credentials)
            }

            is TdApi.UpdateConnectionState -> {
                android.util.Log.e("NyxTdlib", "ConnectionState -> ${obj.state.javaClass.simpleName}")
                _connectionStateText.value = when (obj.state) {
                    is TdApi.ConnectionStateReady -> "Ready"
                    is TdApi.ConnectionStateUpdating -> "Updating..."
                    is TdApi.ConnectionStateWaitingForNetwork -> "Waiting for network..."
                    else -> "Connecting..."
                }
            }

            is TdApi.UpdateNewMessage -> {
                val senderUserId = (obj.message.senderId as? TdApi.MessageSenderUser)?.userId ?: 0L
                if (senderUserId > 0L) {
                    _detectedSenderIds.tryEmit(senderUserId)
                }

                val allowedUserId = activeCredentials?.allowedUserId ?: credentials.allowedUserId
                val secondaryIds = activeCredentials?.secondaryAllowedUserIds ?: credentials.secondaryAllowedUserIds
                val authorized = isSenderAuthorized(senderUserId, allowedUserId, secondaryIds)
                android.util.Log.e(
                    "NyxTdlib",
                    "UpdateNewMessage chat=${obj.message.chatId} msg=${obj.message.id} sender=$senderUserId allowed=$allowedUserId auth=$authorized content=${obj.message.content.javaClass.simpleName}"
                )
                if (!authorized) {
                    return
                }

                scope.launch {
                    ingestVideoMessages(listOf(obj.message), credentials, unblockDismissed = true)
                }
            }

            is TdApi.UpdateMessageContent -> {
                val allowedUserId = activeCredentials?.allowedUserId ?: credentials.allowedUserId
                val secondaryIds = activeCredentials?.secondaryAllowedUserIds ?: credentials.secondaryAllowedUserIds
                scope.launch {
                    val message = sendRequest(TdApi.GetMessage(obj.chatId, obj.messageId)).getOrNull() ?: return@launch
                    val senderUserId = (message.senderId as? TdApi.MessageSenderUser)?.userId ?: 0L
                    if (!isSenderAuthorized(senderUserId, allowedUserId, secondaryIds)) return@launch
                    ingestVideoMessages(listOf(message), credentials, unblockDismissed = true)
                }
            }

            is TdApi.UpdateSpeedLimitNotification -> {
                speedLimitEventCount.incrementAndGet()
                if (BuildConfig.DEBUG) {
                    android.util.Log.i(
                        "NyxBench",
                        "UpdateSpeedLimitNotification isUpload=${obj.isUpload}"
                    )
                }
            }

            is TdApi.UpdateFile -> {
                _fileUpdates.tryEmit(obj.file)
                onFileUpdateListener?.invoke(obj.file)
                val local = obj.file.local
                if (local != null && local.isDownloadingActive &&
                    isFileTransferAuthorized?.invoke(obj.file.id, obj.file.remote?.uniqueId) == false
                ) {
                    client?.send(TdApi.CancelDownloadFile(obj.file.id, false)) { /* no-op */ }
                }
            }
        }
    }

    private fun handleAuthorizationState(
        state: TdApi.AuthorizationState,
        credentials: UserCredentials
    ) {
        android.util.Log.e("NyxTdlib", "AuthorizationState -> ${state.javaClass.simpleName}")
        val activeClient = client ?: return
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> {
                _connectionState.value = ConnectionState.Connecting
                val parameters = TdApi.SetTdlibParameters().apply {
                    useTestDc = false
                    databaseDirectory = databaseDir.absolutePath
                    filesDirectory = filesDir.absolutePath
                    databaseEncryptionKey = activeDbEncryptionKey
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
                        val msg = result.message.orEmpty()
                        if (activeDbEncryptionKey.isNotEmpty() &&
                            (msg.contains("key", ignoreCase = true) || msg.contains("decrypt", ignoreCase = true))
                        ) {
                            databaseDir.deleteRecursively()
                            activeClient.send(parameters) { retryResult ->
                                if (retryResult is TdApi.Error) {
                                    _connectionState.value = ConnectionState.Error(formatTdError(retryResult))
                                }
                            }
                        } else {
                            _connectionState.value = ConnectionState.Error(formatTdError(result))
                        }
                    }
                }
            }

            is TdApi.AuthorizationStateWaitPhoneNumber -> {
                _connectionState.value = ConnectionState.Connecting
                _authPromptState.value = AuthPromptState.None
                val authRequest: TdApi.Function<TdApi.Ok> = if (credentials.authMode == AuthMode.PHONE) {
                    TdApi.SetAuthenticationPhoneNumber(credentials.phoneNumber, null)
                } else {
                    TdApi.CheckAuthenticationBotToken(credentials.botToken)
                }
                activeClient.send(authRequest) { result ->
                    android.util.Log.e("NyxTdlib", "AuthRequest result -> ${result.javaClass.simpleName}")
                    if (result is TdApi.Error) {
                        android.util.Log.e("NyxTdlib", "AuthRequest error: ${result.code} ${result.message}")
                        _connectionState.value = ConnectionState.Error(
                            formatTdError(result)
                        )
                    }
                }
            }

            is TdApi.AuthorizationStateWaitCode -> {
                _connectionState.value = ConnectionState.Connecting
                _authPromptState.value = AuthPromptState.WaitCode()
            }

            is TdApi.AuthorizationStateWaitPassword -> {
                _connectionState.value = ConnectionState.Connecting
                _authPromptState.value = AuthPromptState.WaitPassword(state.passwordHint.orEmpty())
            }

            is TdApi.AuthorizationStateReady -> {
                _authPromptState.value = AuthPromptState.None
                _connectionState.value = ConnectionState.Connected
                sendNetworkType(TdApi.NetworkTypeWiFi())
                activeClient.send(
                    TdApi.SetOption("prefer_ipv6", TdApi.OptionValueBoolean(false))
                ) { /* no-op */ }
                activeClient.send(
                    TdApi.SetOption("use_storage_optimizer", TdApi.OptionValueBoolean(false))
                ) { /* no-op */ }
                activeClient.send(
                    TdApi.SetOption("disable_persistent_network_statistics", TdApi.OptionValueBoolean(true))
                ) { /* no-op */ }
                activeClient.send(TdApi.GetOption("main_dc_id")) { opt ->
                    if (opt is TdApi.OptionValueInteger) {
                        mainDcId.set(opt.value.toInt())
                    }
                }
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

        val thumbsDir = File(appContext.filesDir, "thumbs").apply { mkdirs() }
        val photosSnapshot = if (matchedPhoto) snapshotPhotos() else emptyList()
        updateAndPersistMediaItems { current ->
            var changed = false
            val withThumb = current.map { item ->
                if (item.thumbnailFileId == fileId) {
                    val thumbKey = item.uniqueFileId.ifBlank { item.itemKey }
                        .replace(Regex("[^A-Za-z0-9._-]"), "_")
                    val uniqueThumbFile = File(thumbsDir, "$thumbKey.jpg")
                    val resolvedThumbPath = runCatching {
                        val src = File(localPath)
                        if (src.exists() && src.isFile && (!uniqueThumbFile.exists() || uniqueThumbFile.length() == 0L)) {
                            src.copyTo(uniqueThumbFile, overwrite = true)
                        }
                        if (uniqueThumbFile.exists() && uniqueThumbFile.length() > 0L) {
                            uniqueThumbFile.absolutePath
                        } else {
                            localPath
                        }
                    }.getOrDefault(localPath)
                    if (item.thumbnailPath != resolvedThumbPath) {
                        changed = true
                        item.copy(thumbnailPath = resolvedThumbPath)
                    } else {
                        item
                    }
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
                    ForwardedMediaItem(
                        chatId = message.chatId,
                        messageId = message.id,
                        fileId = file.id,
                        fileName = MediaSecurityValidator.sanitizeFileName(rawName),
                        fileSize = file.size,
                        mimeType = rawMime,
                        senderUserId = senderUserId,
                        receivedAtEpochSec = message.date,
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
                    ForwardedMediaItem(
                        chatId = message.chatId,
                        messageId = message.id,
                        fileId = file.id,
                        fileName = MediaSecurityValidator.sanitizeFileName(rawName),
                        fileSize = file.size,
                        mimeType = rawMime,
                        senderUserId = senderUserId,
                        receivedAtEpochSec = message.date,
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
