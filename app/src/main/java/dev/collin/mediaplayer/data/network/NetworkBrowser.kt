package dev.collin.mediaplayer.data.network

import dev.collin.mediaplayer.data.CredentialVault
import dev.collin.mediaplayer.data.UserLibraryStore
import dev.collin.mediaplayer.domain.HttpIndexParser
import dev.collin.mediaplayer.domain.MediaFormats
import dev.collin.mediaplayer.domain.model.NetworkLocation
import dev.collin.mediaplayer.domain.model.NetworkProtocol
import dev.collin.mediaplayer.domain.model.RemoteEntry
import jcifs.smb.SmbException
import jcifs.smb.SmbFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

class NetworkException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Browses saved home-server locations over SMB, WebDAV, or HTTP directory listings.
 * Failures are translated into short, actionable messages for the UI.
 */
class NetworkBrowser(
    private val store: UserLibraryStore,
    private val credentials: CredentialVault,
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun list(location: NetworkLocation, path: String): List<RemoteEntry> = withContext(Dispatchers.IO) {
        val password = credentials.read(location.id)
        try {
            when (location.protocol) {
                NetworkProtocol.SMB -> listSmb(location, password, path)
                NetworkProtocol.WEBDAV -> listWebDav(location, password, path)
                NetworkProtocol.HTTP -> listHttp(location, password, path)
            }
        } catch (e: NetworkException) {
            throw e
        } catch (e: Exception) {
            throw NetworkException(describe(location, e), e)
        }
    }

    suspend fun test(location: NetworkLocation, password: String): String = withContext(Dispatchers.IO) {
        try {
            when (location.protocol) {
                NetworkProtocol.SMB -> {
                    val entries = listSmb(location, password, "")
                    "Connected. ${entries.size} item(s) at the share root."
                }
                NetworkProtocol.WEBDAV -> {
                    val entries = listWebDav(location, password, "")
                    "Connected. ${entries.size} item(s) in the WebDAV folder."
                }
                NetworkProtocol.HTTP -> {
                    val entries = listHttp(location, password, "")
                    "Connected. ${entries.size} item(s) in the listing."
                }
            }
        } catch (e: Exception) {
            throw NetworkException(describe(location, e), e)
        }
    }

    fun playbackUri(location: NetworkLocation, remoteUri: String): String = when (location.protocol) {
        NetworkProtocol.SMB -> remoteUri
        NetworkProtocol.WEBDAV, NetworkProtocol.HTTP -> remoteUri
    }

    private fun listSmb(location: NetworkLocation, password: String, path: String): List<RemoteEntry> {
        SmbClient.initializeBlocking()
        val folder = SmbClient.open(location, password, path.ifBlank { location.basePath })
        val files = try {
            folder.listFiles() ?: emptyArray()
        } catch (e: SmbException) {
            throw NetworkException(describe(location, e), e)
        }
        return files
            .filter { !it.name.startsWith(".") }
            .sortedWith(compareByDescending<SmbFile> { it.isDirectory }.thenBy { it.name.lowercase() })
            .map { file ->
                val name = file.name.trimEnd('/')
                val childPath = listOf(path.trim('/'), name).filter { it.isNotEmpty() }.joinToString("/")
                val playPath = if (location.basePath.isBlank()) childPath else {
                    listOf(location.basePath.trim('/'), childPath).filter { it.isNotEmpty() }.joinToString("/")
                }
                RemoteEntry(
                    name = name,
                    uri = if (file.isDirectory) childPath else SmbMediaUris.playbackUri(location.id, playPath),
                    isDirectory = file.isDirectory,
                    sizeBytes = if (file.isDirectory) 0L else file.length(),
                )
            }
    }

    private fun listWebDav(location: NetworkLocation, password: String, path: String): List<RemoteEntry> {
        val url = httpUrl(location, path, directory = true)
        val body = """
            <?xml version="1.0" encoding="utf-8" ?>
            <d:propfind xmlns:d="DAV:">
              <d:prop>
                <d:displayname/>
                <d:resourcetype/>
                <d:getcontentlength/>
                <d:getcontenttype/>
              </d:prop>
            </d:propfind>
        """.trimIndent()
        val request = Request.Builder()
            .url(url)
            .method("PROPFIND", body.toRequestBody("application/xml".toMediaType()))
            .header("Depth", "1")
            .applyAuth(location, password)
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful && response.code != 207) {
                throw NetworkException(httpError(location, response.code))
            }
            val xml = response.body?.string().orEmpty()
            return parseWebDav(xml, url, path)
        }
    }

    private fun listHttp(location: NetworkLocation, password: String, path: String): List<RemoteEntry> {
        val url = httpUrl(location, path, directory = true)
        val request = Request.Builder().url(url).get().applyAuth(location, password).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw NetworkException(httpError(location, response.code))
            }
            val contentType = response.header("Content-Type").orEmpty()
            val payload = response.body?.string().orEmpty()
            if (!contentType.contains("html", ignoreCase = true) && !payload.contains("<a", ignoreCase = true)) {
                // Direct file URL pasted as a location root.
                val name = url.trimEnd('/').substringAfterLast('/')
                return listOf(RemoteEntry(name, url, isDirectory = false))
            }
            return HttpIndexParser.parse(payload, url).map { (href, label) ->
                val directory = href.endsWith("/")
                val childPath = relativePath(location, href)
                RemoteEntry(
                    name = label.ifBlank { href.trimEnd('/').substringAfterLast('/') },
                    uri = if (directory) childPath else href,
                    isDirectory = directory,
                )
            }.filter { it.isDirectory || MediaFormats.isMedia(it.name) || MediaFormats.isSubtitle(it.name) || it.name.contains('.') }
        }
    }

    fun httpUrl(location: NetworkLocation, path: String, directory: Boolean): String {
        if (location.host.startsWith("http://") || location.host.startsWith("https://")) {
            val base = location.host.trimEnd('/')
            val extra = listOf(location.basePath.trim('/'), path.trim('/')).filter { it.isNotEmpty() }.joinToString("/")
            val joined = if (extra.isEmpty()) base else "$base/$extra"
            return if (directory && !joined.endsWith("/")) "$joined/" else joined
        }
        val scheme = if (location.useHttps || location.protocol == NetworkProtocol.WEBDAV && location.useHttps) "https" else {
            if (location.useHttps) "https" else "http"
        }
        val port = location.port?.let { ":$it" }.orEmpty()
        val extra = listOf(location.basePath.trim('/'), path.trim('/')).filter { it.isNotEmpty() }.joinToString("/")
        val joined = buildString {
            append(scheme)
            append("://")
            append(location.host)
            append(port)
            append("/")
            if (extra.isNotEmpty()) {
                append(extra)
                if (directory) append("/")
            }
        }
        return joined
    }

    fun findLocationForHttp(url: String, locations: List<NetworkLocation>): NetworkLocation? {
        return locations.firstOrNull { location ->
            location.protocol != NetworkProtocol.SMB && url.startsWith(httpUrl(location, "", directory = false).trimEnd('/'))
        }
    }

    private fun parseWebDav(xml: String, requestUrl: String, currentPath: String): List<RemoteEntry> {
        val responses = Regex(
            "<(?:[A-Za-z0-9]+:)?response[\\s\\S]*?</(?:[A-Za-z0-9]+:)?response>",
            RegexOption.IGNORE_CASE,
        ).findAll(xml)
        val entries = mutableListOf<RemoteEntry>()
        val requestPath = java.net.URI(requestUrl).path.trimEnd('/')
        responses.forEach { match ->
            val block = match.value
            val href = Regex("<(?:[A-Za-z0-9]+:)?href>([^<]+)</", RegexOption.IGNORE_CASE)
                .find(block)?.groupValues?.get(1)?.let { java.net.URLDecoder.decode(it, "UTF-8") }
                ?: return@forEach
            val hrefPath = if (href.startsWith("http")) java.net.URI(href).path else href
            if (hrefPath.trimEnd('/') == requestPath) return@forEach
            val isDir = block.contains(":collection", ignoreCase = true) ||
                block.contains("<collection", ignoreCase = true) ||
                href.endsWith("/")
            val name = hrefPath.trimEnd('/').substringAfterLast('/')
            if (name.isBlank()) return@forEach
            val size = Regex("<(?:[A-Za-z0-9]+:)?getcontentlength>([^<]+)</", RegexOption.IGNORE_CASE)
                .find(block)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val mime = Regex("<(?:[A-Za-z0-9]+:)?getcontenttype>([^<]+)</", RegexOption.IGNORE_CASE)
                .find(block)?.groupValues?.get(1)
            val absolute = if (href.startsWith("http")) href else originOf(requestUrl) + href
            val childPath = listOf(currentPath.trim('/'), name).filter { it.isNotEmpty() }.joinToString("/")
            entries += RemoteEntry(
                name = name,
                uri = if (isDir) childPath else absolute,
                isDirectory = isDir,
                sizeBytes = size,
                mimeType = mime,
            )
        }
        return entries.sortedWith(compareByDescending<RemoteEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    private fun originOf(url: String): String {
        val uri = java.net.URI(url)
        val port = if (uri.port > 0) ":${uri.port}" else ""
        return "${uri.scheme}://${uri.host}$port"
    }

    private fun relativePath(location: NetworkLocation, href: String): String {
        val base = httpUrl(location, "", directory = true)
        val trimmed = href.removePrefix(base).trim('/')
        return trimmed
    }

    private fun Request.Builder.applyAuth(location: NetworkLocation, password: String): Request.Builder {
        if (location.username.isNotBlank()) {
            header("Authorization", Credentials.basic(location.username, password))
        }
        return this
    }

    private fun httpError(location: NetworkLocation, code: Int): String = when (code) {
        401, 403 -> "Authentication failed for ${location.name}. Check the username and password."
        404 -> "The folder was not found on ${location.host}."
        else -> "Server ${location.host} returned HTTP $code."
    }

    private fun describe(location: NetworkLocation, error: Throwable): String {
        val root = generateSequence(error) { it.cause }.last()
        return when (root) {
            is UnknownHostException -> "Can't resolve ${location.host}. Check the hostname or IP."
            is ConnectException -> "Can't reach ${location.host}. Is the server on and the phone on the same network?"
            is SocketTimeoutException -> "Timed out connecting to ${location.host}."
            is SmbException -> "SMB error on ${location.name}: ${root.message ?: "connection failed"}."
            else -> root.message ?: "Could not browse ${location.name}."
        }
    }
}
