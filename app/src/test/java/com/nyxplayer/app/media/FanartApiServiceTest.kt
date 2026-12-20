package com.nyxplayer.app.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FanartApiServiceTest {

    @Test
    fun `cleanQueryTitle strips Ds4k Sdr Malayalam Hq and channel tags`() {
        assertEquals(
            "Dune Part Two",
            TmdbTitleMatcher.cleanQueryTitle("Dune Part Two Ds4k Sdr")
        )
        assertEquals(
            "Marco",
            TmdbTitleMatcher.cleanQueryTitle("Marco Malayalam Hq")
        )
        assertEquals(
            "Interstellar",
            TmdbTitleMatcher.cleanQueryTitle("@MoviesChannel [Dual Audio] Interstellar 2014 2160p WEB-DL DDP5.1 HEVC.mkv")
        )
    }

    @Test
    fun `isStrictMatch cleans release tags and accepts 60 percent overlap or substring`() {
        assertTrue(TmdbTitleMatcher.isStrictMatch("Dune Part Two Ds4k Sdr", null, "Dune: Part Two", "2024-02-27"))
        assertTrue(TmdbTitleMatcher.isStrictMatch("Marco Malayalam Hq", null, "Marco", "2024-12-20"))
        assertTrue(TmdbTitleMatcher.isStrictMatch("[TG] Interstellar 2014 Dual Audio 2160p BluRay", 2014, "Interstellar", "2014-11-05"))
        assertFalse(TmdbTitleMatcher.isStrictMatch("Dune", 2021, "Dune", "1984-12-14"))
        assertFalse(TmdbTitleMatcher.isStrictMatch("Spider Man", 2002, "Batman Begins", "2005-06-15"))
    }

    @Test
    fun `pickBestFanartImage prefers English and highest likes`() {
        val entries = listOf(
            FanartApiService.FanartImageEntry(url = "https://example.com/fr.png", lang = "fr", likes = 50),
            FanartApiService.FanartImageEntry(url = "https://example.com/en_low.png", lang = "en", likes = 2),
            FanartApiService.FanartImageEntry(url = "https://example.com/en_high.png", lang = "en", likes = 19)
        )
        assertEquals(
            "https://example.com/en_high.png",
            FanartApiService.pickBestFanartImage(entries)
        )
    }
}
