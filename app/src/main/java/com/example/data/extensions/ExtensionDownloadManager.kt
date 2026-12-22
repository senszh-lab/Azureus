package com.example.data.extensions

import android.content.Context
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.local.ExtensionDownloadDao
import com.example.data.local.ExtensionDownloadEntity
import com.example.domain.model.DiscoveryResultItem
import com.example.domain.model.DownloadStatus
import com.example.domain.model.ExtensionDownloadItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Coordinates authorized extension downloads, duplicate detection, pause/resume/cancel/retry,
 * and WorkManager scheduling.
 */
class ExtensionDownloadManager(
    private val context: Context,
    private val downloadDao: ExtensionDownloadDao,
    private val workManager: WorkManager? = runCatching { WorkManager.getInstance(context) }.getOrNull(),
) {
    val downloads: Flow<List<ExtensionDownloadItem>> =
        downloadDao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun enqueueDownload(
        item: DiscoveryResultItem,
        resolved: ResolvedDownloadSource,
    ): Result<ExtensionDownloadItem> = withContext(Dispatchers.IO) {
        if (resolved.isDrmProtected) {
            return@withContext Result.failure(SecurityException("DRM-protected streams cannot be downloaded."))
        }
        val urlCheck = NetworkGuard.validateHttpsUrl(resolved.downloadUrl, allowHttp = false)
        if (urlCheck.isFailure) {
            return@withContext Result.failure(urlCheck.exceptionOrNull()!!)
        }

        val existing = downloadDao.findExistingActiveOrCompleted(item.providerId, item.id)
        if (existing != null) {
            return@withContext Result.failure(
                IllegalStateException("Track is already ${existing.status.lowercase()} in Downloads.")
            )
        }

        val now = System.currentTimeMillis()
        val id = "dl_${NetworkGuard.sha256Hex("${item.providerId}:${item.id}".toByteArray()).take(16)}"
        val entity = ExtensionDownloadEntity(
            id = id,
            providerId = item.providerId,
            providerName = item.providerName,
            sourceTrackId = item.id,
            title = item.title,
            artist = item.artist,
            album = item.album,
            artworkUrl = item.artworkUrl,
            downloadUrl = resolved.downloadUrl,
            expectedSha256 = resolved.expectedSha256,
            expectedCodec = resolved.expectedCodec ?: item.audioFormat,
            verifiedCodec = null,
            verifiedLossless = null,
            status = DownloadStatus.QUEUED.name,
            bytesDownloaded = 0L,
            totalBytes = 0L,
            localFilePath = null,
            importedTrackId = null,
            errorMessage = null,
            createdAtMs = now,
            updatedAtMs = now,
        )
        downloadDao.upsert(entity)
        scheduleWorker(id)
        Result.success(entity.toDomain())
    }

    suspend fun pauseDownload(id: String) = withContext(Dispatchers.IO) {
        downloadDao.updateStatus(id, DownloadStatus.PAUSED.name, null, System.currentTimeMillis())
        workManager?.cancelUniqueWork(uniqueWorkName(id))
    }

    suspend fun resumeDownload(id: String) = withContext(Dispatchers.IO) {
        downloadDao.updateStatus(id, DownloadStatus.QUEUED.name, null, System.currentTimeMillis())
        scheduleWorker(id)
    }

    suspend fun retryDownload(id: String) = withContext(Dispatchers.IO) {
        val current = downloadDao.findById(id) ?: return@withContext
        downloadDao.updateProgress(id, DownloadStatus.QUEUED.name, current.bytesDownloaded, current.totalBytes, System.currentTimeMillis())
        downloadDao.updateStatus(id, DownloadStatus.QUEUED.name, null, System.currentTimeMillis())
        scheduleWorker(id)
    }

    suspend fun cancelDownload(id: String) = withContext(Dispatchers.IO) {
        downloadDao.updateStatus(id, DownloadStatus.CANCELLED.name, null, System.currentTimeMillis())
        workManager?.cancelUniqueWork(uniqueWorkName(id))
        val partFile = File(File(context.filesDir, "downloads"), "$id.part")
        if (partFile.exists()) partFile.delete()
    }

    suspend fun removeHistoryItem(id: String) = withContext(Dispatchers.IO) {
        workManager?.cancelUniqueWork(uniqueWorkName(id))
        downloadDao.deleteById(id)
    }

    suspend fun clearFinished() = withContext(Dispatchers.IO) {
        downloadDao.clearFinished()
    }

    private fun scheduleWorker(id: String) {
        val wm = workManager ?: return
        val request = OneTimeWorkRequestBuilder<ExtensionDownloadWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setInputData(
                Data.Builder()
                    .putString(ExtensionDownloadWorker.KEY_DOWNLOAD_ID, id)
                    .build()
            )
            .build()
        wm.enqueueUniqueWork(uniqueWorkName(id), ExistingWorkPolicy.REPLACE, request)
    }

    private fun uniqueWorkName(id: String) = "azureus_ext_dl_$id"

    private fun ExtensionDownloadEntity.toDomain() = ExtensionDownloadItem(
        id = id,
        providerId = providerId,
        providerName = providerName,
        sourceTrackId = sourceTrackId,
        title = title,
        artist = artist,
        album = album,
        artworkUrl = artworkUrl,
        downloadUrl = downloadUrl,
        expectedSha256 = expectedSha256,
        expectedCodec = expectedCodec,
        verifiedCodec = verifiedCodec,
        verifiedLossless = verifiedLossless,
        status = runCatching { DownloadStatus.valueOf(status) }.getOrDefault(DownloadStatus.FAILED),
        bytesDownloaded = bytesDownloaded,
        totalBytes = totalBytes,
        localFilePath = localFilePath,
        importedTrackId = importedTrackId,
        errorMessage = errorMessage,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
    )
}
