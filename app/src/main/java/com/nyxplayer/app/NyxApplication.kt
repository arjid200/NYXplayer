package com.nyxplayer.app

import android.app.Application
import android.net.Uri
import android.os.Build
import androidx.media3.exoplayer.ExoPlayer
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.imageLoader
import coil.memory.MemoryCache
import coil.request.ImageRequest
import com.nyxplayer.app.data.CredentialsRepository
import com.nyxplayer.app.data.UserCredentials
import com.nyxplayer.app.download.ChunkDownloadManager
import com.nyxplayer.app.download.DownloadForegroundService
import com.nyxplayer.app.download.DownloadStatus
import com.nyxplayer.app.player.PlaybackPositionStore
import com.nyxplayer.app.player.TdlibStreamingDataSource
import com.nyxplayer.app.storage.LocalLibraryManager
import com.nyxplayer.app.storage.StreamCacheManager
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.tdlib.TdlibManager
import com.nyxplayer.app.util.DeviceProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

class NyxApplication : Application(), ImageLoaderFactory {

    val sharedArtworkHttpClient: okhttp3.OkHttpClient by lazy {
        com.nyxplayer.app.media.FanartApiService.buildDoHHttpClient().also {
            com.nyxplayer.app.media.FanartApiService.configureSharedClient(it)
        }
    }

    override fun newImageLoader(): ImageLoader {
        val lowRamOrTv = DeviceProfile.isLowRamOrTv(this)
        val allowHw = DeviceProfile.supportsHardwareBitmaps()
        return ImageLoader.Builder(this)
            .okHttpClient { sharedArtworkHttpClient }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(if (lowRamOrTv) 0.12 else 0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(java.io.File(cacheDir, "artwork_cache"))
                    .maxSizeBytes(if (lowRamOrTv) 100L * 1024L * 1024L else 250L * 1024L * 1024L)
                    .build()
            }
            .crossfade(if (lowRamOrTv) 0 else 120)
            .allowRgb565(lowRamOrTv)
            .allowHardware(allowHw)
            .respectCacheHeaders(false)
            .build()
    }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    lateinit var credentialsRepository: CredentialsRepository
        private set

    lateinit var tdlibManager: TdlibManager
        private set

    lateinit var localLibraryManager: LocalLibraryManager
        private set

    lateinit var chunkDownloadManager: ChunkDownloadManager
        private set

    lateinit var playbackPositionStore: PlaybackPositionStore
        private set

    lateinit var streamCacheManager: StreamCacheManager
        private set

    @Volatile
    private var activePlayer: ExoPlayer? = null

    fun registerActivePlayer(player: ExoPlayer) {
        activePlayer = player
    }

    fun unregisterActivePlayer(player: ExoPlayer) {
        if (activePlayer === player) {
            activePlayer = null
        }
    }

    fun stopActivePlayer() {
        val player = activePlayer ?: return
        activePlayer = null
        runCatching {
            player.stop()
            player.release()
        }
    }

    override fun onCreate() {
        super.onCreate()
        runCatching {
            com.nyxplayer.app.security.NativeSecretsProvider.verifyIntegrity(this)
        }
        // Pre-initialize shared DoH OkHttpClient on IO thread so startup doesn't drop frames
        appScope.launch(Dispatchers.IO) {
            sharedArtworkHttpClient
        }
        credentialsRepository = CredentialsRepository(this)
        tdlibManager = TdlibManager(this, credentialsRepository)
        localLibraryManager = LocalLibraryManager(this)
        chunkDownloadManager = ChunkDownloadManager(this, tdlibManager, localLibraryManager)
        playbackPositionStore = PlaybackPositionStore(this)
        tdlibManager.isFileTransferAuthorized = { fileId, uniqueId ->
            chunkDownloadManager.isFileDownloadActive(fileId, uniqueId) ||
                TdlibStreamingDataSource.isStreamActive(fileId) ||
                tdlibManager.isPreWarmActive(fileId)
        }
        tdlibManager.onFileUpdateListener = { file ->
            chunkDownloadManager.onFileUpdate(file)
        }
        streamCacheManager = StreamCacheManager(
            context = this,
            tdlibManager = tdlibManager,
            chunkDownloadManager = chunkDownloadManager,
            playbackPositionStore = playbackPositionStore,
            credentialsRepository = credentialsRepository
        )

        appScope.launch(Dispatchers.IO) {
            credentialsRepository.seedPersonalCredentialsIfMissing()
        }

        appScope.launch {
            localLibraryManager.scanLibrary()
            streamCacheManager.enforceStorageBudget()
        }

        credentialsRepository.libraryFolderUriFlow
            .distinctUntilChanged()
            .onEach { uriString ->
                val uri = uriString?.let { Uri.parse(it) }
                localLibraryManager.setCustomFolderUri(uri)
                localLibraryManager.scanLibrary()
            }
            .launchIn(appScope)

        credentialsRepository.credentialsFlow
            .distinctUntilChanged()
            .onEach { credentials ->
                tdlibManager.startOrRestart(credentials)
            }
            .launchIn(appScope)

        tdlibManager.mediaItems
            .onEach { items ->
                chunkDownloadManager.restoreCheckpoints(items)
                val loader = applicationContext.imageLoader
                val lowRamOrTv = DeviceProfile.isLowRamOrTv(this@NyxApplication)
                val allowHw = DeviceProfile.supportsHardwareBitmaps()
                val posterW = if (lowRamOrTv) 240 else 400
                val posterH = if (lowRamOrTv) 360 else 600
                items.take(if (lowRamOrTv) 15 else 30).forEach { item ->
                    val cacheKeyBase = item.uniqueFileId.ifBlank { item.itemKey }
                    item.posterPath?.takeIf { it.startsWith("http", ignoreCase = true) }?.let { url ->
                        val key = "remote_poster_${cacheKeyBase}_${url.hashCode()}"
                        loader.enqueue(
                            ImageRequest.Builder(this)
                                .data(url)
                                .memoryCacheKey(key)
                                .diskCacheKey(key)
                                .size(posterW, posterH)
                                .allowRgb565(lowRamOrTv)
                                .allowHardware(allowHw)
                                .build()
                        )
                    }
                    item.clearLogoUrl?.takeIf { it.startsWith("http", ignoreCase = true) }?.let { url ->
                        val logoKey = "logo_$cacheKeyBase"
                        loader.enqueue(
                            ImageRequest.Builder(this)
                                .data(url)
                                .memoryCacheKey(logoKey)
                                .diskCacheKey(logoKey)
                                .allowHardware(allowHw)
                                .build()
                        )
                    }
                    item.seasonPosterUrl?.takeIf { it.startsWith("http", ignoreCase = true) }?.let { url ->
                        val seasonKey = "season_poster_${cacheKeyBase}_${url.hashCode()}"
                        loader.enqueue(
                            ImageRequest.Builder(this)
                                .data(url)
                                .memoryCacheKey(seasonKey)
                                .diskCacheKey(seasonKey)
                                .size(posterW, posterH)
                                .allowRgb565(lowRamOrTv)
                                .allowHardware(allowHw)
                                .build()
                        )
                    }
                    if (!lowRamOrTv) {
                        item.episodeStillUrl?.takeIf { it.startsWith("http", ignoreCase = true) }?.let { url ->
                            val stillKey = "episode_still_${cacheKeyBase}_${url.hashCode()}"
                            loader.enqueue(
                                ImageRequest.Builder(this)
                                    .data(url)
                                    .memoryCacheKey(stillKey)
                                    .diskCacheKey(stillKey)
                                    .size(320, 180)
                                    .allowHardware(allowHw)
                                    .build()
                            )
                        }
                    }
                }
            }
            .launchIn(appScope)

        combine(tdlibManager.mediaItems, localLibraryManager.localFiles) { items, locals ->
            items to locals
        }
            .onEach { (items, locals) ->
                chunkDownloadManager.syncWithLocalLibrary(items, locals)
            }
            .launchIn(appScope)
    }

    fun startOrResumeDownload(
        item: ForwardedMediaItem,
        targetFileNameOverride: String? = null
    ) {
        chunkDownloadManager.startOrResume(item, targetFileNameOverride)
        val status = chunkDownloadManager.downloads.value[item.itemKey]?.status
        if (status !is DownloadStatus.Error &&
            (targetFileNameOverride != null || status !is DownloadStatus.Completed)
        ) {
            DownloadForegroundService.start(this)
        }
    }

    fun pauseDownload(itemKey: String) {
        chunkDownloadManager.pause(itemKey)
    }

    fun enqueueOrderedBatch(items: List<ForwardedMediaItem>) {
        if (items.isEmpty()) return
        chunkDownloadManager.enqueueOrderedBatch(items)
        DownloadForegroundService.start(this)
    }

    fun pauseAllDownloads() {
        chunkDownloadManager.pauseAllDownloads()
    }

    fun cancelBatchQueue() {
        chunkDownloadManager.cancelQueue()
    }

    suspend fun saveAndConnect(credentials: UserCredentials) {
        credentialsRepository.saveCredentials(credentials)
        tdlibManager.startOrRestart(credentials, wipeDatabase = true)
    }

    suspend fun resetCredentials() {
        credentialsRepository.clearCredentials()
        tdlibManager.disconnectAndClear()
    }

    suspend fun setLibraryFolderUri(uri: Uri?) {
        credentialsRepository.setLibraryFolderUri(uri?.toString())
        localLibraryManager.setCustomFolderUri(uri)
        localLibraryManager.scanLibrary()
    }

    suspend fun dismissBatteryBanner() {
        credentialsRepository.setBatteryBannerDismissed(true)
    }
}
