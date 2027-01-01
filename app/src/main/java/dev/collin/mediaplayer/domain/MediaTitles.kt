package dev.collin.mediaplayer.domain

import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * Fallback titles for the media notification and lock screen.
 *
 * Android replaces a blank media title with "Collin Player is running". A file name is enough
 * to keep the current item visible when tags are missing.
 */
object MediaTitles {
    const val UNKNOWN = "Unknown track"

    fun usable(value: CharSequence?): String? =
        value?.toString()?.trim()?.takeIf { it.isNotEmpty() }

    fun fromFileName(name: String?): String? {
        val raw = usable(name) ?: return null
        val decoded = decode(raw.substringAfterLast('/').substringAfterLast('\\'))
        val base = decoded.substringBeforeLast('.', missingDelimiterValue = decoded).trim()
        return usable(base) ?: usable(decoded)
    }

    fun fromUri(uri: String?): String? {
        val raw = usable(uri) ?: return null
        val withoutQuery = raw.substringBefore('?').substringBefore('#')
        return fromFileName(withoutQuery)
    }

    fun resolve(existingTitle: CharSequence?, fileName: String?, uri: String?): String =
        usable(existingTitle) ?: fromFileName(fileName) ?: fromUri(uri) ?: UNKNOWN

    private fun decode(value: String): String =
        try {
            URLDecoder.decode(value, StandardCharsets.UTF_8.name())
        } catch (_: IllegalArgumentException) {
            value
        }
}
