package dev.collin.mediaplayer.data.network

import android.os.Looper
import android.util.Log
import dev.collin.mediaplayer.domain.model.NetworkLocation
import jcifs.CIFSContext
import jcifs.config.PropertyConfiguration
import jcifs.context.BaseContext
import jcifs.smb.NtlmPasswordAuthenticator
import jcifs.smb.SmbFile
import java.io.IOException
import java.util.Properties
import java.util.concurrent.Executors

/**
 * Shared jcifs-ng setup for browsing and streaming SMB/CIFS shares.
 *
 * jcifs `BaseContext` calls `InetAddress.getLocalHost()` while building its name-service cache.
 * That is a network operation and crashes with [android.os.NetworkOnMainThreadException] if it
 * runs from [android.app.Application.onCreate]. Initialization is therefore lazy, happens only
 * on a background thread, and never throws out of app startup.
 *
 * Credentials are kept in [CIFSContext], never baked into playback URIs that the UI displays.
 * Playback URIs look like `smb://<locationId>/<share>/<path>` and [SmbMediaUris] resolves them.
 */
object SmbClient {
    private const val TAG = "SmbClient"

    private val initExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "smb-init").apply { isDaemon = true }
    }

    @Volatile
    private var baseContext: CIFSContext? = null

    @Volatile
    private var initFailure: String? = null

    /**
     * Prepare jcifs off the caller thread. Safe to call from the main thread: the work is
     * posted to [initExecutor] and this method returns immediately without touching the network.
     */
    fun initializeAsync() {
        if (baseContext != null) return
        initExecutor.execute {
            try {
                initializeBlocking()
            } catch (e: Exception) {
                Log.e(TAG, "Background SMB initialization failed", e)
            }
        }
    }

    /**
     * Block until jcifs is ready. Must be called from a background thread.
     * A failed init is reported as [IOException] so browsing can show an error instead of crashing.
     */
    @Synchronized
    fun initializeBlocking() {
        if (baseContext != null) return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            throw IOException("SMB initialization cannot run on the main thread")
        }
        try {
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
            // BaseContext performs local-host / DNS setup. Keep this off the main thread.
            baseContext = BaseContext(PropertyConfiguration(props))
            initFailure = null
            try {
                jcifs.Config.registerSmbURLHandler()
            } catch (e: Throwable) {
                Log.w(TAG, "SMB URL handler registration failed", e)
            }
        } catch (e: Throwable) {
            initFailure = e.message ?: e.javaClass.simpleName
            Log.e(TAG, "SMB client failed to initialize", e)
            throw IOException("SMB client failed to initialize: $initFailure", e)
        }
    }

    fun contextFor(location: NetworkLocation, password: String): CIFSContext {
        ensureReady()
        val base = baseContext ?: throw IOException(initFailure ?: "SMB client is not initialized")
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

    private fun ensureReady() {
        if (baseContext != null) return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            initializeAsync()
            throw IOException("SMB is still starting. Try again in a moment.")
        }
        initializeBlocking()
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
