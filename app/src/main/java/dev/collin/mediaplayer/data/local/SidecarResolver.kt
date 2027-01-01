package dev.collin.mediaplayer.data.local

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import dev.collin.mediaplayer.domain.MediaFormats
import dev.collin.mediaplayer.domain.SidecarNames
import java.io.File

/** Finds sidecar subtitle or lyric files next to a local media item when the path is visible. */
object SidecarResolver {
    fun findSubtitle(context: Context, mediaUri: String, titleHint: String): Pair<String, String>? {
        val names = SidecarNames.subtitleCandidates(guessFileName(mediaUri, titleHint))
        findSibling(context, mediaUri, names)?.let { uri ->
            return uri to MediaFormats.mimeForSubtitle(uri)
        }
        return null
    }

    private fun guessFileName(mediaUri: String, titleHint: String): String {
        val last = Uri.parse(mediaUri).lastPathSegment.orEmpty()
        return if (last.contains('.')) last else "$titleHint.mp4"
    }

    private fun findSibling(context: Context, mediaUri: String, names: List<String>): String? {
        val uri = Uri.parse(mediaUri)
        if (uri.scheme == "file") {
            val parent = File(uri.path ?: return null).parentFile ?: return null
            names.forEach { name ->
                val candidate = File(parent, name)
                if (candidate.exists()) return candidate.toURI().toString()
            }
        }
        if (uri.scheme == "content") {
            val document = DocumentFile.fromSingleUri(context, uri)
            val parent = document?.parentFile
            if (parent != null) {
                names.forEach { name ->
                    parent.findFile(name)?.takeIf { it.exists() }?.let { return it.uri.toString() }
                }
            }
            val path = queryDataPath(context, uri) ?: return null
            val parentFile = File(path).parentFile ?: return null
            names.forEach { name ->
                val candidate = File(parentFile, name)
                if (candidate.exists()) return Uri.fromFile(candidate).toString()
            }
        }
        return null
    }

    private fun queryDataPath(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }
}
