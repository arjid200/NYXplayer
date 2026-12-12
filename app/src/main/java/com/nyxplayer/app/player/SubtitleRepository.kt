package com.nyxplayer.app.player

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.media3.common.MimeTypes
import com.nyxplayer.app.data.CatalogCacheRepository
import com.nyxplayer.app.media.MediaGroupingEngine
import com.nyxplayer.app.media.ParsedMediaKind
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.dnsoverhttps.DnsOverHttps
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.InetAddress
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

@Immutable
data class OnlineSubtitleTrack(
    val id: String,
    val langCode: String,
    val langLabel: String,
    val url: String
)

@Immutable
data class ActiveExternalSubtitle(
    val sourceUri: Uri,
    val displayName: String,
    val langCode: String,
    val mimeType: String,
    val isSrtOrVtt: Boolean
)

class SubtitleRepository(private val context: Context) {

    private val subtitlesDir: File by lazy {
        File(context.applicationContext.cacheDir, "subtitles").apply { mkdirs() }
    }

    private val httpClient: OkHttpClient by lazy {
        val bootstrapClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        val dohDns = DnsOverHttps.Builder()
            .client(bootstrapClient)
            .url("https://cloudflare-dns.com/dns-query".toHttpUrl())
            .bootstrapDnsHosts(
                InetAddress.getByName("1.1.1.1"),
                InetAddress.getByName("1.0.0.1")
            )
            .build()
        bootstrapClient.newBuilder()
            .dns(dohDns)
            .build()
    }

    suspend fun searchSubtitles(
        item: ForwardedMediaItem,
        tmdbApiKey: String = ""
    ): Result<List<OnlineSubtitleTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = MediaGroupingEngine.parseFilename(item.fileName)
            val queryTitle = when (parsed) {
                is ParsedMediaKind.SeriesEpisode -> parsed.seriesTitle
                is ParsedMediaKind.Movie -> parsed.cleanTitle
            }
            val isSeries = parsed is ParsedMediaKind.SeriesEpisode
            val imdbId = resolveImdbId(
                title = queryTitle,
                isSeries = isSeries,
                tmdbApiKey = tmdbApiKey
            ) ?: throw IllegalStateException("Could not find IMDb match for \"$queryTitle\"")

            val endpoint = when (parsed) {
                is ParsedMediaKind.SeriesEpisode -> {
                    "https://opensubtitles-v3.strem.io/subtitles/series/$imdbId:${parsed.seasonNumber}:${parsed.episodeNumber}.json"
                }
                is ParsedMediaKind.Movie -> {
                    "https://opensubtitles-v3.strem.io/subtitles/movie/$imdbId.json"
                }
            }
            val jsonBody = fetchText(endpoint)
                ?: throw IllegalStateException("OpenSubtitles returned an empty response")
            parseAndSortOpenSubtitles(jsonBody)
        }
    }

    suspend fun downloadSubtitle(
        item: ForwardedMediaItem,
        track: OnlineSubtitleTrack
    ): Result<ActiveExternalSubtitle> = withContext(Dispatchers.IO) {
        runCatching {
            val mediaKey = safeKeyForItem(item)
            val safeId = track.id.replace(Regex("[^A-Za-z0-9_-]"), "_").take(32)
            val ext = if (track.url.contains(".vtt", ignoreCase = true)) "vtt" else "srt"
            val targetFile = File(subtitlesDir, "${mediaKey}_${track.langCode}_$safeId.$ext")

            if (!targetFile.exists() || targetFile.length() == 0L) {
                val content = fetchText(track.url)
                    ?: throw IllegalStateException("Failed to download subtitle file")
                targetFile.writeText(content, Charsets.UTF_8)
            }
            val mime = if (ext == "vtt") MimeTypes.TEXT_VTT else MimeTypes.APPLICATION_SUBRIP
            ActiveExternalSubtitle(
                sourceUri = Uri.fromFile(targetFile),
                displayName = "${track.langLabel} (Online)",
                langCode = track.langCode,
                mimeType = mime,
                isSrtOrVtt = true
            )
        }
    }

    suspend fun importLocalSubtitle(
        item: ForwardedMediaItem,
        documentUri: Uri
    ): Result<ActiveExternalSubtitle> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val displayName = queryDisplayName(documentUri) ?: "subtitle.srt"
            val ext = displayName.substringAfterLast('.', "srt").lowercase(Locale.US)
            val mime = when (ext) {
                "vtt" -> MimeTypes.TEXT_VTT
                "ass", "ssa" -> MimeTypes.TEXT_SSA
                else -> MimeTypes.APPLICATION_SUBRIP
            }
            val mediaKey = safeKeyForItem(item)
            val destFile = File(subtitlesDir, "${mediaKey}_local.$ext")
            resolver.openInputStream(documentUri)?.use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: throw IllegalStateException("Cannot read selected subtitle file")

            ActiveExternalSubtitle(
                sourceUri = Uri.fromFile(destFile),
                displayName = displayName,
                langCode = "und",
                mimeType = mime,
                isSrtOrVtt = ext == "srt" || ext == "vtt"
            )
        }
    }

    suspend fun buildSyncedSubtitleUri(
        subtitle: ActiveExternalSubtitle,
        offsetMs: Long
    ): Uri = withContext(Dispatchers.IO) {
        if (offsetMs == 0L || !subtitle.isSrtOrVtt) return@withContext subtitle.sourceUri
        val sourcePath = subtitle.sourceUri.path ?: return@withContext subtitle.sourceUri
        val sourceFile = File(sourcePath)
        if (!sourceFile.exists()) return@withContext subtitle.sourceUri

        val rawText = sourceFile.readText(Charsets.UTF_8)
        val shiftedText = shiftSubtitleTimestamps(rawText, offsetMs)
        val ext = sourceFile.extension.ifBlank { "srt" }
        val shiftedFile = File(subtitlesDir, "${sourceFile.nameWithoutExtension}_sync_${offsetMs}.$ext")
        shiftedFile.writeText(shiftedText, Charsets.UTF_8)
        Uri.fromFile(shiftedFile)
    }

    private fun resolveImdbId(title: String, isSeries: Boolean, tmdbApiKey: String): String? {
        if (tmdbApiKey.isNotBlank()) {
            val fromTmdb = resolveImdbViaTmdb(title, isSeries, tmdbApiKey)
            if (fromTmdb != null) return fromTmdb
        }
        return resolveImdbViaCinemeta(title, isSeries)
    }

    private fun resolveImdbViaTmdb(title: String, isSeries: Boolean, apiKey: String): String? {
        val encodedTitle = URLEncoder.encode(title, "UTF-8")
        val type = if (isSeries) "tv" else "movie"
        val searchJson = fetchText(
            "https://api.themoviedb.org/3/search/$type?api_key=$apiKey&query=$encodedTitle"
        ) ?: return null
        val results = JSONObject(searchJson).optJSONArray("results") ?: return null
        if (results.length() == 0) return null
        val tmdbId = results.getJSONObject(0).optInt("id", 0)
        if (tmdbId <= 0) return null
        val extJson = fetchText(
            "https://api.themoviedb.org/3/$type/$tmdbId/external_ids?api_key=$apiKey"
        ) ?: return null
        return JSONObject(extJson).optString("imdb_id").takeIf { it.startsWith("tt") }
    }

    private fun resolveImdbViaCinemeta(title: String, isSeries: Boolean): String? {
        val encodedTitle = URLEncoder.encode(title, "UTF-8")
        val kind = if (isSeries) "series" else "movie"
        val json = fetchText(
            "https://v3-cinemeta.strem.io/catalog/$kind/top/search=$encodedTitle.json"
        ) ?: return null
        val metas = JSONObject(json).optJSONArray("metas") ?: return null
        for (i in 0 until metas.length()) {
            val id = metas.optJSONObject(i)?.optString("imdb_id").orEmpty()
                .ifBlank { metas.optJSONObject(i)?.optString("id").orEmpty() }
            if (id.startsWith("tt")) return id
        }
        return null
    }

    private fun fetchText(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json, text/plain, */*")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            return resp.body?.string()
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
    }

    private fun safeKeyForItem(item: ForwardedMediaItem): String {
        val base = item.uniqueFileId.ifBlank { CatalogCacheRepository.fallbackContentKey(item) }
        return base.replace(Regex("[^A-Za-z0-9_-]"), "_").take(48)
    }

    companion object {
        private val PRIORITY_LANG_ORDER = listOf(
            "eng", "en",
            "mal", "ml",
            "hin", "hi",
            "tam", "ta",
            "tel", "te"
        )

        private val LANG_DISPLAY_NAMES = mapOf(
            "eng" to "English", "en" to "English",
            "mal" to "Malayalam", "ml" to "Malayalam",
            "hin" to "Hindi", "hi" to "Hindi",
            "tam" to "Tamil", "ta" to "Tamil",
            "tel" to "Telugu", "te" to "Telugu",
            "spa" to "Spanish", "es" to "Spanish",
            "fre" to "French", "fra" to "French", "fr" to "French",
            "ger" to "German", "deu" to "German", "de" to "German",
            "jpn" to "Japanese", "ja" to "Japanese",
            "kor" to "Korean", "ko" to "Korean",
            "ara" to "Arabic", "ar" to "Arabic"
        )

        private val CUE_TIMESTAMP_REGEX = Regex(
            """(?:(\d{1,2}):)?(\d{2}):(\d{2})[,.](\d{3})"""
        )

        private val SUBTITLE_OBJECT_REGEX = Regex("""\{[^{}]*\}""")
        private val JSON_FIELD_REGEX = Regex(""""(id|lang|url)"\s*:\s*"([^"\\]*(?:\\.[^"\\]*)*)"""")

        internal fun parseAndSortOpenSubtitles(jsonString: String): List<OnlineSubtitleTrack> {
            val arrayStart = jsonString.indexOf("\"subtitles\"")
            val slice = if (arrayStart >= 0) jsonString.substring(arrayStart) else jsonString
            val list = ArrayList<OnlineSubtitleTrack>()
            var fallbackIndex = 0
            for (objMatch in SUBTITLE_OBJECT_REGEX.findAll(slice)) {
                var id = ""
                var lang = ""
                var url = ""
                for (fieldMatch in JSON_FIELD_REGEX.findAll(objMatch.value)) {
                    val key = fieldMatch.groupValues[1]
                    val value = fieldMatch.groupValues[2].replace("\\/", "/").trim()
                    when (key) {
                        "id" -> id = value
                        "lang" -> lang = value.lowercase(Locale.US)
                        "url" -> url = value
                    }
                }
                if (lang.isBlank() || url.isBlank()) continue
                if (id.isBlank()) id = fallbackIndex.toString()
                fallbackIndex++
                val label = LANG_DISPLAY_NAMES[lang] ?: lang.uppercase(Locale.US)
                list.add(
                    OnlineSubtitleTrack(
                        id = id,
                        langCode = lang,
                        langLabel = label,
                        url = url
                    )
                )
            }
            return list.sortedBy { track ->
                val idx = PRIORITY_LANG_ORDER.indexOf(track.langCode)
                if (idx >= 0) idx else PRIORITY_LANG_ORDER.size + 1
            }
        }

        internal fun shiftSubtitleTimestamps(rawText: String, offsetMs: Long): String {
            if (offsetMs == 0L) return rawText
            val lines = rawText.split('\n')
            val out = ArrayList<String>(lines.size)
            for (line in lines) {
                if (line.contains("-->")) {
                    val shiftedLine = CUE_TIMESTAMP_REGEX.replace(line) { match ->
                        val hours = match.groupValues[1].toLongOrNull() ?: 0L
                        val mins = match.groupValues[2].toLong()
                        val secs = match.groupValues[3].toLong()
                        val millis = match.groupValues[4].toLong()
                        val separator = if (match.value.contains(',')) ',' else '.'
                        val totalMs = ((hours * 3600L + mins * 60L + secs) * 1000L + millis + offsetMs)
                            .coerceAtLeast(0L)
                        val newHours = totalMs / 3_600_000L
                        val newMins = (totalMs % 3_600_000L) / 60_000L
                        val newSecs = (totalMs % 60_000L) / 1000L
                        val newMillis = totalMs % 1000L
                        if (match.groupValues[1].isNotEmpty() || newHours > 0L) {
                            String.format(
                                Locale.US,
                                "%02d:%02d:%02d%c%03d",
                                newHours,
                                newMins,
                                newSecs,
                                separator,
                                newMillis
                            )
                        } else {
                            String.format(
                                Locale.US,
                                "%02d:%02d%c%03d",
                                newMins,
                                newSecs,
                                separator,
                                newMillis
                            )
                        }
                    }
                    out.add(shiftedLine)
                } else {
                    out.add(line)
                }
            }
            return out.joinToString("\n")
        }
    }
}
