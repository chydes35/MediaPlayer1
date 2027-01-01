package dev.collin.mediaplayer.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class LrcParserTest {
    @Test
    fun parsesTimedLines() {
        val lrc = """
            [00:01.00]Hello
            [00:04.50]World
        """.trimIndent()
        val lines = LrcParser.parse(lrc)
        assertEquals(2, lines.size)
        assertEquals(1000L, lines[0].timeMs)
        assertEquals("Hello", lines[0].text)
        assertEquals("World", LrcParser.lineAt(lines, 5000)?.text)
    }
}
