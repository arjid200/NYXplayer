package com.nyxplayer.app.data

import android.content.Context
import com.nyxplayer.app.media.MediaGroupingEngine
import com.nyxplayer.app.media.ParsedMediaKind
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import java.io.File
import java.io.StringReader
import java.io.StringWriter
import java.util.Properties

class CatalogCacheRepository(
    private val cacheFile: File
) {
    constructor(context: Context) : this(
        File(context.applicationContext.filesDir, CACHE_FILE_NAME)
    )

    private val ioLock = Any()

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
                val thumbFileId = props.getProperty("${prefix}thumbnailFileId")?.toIntOrNull()
                val thumbPath = props.getProperty("${prefix}thumbnailPath")?.takeIf { it.isNotBlank() }
                val posterPath = props.getProperty("${prefix}posterPath")?.takeIf { it.isNotBlank() }
                val framePath = props.getProperty("${prefix}extractedFramePath")?.takeIf { it.isNotBlank() }
                val albumId = props.getProperty("${prefix}mediaAlbumId")?.toLongOrNull() ?: 0L
                val caption = props.getProperty("${prefix}caption").orEmpty()
                val localSavedUri = props.getProperty("${prefix}localSavedUri")?.takeIf { it.isNotBlank() }
                val remoteFileId = props.getProperty("${prefix}remoteFileId").orEmpty()
                val uniqueFileId = props.getProperty("${prefix}uniqueFileId").orEmpty()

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
                        thumbnailFileId = thumbFileId,
                        thumbnailPath = thumbPath,
                        posterPath = posterPath,
                        extractedFramePath = framePath,
                        mediaAlbumId = albumId,
                        caption = caption,
                        localSavedUri = localSavedUri,
                        remoteFileId = remoteFileId,
                        uniqueFileId = uniqueFileId
                    )
                )
            }
            items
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
                    item.thumbnailFileId?.let { props.setProperty("${prefix}thumbnailFileId", it.toString()) }
                    item.thumbnailPath?.let { props.setProperty("${prefix}thumbnailPath", it) }
                    item.posterPath?.let { props.setProperty("${prefix}posterPath", it) }
                    item.extractedFramePath?.let { props.setProperty("${prefix}extractedFramePath", it) }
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
            }
        }
    }

    companion object {
        private const val CACHE_FILE_NAME = "nyx_catalog_cache.properties"
    }
}
