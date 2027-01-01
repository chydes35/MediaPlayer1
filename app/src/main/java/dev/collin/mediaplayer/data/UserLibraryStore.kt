package dev.collin.mediaplayer.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.collin.mediaplayer.domain.model.LibraryItem
import dev.collin.mediaplayer.domain.model.NetworkLocation
import dev.collin.mediaplayer.domain.model.Playlist
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.userStore by preferencesDataStore("user_library")

class UserLibraryStore(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val favorites: Flow<Set<String>> = context.userStore.data.map { prefs ->
        prefs[FAVORITES]?.let { json.decodeFromString<List<String>>(it).toSet() } ?: emptySet()
    }

    val playlists: Flow<List<Playlist>> = context.userStore.data.map { prefs ->
        prefs[PLAYLISTS]?.let { json.decodeFromString<List<Playlist>>(it) } ?: emptyList()
    }

    val recents: Flow<List<LibraryItem>> = context.userStore.data.map { prefs ->
        prefs[RECENTS]?.let { json.decodeFromString<List<LibraryItem>>(it) } ?: emptyList()
    }

    val networkLocations: Flow<List<NetworkLocation>> = context.userStore.data.map { prefs ->
        prefs[NETWORK]?.let { json.decodeFromString<List<NetworkLocation>>(it) } ?: emptyList()
    }

    val safTrees: Flow<List<String>> = context.userStore.data.map { prefs ->
        prefs[SAF_TREES]?.let { json.decodeFromString<List<String>>(it) } ?: emptyList()
    }

    val amoled: Flow<Boolean> = context.userStore.data.map { it[AMOLED] ?: false }
    val playbackSpeed: Flow<Float> = context.userStore.data.map { it[SPEED] ?: 1f }
    val resumeEnabled: Flow<Boolean> = context.userStore.data.map { it[RESUME] ?: true }

    suspend fun toggleFavorite(id: String) {
        context.userStore.edit { prefs ->
            val current = prefs[FAVORITES]?.let { json.decodeFromString<List<String>>(it) }?.toMutableSet()
                ?: mutableSetOf()
            if (!current.add(id)) current.remove(id)
            prefs[FAVORITES] = json.encodeToString(current.toList())
        }
    }

    suspend fun addRecent(item: LibraryItem) {
        context.userStore.edit { prefs ->
            val current = prefs[RECENTS]?.let { json.decodeFromString<List<LibraryItem>>(it) }.orEmpty()
            val next = (listOf(item) + current.filterNot { it.id == item.id }).take(50)
            prefs[RECENTS] = json.encodeToString(next)
        }
    }

    suspend fun savePlaylist(playlist: Playlist) {
        context.userStore.edit { prefs ->
            val current = prefs[PLAYLISTS]?.let { json.decodeFromString<List<Playlist>>(it) }.orEmpty()
            val next = current.filterNot { it.id == playlist.id } + playlist
            prefs[PLAYLISTS] = json.encodeToString(next)
        }
    }

    suspend fun deletePlaylist(id: String) {
        context.userStore.edit { prefs ->
            val current = prefs[PLAYLISTS]?.let { json.decodeFromString<List<Playlist>>(it) }.orEmpty()
            prefs[PLAYLISTS] = json.encodeToString(current.filterNot { it.id == id })
        }
    }

    suspend fun saveNetworkLocation(location: NetworkLocation) {
        context.userStore.edit { prefs ->
            val current = prefs[NETWORK]?.let { json.decodeFromString<List<NetworkLocation>>(it) }.orEmpty()
            val next = current.filterNot { it.id == location.id } + location
            prefs[NETWORK] = json.encodeToString(next)
        }
    }

    suspend fun deleteNetworkLocation(id: String) {
        context.userStore.edit { prefs ->
            val current = prefs[NETWORK]?.let { json.decodeFromString<List<NetworkLocation>>(it) }.orEmpty()
            prefs[NETWORK] = json.encodeToString(current.filterNot { it.id == id })
        }
    }

    suspend fun networkLocationsNow(): List<NetworkLocation> = networkLocations.first()

    suspend fun addSafTree(uri: String) {
        context.userStore.edit { prefs ->
            val current = prefs[SAF_TREES]?.let { json.decodeFromString<List<String>>(it) }.orEmpty()
            prefs[SAF_TREES] = json.encodeToString((current + uri).distinct())
        }
    }

    suspend fun setAmoled(enabled: Boolean) {
        context.userStore.edit { it[AMOLED] = enabled }
    }

    suspend fun setSpeed(speed: Float) {
        context.userStore.edit { it[SPEED] = speed }
    }

    suspend fun saveResume(mediaId: String, positionMs: Long) {
        context.userStore.edit { prefs ->
            val map = prefs[RESUME_MAP]?.let { json.decodeFromString<Map<String, Long>>(it) }.orEmpty().toMutableMap()
            if (positionMs < 3_000) map.remove(mediaId) else map[mediaId] = positionMs
            prefs[RESUME_MAP] = json.encodeToString(map)
        }
    }

    suspend fun resumePosition(mediaId: String): Long {
        val prefs = context.userStore.data.first()
        val map = prefs[RESUME_MAP]?.let { json.decodeFromString<Map<String, Long>>(it) }.orEmpty()
        return map[mediaId] ?: 0L
    }

    companion object {
        private val FAVORITES = stringPreferencesKey("favorites")
        private val PLAYLISTS = stringPreferencesKey("playlists")
        private val RECENTS = stringPreferencesKey("recents")
        private val NETWORK = stringPreferencesKey("network")
        private val SAF_TREES = stringPreferencesKey("saf_trees")
        private val RESUME_MAP = stringPreferencesKey("resume_map")
        private val AMOLED = booleanPreferencesKey("amoled")
        private val SPEED = floatPreferencesKey("speed")
        private val RESUME = booleanPreferencesKey("resume")
    }
}
