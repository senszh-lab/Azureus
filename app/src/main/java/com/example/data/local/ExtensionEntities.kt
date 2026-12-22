package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "repositories")
data class RepositoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val registryUrl: String,
    val sourceUrl: String?,
    val isOfficial: Boolean,
    val enabled: Boolean,
    val schemaVersion: Int?,
    val lastSyncedAtMs: Long?,
    val lastUpdatedLabel: String?,
    val lastError: String?,
    val cachedJson: String?,
)

@Entity(
    tableName = "registry_extensions",
    primaryKeys = ["repositoryId", "extensionId"],
    indices = [
        Index(value = ["repositoryId"]),
        Index(value = ["category"]),
    ],
)
data class RegistryExtensionEntity(
    val repositoryId: String,
    val extensionId: String,
    val name: String,
    val displayName: String,
    val version: String,
    val description: String,
    val author: String?,
    val downloadUrl: String,
    val sha256: String,
    val category: String,
    val tagsJson: String,
    val iconUrl: String?,
    val minAppVersion: String?,
    val updatedAt: String?,
    val runtime: String,
    val downloads: Int,
)

@Entity(
    tableName = "installed_extensions",
    indices = [
        Index(value = ["priority"]),
        Index(value = ["isEnabled"]),
    ],
)
data class InstalledExtensionEntity(
    @PrimaryKey val id: String,
    val repositoryId: String,
    val name: String,
    val displayName: String,
    val version: String,
    val description: String,
    val author: String?,
    val category: String,
    val tagsJson: String,
    val sha256: String,
    val minAppVersion: String?,
    val installDir: String,
    val iconPath: String?,
    val manifestJson: String,
    val typesJson: String,
    val isEnabled: Boolean,
    val includeInSearch: Boolean,
    val priority: Int,
    val compatibilityStatus: String,
    val compatibilitySummary: String,
    val installedAtMs: Long,
    val updatedAtMs: Long,
    val previousVersion: String?,
    val previousInstallDir: String?,
)

@Entity(tableName = "extension_permissions")
data class ExtensionPermissionEntity(
    @PrimaryKey val extensionId: String,
    val allowNetwork: Boolean,
    val allowStorage: Boolean,
    val allowDownloads: Boolean,
    val allowedDomainsJson: String,
)

@Entity(
    tableName = "extension_storage",
    primaryKeys = ["extensionId", "storageKey"],
    indices = [Index(value = ["extensionId"])],
)
data class ExtensionStorageEntity(
    val extensionId: String,
    val storageKey: String,
    val storageValue: String,
    val updatedAtMs: Long,
)

@Entity(
    tableName = "extension_downloads",
    indices = [
        Index(value = ["status"]),
        Index(value = ["providerId", "sourceTrackId"]),
        Index(value = ["createdAtMs"]),
    ],
)
data class ExtensionDownloadEntity(
    @PrimaryKey val id: String,
    val providerId: String,
    val providerName: String,
    val sourceTrackId: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val artworkUrl: String?,
    val downloadUrl: String,
    val expectedSha256: String?,
    val expectedCodec: String?,
    val verifiedCodec: String?,
    val verifiedLossless: Boolean?,
    val status: String,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val localFilePath: String?,
    val importedTrackId: String?,
    val errorMessage: String?,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)
