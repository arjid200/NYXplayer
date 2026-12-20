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
import com.nyxplayer.app.security.NativeSecretsProvider
import com.nyxplayer.app.security.SecurityGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionSpec
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.TlsVersion
import okhttp3.dnsoverhttps.DnsOverHttps
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.InetAddress
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

@Immutable
data class OnlineSubtitleTrack(
    val id: String,
    val langCode: String,
    val langLabel: String,
    val url: String,
    val format: String = "SRT",
    val releaseName: String = "",
    val isHearingImpaired: Boolean = false
)

@Immutable
data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

@Immutable
data class ActiveExternalSubtitle(
    val id: String = "online_sub_local",
    val sourceUri: Uri,
    val displayName: String,
    val langCode: String,
    val mimeType: String,
    val isSrtOrVtt: Boolean,
    val cues: List<SubtitleCue> = emptyList()
)

class SubtitleRepository(private val context: Context) {

    private val subtitlesDir: File by lazy {
        SecurityGuard.enforcePrivateDirPermissions(
            File(context.applicationContext.filesDir, "subtitles")
        )
    }

    private val bootstrapHttpClient: OkHttpClient by lazy {
        val tlsSpec = ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
            .tlsVersions(TlsVersion.TLS_1_2, TlsVersion.TLS_1_3)
            .build()
        OkHttpClient.Builder()
            .connectionSpecs(listOf(tlsSpec, ConnectionSpec.COMPATIBLE_TLS))
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val httpClient: OkHttpClient by lazy {
        val dohDns = DnsOverHttps.Builder()
            .client(bootstrapHttpClient)
            .url("https://cloudflare-dns.com/dns-query".toHttpUrl())
            .bootstrapDnsHosts(
                InetAddress.getByName("1.1.1.1"),
                InetAddress.getByName("1.0.0.1")
            )
            .build()
        bootstrapHttpClient.newBuilder()
            .dns(dohDns)
            .build()
    }

    private fun executeWithDnsFallback(request: Request): okhttp3.Response? {
        return runCatching {
            val resp = httpClient.newCall(request).execute()
            if (resp.isSuccessful) return resp
            resp.close()
            null
        }.getOrNull() ?: runCatching {
            val resp = bootstrapHttpClient.newCall(request).execute()
            if (resp.isSuccessful) resp else {
                resp.close()
                null
            }
        }.getOrNull()
    }

    suspend fun searchSubtitles(
        item: ForwardedMediaItem,
        tmdbApiKey: String = NativeSecretsProvider.getTmdbApiKey()
    ): Result<List<OnlineSubtitleTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = MediaGroupingEngine.parseFilename(item.fileName)
            val queryTitle = when (parsed) {
                is ParsedMediaKind.SeriesEpisode -> parsed.seriesTitle
                is ParsedMediaKind.Movie -> parsed.cleanTitle
            }
            val isSeries = parsed is ParsedMediaKind.SeriesEpisode
            val tmdbId = item.tmdbId?.takeIf { it > 0 }
                ?: resolveTmdbId(queryTitle, isSeries, tmdbApiKey)

            if (tmdbId != null && tmdbId > 0) {
                val wyzieUrl = when (parsed) {
                    is ParsedMediaKind.SeriesEpisode ->
                        "https://sub.wyzie.ru/search?id=$tmdbId&season=${parsed.seasonNumber}&episode=${parsed.episodeNumber}"
                    is ParsedMediaKind.Movie ->
                        "https://sub.wyzie.ru/search?id=$tmdbId"
                }
                val wyzieBody = fetchText(wyzieUrl)
                if (!wyzieBody.isNullOrBlank()) {
                    val wyzieTracks = parseWyzieSubtitles(wyzieBody)
                    if (wyzieTracks.isNotEmpty()) {
                        return@runCatching wyzieTracks
                    }
                }
            }

            val imdbId = resolveImdbId(
                title = queryTitle,
                isSeries = isSeries,
                tmdbApiKey = tmdbApiKey,
                knownTmdbId = tmdbId
            ) ?: return@runCatching emptyList()

            val endpoint = when (parsed) {
                is ParsedMediaKind.SeriesEpisode -> {
                    "https://opensubtitles-v3.strem.io/subtitles/series/$imdbId:${parsed.seasonNumber}:${parsed.episodeNumber}.json"
                }
                is ParsedMediaKind.Movie -> {
                    "https://opensubtitles-v3.strem.io/subtitles/movie/$imdbId.json"
                }
            }
            val jsonBody = fetchText(endpoint) ?: return@runCatching emptyList()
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
            val safeLang = track.langCode.replace(Regex("[^A-Za-z0-9_-]"), "_").take(12).ifBlank { "und" }
            val vttCandidate = resolveSafeSubtitleFile("${mediaKey}_${safeLang}_$safeId.vtt")
            val srtCandidate = resolveSafeSubtitleFile("${mediaKey}_${safeLang}_$safeId.srt")

            val existingFile = when {
                vttCandidate.exists() && vttCandidate.length() > 50L -> vttCandidate
                srtCandidate.exists() && srtCandidate.length() > 50L -> srtCandidate
                else -> null
            }

            val finalFile: File
            val detectedMime: String
            val normalizedText: String
            if (existingFile != null) {
                val rawExisting = existingFile.readText(Charsets.UTF_8)
                    .removePrefix("\uFEFF")
                    .replace("\r\n", "\n")
                    .trimStart()
                finalFile = existingFile
                val isVtt = rawExisting.take(64).startsWith("WEBVTT", ignoreCase = true) ||
                    existingFile.extension.equals("vtt", true)
                detectedMime = if (isVtt) MimeTypes.TEXT_VTT else MimeTypes.APPLICATION_SUBRIP
                normalizedText = if (isVtt) rawExisting else normalizeSrtTimestamps(rawExisting)
            } else {
                val rawContent = fetchSubtitleText(track.url)
                    ?: throw IllegalStateException("Failed to download subtitle file")
                val cleaned = rawContent
                    .removePrefix("\uFEFF")
                    .replace("\r\n", "\n")
                    .trimStart()
                val byteSize = cleaned.toByteArray(Charsets.UTF_8).size
                if (byteSize <= 50 ||
                    byteSize > MAX_SUBTITLE_BYTES ||
                    cleaned.startsWith("<!DOCTYPE", ignoreCase = true) ||
                    cleaned.startsWith("<html", ignoreCase = true) ||
                    cleaned.startsWith("{")
                ) {
                    throw IllegalStateException("Downloaded subtitle was empty, oversized, or invalid")
                }
                val isVtt = cleaned.take(64).startsWith("WEBVTT", ignoreCase = true)
                finalFile = if (isVtt) vttCandidate else srtCandidate
                detectedMime = if (isVtt) MimeTypes.TEXT_VTT else MimeTypes.APPLICATION_SUBRIP
                normalizedText = if (isVtt) cleaned else normalizeSrtTimestamps(cleaned)
                finalFile.writeText(normalizedText, Charsets.UTF_8)
            }

            val parsedCues = parseCues(normalizedText)
            if (parsedCues.isEmpty()) {
                throw IllegalStateException("Subtitle file contained no readable cues")
            }
            ActiveExternalSubtitle(
                id = "online_sub_${track.id}",
                sourceUri = Uri.fromFile(finalFile),
                displayName = "${track.langLabel} (Online)",
                langCode = track.langCode,
                mimeType = detectedMime,
                isSrtOrVtt = true,
                cues = parsedCues
            )
        }
    }

    suspend fun resolvePreferredSubtitle(
        item: ForwardedMediaItem,
        preferredLangCode: String = "en"
    ): Result<ActiveExternalSubtitle?> = withContext(Dispatchers.IO) {
        runCatching {
            val mediaKey = safeKeyForItem(item)
            val langCodes = setOf("en", "eng")
            val langDisplay = "English"

            // 1. Reuse cached normalized subtitle file on disk (0 ms network delay)
            val cachedFile = subtitlesDir.listFiles()
                ?.firstOrNull { file ->
                    file.isFile &&
                        file.length() in 51L..MAX_SUBTITLE_BYTES &&
                        file.name.startsWith("${mediaKey}_") &&
                        langCodes.any { code -> file.name.contains("_${code}_", ignoreCase = true) }
                }
            if (cachedFile != null) {
                val raw = cachedFile.readText(Charsets.UTF_8)
                    .removePrefix("\uFEFF")
                    .replace("\r\n", "\n")
                    .trimStart()
                val isVtt = raw.take(64).startsWith("WEBVTT", ignoreCase = true) ||
                    cachedFile.extension.equals("vtt", true)
                val normalized = if (isVtt) raw else normalizeSrtTimestamps(raw)
                val cues = parseCues(normalized)
                if (cues.isNotEmpty()) {
                    return@runCatching ActiveExternalSubtitle(
                        id = "online_sub_cached_en",
                        sourceUri = Uri.fromFile(cachedFile),
                        displayName = "$langDisplay (Online)",
                        langCode = "en",
                        mimeType = if (isVtt) MimeTypes.TEXT_VTT else MimeTypes.APPLICATION_SUBRIP,
                        isSrtOrVtt = true,
                        cues = cues
                    )
                }
            }

            // 2. Fetch from online sources & pick best matching English track (preferring clean non-HI)
            val tracks = searchSubtitles(item).getOrNull().orEmpty()
            val matching = tracks.filter { allowedLanguageRank(it.langCode, it.langLabel) == 0 }
            if (matching.isEmpty()) return@runCatching null

            val bestTrack = matching.sortedWith(
                compareBy<OnlineSubtitleTrack> { it.isHearingImpaired }
                    .thenBy { if (it.format.equals("SRT", ignoreCase = true)) 0 else 1 }
            ).first()
            downloadSubtitle(item, bestTrack).getOrThrow()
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
            val destFile = resolveSafeSubtitleFile("${mediaKey}_local.$ext")
            resolver.openInputStream(documentUri)?.use { input ->
                val bounded = readBoundedBytes(input, MAX_SUBTITLE_BYTES)
                    ?: throw IllegalStateException("Subtitle file exceeds 2 MB limit")
                destFile.writeBytes(bounded)
            } ?: throw IllegalStateException("Cannot read selected subtitle file")

            val isSrtOrVtt = ext == "srt" || ext == "vtt"
            val rawText = destFile.readText(Charsets.UTF_8).removePrefix("\uFEFF").replace("\r\n", "\n")
            val parsedCues = parseCues(rawText)
            ActiveExternalSubtitle(
                sourceUri = Uri.fromFile(destFile),
                displayName = displayName,
                langCode = "und",
                mimeType = mime,
                isSrtOrVtt = isSrtOrVtt,
                cues = parsedCues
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

    private fun resolveTmdbId(title: String, isSeries: Boolean, apiKey: String): Int? {
        if (apiKey.isBlank()) return null
        val encodedTitle = URLEncoder.encode(title, "UTF-8")
        val type = if (isSeries) "tv" else "movie"
        val searchJson = fetchText(
            "https://api.themoviedb.org/3/search/$type?api_key=$apiKey&query=$encodedTitle"
        ) ?: return null
        val results = JSONObject(searchJson).optJSONArray("results") ?: return null
        if (results.length() == 0) return null
        return results.getJSONObject(0).optInt("id", 0).takeIf { it > 0 }
    }

    private fun resolveImdbId(
        title: String,
        isSeries: Boolean,
        tmdbApiKey: String,
        knownTmdbId: Int? = null
    ): String? {
        if (tmdbApiKey.isNotBlank()) {
            val fromTmdb = resolveImdbViaTmdb(title, isSeries, tmdbApiKey, knownTmdbId)
            if (fromTmdb != null) return fromTmdb
        }
        return resolveImdbViaCinemeta(title, isSeries)
    }

    private fun resolveImdbViaTmdb(
        title: String,
        isSeries: Boolean,
        apiKey: String,
        knownTmdbId: Int? = null
    ): String? {
        val type = if (isSeries) "tv" else "movie"
        val tmdbId = knownTmdbId?.takeIf { it > 0 } ?: resolveTmdbId(title, isSeries, apiKey) ?: return null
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
        val normalizedUrl = if (url.startsWith("http://", ignoreCase = true)) {
            "https://" + url.substring(7)
        } else {
            url
        }
        if (!normalizedUrl.startsWith("https://", ignoreCase = true)) return null
        val req = Request.Builder()
            .url(normalizedUrl)
            .header("Accept", "application/json, text/plain, */*")
            .build()
        return runCatching {
            executeWithDnsFallback(req)?.use { resp ->
                val contentLength = resp.body?.contentLength() ?: -1L
                if (contentLength > MAX_SUBTITLE_BYTES) return null
                val stream = resp.body?.byteStream() ?: return null
                val bounded = readBoundedBytes(stream, MAX_SUBTITLE_BYTES) ?: return null
                String(bounded, Charsets.UTF_8)
            }
        }.getOrNull()
    }

    private fun fetchSubtitleText(url: String): String? {
        val normalizedUrl = if (url.startsWith("http://", ignoreCase = true)) {
            "https://" + url.substring(7)
        } else {
            url
        }
        if (!normalizedUrl.startsWith("https://", ignoreCase = true)) return null
        val req = Request.Builder()
            .url(normalizedUrl)
            .header("Accept", "text/plain, application/x-subrip, text/vtt, */*")
            .build()
        return runCatching {
            executeWithDnsFallback(req)?.use { resp ->
                val contentLength = resp.body?.contentLength() ?: -1L
                if (contentLength > MAX_SUBTITLE_BYTES) return null
                val stream = resp.body?.byteStream() ?: return null
                val rawBytes = readBoundedBytes(stream, MAX_SUBTITLE_BYTES) ?: return null
                if (rawBytes.isEmpty()) return null
                val contentEncoding = resp.header("Content-Encoding").orEmpty()
                val isGzip = contentEncoding.contains("gzip", ignoreCase = true) ||
                    (rawBytes.size >= 2 && rawBytes[0] == 0x1F.toByte() && rawBytes[1] == 0x8B.toByte())
                if (isGzip) {
                    val decompressed = GZIPInputStream(ByteArrayInputStream(rawBytes)).use { gz ->
                        readBoundedBytes(gz, MAX_SUBTITLE_BYTES)
                    } ?: return null
                    return String(decompressed, Charsets.UTF_8)
                }
                val isZip = rawBytes.size >= 2 && rawBytes[0] == 0x50.toByte() && rawBytes[1] == 0x4B.toByte()
                if (isZip) {
                    ZipInputStream(ByteArrayInputStream(rawBytes)).use { zis ->
                        var entry = zis.nextEntry
                        var fallbackText: String? = null
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                val entryBytes = readBoundedBytes(zis, MAX_SUBTITLE_BYTES)
                                if (entryBytes != null) {
                                    val text = decodeSubtitleBytes(entryBytes)
                                    val nameLower = entry.name.lowercase(Locale.US)
                                    if (nameLower.endsWith(".srt") || nameLower.endsWith(".vtt")) {
                                        return text
                                    }
                                    if (fallbackText == null) fallbackText = text
                                }
                            }
                            entry = zis.nextEntry
                        }
                        return fallbackText
                    }
                }
                decodeSubtitleBytes(rawBytes)
            }
        }.getOrNull()
    }

    private fun decodeSubtitleBytes(bytes: ByteArray): String {
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            }
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
        }
        return String(bytes, Charsets.UTF_8)
    }

    private fun readBoundedBytes(input: InputStream, maxBytes: Long): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun resolveSafeSubtitleFile(fileName: String): File {
        val sanitized = fileName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace("..", "_")
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        val target = File(subtitlesDir, sanitized)
        val rootPath = subtitlesDir.canonicalPath
        val targetPath = target.canonicalPath
        if (!targetPath.startsWith(rootPath + File.separator)) {
            throw SecurityException("Invalid subtitle path")
        }
        return target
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
        private const val MAX_SUBTITLE_BYTES = 2_097_152L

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
            """(?:(\d{1,2}):)?(\d{1,2}):(\d{2})[,.](\d{1,3})"""
        )
        private val ASS_TIMESTAMP_REGEX = Regex("""(\d+):(\d{2}):(\d{2})[.](\d{2,3})""")

        private val SUBTITLE_OBJECT_REGEX = Regex("""\{[^{}]*\}""")
        private val JSON_FIELD_REGEX = Regex(""""(id|lang|url)"\s*:\s*"([^"\\]*(?:\\.[^"\\]*)*)"""")

        internal fun allowedLanguageRank(langCode: String, langLabel: String): Int? {
            val code = langCode.trim().lowercase(Locale.US)
            val baseCode = code.substringBefore('-').substringBefore('_')
            val label = langLabel.trim().lowercase(Locale.US)
            return if (baseCode == "en" || baseCode == "eng" || label.contains("english")) {
                0
            } else {
                null
            }
        }

        internal fun parseWyzieSubtitles(jsonString: String): List<OnlineSubtitleTrack> {
            val arr = runCatching { JSONArray(jsonString.trim()) }.getOrNull() ?: return emptyList()
            val seen = HashSet<String>()
            val list = ArrayList<OnlineSubtitleTrack>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { i.toString() }
                val url = obj.optString("url").trim()
                val lang = obj.optString("language").trim().lowercase(Locale.US)
                if (url.isBlank() || lang.isBlank()) continue
                val display = obj.optString("display").trim()
                    .ifBlank { LANG_DISPLAY_NAMES[lang] ?: lang.uppercase(Locale.US) }
                if (allowedLanguageRank(lang, display) == null) continue
                val format = obj.optString("format").trim().uppercase(Locale.US).ifBlank {
                    if (url.contains(".vtt", ignoreCase = true)) "VTT" else "SRT"
                }
                val release = obj.optString("release").trim()
                val isHi = obj.optBoolean("isHearingImpaired", false)
                val dedupKey = "${lang}_${release.ifBlank { id }}"
                if (!seen.add(dedupKey)) continue
                list.add(
                    OnlineSubtitleTrack(
                        id = id,
                        langCode = lang,
                        langLabel = display,
                        url = url,
                        format = format,
                        releaseName = release,
                        isHearingImpaired = isHi
                    )
                )
            }
            return list.sortedBy { track ->
                allowedLanguageRank(track.langCode, track.langLabel) ?: Int.MAX_VALUE
            }
        }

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
                val label = LANG_DISPLAY_NAMES[lang] ?: lang.uppercase(Locale.US)
                if (allowedLanguageRank(lang, label) == null) continue
                if (id.isBlank()) id = fallbackIndex.toString()
                fallbackIndex++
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
                allowedLanguageRank(track.langCode, track.langLabel) ?: Int.MAX_VALUE
            }
        }

        private val HTML_TAG_REGEX = Regex("<[^>]*>")
        private val ASS_TAG_REGEX = Regex("""\{\\[^}]*\}|\{\}""")
        private val SRT_DOT_TS_REGEX = Regex("""(\d{2}:\d{2}:\d{2})\.(\d{3})""")

        internal fun cleanCueLine(line: String): String {
            return line
                .replace(ASS_TAG_REGEX, "")
                .replace(HTML_TAG_REGEX, "")
                .trim()
        }

        internal fun normalizeSrtTimestamps(rawText: String): String {
            return rawText.split('\n').joinToString("\n") { line ->
                if (line.contains("-->")) {
                    SRT_DOT_TS_REGEX.replace(line, "$1,$2")
                } else {
                    line
                }
            }
        }

        internal fun parseCues(rawText: String): List<SubtitleCue> {
            val normalized = rawText.replace("\r\n", "\n")
            if (normalized.contains("[Events]", ignoreCase = true) ||
                normalized.lineSequence().any { it.trimStart().startsWith("Dialogue:", ignoreCase = true) }
            ) {
                val assCues = parseAssCues(normalized)
                if (assCues.isNotEmpty()) return assCues
            }
            val blocks = normalized.split(Regex("\n\\s*\n"))
            val cues = ArrayList<SubtitleCue>(blocks.size)
            for (block in blocks) {
                val lines = block.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
                if (lines.isEmpty()) continue
                val tsIdx = lines.indexOfFirst { it.contains("-->") }
                if (tsIdx < 0) continue
                val matches = CUE_TIMESTAMP_REGEX.findAll(lines[tsIdx]).toList()
                if (matches.size < 2) continue
                val startMs = parseTimestampMs(matches[0])
                val endMs = parseTimestampMs(matches[1])
                if (endMs <= startMs) continue
                val text = lines.drop(tsIdx + 1)
                    .map { cleanCueLine(it) }
                    .filter { it.isNotBlank() }
                    .joinToString("\n")
                    .trim()
                if (text.isNotBlank()) {
                    cues.add(SubtitleCue(startMs = startMs, endMs = endMs, text = text))
                }
            }
            return cues
        }

        internal fun parseAssCues(rawText: String): List<SubtitleCue> {
            val cues = ArrayList<SubtitleCue>()
            for (rawLine in rawText.lineSequence()) {
                val trimmed = rawLine.trim()
                if (!trimmed.startsWith("Dialogue:", ignoreCase = true)) continue
                val payload = trimmed.substringAfter(':').trimStart()
                // Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
                val parts = payload.split(',', limit = 10)
                if (parts.size < 10) continue
                val startMs = parseAssTimestampMs(parts[1].trim()) ?: continue
                val endMs = parseAssTimestampMs(parts[2].trim()) ?: continue
                if (endMs <= startMs) continue
                val text = parts[9]
                    .replace("\\N", "\n")
                    .replace("\\n", "\n")
                    .replace("\\h", " ")
                    .lines()
                    .map { cleanCueLine(it) }
                    .filter { it.isNotBlank() }
                    .joinToString("\n")
                    .trim()
                if (text.isNotBlank()) {
                    cues.add(SubtitleCue(startMs = startMs, endMs = endMs, text = text))
                }
            }
            return cues
        }

        private fun parseAssTimestampMs(value: String): Long? {
            val match = ASS_TIMESTAMP_REGEX.matchEntire(value) ?: return null
            val hours = match.groupValues[1].toLongOrNull() ?: return null
            val mins = match.groupValues[2].toLongOrNull() ?: return null
            val secs = match.groupValues[3].toLongOrNull() ?: return null
            val fracRaw = match.groupValues[4]
            val millis = when (fracRaw.length) {
                2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                3 -> fracRaw.toLongOrNull() ?: 0L
                else -> (fracRaw.toLongOrNull() ?: 0L) * 100L
            }
            return (hours * 3_600L + mins * 60L + secs) * 1_000L + millis
        }

        private fun parseTimestampMs(match: MatchResult): Long {
            val hours = match.groupValues[1].toLongOrNull() ?: 0L
            val mins = match.groupValues[2].toLongOrNull() ?: 0L
            val secs = match.groupValues[3].toLongOrNull() ?: 0L
            val fracRaw = match.groupValues[4]
            val millis = when (fracRaw.length) {
                1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                else -> fracRaw.toLongOrNull() ?: 0L
            }
            return (hours * 3_600L + mins * 60L + secs) * 1_000L + millis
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
