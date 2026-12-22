package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface RepositoryDao {
    @Query("SELECT * FROM repositories ORDER BY isOfficial DESC, name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<RepositoryEntity>>

    @Query("SELECT * FROM repositories")
    suspend fun getAllSnapshot(): List<RepositoryEntity>

    @Query("SELECT * FROM repositories WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): RepositoryEntity?

    @Query("SELECT * FROM repositories WHERE registryUrl = :url LIMIT 1")
    suspend fun findByUrl(url: String): RepositoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(repo: RepositoryEntity)

    @Query("DELETE FROM repositories WHERE id = :id AND isOfficial = 0")
    suspend fun deleteCustomById(id: String)

    @Query("DELETE FROM registry_extensions WHERE repositoryId = :repositoryId")
    suspend fun clearEntriesForRepo(repositoryId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEntries(entries: List<RegistryExtensionEntity>)

    @Query("SELECT * FROM registry_extensions ORDER BY displayName COLLATE NOCASE ASC")
    fun observeAllEntries(): Flow<List<RegistryExtensionEntity>>

    @Query("SELECT * FROM registry_extensions WHERE repositoryId = :repositoryId ORDER BY displayName COLLATE NOCASE ASC")
    suspend fun getEntriesForRepo(repositoryId: String): List<RegistryExtensionEntity>

    @Transaction
    suspend fun replaceRepoEntries(repositoryId: String, entries: List<RegistryExtensionEntity>) {
        clearEntriesForRepo(repositoryId)
        if (entries.isNotEmpty()) {
            upsertEntries(entries)
        }
    }
}

@Dao
interface InstalledExtensionDao {
    @Query("SELECT * FROM installed_extensions ORDER BY priority ASC, displayName COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<InstalledExtensionEntity>>

    @Query("SELECT * FROM installed_extensions ORDER BY priority ASC, displayName COLLATE NOCASE ASC")
    suspend fun getAllSnapshot(): List<InstalledExtensionEntity>

    @Query("SELECT * FROM installed_extensions WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): InstalledExtensionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: InstalledExtensionEntity)

    @Query("UPDATE installed_extensions SET isEnabled = :enabled, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean, updatedAtMs: Long)

    @Query("UPDATE installed_extensions SET includeInSearch = :include, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun setIncludeInSearch(id: String, include: Boolean, updatedAtMs: Long)

    @Query("UPDATE installed_extensions SET priority = :priority, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun setPriority(id: String, priority: Int, updatedAtMs: Long)

    @Query("DELETE FROM installed_extensions WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM extension_permissions WHERE extensionId = :extensionId LIMIT 1")
    suspend fun getPermission(extensionId: String): ExtensionPermissionEntity?

    @Query("SELECT * FROM extension_permissions")
    fun observeAllPermissions(): Flow<List<ExtensionPermissionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPermission(permission: ExtensionPermissionEntity)

    @Query("DELETE FROM extension_permissions WHERE extensionId = :extensionId")
    suspend fun deletePermission(extensionId: String)

    @Query("SELECT storageValue FROM extension_storage WHERE extensionId = :extensionId AND storageKey = :key LIMIT 1")
    suspend fun getStorageValue(extensionId: String, key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putStorageValue(entry: ExtensionStorageEntity)

    @Query("DELETE FROM extension_storage WHERE extensionId = :extensionId AND storageKey = :key")
    suspend fun removeStorageKey(extensionId: String, key: String)

    @Query("DELETE FROM extension_storage WHERE extensionId = :extensionId")
    suspend fun clearStorageForExtension(extensionId: String)
}

@Dao
interface ExtensionDownloadDao {
    @Query("SELECT * FROM extension_downloads ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<ExtensionDownloadEntity>>

    @Query("SELECT * FROM extension_downloads WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): ExtensionDownloadEntity?

    @Query("SELECT * FROM extension_downloads WHERE providerId = :providerId AND sourceTrackId = :sourceTrackId AND status IN ('QUEUED', 'RUNNING', 'PAUSED', 'COMPLETED') LIMIT 1")
    suspend fun findExistingActiveOrCompleted(providerId: String, sourceTrackId: String): ExtensionDownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ExtensionDownloadEntity)

    @Query("UPDATE extension_downloads SET status = :status, bytesDownloaded = :bytes, totalBytes = :total, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun updateProgress(id: String, status: String, bytes: Long, total: Long, updatedAtMs: Long)

    @Query("UPDATE extension_downloads SET status = :status, errorMessage = :errorMessage, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, errorMessage: String?, updatedAtMs: Long)

    @Query("DELETE FROM extension_downloads WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM extension_downloads WHERE status IN ('COMPLETED', 'CANCELLED', 'FAILED')")
    suspend fun clearFinished()
}
