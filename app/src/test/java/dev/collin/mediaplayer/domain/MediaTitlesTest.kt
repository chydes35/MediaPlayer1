package dev.collin.mediaplayer.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaTitlesTest {
    @Test
    fun prefersExistingTitle() {
        assertEquals(
            "Heroes",
            MediaTitles.resolve("Heroes", "ignored.mp3", "content://media/external/audio/media/1"),
        )
    }

    @Test
    fun fallsBackToFileNameWithoutExtension() {
        assertEquals("Night Drive", MediaTitles.fromFileName("Night Drive.flac"))
        assertEquals(
            "Night Drive",
            MediaTitles.resolve(null, "Night Drive.flac", "content://downloads/1"),
        )
    }

    @Test
    fun decodesUriFileName() {
        assertEquals(
            "Live Set",
            MediaTitles.resolve("  ", null, "https://nas.local/music/Live%20Set.mp3"),
        )
    }

    @Test
    fun usesUnknownWhenNothingIsAvailable() {
        assertEquals(MediaTitles.UNKNOWN, MediaTitles.resolve(null, null, null))
    }
}
