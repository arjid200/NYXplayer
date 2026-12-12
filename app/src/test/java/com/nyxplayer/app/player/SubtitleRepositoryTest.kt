package com.nyxplayer.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleRepositoryTest {

    @Test
    fun parseAndSortOpenSubtitles_prioritizesEnglishAndRegionalLanguages() {
        val json = """
            {
              "subtitles": [
                {"id": "1", "lang": "spa", "url": "https://example.com/es.srt"},
                {"id": "2", "lang": "mal", "url": "https://example.com/ml.srt"},
                {"id": "3", "lang": "hin", "url": "https://example.com/hi.srt"},
                {"id": "4", "lang": "eng", "url": "https://example.com/en.srt"},
                {"id": "5", "lang": "tam", "url": "https://example.com/ta.srt"}
              ]
            }
        """.trimIndent()

        val sorted = SubtitleRepository.parseAndSortOpenSubtitles(json)
        assertEquals(listOf("eng", "mal", "hin", "tam", "spa"), sorted.map { it.langCode })
        assertEquals("English", sorted.first().langLabel)
        assertEquals("Malayalam", sorted[1].langLabel)
    }

    @Test
    fun shiftSubtitleTimestamps_shiftsForwardAndClampsNegativeAtZero() {
        val srt = """
            1
            00:00:01,500 --> 00:00:04,000
            First line

            2
            00:01:00,000 --> 00:01:02,200
            Second line
        """.trimIndent()

        val forward = SubtitleRepository.shiftSubtitleTimestamps(srt, offsetMs = 1200L)
        assertTrue(forward.contains("00:00:02,700 --> 00:00:05,200"))
        assertTrue(forward.contains("00:01:01,200 --> 00:01:03,400"))

        val backward = SubtitleRepository.shiftSubtitleTimestamps(srt, offsetMs = -2000L)
        assertTrue(backward.contains("00:00:00,000 --> 00:00:02,000"))
        assertTrue(backward.contains("00:00:58,000 --> 00:01:00,200"))
    }
}
