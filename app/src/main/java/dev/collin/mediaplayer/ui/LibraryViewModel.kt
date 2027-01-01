package dev.collin.mediaplayer.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.collin.mediaplayer.MediaPlayerApp
import dev.collin.mediaplayer.domain.model.FolderEntry
import dev.collin.mediaplayer.domain.model.LibraryItem
import dev.collin.mediaplayer.domain.model.MediaKind
import dev.collin.mediaplayer.domain.model.NetworkLocation
import dev.collin.mediaplayer.domain.model.Playlist
import dev.collin.mediaplayer.domain.model.RemoteEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MediaPlayerApp

    private val _items = MutableStateFlow<List<LibraryItem>>(emptyList())
    val items: StateFlow<List<LibraryItem>> = _items.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    // WhileSubscribed avoids reading DataStore during ViewModel construction on the main thread.
    val favorites = app.store.favorites.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    val playlists = app.store.playlists.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val recents = app.store.recents.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val locations = app.store.networkLocations.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val safTrees = app.store.safTrees.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val amoled = app.store.amoled.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _remoteEntries = MutableStateFlow<List<RemoteEntry>>(emptyList())
    val remoteEntries: StateFlow<List<RemoteEntry>> = _remoteEntries.asStateFlow()

    private val _remotePath = MutableStateFlow("")
    val remotePath: StateFlow<String> = _remotePath.asStateFlow()

    private val _activeLocation = MutableStateFlow<NetworkLocation?>(null)
    val activeLocation: StateFlow<NetworkLocation?> = _activeLocation.asStateFlow()

    private val _safEntries = MutableStateFlow<List<FolderEntry>>(emptyList())
    val safEntries: StateFlow<List<FolderEntry>> = _safEntries.asStateFlow()

    fun refreshLocal() {
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            try {
                val mediaStore = app.localLibrary.loadMediaStore()
                val safItems = safTrees.value.flatMap { uri ->
                    runCatching { app.localLibrary.loadSafTree(Uri.parse(uri)) }.getOrDefault(emptyList())
                }
                _items.value = (mediaStore + safItems).distinctBy { it.id }
            } catch (e: SecurityException) {
                _error.value = "Storage permission is required to scan the media library."
            } catch (e: Exception) {
                _error.value = e.message ?: "Could not scan the library."
            } finally {
                _loading.value = false
            }
        }
    }

    fun addSafTree(uri: Uri) {
        viewModelScope.launch {
            app.store.addSafTree(uri.toString())
            refreshLocal()
        }
    }

    fun browseSaf(tree: String, folder: String?) {
        viewModelScope.launch {
            _safEntries.value = app.localLibrary.listSafFolder(
                Uri.parse(tree),
                folder?.let(Uri::parse),
            )
        }
    }

    fun toggleFavorite(id: String) {
        viewModelScope.launch { app.store.toggleFavorite(id) }
    }

    fun createPlaylist(name: String) {
        viewModelScope.launch {
            app.store.savePlaylist(Playlist(UUID.randomUUID().toString(), name))
        }
    }

    fun addToPlaylist(playlist: Playlist, itemId: String) {
        viewModelScope.launch {
            app.store.savePlaylist(playlist.copy(itemIds = (playlist.itemIds + itemId).distinct()))
        }
    }

    fun deletePlaylist(id: String) {
        viewModelScope.launch { app.store.deletePlaylist(id) }
    }

    fun saveLocation(location: NetworkLocation, password: String) {
        viewModelScope.launch {
            app.store.saveNetworkLocation(location)
            app.credentials.save(location.id, password)
        }
    }

    fun deleteLocation(id: String) {
        viewModelScope.launch {
            app.store.deleteNetworkLocation(id)
            app.credentials.delete(id)
            if (_activeLocation.value?.id == id) {
                _activeLocation.value = null
                _remoteEntries.value = emptyList()
            }
        }
    }

    suspend fun testLocation(location: NetworkLocation, password: String): String =
        app.networkBrowser.test(location, password)

    fun openLocation(location: NetworkLocation, path: String = "") {
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            _activeLocation.value = location
            _remotePath.value = path
            try {
                _remoteEntries.value = app.networkBrowser.list(location, path)
            } catch (e: Exception) {
                _remoteEntries.value = emptyList()
                _error.value = e.message ?: "Could not browse ${location.name}."
            } finally {
                _loading.value = false
            }
        }
    }

    fun closeLocation() {
        _activeLocation.value = null
        _remoteEntries.value = emptyList()
        _remotePath.value = ""
        _error.value = null
    }

    fun playRemote(entry: RemoteEntry): LibraryItem? {
        val location = _activeLocation.value ?: return null
        if (entry.isDirectory) return null
        val kind = if (dev.collin.mediaplayer.domain.MediaFormats.isVideo(entry.name, entry.mimeType)) {
            MediaKind.VIDEO
        } else {
            MediaKind.AUDIO
        }
        return LibraryItem(
            id = "net:${location.id}:${entry.uri}",
            uri = entry.uri,
            title = entry.name.substringBeforeLast('.'),
            folder = location.name,
            mimeType = entry.mimeType,
            kind = kind,
            source = dev.collin.mediaplayer.domain.model.LibrarySource.NETWORK,
            sizeBytes = entry.sizeBytes,
        )
    }

    fun setAmoled(enabled: Boolean) {
        viewModelScope.launch { app.store.setAmoled(enabled) }
    }

    fun itemById(id: String): LibraryItem? = _items.value.firstOrNull { it.id == id }
        ?: recents.value.firstOrNull { it.id == id }
}
