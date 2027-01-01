package dev.collin.mediaplayer.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import dev.collin.mediaplayer.domain.MediaFormats
import dev.collin.mediaplayer.domain.model.LibraryItem
import dev.collin.mediaplayer.domain.model.MediaKind

object MediaItems {
    const val EXTRA_KIND = "kind"
    const val EXTRA_FOLDER = "folder"
    const val EXTRA_FILE_NAME = "file_name"

    fun from(item: LibraryItem, subtitleUri: String? = null, subtitleMime: String? = null): MediaItem {
        val extras = Bundle().apply {
            putString(EXTRA_KIND, item.kind.name)
            putString(EXTRA_FOLDER, item.folder)
            putString(EXTRA_FILE_NAME, item.title)
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(item.title)
            .setDisplayTitle(item.title)
            .setArtist(item.artist)
            .setAlbumArtist(item.artist)
            .setAlbumTitle(item.album)
            .setArtworkUri(artworkUri(item))
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(
                if (item.kind == MediaKind.VIDEO) MediaMetadata.MEDIA_TYPE_VIDEO
                else MediaMetadata.MEDIA_TYPE_MUSIC,
            )
            .setExtras(extras)
            .build()
        val builder = MediaItem.Builder()
            .setMediaId(item.id)
            .setUri(item.uri)
            .setMimeType(item.mimeType)
            .setMediaMetadata(metadata)
        if (subtitleUri != null) {
            builder.setSubtitleConfigurations(
                listOf(
                    MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitleUri))
                        .setMimeType(subtitleMime ?: MimeTypes.APPLICATION_SUBRIP)
                        .setLanguage("en")
                        .setSelectionFlags(androidx.media3.common.C.SELECTION_FLAG_DEFAULT)
                        .build(),
                ),
            )
        }
        return builder.build()
    }

    /** Builds a playable item for an external VIEW intent. Metadata is filled before playback. */
    fun fromUri(uri: Uri, mimeType: String? = null): MediaItem {
        val builder = MediaItem.Builder()
            .setMediaId(uri.toString())
            .setUri(uri)
        if (!mimeType.isNullOrBlank()) builder.setMimeType(mimeType)
        return builder.build()
    }

    /**
     * Album-art content URIs can be decoded for the lock screen. A video file URI is not artwork.
     */
    private fun artworkUri(item: LibraryItem): Uri? {
        val raw = item.artworkUri ?: return null
        if (item.kind == MediaKind.VIDEO && raw == item.uri) return null
        return Uri.parse(raw)
    }
}
