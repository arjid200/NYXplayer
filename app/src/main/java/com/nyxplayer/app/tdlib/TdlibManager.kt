package com.nyxplayer.app.tdlib

import android.content.Context
import android.os.Build
import com.nyxplayer.app.BuildConfig
import com.nyxplayer.app.data.UserCredentials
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

data class ForwardedMediaItem(
    val chatId: Long,
    val messageId: Long,
    val fileId: Int,
    val fileName: String,
    val fileSize: Long,
    val mimeType: String,
    val senderUserId: Long,
    val receivedAtEpochSec: Int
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

    @Volatile
    private var client: Client? = null

    @Volatile
    private var activeCredentials: UserCredentials? = null

    @Volatile
    private var closedSignal: CompletableDeferred<Unit>? = null

    private val databaseDir: File
        get() = File(appContext.filesDir, "tdlib_db")

    private val filesDir: File
        get() = File(appContext.cacheDir, "tdlib_files")

    init {
        configureVerbosity()
    }

    fun startOrRestart(credentials: UserCredentials?, wipeDatabase: Boolean = false) {
        scope.launch {
            lifecycleMutex.withLock {
                if (credentials == null) {
                    closeExistingClientLocked(deleteDb = wipeDatabase)
                    activeCredentials = null
                    _mediaItems.value = emptyList()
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
                closeExistingClientLocked(deleteDb = wipeDatabase || activeCredentials != null)
                _mediaItems.value = emptyList()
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

    suspend fun refreshFileReference(chatId: Long, messageId: Long): Int? {
        val message = sendRequest(TdApi.GetMessage(chatId, messageId)).getOrNull() ?: return null
        val allowedUserId = activeCredentials?.allowedUserId ?: 0L
        val refreshed = extractForwardedMedia(message, allowedUserId) ?: return null
        _mediaItems.update { current ->
            mergeMediaItems(current, listOf(refreshed))
        }
        return refreshed.fileId
    }

    private fun loadInitialChatHistory(credentials: UserCredentials) {
        scope.launch {
            val chats = sendRequest(TdApi.GetChats(TdApi.ChatListMain(), 20)).getOrNull() ?: return@launch
            val collected = mutableListOf<ForwardedMediaItem>()
            val allowedUserId = activeCredentials?.allowedUserId ?: credentials.allowedUserId

            for (chatId in chats.chatIds) {
                val chat = sendRequest(TdApi.GetChat(chatId)).getOrNull() ?: continue
                if (chat.type !is TdApi.ChatTypePrivate) continue

                val history = sendRequest(
                    TdApi.GetChatHistory(chatId, 0L, 0, 25, false)
                ).getOrNull() ?: continue

                for (message in history.messages) {
                    extractForwardedMedia(message, allowedUserId)?.let { collected.add(it) }
                }
            }

            if (collected.isNotEmpty()) {
                _mediaItems.update { current -> mergeMediaItems(current, collected) }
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
    }

    private fun handleUpdate(obj: TdApi.Object, credentials: UserCredentials) {
        when (obj) {
            is TdApi.UpdateAuthorizationState -> {
                handleAuthorizationState(obj.authorizationState, credentials)
            }

            is TdApi.UpdateNewMessage -> {
                val allowedUserId = activeCredentials?.allowedUserId ?: credentials.allowedUserId
                val mediaItem = extractForwardedMedia(obj.message, allowedUserId) ?: return
                _mediaItems.update { current ->
                    mergeMediaItems(current, listOf(mediaItem))
                }
            }

            is TdApi.UpdateFile -> {
                _fileUpdates.tryEmit(obj.file)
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

    companion object {
        private const val CLOSE_TIMEOUT_MS = 5_000L

        internal fun formatTdError(error: TdApi.Error): String {
            return "TDLib error ${error.code}: ${error.message}"
        }

        internal fun mergeMediaItems(
            existing: List<ForwardedMediaItem>,
            incoming: List<ForwardedMediaItem>
        ): List<ForwardedMediaItem> {
            val byKey = LinkedHashMap<String, ForwardedMediaItem>(existing.size + incoming.size)
            for (item in existing) {
                byKey[item.itemKey] = item
            }
            for (item in incoming) {
                byKey[item.itemKey] = item
            }
            return byKey.values.sortedWith(
                compareByDescending<ForwardedMediaItem> { it.receivedAtEpochSec }
                    .thenByDescending { it.messageId }
            )
        }

        internal fun extractForwardedMedia(
            message: TdApi.Message,
            allowedUserId: Long
        ): ForwardedMediaItem? {
            val senderUserId = (message.senderId as? TdApi.MessageSenderUser)?.userId ?: 0L
            if (allowedUserId != 0L && senderUserId != allowedUserId) {
                return null
            }

            return when (val content = message.content) {
                is TdApi.MessageVideo -> {
                    val video = content.video
                    val file = video.video
                    ForwardedMediaItem(
                        chatId = message.chatId,
                        messageId = message.id,
                        fileId = file.id,
                        fileName = video.fileName.ifBlank { "video_${message.id}.mp4" },
                        fileSize = file.size,
                        mimeType = video.mimeType.ifBlank { "video/mp4" },
                        senderUserId = senderUserId,
                        receivedAtEpochSec = message.date
                    )
                }

                is TdApi.MessageDocument -> {
                    val document = content.document
                    val file = document.document
                    ForwardedMediaItem(
                        chatId = message.chatId,
                        messageId = message.id,
                        fileId = file.id,
                        fileName = document.fileName.ifBlank { "document_${message.id}" },
                        fileSize = file.size,
                        mimeType = document.mimeType.ifBlank { "application/octet-stream" },
                        senderUserId = senderUserId,
                        receivedAtEpochSec = message.date
                    )
                }

                else -> null
            }
        }
    }
}
