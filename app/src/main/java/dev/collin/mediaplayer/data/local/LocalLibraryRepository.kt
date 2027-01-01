package dev.collin.mediaplayer.data.local

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import dev.collin.mediaplayer.domain.MediaFormats
import dev.collin.mediaplayer.domain.model.FolderEntry
import dev.collin.mediaplayer.domain.model.LibraryItem
import dev.collin.mediaplayer.domain.model.LibrarySource
import dev.collin.mediaplayer.domain.model.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LocalLibraryRepository(private val context: Context) {

    suspend fun loadMediaStore(): List<LibraryItem> = withContext(Dispatchers.IO) {
        loadAudio() + loadVideo()
    }

    suspend fun loadSafTree(treeUri: Uri): List<LibraryItem> = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext emptyList()
        val items = mutableListOf<LibraryItem>()
        walkSaf(root, root.name ?: "Folder", items)
        items
    }

    suspend fun listSafFolder(treeUri: Uri, folderUri: Uri?): List<FolderEntry> = withContext(Dispatchers.IO) {
        val folder = if (folderUri == null) {
            DocumentFile.fromTreeUri(context, treeUri)
        } else {
            DocumentFile.fromSingleUri(context, folderUri) ?: DocumentFile.fromTreeUri(context, folderUri)
        } ?: return@withContext emptyList()
        folder.listFiles()
            .sortedWith(compareByDescending<DocumentFile> { it.isDirectory }.thenBy { it.name?.lowercase() })
            .mapNotNull { file ->
                val name = file.name ?: return@mapNotNull null
                if (file.isDirectory) {
                    FolderEntry(name, file.uri.toString(), true)
                } else if (MediaFormats.isMedia(name, file.type)) {
                    FolderEntry(name, file.uri.toString(), false, documentToItem(file, folder.name ?: ""))
                } else {
                    null
                }
            }
    }

    fun mediaStoreFolders(items: List<LibraryItem>): List<FolderEntry> {
        return items
            .mapNotNull { it.folder }
            .distinct()
            .sorted()
            .map { path ->
                FolderEntry(
                    name = path.substringAfterLast('/').ifBlank { path },
                    path = path,
                    isDirectory = true,
                )
            }
    }

    private fun loadAudio(): List<LibraryItem> {
        val collection = if (Build.VERSION.SDK_INT >= 29) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATA,
        )
        val items = mutableListOf<LibraryItem>()
        context.contentResolver.query(
            collection,
            projection,
            "${MediaStore.Audio.Media.IS_MUSIC}!=0",
            null,
            "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC",
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val uri = ContentUris.withAppendedId(collection, id)
                val albumId = cursor.getLong(albumIdCol)
                val path = if (dataCol >= 0) cursor.getString(dataCol) else null
                items += LibraryItem(
                    id = "audio:$id",
                    uri = uri.toString(),
                    title = cursor.getString(titleCol) ?: cursor.getString(nameCol) ?: "Unknown",
                    artist = cursor.getString(artistCol)?.takeUnless { it == "<unknown>" },
                    album = cursor.getString(albumCol)?.takeUnless { it == "<unknown>" },
                    albumId = albumId,
                    durationMs = cursor.getLong(durationCol),
                    artworkUri = albumArtUri(albumId),
                    folder = path?.substringBeforeLast('/', missingDelimiterValue = path),
                    mimeType = cursor.getString(mimeCol),
                    kind = MediaKind.AUDIO,
                    source = LibrarySource.MEDIA_STORE,
                    dateAddedMs = cursor.getLong(dateCol) * 1000,
                    sizeBytes = cursor.getLong(sizeCol),
                )
            }
        }
        return items
    }

    private fun loadVideo(): List<LibraryItem> {
        val collection = if (Build.VERSION.SDK_INT >= 29) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.TITLE,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATA,
        )
        val items = mutableListOf<LibraryItem>()
        context.contentResolver.query(
            collection,
            projection,
            null,
            null,
            "${MediaStore.Video.Media.DATE_ADDED} DESC",
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.TITLE)
            val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            val dataCol = cursor.getColumnIndex(MediaStore.Video.Media.DATA)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val uri = ContentUris.withAppendedId(collection, id)
                val path = if (dataCol >= 0) cursor.getString(dataCol) else null
                items += LibraryItem(
                    id = "video:$id",
                    uri = uri.toString(),
                    title = cursor.getString(titleCol) ?: cursor.getString(nameCol) ?: "Video",
                    durationMs = cursor.getLong(durationCol),
                    artworkUri = uri.toString(),
                    folder = path?.substringBeforeLast('/', missingDelimiterValue = path),
                    mimeType = cursor.getString(mimeCol),
                    kind = MediaKind.VIDEO,
                    source = LibrarySource.MEDIA_STORE,
                    dateAddedMs = cursor.getLong(dateCol) * 1000,
                    sizeBytes = cursor.getLong(sizeCol),
                )
            }
        }
        return items
    }

    private fun walkSaf(dir: DocumentFile, folderName: String, out: MutableList<LibraryItem>) {
        dir.listFiles().forEach { file ->
            val name = file.name ?: return@forEach
            if (file.isDirectory) {
                walkSaf(file, name, out)
            } else if (MediaFormats.isMedia(name, file.type)) {
                out += documentToItem(file, folderName)
            }
        }
    }

    private fun documentToItem(file: DocumentFile, folder: String): LibraryItem {
        val name = file.name ?: "Unknown"
        val kind = if (MediaFormats.isVideo(name, file.type)) MediaKind.VIDEO else MediaKind.AUDIO
        return LibraryItem(
            id = "saf:${file.uri}",
            uri = file.uri.toString(),
            title = name.substringBeforeLast('.'),
            folder = folder,
            mimeType = file.type,
            kind = kind,
            source = LibrarySource.SAF,
            dateAddedMs = file.lastModified(),
            sizeBytes = file.length(),
            artworkUri = if (kind == MediaKind.VIDEO) file.uri.toString() else null,
        )
    }

    private fun albumArtUri(albumId: Long): String? {
        if (albumId <= 0) return null
        return ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId).toString()
    }
}
