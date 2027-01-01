package dev.collin.mediaplayer.domain

import dev.collin.mediaplayer.domain.model.LyricLine

/** Minimal .lrc parser for sidecar lyrics next to local audio files. */
object LrcParser {
    private val timeTag = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun parse(content: String): List<LyricLine> {
        val lines = mutableListOf<LyricLine>()
        content.lineSequence().forEach { raw ->
            val tags = timeTag.findAll(raw).toList()
            if (tags.isEmpty()) return@forEach
            val text = raw.replace(timeTag, "").trim()
            tags.forEach { tag ->
                val min = tag.groupValues[1].toLong()
                val sec = tag.groupValues[2].toLong()
                val frac = tag.groupValues[3]
                val fracMs = when (frac.length) {
                    0 -> 0L
                    1 -> frac.toLong() * 100
                    2 -> frac.toLong() * 10
                    else -> frac.take(3).toLong()
                }
                lines += LyricLine(min * 60_000 + sec * 1_000 + fracMs, text)
            }
        }
        return lines.sortedBy { it.timeMs }
    }

    fun lineAt(lines: List<LyricLine>, positionMs: Long): LyricLine? =
        lines.lastOrNull { it.timeMs <= positionMs }
}
