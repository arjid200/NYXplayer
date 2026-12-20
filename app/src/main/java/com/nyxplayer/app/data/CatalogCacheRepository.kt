package com.nyxplayer.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.nyxplayer.app.media.MediaGroupingEngine
import com.nyxplayer.app.media.ParsedMediaKind
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.StringReader
import java.io.StringWriter
import java.util.Locale
import java.util.Properties

class CatalogCacheRepository(
    private val cacheFile: File
) {
    constructor(context: Context) : this(
        File(context.applicationContext.filesDir, CACHE_FILE_NAME)
    )

    private val ioLock = Any()
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dismissedFile: File
        get() = File(cacheFile.parentFile, "${cacheFile.nameWithoutExtension}_dismissed.properties")

    private val _catalogMap = MutableStateFlow<Map<String, ForwardedMediaItem>>(
        loadItems().associateBy { it.uniqueFileId.trim().ifBlank { it.itemKey } }
    )
    val catalogMap: StateFlow<Map<String, ForwardedMediaItem>> = _catalogMap.asStateFlow()

    val catalogItemsFlow: StateFlow<List<ForwardedMediaItem>> = _catalogMap
        .map { map -> map.values.sortedByDescending { it.receivedAtEpochSec } }
        .stateIn(
            scope = persistScope,
            started = SharingStarted.Eagerly,
            initialValue = _catalogMap.value.values.sortedByDescending { it.receivedAtEpochSec }
        )

    fun upsertEnrichedItem(updated: ForwardedMediaItem) {
        val key = updated.uniqueFileId.trim().ifBlank { updated.itemKey }
        _catalogMap.update { current ->
            current.toMutableMap().apply { put(key, updated) }
        }
        val snapshot = _catalogMap.value.values.toList()
        persistScope.launch {
            saveItems(snapshot)
        }
    }

    fun upsertBatch(items: List<ForwardedMediaItem>) {
        if (items.isEmpty()) return
        _catalogMap.update { current ->
            val next = LinkedHashMap(current)
            for (item in items) {
                val key = item.uniqueFileId.trim().ifBlank { item.itemKey }
                next[key] = item
            }
            next
        }
        val snapshot = _catalogMap.value.values.toList()
        persistScope.launch {
            saveItems(snapshot)
        }
    }

    fun replaceAll(items: List<ForwardedMediaItem>) {
        _catalogMap.value = items.associateByTo(LinkedHashMap()) { it.uniqueFileId.trim().ifBlank { it.itemKey } }
        val snapshot = items.toList()
        persistScope.launch {
            saveItems(snapshot)
        }
    }

    fun updateCatalog(transform: (List<ForwardedMediaItem>) -> List<ForwardedMediaItem>) {
        _catalogMap.update { current ->
            val nextList = transform(current.values.sortedByDescending { it.receivedAtEpochSec })
            nextList.associateByTo(LinkedHashMap()) { it.uniqueFileId.trim().ifBlank { it.itemKey } }
        }
        val snapshot = _catalogMap.value.values.toList()
        persistScope.launch {
            saveItems(snapshot)
        }
    }

    fun loadItems(): List<ForwardedMediaItem> = synchronized(ioLock) {
        if (!cacheFile.exists() || cacheFile.length() <= 0L) {
            return emptyList()
        }
        return runCatching {
            val props = Properties().apply {
                load(StringReader(cacheFile.readText(Charsets.UTF_8)))
            }
            val count = props.getProperty("count")?.toIntOrNull() ?: 0
            if (count <= 0) return emptyList()

            val items = ArrayList<ForwardedMediaItem>(count)
            for (i in 0 until count) {
                val prefix = "item.$i."
                val chatId = props.getProperty("${prefix}chatId")?.toLongOrNull() ?: continue
                val messageId = props.getProperty("${prefix}messageId")?.toLongOrNull() ?: continue
                val fileId = props.getProperty("${prefix}fileId")?.toIntOrNull() ?: 0
                val fileName = props.getProperty("${prefix}fileName")?.takeIf { it.isNotBlank() } ?: continue
                val fileSize = props.getProperty("${prefix}fileSize")?.toLongOrNull() ?: 0L
                val mimeType = props.getProperty("${prefix}mimeType").orEmpty().ifBlank { "video/mp4" }
                val senderUserId = props.getProperty("${prefix}senderUserId")?.toLongOrNull() ?: 0L
                val receivedAt = props.getProperty("${prefix}receivedAtEpochSec")?.toIntOrNull() ?: 0
                val posterPath = props.getProperty("${prefix}posterPath")?.takeIf { it.isNotBlank() }
                val albumId = props.getProperty("${prefix}mediaAlbumId")?.toLongOrNull() ?: 0L
                val caption = props.getProperty("${prefix}caption").orEmpty()
                val localSavedUri = props.getProperty("${prefix}localSavedUri")?.takeIf { it.isNotBlank() }
                val remoteFileId = props.getProperty("${prefix}remoteFileId").orEmpty()
                val uniqueFileId = props.getProperty("${prefix}uniqueFileId").orEmpty()
                val backdropUrl = props.getProperty("${prefix}backdropUrl")?.takeIf { it.isNotBlank() }
                val clearLogoUrl = props.getProperty("${prefix}clearLogoUrl")?.takeIf { it.isNotBlank() }
                val seasonPosterUrl = props.getProperty("${prefix}seasonPosterUrl")?.takeIf { it.isNotBlank() }
                val episodeStillUrl = props.getProperty("${prefix}episodeStillUrl")?.takeIf { it.isNotBlank() }
                val tmdbId = props.getProperty("${prefix}tmdbId")?.toIntOrNull()
                val tvdbId = props.getProperty("${prefix}tvdbId")?.toIntOrNull()

                items.add(
                    ForwardedMediaItem(
                        chatId = chatId,
                        messageId = messageId,
                        fileId = fileId,
                        fileName = fileName,
                        fileSize = fileSize,
                        mimeType = mimeType,
                        senderUserId = senderUserId,
                        receivedAtEpochSec = receivedAt,
                        posterPath = posterPath,
                        mediaAlbumId = albumId,
                        caption = caption,
                        localSavedUri = localSavedUri,
                        remoteFileId = remoteFileId,
                        uniqueFileId = uniqueFileId,
                        backdropUrl = backdropUrl,
                        clearLogoUrl = clearLogoUrl,
                        seasonPosterUrl = seasonPosterUrl,
                        episodeStillUrl = episodeStillUrl,
                        tmdbId = tmdbId,
                        tvdbId = tvdbId
                    )
                )
            }
            deduplicateMediaItems(items)
        }.getOrDefault(emptyList())
    }

    fun saveItems(items: List<ForwardedMediaItem>) {
        synchronized(ioLock) {
            runCatching {
                cacheFile.parentFile?.mkdirs()
                val props = Properties()
                props.setProperty("count", items.size.toString())
                items.forEachIndexed { i, item ->
                    val prefix = "item.$i."
                    props.setProperty("${prefix}chatId", item.chatId.toString())
                    props.setProperty("${prefix}messageId", item.messageId.toString())
                    props.setProperty("${prefix}fileId", item.fileId.toString())
                    props.setProperty("${prefix}fileName", item.fileName)
                    props.setProperty("${prefix}fileSize", item.fileSize.toString())
                    props.setProperty("${prefix}mimeType", item.mimeType)
                    props.setProperty("${prefix}senderUserId", item.senderUserId.toString())
                    props.setProperty("${prefix}receivedAtEpochSec", item.receivedAtEpochSec.toString())
                    item.posterPath?.let { props.setProperty("${prefix}posterPath", it) }
                    props.setProperty("${prefix}mediaAlbumId", item.mediaAlbumId.toString())
                    if (item.caption.isNotEmpty()) {
                        props.setProperty("${prefix}caption", item.caption)
                    }
                    item.localSavedUri?.let { props.setProperty("${prefix}localSavedUri", it) }
                    if (item.remoteFileId.isNotEmpty()) {
                        props.setProperty("${prefix}remoteFileId", item.remoteFileId)
                    }
                    if (item.uniqueFileId.isNotEmpty()) {
                        props.setProperty("${prefix}uniqueFileId", item.uniqueFileId)
                    }
                    item.backdropUrl?.let { props.setProperty("${prefix}backdropUrl", it) }
                    item.clearLogoUrl?.let { props.setProperty("${prefix}clearLogoUrl", it) }
                    item.seasonPosterUrl?.let { props.setProperty("${prefix}seasonPosterUrl", it) }
                    item.episodeStillUrl?.let { props.setProperty("${prefix}episodeStillUrl", it) }
                    item.tmdbId?.let { props.setProperty("${prefix}tmdbId", it.toString()) }
                    item.tvdbId?.let { props.setProperty("${prefix}tvdbId", it.toString()) }
                    val canonicalMediaKey = com.nyxplayer.app.media.MetadataEnrichmentRepository.canonicalMediaKey(item.fileName)
                    if (canonicalMediaKey.isNotBlank()) {
                        props.setProperty("${prefix}canonicalMediaKey", canonicalMediaKey)
                    }
                    when (val parsed = MediaGroupingEngine.parseFilename(item.fileName)) {
                        is ParsedMediaKind.SeriesEpisode -> {
                            props.setProperty("${prefix}cleanedTitle", parsed.seriesTitle)
                            props.setProperty("${prefix}seasonNumber", parsed.seasonNumber.toString())
                            props.setProperty("${prefix}episodeNumber", parsed.episodeNumber.toString())
                        }
                        is ParsedMediaKind.Movie -> {
                            props.setProperty("${prefix}cleanedTitle", parsed.cleanTitle)
                        }
                    }
                }
                val serialized = StringWriter().use { writer ->
                    props.store(writer, null)
                    writer.toString()
                }
                val tmp = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
                tmp.writeText(serialized, Charsets.UTF_8)
                if (cacheFile.exists()) cacheFile.delete()
                tmp.renameTo(cacheFile)
            }
        }
    }

    fun clear() {
        synchronized(ioLock) {
            runCatching {
                if (cacheFile.exists()) cacheFile.delete()
                if (dismissedFile.exists()) dismissedFile.delete()
            }
        }
    }

    fun loadDismissedIds(): Set<String> = synchronized(ioLock) {
        if (!dismissedFile.exists() || dismissedFile.length() <= 0L) return emptySet()
        return runCatching {
            dismissedFile.readLines(Charsets.UTF_8)
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .toSet()
        }.getOrDefault(emptySet())
    }

    fun addDismissedIds(ids: Collection<String>) {
        if (ids.isEmpty()) return
        synchronized(ioLock) {
            val current = loadDismissedIds().toMutableSet()
            current.addAll(ids.filter { it.isNotBlank() })
            writeDismissedIdsLocked(current)
        }
    }

    fun unblockItem(item: ForwardedMediaItem) {
        synchronized(ioLock) {
            val current = loadDismissedIds().toMutableSet()
            val uid = item.uniqueFileId.trim()
            var changed = false
            if (uid.isNotBlank() && current.remove("uid:$uid")) changed = true
            if (current.remove(fallbackContentKey(item))) changed = true
            if (changed) writeDismissedIdsLocked(current)
        }
    }

    fun removeItems(
        itemsToRemove: List<ForwardedMediaItem>,
        addToDismissed: Boolean = true
    ): List<ForwardedMediaItem> = synchronized(ioLock) {
        if (itemsToRemove.isEmpty()) return loadItems()
        val removeUids = itemsToRemove.mapNotNull { it.uniqueFileId.trim().takeIf { u -> u.isNotBlank() } }.toSet()
        val removeContentKeys = itemsToRemove.map { fallbackContentKey(it) }.toSet()
        val removeItemKeys = itemsToRemove.map { it.itemKey }.toSet()

        if (addToDismissed) {
            val dismissed = loadDismissedIds().toMutableSet()
            removeUids.forEach { dismissed.add("uid:$it") }
            dismissed.addAll(removeContentKeys)
            writeDismissedIdsLocked(dismissed)
        }

        val remaining = loadItems().filterNot { existing ->
            val uid = existing.uniqueFileId.trim()
            existing.itemKey in removeItemKeys ||
                (uid.isNotBlank() && uid in removeUids) ||
                fallbackContentKey(existing) in removeContentKeys
        }
        saveItems(remaining)
        remaining
    }

    private fun writeDismissedIdsLocked(ids: Set<String>) {
        runCatching {
            dismissedFile.parentFile?.mkdirs()
            dismissedFile.writeText(ids.joinToString("\n"), Charsets.UTF_8)
        }
    }

    companion object {
        private const val CACHE_FILE_NAME = "nyx_catalog_cache.properties"

        fun validatePersistedDownloads(
            context: Context,
            items: List<ForwardedMediaItem>
        ): Pair<List<ForwardedMediaItem>, Boolean> {
            return validatePersistedDownloads(items) { uriString ->
                queryLocalUriSize(context, uriString)
            }
        }

        internal fun validatePersistedDownloads(
            items: List<ForwardedMediaItem>,
            queryUriSize: (String) -> Long?
        ): Pair<List<ForwardedMediaItem>, Boolean> {
            var changed = false
            val validated = items.map { item ->
                val saved = item.localSavedUri
                if (saved.isNullOrBlank()) {
                    item
                } else {
                    val actualSize = queryUriSize(saved)
                    val isValid = actualSize != null &&
                        actualSize > 0L &&
                        (item.fileSize <= 0L || actualSize >= item.fileSize)
                    if (isValid) {
                        item
                    } else {
                        changed = true
                        item.copy(localSavedUri = null)
                    }
                }
            }
            return validated to changed
        }

        private fun queryLocalUriSize(context: Context, uriString: String): Long? {
            return runCatching {
                val uri = Uri.parse(uriString)
                if (uri.scheme.equals("file", ignoreCase = true)) {
                    val f = uri.path?.let(::File) ?: return@runCatching null
                    if (f.exists() && f.isFile) f.length() else null
                } else {
                    context.contentResolver.query(
                        uri,
                        arrayOf(OpenableColumns.SIZE),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                            if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else null
                        } else {
                            null
                        }
                    }
                }
            }.getOrNull()
        }

        fun clearDuplicatedPosters(
            items: List<ForwardedMediaItem>
        ): Pair<List<ForwardedMediaItem>, Boolean> {
            if (items.size <= 1) return items to false
            val titleKeyByPoster = HashMap<String, MutableSet<String>>()
            val titleKeyByThumb = HashMap<String, MutableSet<String>>()
            for (item in items) {
                val titleKey = when (val parsed = MediaGroupingEngine.parseFilename(item.fileName)) {
                    is ParsedMediaKind.SeriesEpisode -> "series:${parsed.seriesTitle.lowercase(Locale.US)}"
                    is ParsedMediaKind.Movie -> "movie:${parsed.cleanTitle.lowercase(Locale.US)}"
                }
                item.posterPath?.takeIf { it.isNotBlank() }?.let { poster ->
                    titleKeyByPoster.getOrPut(poster) { HashSet() }.add(titleKey)
                }
                item.thumbnailPath?.takeIf { it.isNotBlank() }?.let { thumb ->
                    titleKeyByThumb.getOrPut(thumb) { HashSet() }.add(titleKey)
                }
            }
            val duplicatedPosters = titleKeyByPoster.filterValues { it.size > 1 }.keys
            val duplicatedThumbs = titleKeyByThumb.filterValues { it.size > 1 }.keys
            if (duplicatedPosters.isEmpty() && duplicatedThumbs.isEmpty()) return items to false

            var changed = false
            val cleaned = items.map { item ->
                val clearPoster = !item.posterPath.isNullOrBlank() && item.posterPath in duplicatedPosters
                val clearThumb = !item.thumbnailPath.isNullOrBlank() && item.thumbnailPath in duplicatedThumbs
                if (clearPoster || clearThumb) {
                    changed = true
                    item.copy(
                        posterPath = if (clearPoster) null else item.posterPath,
                        thumbnailPath = if (clearThumb) null else item.thumbnailPath
                    )
                } else {
                    item
                }
            }
            return cleaned to changed
        }

        internal fun fallbackContentKey(item: ForwardedMediaItem): String {
            return when (val parsed = MediaGroupingEngine.parseFilename(item.fileName)) {
                is ParsedMediaKind.SeriesEpisode -> {
                    "ep:${parsed.seriesTitle.lowercase(Locale.US)}_${parsed.seasonNumber}_${parsed.episodeNumber}_${item.fileSize}"
                }
                is ParsedMediaKind.Movie -> {
                    "mv:${parsed.cleanTitle.lowercase(Locale.US)}_${item.fileSize}"
                }
            }
        }

        internal fun canonicalDedupKey(item: ForwardedMediaItem): String {
            val uid = item.uniqueFileId.trim()
            return if (uid.isNotBlank()) "uid:$uid" else fallbackContentKey(item)
        }

        internal fun deduplicateMediaItems(items: List<ForwardedMediaItem>): List<ForwardedMediaItem> {
            if (items.size <= 1) return items
            val merged = ArrayList<ForwardedMediaItem>(items.size)
            val indexByUid = HashMap<String, Int>(items.size)
            val indexByContent = HashMap<String, Int>(items.size)

            for (item in items) {
                val uid = item.uniqueFileId.trim().takeIf { it.isNotBlank() }
                val contentKey = fallbackContentKey(item)
                val existingIdx = (uid?.let { indexByUid[it] }) ?: indexByContent[contentKey]

                if (existingIdx == null) {
                    val idx = merged.size
                    merged.add(item)
                    if (uid != null) indexByUid[uid] = idx
                    indexByContent[contentKey] = idx
                } else {
                    val prev = merged[existingIdx]
                    val newerIsIncoming = item.receivedAtEpochSec > prev.receivedAtEpochSec ||
                        (item.receivedAtEpochSec == prev.receivedAtEpochSec && item.messageId >= prev.messageId)
                    val primary = if (newerIsIncoming) item else prev
                    val secondary = if (newerIsIncoming) prev else item

                    val combined = primary.copy(
                        posterPath = primary.posterPath ?: secondary.posterPath,
                        backdropUrl = primary.backdropUrl ?: secondary.backdropUrl,
                        clearLogoUrl = primary.clearLogoUrl ?: secondary.clearLogoUrl,
                        seasonPosterUrl = primary.seasonPosterUrl ?: secondary.seasonPosterUrl,
                        episodeStillUrl = primary.episodeStillUrl ?: secondary.episodeStillUrl,
                        tmdbId = primary.tmdbId ?: secondary.tmdbId,
                        tvdbId = primary.tvdbId ?: secondary.tvdbId,
                        localSavedUri = primary.localSavedUri ?: secondary.localSavedUri,
                        remoteFileId = primary.remoteFileId.ifBlank { secondary.remoteFileId },
                        uniqueFileId = primary.uniqueFileId.ifBlank { secondary.uniqueFileId }
                    )
                    merged[existingIdx] = combined
                    val combinedUid = combined.uniqueFileId.trim().takeIf { it.isNotBlank() }
                    if (combinedUid != null) indexByUid[combinedUid] = existingIdx
                    indexByContent[contentKey] = existingIdx
                }
            }
            return merged
        }
    }
}
