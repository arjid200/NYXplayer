package com.nyxplayer.app.media

import com.nyxplayer.app.tdlib.ForwardedMediaItem
import java.util.Locale

sealed interface MediaLibraryEntry {
    val sortTimestamp: Int
}

data class MovieEntry(
    val item: ForwardedMediaItem,
    val cleanTitle: String
) : MediaLibraryEntry {
    override val sortTimestamp: Int get() = item.receivedAtEpochSec
}

data class EpisodeItem(
    val item: ForwardedMediaItem,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeTitle: String
)

data class SeasonGroup(
    val seasonNumber: Int,
    val episodes: List<EpisodeItem>
)

data class SeriesFolder(
    val seriesTitle: String,
    val seasons: List<SeasonGroup>,
    val totalEpisodes: Int,
    val totalSizeBytes: Long,
    override val sortTimestamp: Int
) : MediaLibraryEntry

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
        """(?i)\b(2160p|1080p|720p|480p|4k|uhd|hdr10\+?|hdr|dv|x264|x265|h\.?264|h\.?265|hevc|av1|web[\s._\-]?dl|webrip|web|bluray|bdrip|brrip|hdrip|dvdrip|10bit|8bit|aac\d?\.?\d?|ddp\d?\.?\d?|ac3|dts|atmos|psa|yify|rarbg|repack|proper|extended|remastered|imax)\b.*$"""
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

            SeriesFolder(
                seriesTitle = displayTitleByKey[key] ?: key,
                seasons = seasons,
                totalEpisodes = episodes.size,
                totalSizeBytes = episodes.sumOf { it.item.fileSize },
                sortTimestamp = episodes.maxOfOrNull { it.item.receivedAtEpochSec } ?: 0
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
}
