package com.nyxplayer.app.media

import android.content.Context
import coil.imageLoader
import coil.request.ImageRequest
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import com.nyxplayer.app.util.DeviceProfile
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

class MetadataEnrichmentRepository(
    context: Context,
    private val apiService: FanartApiService = FanartApiService()
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val inFlightStage1Lookups = ConcurrentHashMap<String, Deferred<FanartApiService.TmdbStage1Result?>>()

    fun clearStaleNegativeEntries() {
        val allEntries = prefs.all
        if (allEntries.isEmpty()) return
        val editor = prefs.edit()
        var removed = false
        for ((key, value) in allEntries) {
            val raw = value as? String ?: continue
            val parsed = runCatching { JSONObject(raw) }.getOrNull()
            val poster = parsed?.optString("poster").orEmpty()
            if (poster.isBlank()) {
                editor.remove(key)
                removed = true
            }
        }
        if (removed) {
            editor.apply()
        }
    }

    suspend fun enrichItems(
        items: List<ForwardedMediaItem>,
        forceRefresh: Boolean = false,
        onItemEnriched: (String, EnrichedArtwork) -> Unit
    ) = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext
        val seriesStage2Deferreds = ConcurrentHashMap<String, Deferred<EnrichedArtwork?>>()
        val seasonPosterDeferreds = ConcurrentHashMap<String, Deferred<String?>>()
        val lowRamOrTv = DeviceProfile.isLowRamOrTv(appContext)
        val allowHw = DeviceProfile.supportsHardwareBitmaps()
        val semaphore = Semaphore(permits = if (lowRamOrTv) 6 else 16)

        coroutineScope {
                val jobs = items.map { item ->
                    async(Dispatchers.IO) {
                        val cacheKey = item.uniqueFileId.trim().ifBlank { item.itemKey }
                        val canonicalKey = canonicalMediaKey(item.fileName)
                        val parsed = MediaGroupingEngine.parseFilename(item.fileName)
                        val year = TmdbTitleMatcher.extractYear(item.fileName)
                        val isSeries = parsed is ParsedMediaKind.SeriesEpisode
                        val seasonNum = (parsed as? ParsedMediaKind.SeriesEpisode)?.seasonNumber
                        val episodeNum = (parsed as? ParsedMediaKind.SeriesEpisode)?.episodeNumber
                        val queryTitle = when (parsed) {
                            is ParsedMediaKind.SeriesEpisode -> parsed.seriesTitle
                            is ParsedMediaKind.Movie -> parsed.cleanTitle
                        }

                        if (!forceRefresh) {
                            val cached = readCached(cacheKey, canonicalKey)
                            if (cached != null) {
                                val needsSeasonOrEpisode = isSeries && cached.tmdbId != null &&
                                    (cached.seasonPosterUrl.isNullOrBlank() || cached.episodeStillUrl.isNullOrBlank())
                                if (!cached.notFound &&
                                    (item.posterPath.isNullOrBlank() ||
                                        item.clearLogoUrl.isNullOrBlank() ||
                                        item.backdropUrl.isNullOrBlank() ||
                                        (isSeries && (item.seasonPosterUrl.isNullOrBlank() || item.episodeStillUrl.isNullOrBlank())))
                                ) {
                                    onItemEnriched(cacheKey, cached)
                                }
                                if (!needsSeasonOrEpisode) {
                                    return@async
                                }
                            }
                        }

                        // Stage 1: Instant TMDB-First Paint (deduplicated by canonicalKey / series)
                        val dedupKey = if (isSeries) "tv_${queryTitle.lowercase()}" else "movie_$canonicalKey"
                        val stage1 = inFlightStage1Lookups.getOrPut(dedupKey) {
                            async(Dispatchers.IO) {
                                try {
                                    semaphore.withPermit {
                                        apiService.fetchTmdbStage1(isSeries = isSeries, title = queryTitle, year = year)
                                    }
                                } finally {
                                    inFlightStage1Lookups.remove(dedupKey)
                                }
                            }
                        }.await()

                        if (stage1 == null) {
                            writeCached(cacheKey, canonicalKey, EnrichedArtwork(notFound = true))
                            return@async
                        }

                        val lockedPoster = item.posterPath?.takeIf { it.isNotBlank() } ?: stage1.posterUrl
                        val lockedBackdrop = item.backdropUrl?.takeIf { it.isNotBlank() } ?: stage1.backdropUrl

                        val stage1Artwork = EnrichedArtwork(
                            posterUrl = lockedPoster,
                            backdropUrl = lockedBackdrop,
                            tmdbId = stage1.tmdbId
                        )
                        writeCached(cacheKey, canonicalKey, stage1Artwork)
                        if (!lockedPoster.isNullOrBlank()) {
                            runCatching {
                                appContext.imageLoader.execute(
                                    ImageRequest.Builder(appContext)
                                        .data(lockedPoster)
                                        .memoryCacheKey(lockedPoster)
                                        .diskCacheKey(lockedPoster)
                                        .size(if (lowRamOrTv) 240 else 342, if (lowRamOrTv) 360 else 513)
                                        .allowRgb565(lowRamOrTv)
                                        .allowHardware(allowHw)
                                        .build()
                                )
                            }
                        }
                        onItemEnriched(cacheKey, stage1Artwork)

                        // Stage 2: Background Fanart.tv ClearLogo + Season Poster & Episode Still (strict 2.5s timeout)
                        val stage2 = withTimeoutOrNull(2_500L) {
                            if (isSeries) {
                                val seriesKey = queryTitle.lowercase()
                                seriesStage2Deferreds.getOrPut(seriesKey) {
                                    async(Dispatchers.IO) {
                                        semaphore.withPermit {
                                            apiService.fetchFanartStage2(isSeries = true, tmdbId = stage1.tmdbId)
                                        }
                                    }
                                }.await()
                            } else {
                                semaphore.withPermit {
                                    apiService.fetchFanartStage2(isSeries = false, tmdbId = stage1.tmdbId)
                                }
                            }
                        }

                        val seasonPoster = if (isSeries && seasonNum != null && seasonNum >= 0) {
                            val seasonKey = "${stage1.tmdbId}_s$seasonNum"
                            withTimeoutOrNull(3_000L) {
                                seasonPosterDeferreds.getOrPut(seasonKey) {
                                    async(Dispatchers.IO) {
                                        semaphore.withPermit {
                                            apiService.fetchSeasonPoster(stage1.tmdbId, seasonNum)
                                        }
                                    }
                                }.await()
                            }
                        } else {
                            null
                        }

                        val episodeStill = if (isSeries && seasonNum != null && episodeNum != null && episodeNum > 0) {
                            withTimeoutOrNull(3_000L) {
                                semaphore.withPermit {
                                    apiService.fetchEpisodeStill(stage1.tmdbId, seasonNum, episodeNum)
                                }
                            }
                        } else {
                            null
                        }

                        if (stage2 != null || seasonPoster != null || episodeStill != null) {
                            val merged = EnrichedArtwork(
                                posterUrl = lockedPoster,
                                backdropUrl = lockedBackdrop,
                                clearLogoUrl = stage2?.clearLogoUrl,
                                seasonPosterUrl = seasonPoster ?: stage2?.seasonPosterUrl,
                                episodeStillUrl = episodeStill,
                                tmdbId = stage1.tmdbId,
                                tvdbId = stage2?.tvdbId
                            )
                            writeCached(cacheKey, canonicalKey, merged)
                            onItemEnriched(cacheKey, merged)
                        }
                    }
                }
                jobs.awaitAll()
        }
    }

    suspend fun enrichAndPreloadBeforePublish(items: List<ForwardedMediaItem>): List<ForwardedMediaItem> =
        withContext(Dispatchers.IO) {
            if (items.isEmpty()) return@withContext emptyList()
            val seriesStage1Deferreds = ConcurrentHashMap<String, Deferred<FanartApiService.TmdbStage1Result?>>()
            val seriesStage2Deferreds = ConcurrentHashMap<String, Deferred<EnrichedArtwork?>>()
            val seasonPosterDeferreds = ConcurrentHashMap<String, Deferred<String?>>()
            val semaphore = Semaphore(permits = 16)

            coroutineScope {
                items.map { item ->
                    async(Dispatchers.IO) {
                        val enriched = withTimeoutOrNull(2_000L) {
                            val cacheKey = item.uniqueFileId.trim().ifBlank { item.itemKey }
                            val canonicalKey = canonicalMediaKey(item.fileName)
                            val parsed = MediaGroupingEngine.parseFilename(item.fileName)
                            val year = TmdbTitleMatcher.extractYear(item.fileName)
                            val isSeries = parsed is ParsedMediaKind.SeriesEpisode
                            val seasonNum = (parsed as? ParsedMediaKind.SeriesEpisode)?.seasonNumber
                            val episodeNum = (parsed as? ParsedMediaKind.SeriesEpisode)?.episodeNumber
                            val queryTitle = when (parsed) {
                                is ParsedMediaKind.SeriesEpisode -> parsed.seriesTitle
                                is ParsedMediaKind.Movie -> parsed.cleanTitle
                            }

                            val cached = readCached(cacheKey, canonicalKey)
                            val art: EnrichedArtwork? = if (cached != null && !cached.notFound && !cached.posterUrl.isNullOrBlank()) {
                                cached
                            } else {
                                val dedupKey = if (isSeries) "tv_${queryTitle.lowercase()}" else "movie_$canonicalKey"
                                val stage1 = inFlightStage1Lookups.getOrPut(dedupKey) {
                                    async(Dispatchers.IO) {
                                        try {
                                            semaphore.withPermit {
                                                apiService.fetchTmdbStage1(isSeries = isSeries, title = queryTitle, year = year)
                                            }
                                        } finally {
                                            inFlightStage1Lookups.remove(dedupKey)
                                        }
                                    }
                                }.await()

                                if (stage1 == null) {
                                    writeCached(cacheKey, canonicalKey, EnrichedArtwork(notFound = true))
                                    null
                                } else {
                                    val lockedPoster = item.posterPath?.takeIf { it.isNotBlank() } ?: stage1.posterUrl
                                    val lockedBackdrop = item.backdropUrl?.takeIf { it.isNotBlank() } ?: stage1.backdropUrl
                                    EnrichedArtwork(
                                        posterUrl = lockedPoster,
                                        backdropUrl = lockedBackdrop,
                                        tmdbId = stage1.tmdbId
                                    ).also { writeCached(cacheKey, canonicalKey, it) }
                                }
                            }

                            val mergedItem = if (art != null && !art.notFound) {
                                item.copy(
                                    posterPath = item.posterPath?.takeIf { it.isNotBlank() } ?: art.posterUrl,
                                    backdropUrl = item.backdropUrl?.takeIf { it.isNotBlank() } ?: art.backdropUrl,
                                    clearLogoUrl = art.clearLogoUrl ?: item.clearLogoUrl,
                                    seasonPosterUrl = art.seasonPosterUrl ?: item.seasonPosterUrl,
                                    episodeStillUrl = art.episodeStillUrl ?: item.episodeStillUrl,
                                    tmdbId = art.tmdbId ?: item.tmdbId,
                                    tvdbId = art.tvdbId ?: item.tvdbId
                                )
                            } else {
                                item
                            }

                            val posterToWarm = mergedItem.posterPath
                            if (!posterToWarm.isNullOrBlank()) {
                                runCatching {
                                    appContext.imageLoader.execute(
                                        ImageRequest.Builder(appContext)
                                            .data(posterToWarm)
                                            .memoryCacheKey(posterToWarm)
                                            .diskCacheKey(posterToWarm)
                                            .size(342, 513)
                                            .allowHardware(true)
                                            .build()
                                    )
                                }
                            }
                            mergedItem
                        }
                        enriched ?: item
                    }
                }.awaitAll()
            }
        }

    private fun readCached(cacheKey: String, canonicalKey: String = ""): EnrichedArtwork? {
        val raw = prefs.getString(cacheKey, null)
            ?: canonicalKey.takeIf { it.isNotBlank() }?.let { prefs.getString("canonical_$it", null) }
            ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            EnrichedArtwork(
                posterUrl = obj.optString("poster").takeIf { it.isNotBlank() },
                backdropUrl = obj.optString("backdrop").takeIf { it.isNotBlank() },
                clearLogoUrl = obj.optString("clearLogo").takeIf { it.isNotBlank() },
                seasonPosterUrl = obj.optString("seasonPoster").takeIf { it.isNotBlank() },
                episodeStillUrl = obj.optString("episodeStill").takeIf { it.isNotBlank() },
                tmdbId = obj.optInt("tmdbId", 0).takeIf { it > 0 },
                tvdbId = obj.optInt("tvdbId", 0).takeIf { it > 0 },
                notFound = obj.optBoolean("notFound", false)
            )
        }.getOrNull()
    }

    private fun writeCached(cacheKey: String, canonicalKey: String, artwork: EnrichedArtwork) {
        val obj = JSONObject().apply {
            put("poster", artwork.posterUrl.orEmpty())
            put("backdrop", artwork.backdropUrl.orEmpty())
            put("clearLogo", artwork.clearLogoUrl.orEmpty())
            put("seasonPoster", artwork.seasonPosterUrl.orEmpty())
            put("episodeStill", artwork.episodeStillUrl.orEmpty())
            put("tmdbId", artwork.tmdbId ?: 0)
            put("tvdbId", artwork.tvdbId ?: 0)
            put("notFound", artwork.notFound)
        }
        val payload = obj.toString()
        prefs.edit().apply {
            putString(cacheKey, payload)
            if (canonicalKey.isNotBlank() && !artwork.notFound && !artwork.posterUrl.isNullOrBlank()) {
                putString("canonical_$canonicalKey", payload)
            }
            apply()
        }
    }

    companion object {
        private const val PREFS_NAME = "nyx_metadata_enrichment_cache"

        fun canonicalMediaKey(fileName: String): String {
            val parsed = MediaGroupingEngine.parseFilename(fileName)
            val year = TmdbTitleMatcher.extractYear(fileName)
            val base = when (parsed) {
                is ParsedMediaKind.SeriesEpisode -> "${parsed.seriesTitle}_s${parsed.seasonNumber}e${parsed.episodeNumber}"
                is ParsedMediaKind.Movie -> if (year != null) "${parsed.cleanTitle}_$year" else parsed.cleanTitle
            }
            return base
                .lowercase(java.util.Locale.US)
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
        }
    }
}
