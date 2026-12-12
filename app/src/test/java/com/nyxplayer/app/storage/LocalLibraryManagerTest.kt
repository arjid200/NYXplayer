package com.nyxplayer.app.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalLibraryManagerTest {

    @Test
    fun normalizeNameForMatch_stripsExtensionAndDuplicateSuffixes() {
        assertEquals(
            "inception.2010.1080p",
            LocalLibraryManager.normalizeNameForMatch("Inception.2010.1080p.mkv")
        )
        assertEquals(
            "inception.2010.1080p",
            LocalLibraryManager.normalizeNameForMatch("Inception.2010.1080p (1).mkv")
        )
        assertEquals(
            "inception.2010.1080p",
            LocalLibraryManager.normalizeNameForMatch("Inception.2010.1080p_copy.mkv")
        )
    }

    @Test
    fun matchesLocalFile_requiresBothNormalizedNameAndExactSize() {
        assertTrue(
            LocalLibraryManager.matchesLocalFile(
                localName = "Blade.Runner.2049 (1).mkv",
                localSize = 1_450_000_000L,
                itemName = "Blade.Runner.2049.mkv",
                itemSize = 1_450_000_000L
            )
        )

        // Different byte size must NOT trigger false duplicate
        assertFalse(
            LocalLibraryManager.matchesLocalFile(
                localName = "Blade.Runner.2049.mkv",
                localSize = 900_000_000L,
                itemName = "Blade.Runner.2049.mkv",
                itemSize = 1_450_000_000L
            )
        )
    }

    @Test
    fun buildDuplicateFileName_avoidsCollisions() {
        assertEquals(
            "Movie (1).mkv",
            LocalLibraryManager.buildDuplicateFileName("Movie.mkv", emptySet())
        )
        assertEquals(
            "Movie (2).mkv",
            LocalLibraryManager.buildDuplicateFileName(
                "Movie.mkv",
                setOf("Movie.mkv", "Movie (1).mkv")
            )
        )
    }

    @Test
    fun preserveExtension_keepsOriginalExtensionWhenOmitted() {
        assertEquals(
            "My Favorite Film.mkv",
            LocalLibraryManager.preserveExtension("Inception.2010.mkv", "My Favorite Film")
        )
        assertEquals(
            "Renamed.mp4",
            LocalLibraryManager.preserveExtension("Inception.2010.mkv", "Renamed.mp4")
        )
    }
}
