package com.example.data.scanner

import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.example.data.local.ScannedFolderDao
import com.example.data.local.ScannedFolderEntity
import com.example.data.local.TrackDao
import com.example.domain.model.ScanPhase
import com.example.domain.model.ScanProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Local music scanner backed by Android MediaStore + Storage Access Framework (SAF).
 * Always executes off the main thread, reports real progress, avoids reprocessing unchanged files,
 * and deduplicates across MediaStore and SAF imports.
 */
class MusicScanner(
    private val context: Context,
    private val trackDao: TrackDao,
    private val folderDao: ScannedFolderDao,
    private val extractor: AudioMetadataExtractor = AudioMetadataExtractor(context),
) {
    companion object {
        const val SOURCE_MEDIASTORE = "MEDIASTORE"
        const val SOURCE_SAF_FOLDER = "SAF_FOLDER"
        const val SOURCE_SAF_FILE = "SAF_FILE"
        private const val MAX_FOLDER_DEPTH = 8
    }

    private val scanMutex = Mutex()

    private val _progress = MutableStateFlow(ScanProgress())
    val progress: StateFlow<ScanProgress> = _progress.asStateFlow()

    suspend fun scanMediaStoreAndSavedFolders(): ScanProgress = scanMutex.withLock {
        withContext(Dispatchers.IO) {
            _progress.value = ScanProgress(isScanning = true, phase = ScanPhase.QUERYING)
            try {
                val existingTracks = trackDao.getAllTracksSnapshot()
                val existingByUri = existingTracks.associateBy { it.contentUri }.toMutableMap()
                val seenFingerprints = existingTracks
                    .filter { it.sourceType != SOURCE_MEDIASTORE }
                    .map { it.fingerprint }
                    .toMutableSet()

                // Step 1: Discover MediaStore audio files
                val mediaStoreCandidates = queryMediaStoreAudio()
                // Step 2: Discover persisted SAF folders
                val savedFolders = folderDao.getFoldersSnapshot()
                val safCandidates = savedFolders.flatMap { folder ->
                    try {
                        val treeUri = Uri.parse(folder.treeUri)
                        discoverSafFolder(treeUri, folder.displayName)
                    } catch (_: Throwable) {
                        emptyList()
                    }
                }

                val allCandidates = mediaStoreCandidates + safCandidates
                _progress.update {
                    it.copy(
                        phase = ScanPhase.PROCESSING,
                        totalDiscovered = allCandidates.size,
                        processedCount = 0,
                    )
                }

                val upserts = mutableListOf<com.example.data.local.TrackEntity>()
                val activeMediaStoreUris = mutableSetOf<String>()
                var imported = 0
                var updated = 0
                var skippedUnchanged = 0
                var duplicates = 0
                var errors = 0

                var lastProgressEmitMs = 0L
                allCandidates.forEachIndexed { index, candidate ->
                    val nowEmitMs = System.currentTimeMillis()
                    if (index == 0 || index == allCandidates.lastIndex || index % 8 == 0 || nowEmitMs - lastProgressEmitMs >= 75L) {
                        lastProgressEmitMs = nowEmitMs
                        _progress.update {
                            it.copy(processedCount = index, currentFileName = candidate.displayName)
                        }
                    }

                    if (candidate.sourceType == SOURCE_MEDIASTORE) {
                        activeMediaStoreUris.add(candidate.contentUri.toString())
                    }

                    if (!SupportedAudioFormats.isSupported(candidate.displayName, candidate.mimeType)) {
                        errors++
                        return@forEachIndexed
                    }

                    val existing = existingByUri[candidate.contentUri.toString()]
                    // Incremental skip if file timestamp and size are unchanged
                    if (existing != null &&
                        existing.dateModifiedSeconds == candidate.dateModifiedSeconds &&
                        existing.fileSizeBytes == candidate.fileSizeBytes &&
                        candidate.fileSizeBytes > 0L
                    ) {
                        seenFingerprints.add(existing.fingerprint)
                        skippedUnchanged++
                        return@forEachIndexed
                    }

                    // Pre-extract duplicate check when fingerprint matches another already-indexed URI
                    val candidateFp = AudioMetadataExtractor.buildFingerprint(
                        displayName = candidate.displayName,
                        fileSizeBytes = candidate.fileSizeBytes,
                        durationMs = candidate.mediaStoreDurationMs ?: 0L,
                        title = candidate.mediaStoreTitle,
                        artist = candidate.mediaStoreArtist,
                    )
                    if (existing == null && candidateFp in seenFingerprints) {
                        duplicates++
                        return@forEachIndexed
                    }

                    val extracted = extractor.extract(candidate, existing)
                    if (extracted == null) {
                        errors++
                        return@forEachIndexed
                    }

                    if (existing == null && extracted.fingerprint in seenFingerprints) {
                        duplicates++
                        return@forEachIndexed
                    }

                    seenFingerprints.add(extracted.fingerprint)
                    upserts.add(extracted)
                    existingByUri[extracted.contentUri] = extracted
                    if (existing == null) imported++ else updated++
                }

                _progress.update { it.copy(phase = ScanPhase.CLEANING_UP, processedCount = allCandidates.size) }

                if (upserts.isNotEmpty()) {
                    trackDao.upsertTracks(upserts)
                }

                // Prune removed MediaStore tracks in chunks to stay well under SQLite's 999 bind variable limit
                val staleMediaStoreIds = existingTracks
                    .filter { it.sourceType == SOURCE_MEDIASTORE && it.contentUri !in activeMediaStoreUris }
                    .map { it.id }
                if (staleMediaStoreIds.isNotEmpty()) {
                    staleMediaStoreIds.chunked(400).forEach { chunk ->
                        trackDao.deleteByIds(chunk)
                    }
                }

                // Clean up orphaned cached artwork files from deleted tracks
                cleanupOrphanedArtworkCache(trackDao.getAllTracksSnapshot().map { it.id }.toSet())

                val now = System.currentTimeMillis()
                savedFolders.forEach { folder ->
                    folderDao.updateLastScanned(folder.treeUri, now)
                }

                val finalState = ScanProgress(
                    isScanning = false,
                    phase = ScanPhase.COMPLETED,
                    totalDiscovered = allCandidates.size,
                    processedCount = allCandidates.size,
                    importedCount = imported,
                    updatedCount = updated,
                    skippedUnchangedCount = skippedUnchanged,
                    duplicateCount = duplicates,
                    unsupportedOrErrorCount = errors,
                    lastScanTimestamp = now,
                )
                _progress.value = finalState
                finalState
            } catch (t: Throwable) {
                val errState = ScanProgress(
                    isScanning = false,
                    phase = ScanPhase.ERROR,
                    errorMessage = t.message ?: "Unable to scan local storage",
                )
                _progress.value = errState
                errState
            }
        }
    }

    suspend fun scanSafFolder(treeUri: Uri, displayName: String): ScanProgress = scanMutex.withLock {
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            folderDao.upsertFolder(
                ScannedFolderEntity(
                    treeUri = treeUri.toString(),
                    displayName = displayName,
                    addedAt = now,
                    lastScannedAt = null,
                )
            )
            _progress.value = ScanProgress(isScanning = true, phase = ScanPhase.QUERYING)
            try {
                val existingTracks = trackDao.getAllTracksSnapshot()
                val existingByUri = existingTracks.associateBy { it.contentUri }
                val seenFingerprints = existingTracks.map { it.fingerprint }.toMutableSet()

                val candidates = discoverSafFolder(treeUri, displayName)
                _progress.update {
                    it.copy(phase = ScanPhase.PROCESSING, totalDiscovered = candidates.size)
                }

                var imported = 0
                var updated = 0
                var unchanged = 0
                var duplicates = 0
                var errors = 0
                val upserts = mutableListOf<com.example.data.local.TrackEntity>()

                candidates.forEachIndexed { idx, candidate ->
                    _progress.update {
                        it.copy(processedCount = idx, currentFileName = candidate.displayName)
                    }
                    if (!SupportedAudioFormats.isSupported(candidate.displayName, candidate.mimeType)) {
                        errors++
                        return@forEachIndexed
                    }
                    val existing = existingByUri[candidate.contentUri.toString()]
                    if (existing != null &&
                        existing.dateModifiedSeconds == candidate.dateModifiedSeconds &&
                        existing.fileSizeBytes == candidate.fileSizeBytes &&
                        candidate.fileSizeBytes > 0L
                    ) {
                        unchanged++
                        return@forEachIndexed
                    }
                    val extracted = extractor.extract(candidate, existing)
                    if (extracted == null) {
                        errors++
                        return@forEachIndexed
                    }
                    if (existing == null && extracted.fingerprint in seenFingerprints) {
                        duplicates++
                        return@forEachIndexed
                    }
                    seenFingerprints.add(extracted.fingerprint)
                    upserts.add(extracted)
                    if (existing == null) imported++ else updated++
                }

                if (upserts.isNotEmpty()) {
                    trackDao.upsertTracks(upserts)
                }
                folderDao.updateLastScanned(treeUri.toString(), System.currentTimeMillis())

                val finalState = ScanProgress(
                    isScanning = false,
                    phase = ScanPhase.COMPLETED,
                    totalDiscovered = candidates.size,
                    processedCount = candidates.size,
                    importedCount = imported,
                    updatedCount = updated,
                    skippedUnchangedCount = unchanged,
                    duplicateCount = duplicates,
                    unsupportedOrErrorCount = errors,
                    lastScanTimestamp = System.currentTimeMillis(),
                )
                _progress.value = finalState
                finalState
            } catch (t: Throwable) {
                val errState = ScanProgress(
                    isScanning = false,
                    phase = ScanPhase.ERROR,
                    errorMessage = t.message ?: "Unable to read selected folder",
                )
                _progress.value = errState
                errState
            }
        }
    }

    suspend fun importIndividualFiles(uris: List<Uri>): ScanProgress = scanMutex.withLock {
        withContext(Dispatchers.IO) {
            _progress.value = ScanProgress(
                isScanning = true,
                phase = ScanPhase.PROCESSING,
                totalDiscovered = uris.size,
            )
            val existingTracks = trackDao.getAllTracksSnapshot()
            val existingByUri = existingTracks.associateBy { it.contentUri }
            val seenFingerprints = existingTracks.map { it.fingerprint }.toMutableSet()
            var imported = 0
            var updated = 0
            var duplicates = 0
            var errors = 0
            val upserts = mutableListOf<com.example.data.local.TrackEntity>()

            uris.forEachIndexed { idx, uri ->
                val meta = querySingleDocument(uri)
                if (meta == null) {
                    errors++
                    return@forEachIndexed
                }
                _progress.update {
                    it.copy(processedCount = idx, currentFileName = meta.displayName)
                }
                if (!SupportedAudioFormats.isSupported(meta.displayName, meta.mimeType)) {
                    errors++
                    return@forEachIndexed
                }
                val existing = existingByUri[uri.toString()]
                val extracted = extractor.extract(meta, existing)
                if (extracted == null) {
                    errors++
                    return@forEachIndexed
                }
                if (existing == null && extracted.fingerprint in seenFingerprints) {
                    duplicates++
                    return@forEachIndexed
                }
                seenFingerprints.add(extracted.fingerprint)
                upserts.add(extracted)
                if (existing == null) imported++ else updated++
            }

            if (upserts.isNotEmpty()) {
                trackDao.upsertTracks(upserts)
            }

            val finalState = ScanProgress(
                isScanning = false,
                phase = ScanPhase.COMPLETED,
                totalDiscovered = uris.size,
                processedCount = uris.size,
                importedCount = imported,
                updatedCount = updated,
                duplicateCount = duplicates,
                unsupportedOrErrorCount = errors,
                lastScanTimestamp = System.currentTimeMillis(),
            )
            _progress.value = finalState
            finalState
        }
    }

    private fun queryMediaStoreAudio(): List<AudioCandidate> {
        val candidates = mutableListOf<AudioCandidate>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.TRACK)
            add(MediaStore.Audio.Media.YEAR)
            add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.Audio.Media.DATA)
            }
        }.toTypedArray()

        val cursor: Cursor? = try {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC",
            )
        } catch (_: SecurityException) {
            null
        } catch (_: Throwable) {
            null
        }

        cursor?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val titleCol = c.getColumnIndex(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndex(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndex(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = c.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
            val durationCol = c.getColumnIndex(MediaStore.Audio.Media.DURATION)
            val trackCol = c.getColumnIndex(MediaStore.Audio.Media.TRACK)
            val yearCol = c.getColumnIndex(MediaStore.Audio.Media.YEAR)
            val mimeCol = c.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
            val sizeCol = c.getColumnIndex(MediaStore.Audio.Media.SIZE)
            val addedCol = c.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
            val modifiedCol = c.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
            val pathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                c.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                c.getColumnIndex(MediaStore.Audio.Media.DATA)
            }

            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val displayName = c.getString(nameCol) ?: continue
                val mimeType = if (mimeCol >= 0) c.getString(mimeCol) else null
                if (!SupportedAudioFormats.isSupported(displayName, mimeType)) continue

                val rawPath = if (pathCol >= 0) c.getString(pathCol).orEmpty() else ""
                val folderPath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    rawPath.trimEnd('/').ifBlank { "Internal Storage" }
                } else {
                    File(rawPath).parent ?: "Internal Storage"
                }
                val folderName = folderPath.substringAfterLast('/').ifBlank { folderPath }
                val albumId = if (albumIdCol >= 0 && !c.isNull(albumIdCol)) c.getLong(albumIdCol) else -1L
                val albumArtUri = if (albumId > 0L) {
                    ContentUris.withAppendedId(
                        Uri.parse("content://media/external/audio/albumart"),
                        albumId,
                    ).toString()
                } else {
                    null
                }

                val trackRaw = if (trackCol >= 0 && !c.isNull(trackCol)) c.getInt(trackCol) else 0
                val trackNum = if (trackRaw >= 1000) trackRaw % 1000 else trackRaw

                candidates.add(
                    AudioCandidate(
                        contentUri = ContentUris.withAppendedId(collection, id),
                        sourceType = SOURCE_MEDIASTORE,
                        displayName = displayName,
                        folderPath = folderPath,
                        folderDisplayName = folderName,
                        mimeType = mimeType,
                        fileSizeBytes = if (sizeCol >= 0 && !c.isNull(sizeCol)) c.getLong(sizeCol) else 0L,
                        dateAddedSeconds = if (addedCol >= 0 && !c.isNull(addedCol)) c.getLong(addedCol) else System.currentTimeMillis() / 1000L,
                        dateModifiedSeconds = if (modifiedCol >= 0 && !c.isNull(modifiedCol)) c.getLong(modifiedCol) else 0L,
                        mediaStoreTitle = if (titleCol >= 0) c.getString(titleCol) else null,
                        mediaStoreArtist = if (artistCol >= 0) c.getString(artistCol) else null,
                        mediaStoreAlbum = if (albumCol >= 0) c.getString(albumCol) else null,
                        mediaStoreDurationMs = if (durationCol >= 0 && !c.isNull(durationCol)) c.getLong(durationCol) else null,
                        mediaStoreTrackNumber = trackNum.takeIf { it > 0 },
                        mediaStoreYear = if (yearCol >= 0 && !c.isNull(yearCol)) c.getInt(yearCol).takeIf { it > 0 } else null,
                        mediaStoreAlbumArtUri = albumArtUri,
                    )
                )
            }
        }
        return candidates
    }

    private fun discoverSafFolder(treeUri: Uri, rootDisplayName: String): List<AudioCandidate> {
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val results = mutableListOf<AudioCandidate>()
        traverseSafNode(
            treeUri = treeUri,
            parentDocumentId = rootDocId,
            relativeFolderPath = rootDisplayName,
            depth = 0,
            out = results,
        )
        return results
    }

    private fun traverseSafNode(
        treeUri: Uri,
        parentDocumentId: String,
        relativeFolderPath: String,
        depth: Int,
        out: MutableList<AudioCandidate>,
    ) {
        if (depth > MAX_FOLDER_DEPTH) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocumentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )

        val cursor = try {
            context.contentResolver.query(childrenUri, projection, null, null, null)
        } catch (_: Throwable) {
            null
        } ?: return

        cursor.use { c ->
            val idCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

            while (c.moveToNext()) {
                val docId = if (idCol >= 0) c.getString(idCol) else continue
                val name = if (nameCol >= 0) c.getString(nameCol) else continue
                val mime = if (mimeCol >= 0) c.getString(mimeCol) else null
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    traverseSafNode(
                        treeUri = treeUri,
                        parentDocumentId = docId,
                        relativeFolderPath = "$relativeFolderPath/$name",
                        depth = depth + 1,
                        out = out,
                    )
                } else if (SupportedAudioFormats.isSupported(name, mime)) {
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    val size = if (sizeCol >= 0 && !c.isNull(sizeCol)) c.getLong(sizeCol) else 0L
                    val modMs = if (modCol >= 0 && !c.isNull(modCol)) c.getLong(modCol) else 0L
                    out.add(
                        AudioCandidate(
                            contentUri = docUri,
                            sourceType = SOURCE_SAF_FOLDER,
                            displayName = name,
                            folderPath = relativeFolderPath,
                            folderDisplayName = relativeFolderPath.substringAfterLast('/'),
                            mimeType = mime,
                            fileSizeBytes = size,
                            dateAddedSeconds = System.currentTimeMillis() / 1000L,
                            dateModifiedSeconds = modMs / 1000L,
                        )
                    )
                }
            }
        }
    }

    private fun querySingleDocument(uri: Uri): AudioCandidate? {
        return try {
            var name = uri.lastPathSegment?.substringAfterLast('/') ?: "audio_file"
            var size = 0L
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !c.isNull(nameIdx)) name = c.getString(nameIdx)
                    if (sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx)
                }
            }
            val mime = context.contentResolver.getType(uri)
            AudioCandidate(
                contentUri = uri,
                sourceType = SOURCE_SAF_FILE,
                displayName = name,
                folderPath = "Imported Files",
                folderDisplayName = "Imported Files",
                mimeType = mime,
                fileSizeBytes = size,
                dateAddedSeconds = System.currentTimeMillis() / 1000L,
                dateModifiedSeconds = System.currentTimeMillis() / 1000L,
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun cleanupOrphanedArtworkCache(activeTrackIds: Set<String>) {
        try {
            val cacheDir = File(context.filesDir, "artwork_cache")
            if (!cacheDir.isDirectory) return
            cacheDir.listFiles()?.forEach { file ->
                if (file.isFile && file.extension.equals("jpg", ignoreCase = true)) {
                    val trackId = file.nameWithoutExtension
                    if (trackId !in activeTrackIds) {
                        file.delete()
                    }
                }
            }
        } catch (_: Throwable) {
            // Best-effort cache cleanup
        }
    }
}
