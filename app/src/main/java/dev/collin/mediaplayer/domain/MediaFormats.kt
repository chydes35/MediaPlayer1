package dev.collin.mediaplayer.domain

object MediaFormats {
    private val audioExt = setOf(
        "mp3", "flac", "aac", "m4a", "ogg", "opus", "wav", "wma", "aiff", "alac", "amr", "mid", "midi",
    )
    private val videoExt = setOf(
        "mp4", "mkv", "webm", "avi", "mov", "m4v", "3gp", "ts", "mts", "m2ts", "wmv", "flv",
    )
    private val subtitleExt = setOf("srt", "vtt", "ass", "ssa", "ttml")

    fun extension(name: String): String =
        name.substringAfterLast('.', missingDelimiterValue = "").lowercase()

    fun isAudio(name: String, mime: String? = null): Boolean {
        if (mime?.startsWith("audio/") == true) return true
        return extension(name) in audioExt
    }

    fun isVideo(name: String, mime: String? = null): Boolean {
        if (mime?.startsWith("video/") == true) return true
        return extension(name) in videoExt
    }

    fun isMedia(name: String, mime: String? = null): Boolean =
        isAudio(name, mime) || isVideo(name, mime)

    fun isSubtitle(name: String): Boolean = extension(name) in subtitleExt

    fun isLyrics(name: String): Boolean = extension(name) == "lrc"

    fun mimeForSubtitle(name: String): String = when (extension(name)) {
        "srt" -> "application/x-subrip"
        "vtt" -> "text/vtt"
        "ass", "ssa" -> "text/x-ssa"
        "ttml" -> "application/ttml+xml"
        else -> "application/x-subrip"
    }
}
