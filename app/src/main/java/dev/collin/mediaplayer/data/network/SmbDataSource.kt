package dev.collin.mediaplayer.data.network

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import dev.collin.mediaplayer.MediaPlayerApp
import dev.collin.mediaplayer.domain.model.NetworkProtocol
import jcifs.smb.SmbRandomAccessFile
import kotlinx.coroutines.runBlocking
import java.io.IOException

/**
 * Random-access Media3 [DataSource] for `smb://` playback URIs.
 *
 * ExoPlayer seeks by reopening at a byte offset; [SmbRandomAccessFile] supports that without
 * downloading the file from the start. Credentials come from the saved location, not the URI.
 */
@UnstableApi
class SmbDataSource : BaseDataSource(/* isNetwork= */ true) {
    private var raf: SmbRandomAccessFile? = null
    private var uri: Uri? = null
    private var bytesRemaining: Long = 0

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        try {
            val locationId = SmbMediaUris.locationId(dataSpec.uri.toString())
                ?: throw IOException("SMB URI is missing a saved location id")
            val app = MediaPlayerApp.instance
            val location = runBlocking {
                app.store.networkLocationsNow().firstOrNull { it.id == locationId }
            } ?: throw IOException("Saved SMB location was removed")
            if (location.protocol != NetworkProtocol.SMB) {
                throw IOException("Location ${location.name} is not an SMB share")
            }
            val password = app.credentials.read(location.id)
            val sharePath = SmbMediaUris.sharePath(dataSpec.uri.toString())
            SmbClient.initializeBlocking()
            val smbUrl = SmbClient.smbUrl(location, sharePath).trimEnd('/')
            val file = jcifs.smb.SmbFile(smbUrl, SmbClient.contextFor(location, password))
            val randomAccess = SmbRandomAccessFile(file, "r")
            raf = randomAccess
            val length = randomAccess.length()
            if (dataSpec.position > length) {
                throw IOException("Seek position is past the end of the SMB file")
            }
            randomAccess.seek(dataSpec.position)
            bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                dataSpec.length
            } else {
                length - dataSpec.position
            }
            transferStarted(dataSpec)
            return bytesRemaining
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("Unable to open SMB file: ${e.message}", e)
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val toRead = minOf(length.toLong(), bytesRemaining).toInt()
        val read = try {
            raf?.read(buffer, offset, toRead) ?: throw IOException("SMB file is not open")
        } catch (e: Exception) {
            throw IOException("SMB read failed: ${e.message}", e)
        }
        if (read == -1) return C.RESULT_END_OF_INPUT
        bytesRemaining -= read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        try {
            raf?.close()
        } catch (_: Exception) {
        } finally {
            raf = null
            transferEnded()
        }
    }

    class Factory : DataSource.Factory {
        override fun createDataSource(): DataSource = SmbDataSource()
    }
}
