package com.nyxplayer.app.media

import com.nyxplayer.app.data.CatalogCacheRepository
import com.nyxplayer.app.tdlib.ForwardedMediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PosterArtworkTest {

    private fun sampleItem(
        messageId: Long = 1L,
        chatId: Long = 100L,
        fileName: String = "Inception.2010.1080p.BluRay.mkv",
        receivedAtEpochSec: Int = 1_700_000_100,
        mediaAlbumId: Long = 0L,
        thumbnailPath: String? = null,
        posterPath: String? = null,
        extractedFramePath: String? = null
    ) = ForwardedMediaItem(
        chatId = chatId,
        messageId = messageId,
        fileId = messageId.toInt(),
        fileName = fileName,
        fileSize = 2_000_000_000L,
        mimeType = "video/x-matroska",
        senderUserId = 42L,
        receivedAtEpochSec = receivedAtEpochSec,
        thumbnailFileId = 900 + messageId.toInt(),
        thumbnailPath = thumbnailPath,
        posterPath = posterPath,
        extractedFramePath = extractedFramePath,
        mediaAlbumId = mediaAlbumId
    )

    @Test
    fun resolveArtworkPath_enforcesStrictFallbackPriority() {
        val allPresent = sampleItem(
            posterPath = "/cache/poster.jpg",
            thumbnailPath = "/cache/thumb.jpg",
            extractedFramePath = "/cache/frame.jpg"
        )
        assertEquals("/cache/poster.jpg", MediaGroupingEngine.resolveArtworkPath(allPresent))

        val thumbAndFrame = sampleItem(
            posterPath = null,
            thumbnailPath = "/cache/thumb.jpg",
            extractedFramePath = "/cache/frame.jpg"
        )
        assertEquals("/cache/thumb.jpg", MediaGroupingEngine.resolveArtworkPath(thumbAndFrame))

        val frameOnly = sampleItem(
            posterPath = "",
            thumbnailPath = null,
            extractedFramePath = "/cache/frame.jpg"
        )
        assertEquals("/cache/frame.jpg", MediaGroupingEngine.resolveArtworkPath(frameOnly))

        val nonePresent = sampleItem()
        assertNull(MediaGroupingEngine.resolveArtworkPath(nonePresent))
    }

    @Test
    fun pairPosters_matchesByNonZeroMediaAlbumIdInSameChat() {
        val video = sampleItem(messageId = 10L, chatId = 55L, mediaAlbumId = 99999L)
        val otherChatVideo = sampleItem(messageId = 11L, chatId = 56L, mediaAlbumId = 99999L)
        val photo = PosterPhoto(
            chatId = 55L,
            messageId = 9L,
            mediaAlbumId = 99999L,
            receivedAtEpochSec = 1_700_000_000,
            caption = "",
            fileId = 500,
            localPath = "/cache/album_poster.jpg"
        )

        val paired = PosterPairingEngine.pairPosters(listOf(video, otherChatVideo), listOf(photo))
        assertEquals("/cache/album_poster.jpg", paired[0].posterPath)
        assertNull(paired[1].posterPath)
    }

    @Test
    fun pairPosters_matchesByCaptionAndPropagatesAcrossSeriesEpisodes() {
        val ep1 = sampleItem(
            messageId = 20L,
            fileName = "Breaking.Bad.S01E01.1080p.mkv",
            receivedAtEpochSec = 1_700_001_000
        )
        val ep2 = sampleItem(
            messageId = 21L,
            fileName = "Breaking_Bad_S01E02_720p.mp4",
            receivedAtEpochSec = 1_700_005_000
        )
        val movie = sampleItem(
            messageId = 22L,
            fileName = "Dune.Part.Two.2024.2160p.WEB-DL.mkv",
            receivedAtEpochSec = 1_700_009_000
        )

        val seriesPhoto = PosterPhoto(
            chatId = 100L,
            messageId = 18L,
            mediaAlbumId = 0L,
            receivedAtEpochSec = 1_700_000_000, // > 60s before, must match via caption
            caption = "Breaking Bad",
            fileId = 601,
            localPath = "/cache/bb_poster.jpg"
        )
        val moviePhoto = PosterPhoto(
            chatId = 100L,
            messageId = 19L,
            mediaAlbumId = 0L,
            receivedAtEpochSec = 1_700_000_100, // > 60s before, must match via caption
            caption = "Dune Part Two 2024",
            fileId = 602,
            localPath = "/cache/dune_poster.jpg"
        )

        val paired = PosterPairingEngine.pairPosters(
            listOf(ep1, ep2, movie),
            listOf(seriesPhoto, moviePhoto)
        )
        assertEquals("/cache/bb_poster.jpg", paired[0].posterPath)
        assertEquals("/cache/bb_poster.jpg", paired[1].posterPath)
        assertEquals("/cache/dune_poster.jpg", paired[2].posterPath)

        val grouped = MediaGroupingEngine.groupMedia(paired)
        assertEquals("/cache/bb_poster.jpg", grouped.seriesFolders.first().posterPath)
    }

    @Test
    fun pairPosters_matchesWithin60SecondsAndIgnoresBeyond60Seconds() {
        val videoNear = sampleItem(
            messageId = 30L,
            fileName = "Interstellar.2014.1080p.mkv",
            receivedAtEpochSec = 1_700_000_100
        )
        val videoFar = sampleItem(
            messageId = 31L,
            fileName = "Tenet.2020.1080p.mkv",
            receivedAtEpochSec = 1_700_000_300
        )
        val photo = PosterPhoto(
            chatId = 100L,
            messageId = 29L,
            mediaAlbumId = 0L,
            receivedAtEpochSec = 1_700_000_065, // 35s before videoNear, 235s before videoFar
            caption = "",
            fileId = 700,
            localPath = "/cache/near_poster.jpg"
        )

        val paired = PosterPairingEngine.pairPosters(listOf(videoNear, videoFar), listOf(photo))
        assertEquals("/cache/near_poster.jpg", paired[0].posterPath)
        assertNull(paired[1].posterPath)
    }

    @Test
    fun pairPosters_neverSharesOneProximityPhotoAcrossDifferentMovies() {
        val movie1 = sampleItem(
            messageId = 40L,
            fileName = "Inception.2010.1080p.mkv",
            receivedAtEpochSec = 1_700_000_100
        )
        val movie2 = sampleItem(
            messageId = 41L,
            fileName = "Avatar.2009.1080p.mkv",
            receivedAtEpochSec = 1_700_000_110
        )
        val photo = PosterPhoto(
            chatId = 100L,
            messageId = 39L,
            mediaAlbumId = 0L,
            receivedAtEpochSec = 1_700_000_095,
            caption = "",
            fileId = 701,
            localPath = "/cache/inception_poster.jpg"
        )

        val paired = PosterPairingEngine.pairPosters(listOf(movie1, movie2), listOf(photo))
        assertEquals("/cache/inception_poster.jpg", paired[0].posterPath)
        assertNull("Unrelated second movie must not inherit first movie's poster", paired[1].posterPath)
    }

    @Test
    fun clearDuplicatedPosters_clearsSharedPosterAcrossUnrelatedTitles() {
        val movie1 = sampleItem(
            messageId = 50L,
            fileName = "Movie.One.2024.mkv",
            receivedAtEpochSec = 100
        ).copy(posterPath = "/cache/shared.jpg")
        val movie2 = sampleItem(
            messageId = 51L,
            fileName = "Movie.Two.2024.mkv",
            receivedAtEpochSec = 200
        ).copy(posterPath = "/cache/shared.jpg")
        val uniqueMovie = sampleItem(
            messageId = 52L,
            fileName = "Movie.Three.2024.mkv",
            receivedAtEpochSec = 300
        ).copy(posterPath = "/cache/unique.jpg")

        val (cleaned, changed) = CatalogCacheRepository.clearDuplicatedPosters(
            listOf(movie1, movie2, uniqueMovie)
        )
        assertTrue(changed)
        assertNull(cleaned[0].posterPath)
        assertNull(cleaned[1].posterPath)
        assertEquals("/cache/unique.jpg", cleaned[2].posterPath)
    }

    @Test
    fun pairPosters_rejectsYearMismatchAndLowTokenOverlap() {
        val movie2022 = sampleItem(
            messageId = 60L,
            fileName = "Avatar.The.Way.of.Water.2022.1080p.mkv",
            receivedAtEpochSec = 1_700_000_200
        )
        val photo2009 = PosterPhoto(
            chatId = 100L,
            messageId = 59L,
            mediaAlbumId = 0L,
            receivedAtEpochSec = 1_700_000_000,
            caption = "Avatar 2009",
            fileId = 710,
            localPath = "/cache/avatar_2009.jpg"
        )
        val paired = PosterPairingEngine.pairPosters(listOf(movie2022), listOf(photo2009))
        assertNull("Mismatched year/title must be rejected", paired[0].posterPath)
    }

    @Test
    fun clearDuplicatedPosters_clearsSharedThumbnailAcrossUnrelatedTitles() {
        val movie1 = sampleItem(
            messageId = 70L,
            fileName = "Alpha.2024.mkv",
            receivedAtEpochSec = 100
        ).copy(thumbnailPath = "/cache/shared_thumb.jpg")
        val movie2 = sampleItem(
            messageId = 71L,
            fileName = "Beta.2024.mkv",
            receivedAtEpochSec = 200
        ).copy(thumbnailPath = "/cache/shared_thumb.jpg")

        val (cleaned, changed) = CatalogCacheRepository.clearDuplicatedPosters(listOf(movie1, movie2))
        assertTrue(changed)
        assertNull(cleaned[0].thumbnailPath)
        assertNull(cleaned[1].thumbnailPath)
    }
}
