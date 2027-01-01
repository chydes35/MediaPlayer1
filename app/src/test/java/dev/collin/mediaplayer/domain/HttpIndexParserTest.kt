package dev.collin.mediaplayer.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpIndexParserTest {
    @Test
    fun parsesApacheStyleListing() {
        val html = """
            <html><body>
            <a href="../">Parent Directory</a>
            <a href="Album/">Album/</a>
            <a href="song.mp3">song.mp3</a>
            </body></html>
        """.trimIndent()
        val parsed = HttpIndexParser.parse(html, "http://nas.local/music/")
        assertEquals(2, parsed.size)
        assertTrue(parsed.any { it.first.endsWith("Album/") && it.second == "Album" })
        assertTrue(parsed.any { it.first.endsWith("song.mp3") })
    }
}
