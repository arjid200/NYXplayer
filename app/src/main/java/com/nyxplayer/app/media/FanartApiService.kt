package com.nyxplayer.app.media

import com.nyxplayer.app.security.NativeSecretsProvider
import okhttp3.ConnectionPool
import okhttp3.ConnectionSpec
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.TlsVersion
import okhttp3.dnsoverhttps.DnsOverHttps
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetAddress
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class TmdbDetailInfo(
    val overview: String = "",
    val rating: Double = 0.0,
    val runtimeMinutes: Int = 0,
    val genres: List<String> = emptyList(),
    val releaseYear: String = ""
)

data class EnrichedArtwork(
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val clearLogoUrl: String? = null,
    val seasonPosterUrl: String? = null,
    val episodeStillUrl: String? = null,
    val tmdbId: Int? = null,
    val tvdbId: Int? = null,
    val notFound: Boolean = false
)

object TmdbTitleMatcher {
    private val NON_ALNUM = Regex("[^a-z0-9\\s]")
    private val YEAR_REGEX = Regex("\\b(19\\d{2}|20\\d{2})\\b")
    private val DOMAIN_PREFIX = Regex("(?i)\\bwww\\.[a-z0-9.-]+\\.[a-z]{2,}\\b")
    private val CHANNEL_TAG = Regex("@[A-Za-z0-9_]+")
    private val BRACKET_TAGS = Regex("[\\[\\(][^\\]\\)]*[\\]\\)]")
    private val EPISODE_TAG = Regex("(?i)\\b(?:s\\d{1,2}e\\d{1,2}|s\\d{1,2})\\b")
    private val RELEASE_TAGS = Regex(
        "(?i)\\b(ds4k|sdr|hdr10\\+?|hdr|dv|dolby[\\s._-]?vision|hq|hd|uhd|fhd|4k|2k|8k|2160p|1080p|720p|480p|10[\\s._-]?bit|8[\\s._-]?bit|imax|remastered|extended|unrated|directors[\\s._-]?cut|theatrical|web[\\s._-]?dl|webdl|webrip|bluray|bdrip|brrip|dvdrip|hdrip|hdtv|cam|ts|tc|predvd|x264|x265|h\\.?264|h\\.?265|hevc|av1|xvid|aac(?:[\\s._-]*\\d+(?:[\\s._-]*\\d+)?)?|dd\\+?(?:[\\s._-]*\\d+(?:[\\s._-]*\\d+)?)?|ddp(?:[\\s._-]*\\d+(?:[\\s._-]*\\d+)?)?|ac3|eac3|dts|atmos|truehd|flac|mp3|esub|esubs|hc|pahe|tamilmv|yts|rarbg|psa|malayalam|tamil|hindi|telugu|kannada|english|korean|japanese|spanish|french|dual[\\s._-]?audio|multi[\\s._-]?audio|multi|dubbed|subbed|org|original|repack|proper)\\b"
    )
    private val FILE_EXT = Regex("(?i)\\.(mkv|mp4|avi|mov|webm|ts|m4v|flv)$")
    private val STOP_WORDS = setOf("the", "a", "an")

    fun cleanQueryTitle(raw: String): String {
        return raw
            .replace(FILE_EXT, "")
            .replace(DOMAIN_PREFIX, " ")
            .replace(CHANNEL_TAG, " ")
            .replace(BRACKET_TAGS, " ")
            .replace('.', ' ')
            .replace('_', ' ')
            .replace(EPISODE_TAG, " ")
            .replace(RELEASE_TAGS, " ")
            .replace(YEAR_REGEX, " ")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '-', '_', '.')
    }

    fun extractYear(raw: String): Int? {
        val matches = YEAR_REGEX.findAll(raw).toList()
        return matches.lastOrNull()?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    fun normalizeTokens(raw: String): Set<String> {
        val cleaned = cleanQueryTitle(raw)
            .lowercase(Locale.US)
            .replace(NON_ALNUM, " ")
            .trim()
        if (cleaned.isBlank()) return emptySet()
        val tokens = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
        val filtered = tokens.filterNot { it in STOP_WORDS }.toSet()
        return filtered.ifEmpty { tokens.toSet() }
    }

    fun isStrictMatch(
        parsedTitle: String,
        parsedYear: Int?,
        candidateTitle: String,
        candidateDate: String?
    ): Boolean {
        val normA = cleanQueryTitle(parsedTitle).lowercase(Locale.US).replace(NON_ALNUM, " ").replace(Regex("\\s+"), " ").trim()
        val normB = cleanQueryTitle(candidateTitle).lowercase(Locale.US).replace(NON_ALNUM, " ").replace(Regex("\\s+"), " ").trim()
        if (normA.isBlank() || normB.isBlank()) return false

        val a = normalizeTokens(parsedTitle)
        val b = normalizeTokens(candidateTitle)
        if (a.isEmpty() || b.isEmpty()) return false
        val intersection = a.intersect(b).size
        val union = maxOf(a.size, b.size)
        val overlap = intersection.toDouble() / union.toDouble()
        val isSubstringMatch = (normA.length >= 4 && normB.contains(normA)) || (normB.length >= 4 && normA.contains(normB))
        if (overlap < 0.60 && !isSubstringMatch) return false

        if (parsedYear != null && !candidateDate.isNullOrBlank()) {
            val candYear = candidateDate.take(4).toIntOrNull()
            if (candYear != null && kotlin.math.abs(candYear - parsedYear) > 1) {
                return false
            }
        }
        return true
    }
}

class FanartApiService(
    private val sharedClient: OkHttpClient = sharedHttpClient
) {

    private val client: OkHttpClient
        get() = sharedClient

    private val fanartClient: OkHttpClient by lazy {
        sharedClient.newBuilder()
            .connectTimeout(2500, TimeUnit.MILLISECONDS)
            .readTimeout(3500, TimeUnit.MILLISECONDS)
            .build()
    }

    data class TmdbStage1Result(
        val tmdbId: Int,
        val posterUrl: String?,
        val backdropUrl: String?
    )

    fun fetchTmdbStage1(
        isSeries: Boolean,
        title: String,
        year: Int?,
        tmdbApiKey: String = NativeSecretsProvider.getTmdbApiKey()
    ): TmdbStage1Result? {
        if (tmdbApiKey.isBlank()) return null
        val match = searchTmdb(
            type = if (isSeries) "tv" else "movie",
            title = title,
            year = year,
            apiKey = tmdbApiKey
        ) ?: return null
        return TmdbStage1Result(
            tmdbId = match.id,
            posterUrl = match.posterPath?.let { "https://image.tmdb.org/t/p/w342$it" },
            backdropUrl = match.backdropPath?.let { "https://image.tmdb.org/t/p/w780$it" }
        )
    }

    fun fetchFanartStage2(
        isSeries: Boolean,
        tmdbId: Int,
        seasonNumber: Int? = null,
        tmdbApiKey: String = NativeSecretsProvider.getTmdbApiKey(),
        fanartApiKey: String = NativeSecretsProvider.getFanartApiKey()
    ): EnrichedArtwork? {
        if (fanartApiKey.isBlank() || tmdbId <= 0) return null
        return if (!isSeries) {
            val fanartJson = getJson("https://webservice.fanart.tv/v3/movies/$tmdbId?api_key=$fanartApiKey", useFanartClient = true)
                ?: return null
            val clearLogo = pickBestFanartImage(fanartJson, listOf("hdmovielogo", "movielogo"))
                ?: return null
            EnrichedArtwork(
                clearLogoUrl = clearLogo,
                tmdbId = tmdbId
            )
        } else {
            if (tmdbApiKey.isBlank()) return null
            val tvdbId = fetchTvdbId(tmdbId, tmdbApiKey)
            val fanartJson = if (tvdbId != null && tvdbId > 0) {
                getJson("https://webservice.fanart.tv/v3/tv/$tvdbId?api_key=$fanartApiKey", useFanartClient = true)
            } else {
                null
            }
            val clearLogo = fanartJson?.let { pickBestFanartImage(it, listOf("hdtvlogo", "clearlogo")) }
            val seasonPoster = if (seasonNumber != null && seasonNumber >= 0) {
                fetchTmdbSeasonPoster(tmdbId, seasonNumber, tmdbApiKey)
                    ?: fanartJson?.let { pickBestFanartSeasonPoster(it, seasonNumber) }
            } else {
                null
            }
            if (clearLogo == null && seasonPoster == null && tvdbId == null) return null
            EnrichedArtwork(
                clearLogoUrl = clearLogo,
                seasonPosterUrl = seasonPoster,
                tmdbId = tmdbId,
                tvdbId = tvdbId
            )
        }
    }

    fun fetchSeasonPoster(
        tmdbSeriesId: Int,
        seasonNumber: Int,
        tmdbApiKey: String = NativeSecretsProvider.getTmdbApiKey(),
        fanartApiKey: String = NativeSecretsProvider.getFanartApiKey()
    ): String? {
        if (tmdbSeriesId <= 0 || seasonNumber < 0) return null
        if (fanartApiKey.isNotBlank() && tmdbApiKey.isNotBlank()) {
            val tvdbId = fetchTvdbId(tmdbSeriesId, tmdbApiKey)
            if (tvdbId != null && tvdbId > 0) {
                val fanartJson = getJson("https://webservice.fanart.tv/v3/tv/$tvdbId?api_key=$fanartApiKey", useFanartClient = true)
                val fanartSeasonPoster = fanartJson?.let { pickBestFanartSeasonPoster(it, seasonNumber) }
                if (!fanartSeasonPoster.isNullOrBlank()) return fanartSeasonPoster
            }
        }
        return fetchTmdbSeasonPoster(tmdbSeriesId, seasonNumber, tmdbApiKey)
    }

    private fun fetchTmdbSeasonPoster(
        tmdbSeriesId: Int,
        seasonNumber: Int,
        tmdbApiKey: String
    ): String? {
        if (tmdbApiKey.isBlank() || tmdbSeriesId <= 0 || seasonNumber < 0) return null
        val url = "https://api.themoviedb.org/3/tv/$tmdbSeriesId/season/$seasonNumber?api_key=$tmdbApiKey"
        val json = getJson(url) ?: return null
        val path = json.optString("poster_path").takeIf { it.isNotBlank() && it != "null" } ?: return null
        return "https://image.tmdb.org/t/p/w500$path"
    }

    private val detailInfoCache = ConcurrentHashMap<String, TmdbDetailInfo>()

    fun fetchTmdbDetailInfo(
        tmdbId: Int,
        isSeries: Boolean,
        tmdbApiKey: String = NativeSecretsProvider.getTmdbApiKey()
    ): TmdbDetailInfo? {
        if (tmdbApiKey.isBlank() || tmdbId <= 0) return null
        val cacheKey = "${if (isSeries) "tv" else "movie"}_$tmdbId"
        detailInfoCache[cacheKey]?.let { return it }
        val type = if (isSeries) "tv" else "movie"
        val json = getJson("https://api.themoviedb.org/3/$type/$tmdbId?api_key=$tmdbApiKey") ?: return null
        val overview = json.optString("overview").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
        val rating = json.optDouble("vote_average", 0.0).takeIf { !it.isNaN() && it > 0.0 } ?: 0.0
        val runtime = if (isSeries) {
            json.optJSONArray("episode_run_time")?.optInt(0, 0) ?: 0
        } else {
            json.optInt("runtime", 0)
        }
        val dateStr = if (isSeries) json.optString("first_air_date") else json.optString("release_date")
        val year = dateStr.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
        val genresArr = json.optJSONArray("genres")
        val genres = buildList {
            if (genresArr != null) {
                for (i in 0 until genresArr.length()) {
                    val name = genresArr.optJSONObject(i)?.optString("name").orEmpty().trim()
                    if (name.isNotBlank()) add(name)
                }
            }
        }
        val info = TmdbDetailInfo(
            overview = overview,
            rating = rating,
            runtimeMinutes = runtime,
            genres = genres,
            releaseYear = year
        )
        detailInfoCache[cacheKey] = info
        return info
    }

    fun fetchEpisodeStill(
        tmdbSeriesId: Int,
        seasonNumber: Int,
        episodeNumber: Int,
        tmdbApiKey: String = NativeSecretsProvider.getTmdbApiKey()
    ): String? {
        if (tmdbApiKey.isBlank() || tmdbSeriesId <= 0 || seasonNumber < 0 || episodeNumber <= 0) return null
        val url = "https://api.themoviedb.org/3/tv/$tmdbSeriesId/season/$seasonNumber/episode/$episodeNumber?api_key=$tmdbApiKey"
        val json = getJson(url) ?: return null
        val stillPath = json.optString("still_path").takeIf { it.isNotBlank() && it != "null" } ?: return null
        return "https://image.tmdb.org/t/p/w500$stillPath"
    }

    fun fetchMovieArtwork(
        cleanTitle: String,
        year: Int?,
        tmdbApiKey: String = NativeSecretsProvider.getTmdbApiKey(),
        fanartApiKey: String = NativeSecretsProvider.getFanartApiKey()
    ): EnrichedArtwork? {
        if (tmdbApiKey.isBlank()) return null
        val tmdbMatch = searchTmdb(
            type = "movie",
            title = cleanTitle,
            year = year,
            apiKey = tmdbApiKey
        ) ?: return EnrichedArtwork(notFound = true)

        val tmdbPoster = tmdbMatch.posterPath?.let { "https://image.tmdb.org/t/p/w500$it" }
        val tmdbBackdrop = tmdbMatch.backdropPath?.let { "https://image.tmdb.org/t/p/w1280$it" }

        if (fanartApiKey.isBlank()) {
            return EnrichedArtwork(
                posterUrl = tmdbPoster,
                backdropUrl = tmdbBackdrop,
                tmdbId = tmdbMatch.id
            )
        }

        val fanartJson = getJson("https://webservice.fanart.tv/v3/movies/${tmdbMatch.id}?api_key=$fanartApiKey")
        if (fanartJson == null) {
            return EnrichedArtwork(
                posterUrl = tmdbPoster,
                backdropUrl = tmdbBackdrop,
                tmdbId = tmdbMatch.id
            )
        }

        val clearLogo = pickBestFanartImage(fanartJson, listOf("hdmovielogo", "movielogo"))
        val poster = pickBestFanartImage(fanartJson, listOf("movieposter")) ?: tmdbPoster
        val backdrop = pickBestFanartImage(fanartJson, listOf("moviebackground", "moviethumb")) ?: tmdbBackdrop
        return EnrichedArtwork(
            posterUrl = poster,
            backdropUrl = backdrop,
            clearLogoUrl = clearLogo,
            tmdbId = tmdbMatch.id
        )
    }

    fun fetchSeriesArtwork(
        seriesTitle: String,
        year: Int?,
        tmdbApiKey: String = NativeSecretsProvider.getTmdbApiKey(),
        fanartApiKey: String = NativeSecretsProvider.getFanartApiKey()
    ): EnrichedArtwork? {
        if (tmdbApiKey.isBlank()) return null
        val tmdbMatch = searchTmdb(
            type = "tv",
            title = seriesTitle,
            year = year,
            apiKey = tmdbApiKey
        ) ?: return EnrichedArtwork(notFound = true)

        val tmdbPoster = tmdbMatch.posterPath?.let { "https://image.tmdb.org/t/p/w500$it" }
        val tmdbBackdrop = tmdbMatch.backdropPath?.let { "https://image.tmdb.org/t/p/w1280$it" }

        if (fanartApiKey.isBlank()) {
            return EnrichedArtwork(
                posterUrl = tmdbPoster,
                backdropUrl = tmdbBackdrop,
                tmdbId = tmdbMatch.id
            )
        }

        val tvdbId = fetchTvdbId(tmdbMatch.id, tmdbApiKey)
        if (tvdbId == null || tvdbId <= 0) {
            return EnrichedArtwork(
                posterUrl = tmdbPoster,
                backdropUrl = tmdbBackdrop,
                tmdbId = tmdbMatch.id
            )
        }

        val fanartJson = getJson("https://webservice.fanart.tv/v3/tv/$tvdbId?api_key=$fanartApiKey")
        if (fanartJson == null) {
            return EnrichedArtwork(
                posterUrl = tmdbPoster,
                backdropUrl = tmdbBackdrop,
                tmdbId = tmdbMatch.id,
                tvdbId = tvdbId
            )
        }

        val clearLogo = pickBestFanartImage(fanartJson, listOf("hdtvlogo", "clearlogo"))
        val poster = pickBestFanartImage(fanartJson, listOf("tvposter", "seasonposter")) ?: tmdbPoster
        val backdrop = pickBestFanartImage(fanartJson, listOf("showbackground", "tvthumb")) ?: tmdbBackdrop
        return EnrichedArtwork(
            posterUrl = poster,
            backdropUrl = backdrop,
            clearLogoUrl = clearLogo,
            tmdbId = tmdbMatch.id,
            tvdbId = tvdbId
        )
    }

    private data class TmdbMatch(
        val id: Int,
        val posterPath: String?,
        val backdropPath: String?
    )

    private fun searchTmdb(
        type: String,
        title: String,
        year: Int?,
        apiKey: String
    ): TmdbMatch? {
        val cleaned = TmdbTitleMatcher.cleanQueryTitle(title).ifBlank { title }
        queryTmdbOnce(type, cleaned, year, apiKey, matchAgainst = cleaned)?.let { return it }

        // Progressive fallback: retry once with first 2-3 core words (without year constraint)
        val coreWords = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (coreWords.size >= 2) {
            val shortQuery = coreWords.take(minOf(3, coreWords.size)).joinToString(" ")
            queryTmdbOnce(type, shortQuery, null, apiKey, matchAgainst = shortQuery)?.let { return it }
        }
        return null
    }

    private fun queryTmdbOnce(
        type: String,
        queryTitle: String,
        year: Int?,
        apiKey: String,
        matchAgainst: String
    ): TmdbMatch? {
        val encoded = URLEncoder.encode(queryTitle, "UTF-8")
        val url = "https://api.themoviedb.org/3/search/multi?api_key=$apiKey&query=$encoded"
        val json = getJson(url) ?: return null
        val results = json.optJSONArray("results") ?: return null
        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            val mediaType = obj.optString("media_type")
            if (mediaType != "movie" && mediaType != "tv") continue
            if (mediaType != type) continue
            val candTitle = if (mediaType == "movie") {
                obj.optString("title").ifBlank { obj.optString("original_title") }
            } else {
                obj.optString("name").ifBlank { obj.optString("original_name") }
            }
            val origTitle = if (mediaType == "movie") {
                obj.optString("original_title")
            } else {
                obj.optString("original_name")
            }
            val candDate = if (mediaType == "movie") {
                obj.optString("release_date")
            } else {
                obj.optString("first_air_date")
            }
            val matches = TmdbTitleMatcher.isStrictMatch(matchAgainst, year, candTitle, candDate) ||
                (origTitle.isNotBlank() && TmdbTitleMatcher.isStrictMatch(matchAgainst, year, origTitle, candDate))
            if (matches) {
                val id = obj.optInt("id", 0)
                if (id > 0) {
                    val poster = obj.optString("poster_path").takeIf { it.isNotBlank() && it != "null" }
                    val backdrop = obj.optString("backdrop_path").takeIf { it.isNotBlank() && it != "null" }
                    return TmdbMatch(id = id, posterPath = poster, backdropPath = backdrop)
                }
            }
        }
        return null
    }

    private fun fetchTvdbId(tmdbSeriesId: Int, apiKey: String): Int? {
        val url = "https://api.themoviedb.org/3/tv/$tmdbSeriesId/external_ids?api_key=$apiKey"
        val json = getJson(url) ?: return null
        val tvdbId = json.optInt("tvdb_id", 0)
        return tvdbId.takeIf { it > 0 }
    }

    private fun getJson(url: String, useFanartClient: Boolean = false): JSONObject? {
        return runCatching {
            val req = Request.Builder().url(url).get().build()
            val activeClient = if (useFanartClient) fanartClient else client
            activeClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) null else JSONObject(body)
            }
        }.getOrNull()
    }

    data class FanartImageEntry(
        val url: String,
        val lang: String,
        val likes: Int
    )

    companion object {
        @Volatile
        private var externalSharedClient: OkHttpClient? = null

        fun configureSharedClient(client: OkHttpClient) {
            externalSharedClient = client
        }

        val sharedHttpClient: OkHttpClient
            get() = externalSharedClient ?: defaultSharedHttpClient

        private val defaultSharedHttpClient: OkHttpClient by lazy {
            buildDoHHttpClient()
        }

        fun buildDoHHttpClient(): OkHttpClient {
            val dispatcher = Dispatcher().apply {
                maxRequests = 64
                maxRequestsPerHost = 16
            }
            val tlsSpec = ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
                .tlsVersions(TlsVersion.TLS_1_2, TlsVersion.TLS_1_3)
                .build()
            val bootstrap = OkHttpClient.Builder()
                .dispatcher(dispatcher)
                .connectionSpecs(listOf(tlsSpec, ConnectionSpec.COMPATIBLE_TLS))
                .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .callTimeout(8, TimeUnit.SECONDS)
                .build()
            val cloudflareDoh = DnsOverHttps.Builder()
                .client(bootstrap)
                .url("https://cloudflare-dns.com/dns-query".toHttpUrl())
                .bootstrapDnsHosts(
                    InetAddress.getByName("1.1.1.1"),
                    InetAddress.getByName("1.0.0.1")
                )
                .build()
            val googleDoh = DnsOverHttps.Builder()
                .client(bootstrap)
                .url("https://dns.google/dns-query".toHttpUrl())
                .bootstrapDnsHosts(
                    InetAddress.getByName("8.8.8.8"),
                    InetAddress.getByName("8.8.4.4")
                )
                .build()
            val fallbackDns = object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    return runCatching { cloudflareDoh.lookup(hostname) }
                        .getOrNull()
                        ?.takeIf { it.isNotEmpty() }
                        ?: runCatching { googleDoh.lookup(hostname) }
                            .getOrNull()
                            ?.takeIf { it.isNotEmpty() }
                        ?: Dns.SYSTEM.lookup(hostname)
                }
            }
            return bootstrap.newBuilder().dns(fallbackDns).build()
        }

        internal fun pickBestFanartImage(entries: List<FanartImageEntry>): String? {
            var bestUrl: String? = null
            var bestScore = Int.MIN_VALUE
            for (entry in entries) {
                if (entry.url.isBlank()) continue
                val lang = entry.lang.lowercase(Locale.US)
                val langBonus = when (lang) {
                    "en" -> 10_000
                    "", "00" -> 5_000
                    else -> 0
                }
                val score = langBonus + entry.likes
                if (score > bestScore) {
                    bestScore = score
                    bestUrl = entry.url
                }
            }
            return bestUrl
        }

        internal fun pickBestFanartSeasonPoster(root: JSONObject, seasonNumber: Int): String? {
            val arr: JSONArray = root.optJSONArray("seasonposter") ?: return null
            val targetSeason = seasonNumber.toString()
            val entries = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    if (obj.optString("season") != targetSeason) continue
                    add(
                        FanartImageEntry(
                            url = obj.optString("url"),
                            lang = obj.optString("lang"),
                            likes = obj.optString("likes").toIntOrNull() ?: 0
                        )
                    )
                }
            }
            return pickBestFanartImage(entries)
        }

        internal fun pickBestFanartImage(root: JSONObject, keys: List<String>): String? {
            for (key in keys) {
                val arr: JSONArray = root.optJSONArray(key) ?: continue
                val entries = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        add(
                            FanartImageEntry(
                                url = obj.optString("url"),
                                lang = obj.optString("lang"),
                                likes = obj.optString("likes").toIntOrNull() ?: 0
                            )
                        )
                    }
                }
                val picked = pickBestFanartImage(entries)
                if (picked != null) return picked
            }
            return null
        }
    }
}
