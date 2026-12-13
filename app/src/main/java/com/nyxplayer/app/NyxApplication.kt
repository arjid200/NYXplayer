package com.nyxplayer.app

import android.app.Application
import android.net.Uri
import androidx.media3.exoplayer.ExoPlayer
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

class NyxApplication : Application() {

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
        credentialsRepository = CredentialsRepository(this)
        tdlibManager = TdlibManager(this)
        localLibraryManager = LocalLibraryManager(this)
        chunkDownloadManager = ChunkDownloadManager(this, tdlibManager, localLibraryManager)
        playbackPositionStore = PlaybackPositionStore(this)
        tdlibManager.isFileTransferAuthorized = { fileId, uniqueId ->
            chunkDownloadManager.isFileDownloadActive(fileId, uniqueId) ||
                TdlibStreamingDataSource.isStreamActive(fileId)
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
