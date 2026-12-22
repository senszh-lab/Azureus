package com.example.data.extensions

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.local.AzureusDatabase
import com.example.data.scanner.AudioHeaderParser
import com.example.data.scanner.MusicScanner
import com.example.domain.model.AudioCodec
import com.example.domain.model.DownloadStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * WorkManager background worker performing authorized audio downloads with HTTP Range
 * resume support, SHA-256 verification, real header inspection, and automatic Library import.
 */
class ExtensionDownloadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val downloadId = inputData.getString(KEY_DOWNLOAD_ID) ?: return@withContext Result.failure()
        val db = AzureusDatabase.getInstance(applicationContext)
        val dao = db.extensionDownloadDao()
        val record = dao.findById(downloadId) ?: return@withContext Result.failure()

        if (record.status == DownloadStatus.CANCELLED.name || record.status == DownloadStatus.PAUSED.name) {
            return@withContext Result.success()
        }

        val urlCheck = NetworkGuard.validateHttpsUrl(record.downloadUrl, allowHttp = false, resolveDns = true)
        if (urlCheck.isFailure) {
            dao.updateStatus(downloadId, DownloadStatus.FAILED.name, urlCheck.exceptionOrNull()?.message, System.currentTimeMillis())
            return@withContext Result.failure()
        }

        val downloadsDir = File(applicationContext.filesDir, "downloads").apply { mkdirs() }
        val ext = guessExtension(record.expectedCodec, record.downloadUrl)
        val partFile = File(downloadsDir, "$downloadId.part")
        val finalFile = File(downloadsDir, "$downloadId.$ext")

        val resumeOffset = if (partFile.exists()) partFile.length() else 0L
        dao.updateProgress(downloadId, DownloadStatus.RUNNING.name, resumeOffset, record.totalBytes, System.currentTimeMillis())

        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        try {
            val reqBuilder = Request.Builder()
                .url(record.downloadUrl)
                .header("User-Agent", "AzureusMusicPlayer/1.0")
            if (resumeOffset > 0L) {
                reqBuilder.header("Range", "bytes=$resumeOffset-")
            }

            client.newCall(reqBuilder.build()).execute().use { response ->
                if (!response.isSuccessful && response.code != 206) {
                    dao.updateStatus(
                        downloadId,
                        DownloadStatus.FAILED.name,
                        "HTTP ${response.code} downloading audio file.",
                        System.currentTimeMillis(),
                    )
                    return@withContext Result.retry()
                }
                val body = response.body ?: run {
                    dao.updateStatus(downloadId, DownloadStatus.FAILED.name, "Empty download body.", System.currentTimeMillis())
                    return@withContext Result.failure()
                }

                val isResumed = response.code == 206 && resumeOffset > 0L
                val totalExpected = if (isResumed) {
                    resumeOffset + body.contentLength().coerceAtLeast(0L)
                } else {
                    body.contentLength().coerceAtLeast(0L)
                }
                if (totalExpected > MAX_AUDIO_DOWNLOAD_BYTES) {
                    dao.updateStatus(downloadId, DownloadStatus.FAILED.name, "File exceeds 250 MB safety limit.", System.currentTimeMillis())
                    return@withContext Result.failure()
                }

                var written = if (isResumed) resumeOffset else 0L
                var lastPersistMs = 0L

                FileOutputStream(partFile, isResumed).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    body.byteStream().use { input ->
                        while (true) {
                            if (isStopped) {
                                dao.updateProgress(downloadId, DownloadStatus.PAUSED.name, written, totalExpected, System.currentTimeMillis())
                                return@withContext Result.success()
                            }
                            val latest = dao.findById(downloadId)
                            if (latest?.status == DownloadStatus.PAUSED.name || latest?.status == DownloadStatus.CANCELLED.name) {
                                return@withContext Result.success()
                            }
                            val read = input.read(buffer)
                            if (read <= 0) break
                            written += read
                            if (written > MAX_AUDIO_DOWNLOAD_BYTES) {
                                dao.updateStatus(downloadId, DownloadStatus.FAILED.name, "File exceeded 250 MB safety limit.", System.currentTimeMillis())
                                return@withContext Result.failure()
                            }
                            output.write(buffer, 0, read)
                            val now = System.currentTimeMillis()
                            if (now - lastPersistMs >= 250L) {
                                lastPersistMs = now
                                dao.updateProgress(downloadId, DownloadStatus.RUNNING.name, written, totalExpected, now)
                            }
                        }
                    }
                }

                // Verify SHA-256 checksum if provided by the provider
                if (!record.expectedSha256.isNullOrBlank()) {
                    val actualSha = NetworkGuard.sha256Hex(partFile.readBytes())
                    if (!actualSha.equals(record.expectedSha256, ignoreCase = true)) {
                        partFile.delete()
                        dao.updateStatus(downloadId, DownloadStatus.FAILED.name, "Integrity check failed (SHA-256 mismatch).", System.currentTimeMillis())
                        return@withContext Result.failure()
                    }
                }

                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }

                // Inspect actual audio header bytes — never claim lossless without verification
                val headerBytes = finalFile.inputStream().use { stream ->
                    val buf = ByteArray(256 * 1024)
                    val read = stream.read(buf)
                    if (read > 0) buf.copyOf(read) else ByteArray(0)
                }
                val header = AudioHeaderParser.parseBytes(headerBytes, finalFile.extension)
                val codec = header.codec ?: AudioCodec.UNKNOWN
                val isLosslessVerified = codec.isLosslessCodec

                // Automatically index downloaded track into Azureus local Room library
                val scanner = MusicScanner(
                    context = applicationContext,
                    trackDao = db.trackDao(),
                    folderDao = db.scannedFolderDao(),
                )
                scanner.importIndividualFiles(listOf(Uri.fromFile(finalFile)))
                val importedTrack = db.trackDao().findByContentUri(Uri.fromFile(finalFile).toString())

                dao.upsert(
                    record.copy(
                        status = DownloadStatus.COMPLETED.name,
                        bytesDownloaded = finalFile.length(),
                        totalBytes = finalFile.length(),
                        localFilePath = finalFile.absolutePath,
                        verifiedCodec = codec.displayName,
                        verifiedLossless = isLosslessVerified,
                        importedTrackId = importedTrack?.id,
                        errorMessage = null,
                        updatedAtMs = System.currentTimeMillis(),
                    )
                )
                Result.success()
            }
        } catch (e: Exception) {
            dao.updateStatus(
                downloadId,
                DownloadStatus.FAILED.name,
                e.message ?: "Download error",
                System.currentTimeMillis(),
            )
            Result.failure()
        }
    }

    private fun guessExtension(codec: String?, url: String): String {
        val c = codec?.lowercase().orEmpty()
        return when {
            c.contains("flac") -> "flac"
            c.contains("wav") -> "wav"
            c.contains("alac") || c.contains("m4a") -> "m4a"
            c.contains("mp3") -> "mp3"
            c.contains("aac") -> "aac"
            c.contains("ogg") || c.contains("opus") -> "ogg"
            else -> url.substringAfterLast('.').substringBefore('?').lowercase()
                .takeIf { it in setOf("flac", "wav", "m4a", "mp3", "aac", "ogg") } ?: "m4a"
        }
    }

    companion object {
        const val KEY_DOWNLOAD_ID = "download_id"
        const val MAX_AUDIO_DOWNLOAD_BYTES = 250L * 1024L * 1024L
    }
}
