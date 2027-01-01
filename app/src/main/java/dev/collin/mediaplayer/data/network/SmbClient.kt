package dev.collin.mediaplayer.data.network

import android.util.Log
import dev.collin.mediaplayer.domain.model.NetworkLocation
import jcifs.CIFSContext
import jcifs.config.PropertyConfiguration
import jcifs.context.BaseContext
import jcifs.smb.NtlmPasswordAuthenticator
import jcifs.smb.SmbFile
import java.util.Properties

/**
 * Shared jcifs-ng setup for browsing and streaming SMB/CIFS shares.
 *
 * Credentials are kept in [CIFSContext], never baked into playback URIs that the UI displays.
 * Playback URIs look like `smb://<locationId>/<share>/<path>` and [SmbMediaUris] resolves them.
 */
object SmbClient {
    private const val TAG = "SmbClient"

    @Volatile
    private var baseContext: CIFSContext? = null

    @Synchronized
    fun initialize() {
        if (baseContext != null) return
        try {
            java.security.Security.removeProvider("BC")
        } catch (_: Exception) {
        }
        try {
            java.security.Security.insertProviderAt(
                org.bouncycastle.jce.provider.BouncyCastleProvider(),
                1,
            )
        } catch (e: Exception) {
            Log.w(TAG, "BouncyCastle provider not installed", e)
        }
        val props = Properties().apply {
            setProperty("jcifs.smb.client.minVersion", "SMB202")
            setProperty("jcifs.smb.client.maxVersion", "SMB311")
            setProperty("jcifs.smb.client.responseTimeout", "15000")
            setProperty("jcifs.smb.client.soTimeout", "20000")
            setProperty("jcifs.smb.client.connTimeout", "10000")
            setProperty("jcifs.resolveOrder", "DNS")
            setProperty("jcifs.smb.client.ipcSigningEnforced", "false")
        }
        baseContext = BaseContext(PropertyConfiguration(props))
        try {
            jcifs.Config.registerSmbURLHandler()
        } catch (_: Throwable) {
        }
    }

    fun contextFor(location: NetworkLocation, password: String): CIFSContext {
        initialize()
        val base = baseContext ?: error("SMB client is not initialized")
        return if (location.username.isBlank()) {
            base.withGuestCrendentials()
        } else {
            base.withCredentials(
                NtlmPasswordAuthenticator(null, location.username, password),
            )
        }
    }

    fun smbUrl(location: NetworkLocation, path: String): String {
        val port = location.port?.let { ":$it" }.orEmpty()
        val cleaned = path.trim('/').let { if (it.isEmpty()) "" else "$it/" }
        val root = location.basePath.trim('/')
        val combined = listOf(root, path.trim('/')).filter { it.isNotEmpty() }.joinToString("/")
        val suffix = if (combined.isEmpty()) "" else "$combined/"
        return "smb://${location.host}$port/$suffix"
    }

    fun open(location: NetworkLocation, password: String, path: String): SmbFile {
        val url = smbUrl(location, path).let { if (path.endsWith("/") || path.isEmpty()) it else it.trimEnd('/') }
        return SmbFile(url, contextFor(location, password))
    }
}

/** Maps opaque playback URIs to a saved network location. */
object SmbMediaUris {
    const val SCHEME = "smb"

    fun playbackUri(locationId: String, sharePath: String): String {
        val path = sharePath.trim('/')
        return "smb://$locationId/$path"
    }

    fun locationId(uri: String): String? {
        if (!uri.startsWith("smb://")) return null
        return uri.removePrefix("smb://").substringBefore('/').ifBlank { null }
    }

    fun sharePath(uri: String): String {
        return uri.removePrefix("smb://").substringAfter('/', missingDelimiterValue = "")
    }
}
