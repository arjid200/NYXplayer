package com.nyxplayer.app.player

import android.content.Context
import androidx.compose.runtime.Immutable
import com.nyxplayer.app.data.CatalogCacheRepository
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.StringReader
import java.io.StringWriter
import java.util.Properties

@Immutable
data class PlaybackProgress(
    val key: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtMs: Long,
    val completed: Boolean
) {
    val watchedFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    val remainingMs: Long
        get() = if (durationMs > 0L) (durationMs - positionMs).coerceAtLeast(0L) else 0L
}

class PlaybackPositionStore(
    private val storeFile: File
) {
    constructor(context: Context) : this(
        File(context.applicationContext.filesDir, STORE_FILE_NAME)
    )

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ioLock = Any()
    private val _progressMap = MutableStateFlow<Map<String, PlaybackProgress>>(loadAllFromDisk())
    val progressMap: StateFlow<Map<String, PlaybackProgress>> = _progressMap.asStateFlow()

    fun getProgress(item: ForwardedMediaItem): PlaybackProgress? {
        val key = keyFor(item)
        return _progressMap.value[key]
    }

    fun saveProgress(item: ForwardedMediaItem, positionMs: Long, durationMs: Long) {
        if (positionMs < MIN_WATCHED_MS && durationMs <= 0L) return
        val key = keyFor(item)
        val existing = _progressMap.value[key]
        val completed = isNearEndOrCompleted(positionMs, durationMs)
        if (positionMs < MIN_WATCHED_MS && !completed && existing == null) return

        val entry = PlaybackProgress(
            key = key,
            positionMs = positionMs.coerceAtLeast(0L),
            durationMs = durationMs.coerceAtLeast(0L),
            updatedAtMs = System.currentTimeMillis(),
            completed = completed
        )
        val updated = _progressMap.value + (key to entry)
        _progressMap.value = updated
        persistAsync(updated)
    }

    fun markCompleted(item: ForwardedMediaItem, durationMs: Long) {
        val key = keyFor(item)
        val existing = _progressMap.value[key]
        val resolvedDuration = if (durationMs > 0L) durationMs else existing?.durationMs ?: 0L
        val entry = PlaybackProgress(
            key = key,
            positionMs = resolvedDuration,
            durationMs = resolvedDuration,
            updatedAtMs = System.currentTimeMillis(),
            completed = true
        )
        val updated = _progressMap.value + (key to entry)
        _progressMap.value = updated
        persistAsync(updated)
    }

    private fun persistAsync(snapshot: Map<String, PlaybackProgress>) {
        ioScope.launch {
            saveAllToDisk(snapshot)
        }
    }

    private fun loadAllFromDisk(): Map<String, PlaybackProgress> = synchronized(ioLock) {
        if (!storeFile.exists() || storeFile.length() <= 0L) return emptyMap()
        return runCatching {
            val props = Properties().apply {
                load(StringReader(storeFile.readText(Charsets.UTF_8)))
            }
            val count = props.getProperty("count")?.toIntOrNull() ?: 0
            if (count <= 0) return emptyMap()
            val map = LinkedHashMap<String, PlaybackProgress>(count)
            for (i in 0 until count) {
                val prefix = "p.$i."
                val key = props.getProperty("${prefix}key")?.takeIf { it.isNotBlank() } ?: continue
                val pos = props.getProperty("${prefix}pos")?.toLongOrNull() ?: 0L
                val dur = props.getProperty("${prefix}dur")?.toLongOrNull() ?: 0L
                val upd = props.getProperty("${prefix}upd")?.toLongOrNull() ?: 0L
                val comp = props.getProperty("${prefix}comp")?.toBooleanStrictOrNull() ?: false
                map[key] = PlaybackProgress(key, pos, dur, upd, comp)
            }
            map
        }.getOrDefault(emptyMap())
    }

    internal fun saveAllToDisk(snapshot: Map<String, PlaybackProgress>) {
        synchronized(ioLock) {
            runCatching {
                storeFile.parentFile?.mkdirs()
                val props = Properties()
                props.setProperty("count", snapshot.size.toString())
                snapshot.values.forEachIndexed { idx, p ->
                    val prefix = "p.$idx."
                    props.setProperty("${prefix}key", p.key)
                    props.setProperty("${prefix}pos", p.positionMs.toString())
                    props.setProperty("${prefix}dur", p.durationMs.toString())
                    props.setProperty("${prefix}upd", p.updatedAtMs.toString())
                    props.setProperty("${prefix}comp", p.completed.toString())
                }
                val serialized = StringWriter().use { w ->
                    props.store(w, null)
                    w.toString()
                }
                val tmp = File(storeFile.parentFile, "${storeFile.name}.tmp")
                tmp.writeText(serialized, Charsets.UTF_8)
                if (storeFile.exists()) storeFile.delete()
                tmp.renameTo(storeFile)
            }
        }
    }

    companion object {
        private const val STORE_FILE_NAME = "nyx_playback_positions.properties"
        internal const val MIN_WATCHED_MS = 5_000L
        internal const val COMPLETION_FRACTION = 0.90f
        internal const val POST_CREDITS_WINDOW_MS = 60_000L

        fun keyFor(item: ForwardedMediaItem): String {
            return CatalogCacheRepository.fallbackContentKey(item)
        }

        fun isNearEndOrCompleted(positionMs: Long, durationMs: Long): Boolean {
            if (durationMs <= 0L) return false
            val fraction = positionMs.toFloat() / durationMs.toFloat()
            val remainingMs = (durationMs - positionMs).coerceAtLeast(0L)
            return fraction >= COMPLETION_FRACTION || remainingMs <= POST_CREDITS_WINDOW_MS
        }

        fun isEligibleForContinueWatching(progress: PlaybackProgress?): Boolean {
            if (progress == null) return false
            if (progress.completed) return false
            if (progress.positionMs < MIN_WATCHED_MS) return false
            return !isNearEndOrCompleted(progress.positionMs, progress.durationMs)
        }
    }
}
