package com.nyxplayer.app.media

import androidx.compose.runtime.Immutable
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import java.util.Locale

sealed interface MediaLibraryEntry {
    val sortTimestamp: Int
}

@Immutable
data class MovieEntry(
    val item: ForwardedMediaItem,
    val cleanTitle: String
) : MediaLibraryEntry {
    override val sortTimestamp: Int get() = item.receivedAtEpochSec
}

@Immutable
data class EpisodeItem(
    val item: ForwardedMediaItem,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeTitle: String
)

@Immutable
data class SeasonGroup(
    val seasonNumber: Int,
    val episodes: List<EpisodeItem>
)

@Immutable
data class SeriesFolder(
    val seriesTitle: String,
    val seasons: List<SeasonGroup>,
    val totalEpisodes: Int,
    val totalSizeBytes: Long,
    override val sortTimestamp: Int,
    val posterPath: String? = null,
    val backdropUrl: String? = null,
    val clearLogoUrl: String? = null
) : MediaLibraryEntry

@Immutable
data class GroupedMediaLibrary(
    val movies: List<MovieEntry>,
    val seriesFolders: List<SeriesFolder>,
    val allEntries: List<MediaLibraryEntry>
)

sealed interface ParsedMediaKind {
    data class SeriesEpisode(
        val seriesTitle: String,
        val seasonNumber: Int,
        val episodeNumber: Int,
        val episodeTitle: String
    ) : ParsedMediaKind

    data class Movie(val cleanTitle: String) : ParsedMediaKind
}

object MediaGroupingEngine {

    private val SEASON_EPISODE_PATTERNS: List<Pair<Regex, Boolean>> = listOf(
        // S01E02, S1E2, S01.E02, S01 - E02
        Regex("""(?i)(?:^|[\s._\-\[\(])S(\d{1,2})[\s._\-]*E(\d{1,3})(?=$|[\s._\-\]\)])""") to true,
        // Season 1 Episode 2, Season.01.Episode.02
        Regex("""(?i)(?:^|[\s._\-\[\(])Season[\s._\-]*(\d{1,2})[\s._\-]*Episode[\s._\-]*(\d{1,3})(?=$|[\s._\-\]\)])""") to true,
        // 1x02, 12x05
        Regex("""(?i)(?:^|[\s._\-\[\(])(\d{1,2})x(\d{1,3})(?=$|[\s._\-\]\)])""") to true,
        // Ep 02, Ep.03, Episode 02 (defaults to Season 1)
        Regex("""(?i)(?:^|[\s._\-\[\(])(?:Episode|Ep)[\s._\-]*(\d{1,3})(?=$|[\s._\-\]\)])""") to false
    )

    private val LEADING_BRACKET_TAG = Regex("""^(\[[^\]]*\]|\([^\)]*\))[\s._\-]*""")
    private val BRACKET_CONTENT = Regex("""[\[\(][^\]\)]*[\]\)]""")
    private val TECH_TAGS = Regex(
        """(?i)\b(ds4k|sdr|hdr10\+?|hdr|dv|dolby[\s._\-]?vision|hq|hd|uhd|fhd|4k|2k|8k|2160p|1080p|720p|480p|10[\s._\-]?bit|8[\s._\-]?bit|imax|remastered|extended|unrated|directors[\s._\-]?cut|theatrical|web[\s._\-]?dl|webdl|webrip|web|bluray|bdrip|brrip|dvdrip|hdrip|hdtv|cam|ts|tc|predvd|x264|x265|h\.?264|h\.?265|hevc|av1|aac\d?\.?\d?|ddp\d?\.?\d?|ddp|ac3|eac3|dts|atmos|truehd|flac|mp3|esub|esubs|hc|malayalam|tamil|hindi|telugu|kannada|english|korean|japanese|spanish|french|dual[\s._\-]?audio|multi[\s._\-]?audio|multi|dubbed|subbed|org|original|psa|yify|rarbg|repack|proper)\b.*$"""
    )
    private val MULTI_SPACE = Regex("""\s+""")

    fun parseFilename(fileName: String): ParsedMediaKind {
        val baseName = stripExtension(fileName).trim()
        if (baseName.isBlank()) {
            return ParsedMediaKind.Movie(fileName)
        }

        for ((regex, hasSeasonGroup) in SEASON_EPISODE_PATTERNS) {
            val match = regex.find(baseName) ?: continue
            val season = if (hasSeasonGroup) {
                match.groupValues[1].toIntOrNull()?.coerceAtLeast(1) ?: 1
            } else {
                1
            }
            val episode = if (hasSeasonGroup) {
                match.groupValues[2].toIntOrNull()?.coerceAtLeast(0) ?: 0
            } else {
                match.groupValues[1].toIntOrNull()?.coerceAtLeast(0) ?: 0
            }

            val rawSeries = baseName.substring(0, match.range.first)
            val normalizedSeries = normalizeTitle(rawSeries).ifBlank { "Unknown Series" }
            val rawTail = baseName.substring(match.range.last + 1)
            val cleanTail = cleanEpisodeTail(rawTail)
            val code = String.format(Locale.US, "S%02dE%02d", season, episode)
            val episodeTitle = if (cleanTail.isNotBlank()) {
                "$code • $cleanTail"
            } else {
                "$code • Episode $episode"
            }

            return ParsedMediaKind.SeriesEpisode(
                seriesTitle = normalizedSeries,
                seasonNumber = season,
                episodeNumber = episode,
                episodeTitle = episodeTitle
            )
        }

        val cleanMovie = normalizeTitle(TECH_TAGS.replace(baseName, ""))
            .ifBlank { normalizeTitle(baseName) }
            .ifBlank { fileName }
        return ParsedMediaKind.Movie(cleanMovie)
    }

    fun groupMedia(items: List<ForwardedMediaItem>): GroupedMediaLibrary {
        val movies = mutableListOf<MovieEntry>()
        val seriesBuckets = LinkedHashMap<String, MutableList<EpisodeItem>>()
        val displayTitleByKey = HashMap<String, String>()

        for (item in items) {
            when (val parsed = parseFilename(item.fileName)) {
                is ParsedMediaKind.Movie -> {
                    movies.add(MovieEntry(item = item, cleanTitle = parsed.cleanTitle))
                }
                is ParsedMediaKind.SeriesEpisode -> {
                    val key = parsed.seriesTitle.lowercase(Locale.US)
                    displayTitleByKey.putIfAbsent(key, parsed.seriesTitle)
                    seriesBuckets.getOrPut(key) { mutableListOf() }.add(
                        EpisodeItem(
                            item = item,
                            seasonNumber = parsed.seasonNumber,
                            episodeNumber = parsed.episodeNumber,
                            episodeTitle = parsed.episodeTitle
                        )
                    )
                }
            }
        }

        val seriesFolders = seriesBuckets.entries.map { (key, episodes) ->
            val seasons = episodes
                .groupBy { it.seasonNumber }
                .entries
                .sortedBy { it.key }
                .map { (seasonNum, eps) ->
                    SeasonGroup(
                        seasonNumber = seasonNum,
                        episodes = eps.sortedWith(
                            compareBy<EpisodeItem> { it.episodeNumber }
                                .thenBy { it.item.messageId }
                        )
                    )
                }

            val seriesPoster = episodes.firstNotNullOfOrNull { it.item.posterPath?.takeIf(String::isNotBlank) }
            val seriesBackdrop = episodes.firstNotNullOfOrNull { it.item.backdropUrl?.takeIf(String::isNotBlank) }
            val seriesLogo = episodes.firstNotNullOfOrNull { it.item.clearLogoUrl?.takeIf(String::isNotBlank) }

            SeriesFolder(
                seriesTitle = displayTitleByKey[key] ?: key,
                seasons = seasons,
                totalEpisodes = episodes.size,
                totalSizeBytes = episodes.sumOf { it.item.fileSize },
                sortTimestamp = episodes.maxOfOrNull { it.item.receivedAtEpochSec } ?: 0,
                posterPath = seriesPoster,
                backdropUrl = seriesBackdrop,
                clearLogoUrl = seriesLogo
            )
        }

        val allEntries: List<MediaLibraryEntry> = (seriesFolders + movies)
            .sortedByDescending { it.sortTimestamp }

        return GroupedMediaLibrary(
            movies = movies,
            seriesFolders = seriesFolders,
            allEntries = allEntries
        )
    }

    private fun stripExtension(fileName: String): String {
        val dotIdx = fileName.lastIndexOf('.')
        if (dotIdx <= 0) return fileName
        val ext = fileName.substring(dotIdx + 1)
        return if (ext.length in 2..5 && ext.all { it.isLetterOrDigit() }) {
            fileName.substring(0, dotIdx)
        } else {
            fileName
        }
    }

    private fun normalizeTitle(raw: String): String {
        var cleaned = raw.trim()
        while (LEADING_BRACKET_TAG.containsMatchIn(cleaned)) {
            cleaned = LEADING_BRACKET_TAG.replaceFirst(cleaned, "").trim()
        }
        cleaned = BRACKET_CONTENT.replace(cleaned, " ")
        cleaned = cleaned
            .replace('.', ' ')
            .replace('_', ' ')
            .replace(" - ", " ")
            .trim(' ', '-', '_', '.', '(', '[', ')', ']')
        cleaned = MULTI_SPACE.replace(cleaned, " ").trim()
        if (cleaned.isEmpty()) return ""

        return cleaned.split(' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { word ->
                if (word.length <= 3 && word.all { it.isDigit() }) {
                    word
                } else {
                    word.lowercase(Locale.US).replaceFirstChar { ch ->
                        if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
                    }
                }
            }
    }

    private fun cleanEpisodeTail(rawTail: String): String {
        var cleaned = BRACKET_CONTENT.replace(rawTail, " ")
        cleaned = TECH_TAGS.replace(cleaned, " ")
        cleaned = cleaned
            .replace('.', ' ')
            .replace('_', ' ')
            .trim(' ', '-', '_', '.', '(', '[', ')', ']')
        cleaned = MULTI_SPACE.replace(cleaned, " ").trim()
        return cleaned
    }

    internal fun normalizeTitleForMatching(raw: String): String {
        return normalizeTitle(TECH_TAGS.replace(raw, ""))
            .ifBlank { normalizeTitle(raw) }
            .lowercase(Locale.US)
    }

    fun resolveArtworkPath(item: ForwardedMediaItem): String? {
        return item.posterPath?.takeIf { it.isNotBlank() }
    }

    fun resolveEntryAndSeason(
        item: ForwardedMediaItem,
        grouped: GroupedMediaLibrary
    ): Pair<MediaLibraryEntry, Int?> {
        for (folder in grouped.seriesFolders) {
            for (season in folder.seasons) {
                if (season.episodes.any { it.item.itemKey == item.itemKey }) {
                    return folder to season.seasonNumber
                }
            }
        }
        val movie = grouped.movies.firstOrNull { it.item.itemKey == item.itemKey }
            ?: MovieEntry(
                item = item,
                cleanTitle = when (val parsed = parseFilename(item.fileName)) {
                    is ParsedMediaKind.Movie -> parsed.cleanTitle
                    is ParsedMediaKind.SeriesEpisode -> "${parsed.seriesTitle} • ${parsed.episodeTitle}"
                }
            )
        return movie to null
    }
}

data class PosterPhoto(
    val chatId: Long,
    val messageId: Long,
    val mediaAlbumId: Long,
    val receivedAtEpochSec: Int,
    val caption: String,
    val fileId: Int,
    val localPath: String? = null
)

object PosterPairingEngine {
    private const val PROXIMITY_WINDOW_SEC = 60

    fun pairPosters(
        mediaItems: List<ForwardedMediaItem>,
        photos: List<PosterPhoto>
    ): List<ForwardedMediaItem> {
        val readyPhotos = photos.filter { !it.localPath.isNullOrBlank() }
        if (readyPhotos.isEmpty() || mediaItems.isEmpty()) return mediaItems

        val parsedTitles = mediaItems.associate { item ->
            val parsed = MediaGroupingEngine.parseFilename(item.fileName)
            val titleKey = when (parsed) {
                is ParsedMediaKind.SeriesEpisode -> parsed.seriesTitle.lowercase(Locale.US)
                is ParsedMediaKind.Movie -> parsed.cleanTitle.lowercase(Locale.US)
            }
            val seriesKey = (parsed as? ParsedMediaKind.SeriesEpisode)?.seriesTitle?.lowercase(Locale.US)
            item.itemKey to (titleKey to seriesKey)
        }

        val usedProximityPhotoIds = HashSet<Long>()
        val proximityPhotoByTitleKey = HashMap<String, PosterPhoto>()

        val pairedOnce = mediaItems.map { item ->
            val (titleKey, _) = parsedTitles[item.itemKey] ?: ("" to null)
            val matchedPhoto = findBestPhotoForItem(
                item = item,
                normalizedItemTitle = titleKey,
                readyPhotos = readyPhotos,
                usedProximityPhotoIds = usedProximityPhotoIds,
                proximityPhotoByTitleKey = proximityPhotoByTitleKey
            )
            if (matchedPhoto != null && matchedPhoto.localPath != item.posterPath) {
                item.copy(posterPath = matchedPhoto.localPath)
            } else {
                item
            }
        }

        // Propagate any matched series poster across all episodes of the same series
        val seriesPosterMap = HashMap<String, String>()
        for (item in pairedOnce) {
            val seriesKey = parsedTitles[item.itemKey]?.second ?: continue
            val poster = item.posterPath?.takeIf { it.isNotBlank() } ?: continue
            seriesPosterMap.putIfAbsent(seriesKey, poster)
        }

        if (seriesPosterMap.isEmpty()) return pairedOnce

        return pairedOnce.map { item ->
            if (!item.posterPath.isNullOrBlank()) {
                item
            } else {
                val seriesKey = parsedTitles[item.itemKey]?.second
                val inheritedPoster = if (seriesKey != null) seriesPosterMap[seriesKey] else null
                if (inheritedPoster != null) item.copy(posterPath = inheritedPoster) else item
            }
        }
    }

    private val ARTICLES = setOf("the", "a", "an")
    private val YEAR_REGEX = Regex("\\b(19|20)\\d{2}\\b")

    private fun isTitleMatch(captionNorm: String, itemTitleNorm: String): Boolean {
        if (captionNorm.isBlank() || itemTitleNorm.isBlank()) return false
        val captionYears = YEAR_REGEX.findAll(captionNorm).map { it.value }.toSet()
        val itemYears = YEAR_REGEX.findAll(itemTitleNorm).map { it.value }.toSet()
        if (captionYears.isNotEmpty() && itemYears.isNotEmpty() && captionYears.intersect(itemYears).isEmpty()) {
            return false
        }

        val captionTokens = captionNorm.split(' ')
            .filter { it.length >= 2 && it !in ARTICLES }
            .toSet()
        val itemTokens = itemTitleNorm.split(' ')
            .filter { it.length >= 2 && it !in ARTICLES }
            .toSet()
        if (captionTokens.isEmpty() || itemTokens.isEmpty()) {
            return captionNorm == itemTitleNorm
        }
        val intersection = captionTokens.intersect(itemTokens).size
        val denominator = maxOf(captionTokens.size, itemTokens.size)
        val overlap = intersection.toDouble() / denominator.toDouble()
        return overlap >= 0.75
    }

    private fun findBestPhotoForItem(
        item: ForwardedMediaItem,
        normalizedItemTitle: String,
        readyPhotos: List<PosterPhoto>,
        usedProximityPhotoIds: MutableSet<Long>,
        proximityPhotoByTitleKey: MutableMap<String, PosterPhoto>
    ): PosterPhoto? {
        // 1. Exact mediaAlbumId match in same chat
        if (item.mediaAlbumId != 0L) {
            readyPhotos.firstOrNull { photo ->
                photo.chatId == item.chatId && photo.mediaAlbumId == item.mediaAlbumId
            }?.let { return it }
        }

        // 2. Caption match against normalized Movie or Series title
        if (normalizedItemTitle.isNotBlank()) {
            readyPhotos.firstOrNull { photo ->
                val captionNorm = MediaGroupingEngine.normalizeTitleForMatching(photo.caption)
                isTitleMatch(captionNorm, normalizedItemTitle)
            }?.let { return it }
        }

        // Reuse already-paired proximity photo for the same title/series only
        if (normalizedItemTitle.isNotBlank()) {
            proximityPhotoByTitleKey[normalizedItemTitle]?.let { return it }
        }

        // 3. Proximity match: ONLY uncaptioned photos not yet claimed by another title
        val sameChatCandidates = readyPhotos.filter { photo ->
            photo.chatId == item.chatId &&
                photo.caption.isBlank() &&
                photo.messageId !in usedProximityPhotoIds &&
                kotlin.math.abs(item.receivedAtEpochSec - photo.receivedAtEpochSec) <= PROXIMITY_WINDOW_SEC
        }
        if (sameChatCandidates.isEmpty()) return null

        val chosen = sameChatCandidates.minWithOrNull(
            compareBy<PosterPhoto> { photo ->
                val delta = item.receivedAtEpochSec - photo.receivedAtEpochSec
                // Prefer photos sent immediately before or at the same second as the video
                if (delta in 0..PROXIMITY_WINDOW_SEC) 0 else 1
            }.thenBy { photo ->
                kotlin.math.abs(item.receivedAtEpochSec - photo.receivedAtEpochSec)
            }.thenByDescending { it.messageId }
        )
        if (chosen != null) {
            usedProximityPhotoIds.add(chosen.messageId)
            if (normalizedItemTitle.isNotBlank()) {
                proximityPhotoByTitleKey[normalizedItemTitle] = chosen
            }
        }
        return chosen
    }
}
