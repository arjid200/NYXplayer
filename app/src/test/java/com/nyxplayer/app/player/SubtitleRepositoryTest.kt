package com.nyxplayer.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleRepositoryTest {

    @Test
    fun parseAndSortOpenSubtitles_returnsEnglishOnly() {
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
        assertEquals(listOf("eng"), sorted.map { it.langCode })
        assertEquals("English", sorted.first().langLabel)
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

    @Test
    fun parseCues_parsesAssDialogueAndFlexibleVttTimestamps() {
        val ass = """
            [Script Info]
            Title: Test

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.25,0:00:04.50,Default,,0,0,0,,{\i1}Hello{\i0}\NWorld
        """.trimIndent()

        val assCues = SubtitleRepository.parseCues(ass)
        assertEquals(1, assCues.size)
        assertEquals(1_250L, assCues[0].startMs)
        assertEquals(4_500L, assCues[0].endMs)
        assertEquals("Hello\nWorld", assCues[0].text)

        val vtt = """
            WEBVTT

            0:05.5 --> 01:02.45
            Short timestamp line
        """.trimIndent()

        val vttCues = SubtitleRepository.parseCues(vtt)
        assertEquals(1, vttCues.size)
        assertEquals(5_500L, vttCues[0].startMs)
        assertEquals(62_450L, vttCues[0].endMs)
        assertEquals("Short timestamp line", vttCues[0].text)
    }
}
