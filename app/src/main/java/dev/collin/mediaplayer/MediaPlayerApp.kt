package dev.collin.mediaplayer

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import dev.collin.mediaplayer.data.CredentialVault
import dev.collin.mediaplayer.data.UserLibraryStore
import dev.collin.mediaplayer.data.local.LocalLibraryRepository
import dev.collin.mediaplayer.data.network.NetworkBrowser
import dev.collin.mediaplayer.playback.PlayerConnection

class MediaPlayerApp : Application(), ImageLoaderFactory {
    lateinit var store: UserLibraryStore
        private set
    lateinit var credentials: CredentialVault
        private set
    lateinit var localLibrary: LocalLibraryRepository
        private set
    lateinit var networkBrowser: NetworkBrowser
        private set
    lateinit var playerConnection: PlayerConnection
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        store = UserLibraryStore(this)
        credentials = CredentialVault(this)
        localLibrary = LocalLibraryRepository(this)
        // SMB/jcifs setup resolves the local host and must not run on the main thread.
        // It is initialized lazily on a background thread the first time a share is used.
        networkBrowser = NetworkBrowser(store, credentials)
        playerConnection = PlayerConnection(this)
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components { add(VideoFrameDecoder.Factory()) }
            .crossfade(true)
            .build()

    companion object {
        lateinit var instance: MediaPlayerApp
            private set
    }
}
