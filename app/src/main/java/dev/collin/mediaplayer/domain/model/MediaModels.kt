package dev.collin.mediaplayer.domain.model

import kotlinx.serialization.Serializable

enum class MediaKind { AUDIO, VIDEO }

enum class LibrarySource { MEDIA_STORE, SAF, NETWORK }

@Serializable
data class LibraryItem(
    val id: String,
    val uri: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val albumId: Long? = null,
    val durationMs: Long = 0L,
    val artworkUri: String? = null,
    val folder: String? = null,
    val mimeType: String? = null,
    val kind: MediaKind,
    val source: LibrarySource,
    val dateAddedMs: Long = 0L,
    val sizeBytes: Long = 0L,
)

@Serializable
data class FolderEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val item: LibraryItem? = null,
)

@Serializable
data class Playlist(
    val id: String,
    val name: String,
    val itemIds: List<String> = emptyList(),
)

@Serializable
enum class NetworkProtocol { SMB, WEBDAV, HTTP }

@Serializable
data class NetworkLocation(
    val id: String,
    val name: String,
    val protocol: NetworkProtocol,
    val host: String,
    val port: Int? = null,
    val basePath: String = "",
    val username: String = "",
    val useHttps: Boolean = false,
)

data class RemoteEntry(
    val name: String,
    val uri: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L,
    val mimeType: String? = null,
)

data class LyricLine(
    val timeMs: Long,
    val text: String,
)
