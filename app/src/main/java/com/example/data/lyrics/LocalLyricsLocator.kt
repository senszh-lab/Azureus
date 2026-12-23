package com.example.data.lyrics

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.example.data.local.ScannedFolderDao
import com.example.domain.model.Track
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.Locale

data class SidecarLyricFile(
    val displayName: String,
    val extension: String,
    val rawContent: String,
    val parsed: ParsedLyrics,
)

/**
 * Safely locates matching sidecar `.lrc` / `.txt` lyric files for a [Track]
 * without requesting broad storage permissions:
 * - Direct sibling lookup for `file://` URIs
 * - Sibling lookup inside user-granted SAF folder trees (`ScannedFolderDao`)
 * - Strictly caps file reads at [MAX_LYRICS_BYTES] (2 MB) and decodes UTF-8/UTF-16/Win-1252
 */
class LocalLyricsLocator(
    private val context: Context,
    private val scannedFolderDao: ScannedFolderDao? = null,
) {

    suspend fun findSidecar(track: Track, extension: String): SidecarLyricFile? {
        val ext = extension.lowercase(Locale.ROOT).removePrefix(".")
        val uri = try {
            Uri.parse(track.contentUri)
        } catch (_: Throwable) {
            return null
        }

        val audioDisplayName = resolveAudioBaseName(track, uri) ?: return null
        val targetLower = "$audioDisplayName.$ext".lowercase(Locale.ROOT)

        // 1. Direct file:// sibling check
        if (uri.scheme.equals("file", ignoreCase = true)) {
            val audioFile = uri.path?.let(::File)
            val parent = audioFile?.parentFile
            if (parent != null && parent.isDirectory) {
                val exact = File(parent, "${audioFile.nameWithoutExtension}.$ext")
                val match = when {
                    exact.isFile && exact.canRead() -> exact
                    else -> parent.listFiles()?.firstOrNull {
                        it.isFile && it.canRead() && it.name.equals(targetLower, ignoreCase = true)
                    }
                }
                if (match != null) {
                    val bytes = match.inputStream().use { readBounded(it, MAX_LYRICS_BYTES) }
                    if (bytes != null) {
                        val decoded = LyricsTextDecoder.decode(bytes)
                        val parsed = if (ext == "lrc") LrcParser.parse(decoded) else PlainLyricsParser.parse(decoded)
                        if (parsed.lines.isNotEmpty() || parsed.isInstrumental) {
                            return SidecarLyricFile(match.name, ext, decoded, parsed)
                        }
                    }
                }
            }
        }

        // 2. Check saved SAF folder trees granted by the user (zero extra permissions)
        val trees = try {
            scannedFolderDao?.getFoldersSnapshot().orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }
        for (folder in trees) {
            val treeUri = try {
                Uri.parse(folder.treeUri)
            } catch (_: Throwable) {
                continue
            }
            val found = findInSafTree(treeUri, targetLower, ext)
            if (found != null) return found
        }

        return null
    }

    private fun findInSafTree(treeUri: Uri, targetNameLower: String, ext: String): SidecarLyricFile? {
        return try {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val queue = ArrayDeque<String>()
            queue.add(rootDocId)
            var visitedDirs = 0

            while (queue.isNotEmpty() && visitedDirs < MAX_SAF_DIRS_PER_LOOKUP) {
                val docId = queue.removeFirst()
                visitedDirs++
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                val projection = arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                )
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    while (cursor.moveToNext()) {
                        val childId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx) else continue
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else ""
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (visitedDirs + queue.size < MAX_SAF_DIRS_PER_LOOKUP) {
                                queue.add(childId)
                            }
                        } else if (name.equals(targetNameLower, ignoreCase = true)) {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                            val bytes = context.contentResolver.openInputStream(docUri)?.use {
                                readBounded(it, MAX_LYRICS_BYTES)
                            } ?: continue
                            val decoded = LyricsTextDecoder.decode(bytes)
                            val parsed = if (ext == "lrc") LrcParser.parse(decoded) else PlainLyricsParser.parse(decoded)
                            if (parsed.lines.isNotEmpty() || parsed.isInstrumental) {
                                return SidecarLyricFile(name, ext, decoded, parsed)
                            }
                        }
                    }
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun resolveAudioBaseName(track: Track, uri: Uri): String? {
        val queried = if (uri.scheme.equals("content", ignoreCase = true)) {
            try {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (i >= 0) c.getString(i) else null
                    } else null
                }
            } catch (_: Throwable) {
                null
            }
        } else {
            uri.lastPathSegment
        }
        val fileName = queried?.substringAfterLast('/')?.trim().takeIf { !it.isNullOrEmpty() }
            ?: track.title.trim().takeIf { it.isNotEmpty() }
            ?: return null
        val dot = fileName.lastIndexOf('.')
        return if (dot > 0) fileName.substring(0, dot) else fileName
    }

    private fun readBounded(stream: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    companion object {
        const val MAX_LYRICS_BYTES = 2 * 1024 * 1024 // 2 MB cap
        private const val MAX_SAF_DIRS_PER_LOOKUP = 24
    }
}
