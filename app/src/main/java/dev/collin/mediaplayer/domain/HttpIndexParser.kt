package dev.collin.mediaplayer.domain

/**
 * Parses simple Apache/nginx/IIS HTML directory listings and extracts file/folder links.
 */
object HttpIndexParser {
    private val hrefRegex = Regex(
        """<a\s+[^>]*href\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )

    fun parse(html: String, baseUrl: String): List<Pair<String, String>> {
        val base = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        val results = linkedMapOf<String, String>()
        hrefRegex.findAll(html).forEach { match ->
            val href = decode(match.groupValues[1].trim())
            if (href.isEmpty() || href.startsWith("?") || href.startsWith("#")) return@forEach
            if (href.startsWith("mailto:", ignoreCase = true)) return@forEach
            val label = stripTags(match.groupValues[2]).ifBlank { href.trimEnd('/').substringAfterLast('/') }
            if (isParentLink(href, label)) return@forEach
            val resolved = resolve(base, href) ?: return@forEach
            if (resolved == base || resolved.trimEnd('/') == base.trimEnd('/')) return@forEach
            results[resolved] = label.trim().trimEnd('/')
        }
        return results.map { it.key to it.value }
    }

    private fun isParentLink(href: String, label: String): Boolean {
        val cleaned = href.trim()
        return cleaned == "../" || cleaned == ".." || cleaned == "/" ||
            label.equals("Parent Directory", ignoreCase = true) ||
            label.equals("..", ignoreCase = true)
    }

    private fun resolve(base: String, href: String): String? {
        return try {
            when {
                href.startsWith("http://") || href.startsWith("https://") -> href
                href.startsWith("/") -> {
                    val origin = originOf(base) ?: return null
                    origin + href
                }
                else -> base + href.removePrefix("./")
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun originOf(url: String): String? {
        val schemeSplit = url.split("://", limit = 2)
        if (schemeSplit.size != 2) return null
        val host = schemeSplit[1].substringBefore('/')
        return schemeSplit[0] + "://" + host
    }

    private fun stripTags(value: String): String =
        value.replace(Regex("<[^>]+>"), "").replace("&amp;", "&").trim()

    private fun decode(value: String): String =
        value.replace("&amp;", "&")
            .replace("%20", " ")
            .let {
                try {
                    java.net.URLDecoder.decode(it, Charsets.UTF_8.name())
                } catch (_: Exception) {
                    it
                }
            }
}
