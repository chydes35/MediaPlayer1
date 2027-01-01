package dev.collin.mediaplayer.playback

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import dev.collin.mediaplayer.domain.MediaFormats
import dev.collin.mediaplayer.domain.MediaTitles

/**
 * Fills missing [MediaMetadata] so the MediaSession notification and lock screen can show the
 * current item. Library playback already sets title and artist; VIEW intents and bare URIs do not.
 *
 * Lookups stay on local [android.content.ContentResolver] queries. Call this off the main thread.
 */
object MediaMetadataResolver {

    fun enrich(context: Context, item: MediaItem): MediaItem {
        val current = item.mediaMetadata
        // Queue setup must stay cheap. Look up tags only when the item has no title yet.
        val missingTitle = MediaTitles.usable(current.title) == null &&
            MediaTitles.usable(current.displayTitle) == null
        val lookedUp = if (missingTitle) lookup(context, item) else Lookup()
        val fileName = lookedUp.fileName ?: item.mediaMetadata.extras?.getString(MediaItems.EXTRA_FILE_NAME)
        val title = MediaTitles.resolve(
            existingTitle = current.title ?: current.displayTitle,
            fileName = fileName,
            uri = item.localConfiguration?.uri?.toString() ?: item.mediaId,
        )
        val artist = MediaTitles.usable(current.artist) ?: lookedUp.artist
        val album = MediaTitles.usable(current.albumTitle) ?: lookedUp.album
        val artwork = current.artworkUri ?: lookedUp.artworkUri
        if (
            MediaTitles.usable(current.title) == title &&
            MediaTitles.usable(current.displayTitle) == title &&
            MediaTitles.usable(current.artist) == artist &&
            MediaTitles.usable(current.albumTitle) == album &&
            current.artworkUri == artwork
        ) {
            return item
        }
        val metadata = current.buildUpon()
            .setTitle(title)
            .setDisplayTitle(title)
            .setArtist(artist)
            .setAlbumArtist(MediaTitles.usable(current.albumArtist) ?: artist)
            .setAlbumTitle(album)
            .setArtworkUri(artwork)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .build()
        return item.buildUpon().setMediaMetadata(metadata).build()
    }

    fun withFallbackTitle(item: MediaItem): MediaItem {
        val current = item.mediaMetadata
        val title = MediaTitles.resolve(
            existingTitle = current.title ?: current.displayTitle,
            fileName = current.extras?.getString(MediaItems.EXTRA_FILE_NAME),
            uri = item.localConfiguration?.uri?.toString() ?: item.mediaId,
        )
        if (MediaTitles.usable(current.title) == title && MediaTitles.usable(current.displayTitle) == title) {
            return item
        }
        return item.buildUpon()
            .setMediaMetadata(
                current.buildUpon()
                    .setTitle(title)
                    .setDisplayTitle(title)
                    .setIsPlayable(true)
                    .build(),
            )
            .build()
    }

    private fun lookup(context: Context, item: MediaItem): Lookup {
        val uri = item.localConfiguration?.uri ?: return Lookup()
        return when (uri.scheme?.lowercase()) {
            "content" -> lookupContent(context, uri)
            "file" -> Lookup(fileName = uri.lastPathSegment)
            else -> Lookup(fileName = uri.lastPathSegment)
        }
    }

    private fun lookupContent(context: Context, uri: Uri): Lookup {
        val fromMediaStore = queryMediaStore(context, uri)
        if (fromMediaStore.title != null || fromMediaStore.fileName != null) return fromMediaStore
        val displayName = queryDisplayName(context, uri)
        return fromMediaStore.copy(fileName = fromMediaStore.fileName ?: displayName)
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return null
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun queryMediaStore(context: Context, uri: Uri): Lookup {
        val projection = arrayOf(
            MediaStore.MediaColumns.TITLE,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.Audio.AudioColumns.ARTIST,
            MediaStore.Audio.AudioColumns.ALBUM,
            MediaStore.Audio.AudioColumns.ALBUM_ID,
        )
        val cursorResult = queryColumns(context, uri, projection)
            ?: queryColumns(
                context,
                uri,
                arrayOf(
                    MediaStore.MediaColumns.TITLE,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.MIME_TYPE,
                ),
            )
        return cursorResult ?: Lookup()
    }

    private fun queryColumns(context: Context, uri: Uri, projection: Array<String>): Lookup? {
        return try {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return Lookup()
                fun text(column: String): String? {
                    val index = cursor.getColumnIndex(column)
                    if (index < 0 || cursor.isNull(index)) return null
                    return MediaTitles.usable(cursor.getString(index))
                        ?.takeUnless { it == "<unknown>" }
                }
                val mime = text(MediaStore.MediaColumns.MIME_TYPE)
                val fileName = text(MediaStore.MediaColumns.DISPLAY_NAME)
                val albumIdIndex = cursor.getColumnIndex(MediaStore.Audio.AudioColumns.ALBUM_ID)
                val albumId = if (albumIdIndex >= 0 && !cursor.isNull(albumIdIndex)) cursor.getLong(albumIdIndex) else 0L
                val audio = mime?.startsWith("audio/") == true ||
                    MediaFormats.isAudio(fileName.orEmpty(), mime)
                Lookup(
                    title = text(MediaStore.MediaColumns.TITLE),
                    artist = if (audio) text(MediaStore.Audio.AudioColumns.ARTIST) else null,
                    album = if (audio) text(MediaStore.Audio.AudioColumns.ALBUM) else null,
                    fileName = fileName,
                    artworkUri = if (audio && albumId > 0) albumArtUri(albumId) else null,
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun albumArtUri(albumId: Long): Uri =
        ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)

    private data class Lookup(
        val title: String? = null,
        val artist: String? = null,
        val album: String? = null,
        val fileName: String? = null,
        val artworkUri: Uri? = null,
    )
}
