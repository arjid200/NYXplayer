package com.nyxplayer.app.tv

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram
import com.nyxplayer.app.media.MediaGroupingEngine
import com.nyxplayer.app.media.ParsedMediaKind
import com.nyxplayer.app.player.PlaybackProgress
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.util.DeviceProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Publishes eligible Continue Watching items to the Google TV / Android TV
 * "Watch Next" home-screen row using TvContractCompat.
 */
object TvWatchNextManager {

    private const val MAX_PROGRAMS = 8

    suspend fun syncWatchNext(
        context: Context,
        mediaItems: List<ForwardedMediaItem>,
        progressMap: Map<String, PlaybackProgress>
    ) = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !DeviceProfile.isTelevision(context)) {
            return@withContext
        }
        runCatching {
            val resolver = context.contentResolver
            val existingByInternalId = mutableMapOf<String, Long>()
            resolver.query(
                TvContractCompat.WatchNextPrograms.CONTENT_URI,
                arrayOf(
                    TvContractCompat.WatchNextPrograms._ID,
                    TvContractCompat.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID
                ),
                null,
                null,
                null
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms._ID)
                val keyCol = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID)
                while (cursor.moveToNext()) {
                    if (idCol >= 0 && keyCol >= 0) {
                        val key = cursor.getString(keyCol)
                        if (!key.isNullOrBlank()) {
                            existingByInternalId[key] = cursor.getLong(idCol)
                        }
                    }
                }
            }

            val eligible = mediaItems.mapNotNull { item ->
                val key = "${item.chatId}_${item.messageId}"
                val prog = progressMap[key] ?: progressMap[item.itemKey] ?: return@mapNotNull null
                if (prog.durationMs <= 0L || prog.positionMs < 5_000L) return@mapNotNull null
                val pct = prog.positionMs.toFloat() / prog.durationMs.toFloat()
                if (pct >= 0.95f) return@mapNotNull null
                Triple(item, prog, key)
            }.sortedByDescending { it.second.updatedAtMs }.take(MAX_PROGRAMS)

            val activeKeys = eligible.map { it.first.itemKey }.toSet()

            // Remove stale programs no longer in Continue Watching
            for ((internalId, programId) in existingByInternalId) {
                if (internalId !in activeKeys) {
                    resolver.delete(TvContractCompat.buildWatchNextProgramUri(programId), null, null)
                }
            }

            for ((item, prog, _) in eligible) {
                val parsed = MediaGroupingEngine.parseFilename(item.fileName)
                val title = when (parsed) {
                    is ParsedMediaKind.SeriesEpisode -> "${parsed.seriesTitle} • S${parsed.seasonNumber}E${parsed.episodeNumber}"
                    is ParsedMediaKind.Movie -> parsed.cleanTitle
                }
                val type = when (parsed) {
                    is ParsedMediaKind.SeriesEpisode -> TvContractCompat.WatchNextPrograms.TYPE_TV_EPISODE
                    is ParsedMediaKind.Movie -> TvContractCompat.WatchNextPrograms.TYPE_MOVIE
                }
                val deepLink = Intent(Intent.ACTION_VIEW, Uri.parse("nyxplayer://play?key=${Uri.encode(item.itemKey)}"))
                    .setPackage(context.packageName)

                val builder = WatchNextProgram.Builder()
                    .setType(type)
                    .setWatchNextType(TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE)
                    .setLastEngagementTimeUtcMillis(prog.updatedAtMs)
                    .setTitle(title)
                    .setDurationMillis(prog.durationMs.toInt().coerceAtLeast(1))
                    .setLastPlaybackPositionMillis(prog.positionMs.toInt().coerceAtLeast(0))
                    .setInternalProviderId(item.itemKey)
                    .setIntent(deepLink)

                val artUrl = item.backdropUrl?.takeIf { it.isNotBlank() } ?: item.posterPath
                if (!artUrl.isNullOrBlank()) {
                    builder.setPosterArtUri(Uri.parse(artUrl))
                }

                val program = builder.build()
                val existingId = existingByInternalId[item.itemKey]
                if (existingId != null) {
                    resolver.update(
                        TvContractCompat.buildWatchNextProgramUri(existingId),
                        program.toContentValues(),
                        null,
                        null
                    )
                } else {
                    resolver.insert(TvContractCompat.WatchNextPrograms.CONTENT_URI, program.toContentValues())
                }
            }
        }
    }

    suspend fun clearAllWatchNext(context: Context) = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !DeviceProfile.isTelevision(context)) {
            return@withContext
        }
        runCatching {
            val resolver = context.contentResolver
            resolver.query(
                TvContractCompat.WatchNextPrograms.CONTENT_URI,
                arrayOf(TvContractCompat.WatchNextPrograms._ID),
                null,
                null,
                null
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms._ID)
                while (cursor.moveToNext()) {
                    if (idCol >= 0) {
                        val id = cursor.getLong(idCol)
                        resolver.delete(TvContractCompat.buildWatchNextProgramUri(id), null, null)
                    }
                }
            }
        }
    }
}
