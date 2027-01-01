package dev.collin.mediaplayer.data.network

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import dev.collin.mediaplayer.MediaPlayerApp
import kotlinx.coroutines.runBlocking
import okhttp3.Credentials
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Routes playback URIs to the right transport:
 * - smb:// → [SmbDataSource]
 * - http(s):// → OkHttp, injecting Basic auth when the host matches a saved location
 * - content:// and file → platform [DefaultDataSource]
 */
@UnstableApi
class AppDataSourceFactory(context: Context) : DataSource.Factory {
    private val appContext = context.applicationContext

    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .addInterceptor { chain ->
            val request = chain.request()
            val url = request.url.toString()
            val authed = authorize(url)
            val next = if (authed != null && request.header("Authorization") == null) {
                request.newBuilder().header("Authorization", authed).build()
            } else {
                request
            }
            chain.proceed(next)
        }
        .build()

    private val defaultFactory = DefaultDataSource.Factory(
        appContext,
        OkHttpDataSource.Factory(okHttp).setUserAgent("CollinPlayer/1.0"),
    )
    private val smbFactory = SmbDataSource.Factory()

    override fun createDataSource(): DataSource = RoutingDataSource(
        defaultFactory.createDataSource(),
        smbFactory.createDataSource(),
    )

    private fun authorize(url: String): String? {
        val app = MediaPlayerApp.instance
        val locations = runBlocking { app.store.networkLocationsNow() }
        val match = app.networkBrowser.findLocationForHttp(url, locations) ?: return null
        if (match.username.isBlank()) return null
        return Credentials.basic(match.username, app.credentials.read(match.id))
    }

    private class RoutingDataSource(
        private val defaultSource: DataSource,
        private val smbSource: DataSource,
    ) : DataSource {
        private var active: DataSource? = null

        override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
            defaultSource.addTransferListener(transferListener)
            smbSource.addTransferListener(transferListener)
        }

        override fun open(dataSpec: androidx.media3.datasource.DataSpec): Long {
            active = if (dataSpec.uri.scheme.equals("smb", ignoreCase = true)) smbSource else defaultSource
            return active!!.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            active?.read(buffer, offset, length) ?: -1

        override fun getUri() = active?.uri

        override fun getResponseHeaders(): Map<String, List<String>> =
            active?.responseHeaders ?: emptyMap()

        override fun close() {
            try {
                active?.close()
            } finally {
                active = null
            }
        }
    }
}
