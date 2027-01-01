package dev.collin.mediaplayer.domain

object SidecarNames {
    fun subtitleCandidates(mediaFileName: String): List<String> {
        val base = mediaFileName.substringBeforeLast('.', mediaFileName)
        return listOf("srt", "vtt", "ass", "ssa").flatMap { ext ->
            listOf("$base.$ext", "$base.en.$ext", "$base.eng.$ext")
        }
    }

    fun lyricsCandidates(mediaFileName: String): List<String> {
        val base = mediaFileName.substringBeforeLast('.', mediaFileName)
        return listOf("$base.lrc")
    }
}
