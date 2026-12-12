package com.nyxplayer.app.media

import com.nyxplayer.app.tdlib.ForwardedMediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaGroupingEngineTest {

    private fun fakeItem(id: Long, fileName: String, size: Long = 1_000L, date: Int = 100): ForwardedMediaItem {
        return ForwardedMediaItem(
            chatId = 1L,
            messageId = id,
            fileId = id.toInt(),
            fileName = fileName,
            fileSize = size,
            mimeType = "video/x-matroska",
            senderUserId = 10L,
            receivedAtEpochSec = date
        )
    }

    @Test
    fun parseFilename_supportsStandardAndAlternatePatterns() {
        val s01e02 = MediaGroupingEngine.parseFilename("Breaking.Bad.S01E02.1080p.BluRay.x265.HEVC.mkv")
        assertTrue(s01e02 is ParsedMediaKind.SeriesEpisode)
        s01e02 as ParsedMediaKind.SeriesEpisode
        assertEquals("Breaking Bad", s01e02.seriesTitle)
        assertEquals(1, s01e02.seasonNumber)
        assertEquals(2, s01e02.episodeNumber)

        val oneXFive = MediaGroupingEngine.parseFilename("The_Office_1x05_720p_WEB-DL.mp4")
        assertTrue(oneXFive is ParsedMediaKind.SeriesEpisode)
        oneXFive as ParsedMediaKind.SeriesEpisode
        assertEquals("The Office", oneXFive.seriesTitle)
        assertEquals(1, oneXFive.seasonNumber)
        assertEquals(5, oneXFive.episodeNumber)

        val seasonEp = MediaGroupingEngine.parseFilename("Severance - Season 2 Episode 10 - Cold Harbor.2160p.WEB-DL.mkv")
        assertTrue(seasonEp is ParsedMediaKind.SeriesEpisode)
        seasonEp as ParsedMediaKind.SeriesEpisode
        assertEquals("Severance", seasonEp.seriesTitle)
        assertEquals(2, seasonEp.seasonNumber)
        assertEquals(10, seasonEp.episodeNumber)

        val epOnly = MediaGroupingEngine.parseFilename("[PSA] Fallout Ep 03 1080p x265.mkv")
        assertTrue(epOnly is ParsedMediaKind.SeriesEpisode)
        epOnly as ParsedMediaKind.SeriesEpisode
        assertEquals("Fallout", epOnly.seriesTitle)
        assertEquals(1, epOnly.seasonNumber)
        assertEquals(3, epOnly.episodeNumber)
    }

    @Test
    fun groupMedia_mergesVariantsAndSortsSeasonsAndEpisodesAscending() {
        val items = listOf(
            fakeItem(1, "Breaking.Bad.S02E03.1080p.mkv", size = 500L, date = 10),
            fakeItem(2, "Breaking_Bad_S01E05_720p.mkv", size = 300L, date = 20),
            fakeItem(3, "Breaking.Bad.S01.E01.Pilot.1080p.mkv", size = 400L, date = 30),
            fakeItem(4, "Breaking.Bad.S01 - E02.mkv", size = 350L, date = 40),
            fakeItem(5, "Inception.2010.1080p.BluRay.HEVC.mkv", size = 2_000L, date = 50)
        )

        val grouped = MediaGroupingEngine.groupMedia(items)

        assertEquals(1, grouped.movies.size)
        assertEquals("Inception 2010", grouped.movies[0].cleanTitle)

        assertEquals(1, grouped.seriesFolders.size)
        val folder = grouped.seriesFolders[0]
        assertEquals("Breaking Bad", folder.seriesTitle)
        assertEquals(4, folder.totalEpisodes)
        assertEquals(1_550L, folder.totalSizeBytes)
        assertEquals(2, folder.seasons.size)

        // Season 1 episodes sorted E01, E02, E05
        val s1 = folder.seasons[0]
        assertEquals(1, s1.seasonNumber)
        assertEquals(listOf(1, 2, 5), s1.episodes.map { it.episodeNumber })

        // Season 2 episodes
        val s2 = folder.seasons[1]
        assertEquals(2, s2.seasonNumber)
        assertEquals(listOf(3), s2.episodes.map { it.episodeNumber })
    }

    @Test
    fun parseFilename_fallsBackToMovieWhenNoEpisodePatternMatches() {
        val movie = MediaGroupingEngine.parseFilename("Blade.Runner.2049.2160p.UHD.BluRay.x265.mkv")
        assertTrue(movie is ParsedMediaKind.Movie)
        movie as ParsedMediaKind.Movie
        assertEquals("Blade Runner 2049", movie.cleanTitle)
    }

    @Test
    fun resolveEntryAndSeason_resolvesSeriesFolderAndSeasonForActiveEpisode() {
        val epS2 = fakeItem(1L, "Breaking.Bad.S02E03.1080p.mkv", 500L)
        val movie = fakeItem(2L, "Inception.2010.1080p.mkv", 900L)
        val grouped = MediaGroupingEngine.groupMedia(listOf(epS2, movie))

        val (resolvedSeries, seasonNum) = MediaGroupingEngine.resolveEntryAndSeason(epS2, grouped)
        assertTrue(resolvedSeries is SeriesFolder)
        assertEquals("Breaking Bad", (resolvedSeries as SeriesFolder).seriesTitle)
        assertEquals(2, seasonNum)

        val (resolvedMovie, movieSeason) = MediaGroupingEngine.resolveEntryAndSeason(movie, grouped)
        assertTrue(resolvedMovie is MovieEntry)
        assertEquals("Inception 2010", (resolvedMovie as MovieEntry).cleanTitle)
        assertEquals(null, movieSeason)
    }
}
