package com.example.domain.model

object MornyeOfficialConfig {
    const val OFFICIAL_REPO_ID = "mornye_official"
    const val OFFICIAL_REPO_NAME = "Official Mornye Extensions"
    const val OFFICIAL_REPO_URL = "https://github.com/mornyeapp/Mornye-Extension"
    const val OFFICIAL_REGISTRY_URL = "https://raw.githubusercontent.com/mornyeapp/Mornye-Extension/main/registry.json"
    const val JS_RUNTIME_ENGINE = "Mozilla Rhino (Interpreted)"
    const val JS_RUNTIME_VERSION = "1.8.0"
    const val SFLX_PACKAGE_FORMAT = ".sflx"
    const val MAX_REGISTRY_BYTES = 4 * 1024 * 1024 // 4 MB
    const val MAX_SFLX_BYTES = 16 * 1024 * 1024 // 16 MB
    const val MAX_UNCOMPRESSED_SFLX_BYTES = 32 * 1024 * 1024L // 32 MB zip-bomb ceiling
    const val MAX_SFLX_ENTRIES = 256
    const val MAX_HTTP_RESPONSE_BYTES = 2 * 1024 * 1024 // 2 MB per JS host HTTP call
}

enum class ExtensionCategory(val label: String, val filterKey: String) {
    ALL("All Extensions", "all"),
    MUSIC_PROVIDERS("Music Providers", "music_providers"),
    METADATA("Metadata", "metadata"),
    SEARCH("Search", "search"),
    DOWNLOADS("Downloads", "downloads"),
    INSTALLED("Installed", "installed"),
    UPDATES("Updates", "updates"),
}

enum class ExtensionCompatibilityStatus(val label: String) {
    COMPATIBLE("Compatible"),
    PARTIAL("Partial Subset"),
    UNSUPPORTED_RUNTIME("Unsupported Runtime"),
    INCOMPATIBLE_MANIFEST("Incompatible"),
    ;
}

data class ExtensionCompatibilityReport(
    val status: ExtensionCompatibilityStatus,
    val runtime: String,
    val supportedApis: List<String>,
    val unsupportedFeatures: List<String>,
    val summary: String,
) {
    val canInstall: Boolean get() = status != ExtensionCompatibilityStatus.UNSUPPORTED_RUNTIME &&
        status != ExtensionCompatibilityStatus.INCOMPATIBLE_MANIFEST
}

data class ExtensionRepositoryInfo(
    val id: String,
    val name: String,
    val registryUrl: String,
    val sourceUrl: String? = null,
    val isOfficial: Boolean = false,
    val enabled: Boolean = true,
    val schemaVersion: Int? = null,
    val extensionCount: Int = 0,
    val lastSyncedAtMs: Long? = null,
    val lastUpdatedLabel: String? = null,
    val lastError: String? = null,
)

data class RegistryExtensionEntry(
    val repositoryId: String,
    val id: String,
    val name: String,
    val displayName: String,
    val version: String,
    val description: String,
    val author: String?,
    val downloadUrl: String,
    val sha256: String,
    val category: String,
    val tags: List<String>,
    val iconUrl: String?,
    val minAppVersion: String?,
    val updatedAt: String?,
    val runtime: String,
    val downloads: Int = 0,
) {
    val isPythonRuntime: Boolean
        get() = runtime.equals("python", ignoreCase = true) ||
            tags.any { it.equals("python", ignoreCase = true) && !runtime.equals("javascript", ignoreCase = true) }

    val supportsDownloads: Boolean
        get() = category.equals("download", ignoreCase = true) ||
            category.equals("downloads", ignoreCase = true) ||
            tags.any { it.equals("download", ignoreCase = true) }

    val supportsMetadata: Boolean
        get() = category.equals("integration", ignoreCase = true) ||
            category.equals("metadata", ignoreCase = true) ||
            tags.any { it.equals("metadata", ignoreCase = true) }

    val supportsSearch: Boolean
        get() = tags.any { it.equals("search", ignoreCase = true) } || supportsMetadata || supportsDownloads
}

data class ExtensionManifest(
    val name: String,
    val displayName: String,
    val version: String,
    val description: String,
    val author: String?,
    val types: List<String>,
    val minAppVersion: String?,
    val iconFile: String?,
    val entryPoint: String = "index.js",
    val allowedDomains: List<String> = emptyList(),
    val urlHandlers: List<String> = emptyList(),
    val runtime: String = "javascript",
) {
    val supportsMetadata: Boolean
        get() = types.any { it.contains("metadata", ignoreCase = true) || it.contains("search", ignoreCase = true) }
    val supportsDownload: Boolean
        get() = types.any { it.contains("download", ignoreCase = true) }
    val supportsLyrics: Boolean
        get() = types.any { it.contains("lyrics", ignoreCase = true) }
}

data class ExtensionPermissionState(
    val extensionId: String,
    val allowNetwork: Boolean = true,
    val allowStorage: Boolean = true,
    val allowDownloads: Boolean = false,
    val allowedDomains: List<String> = emptyList(),
)

data class InstalledExtension(
    val id: String,
    val repositoryId: String,
    val name: String,
    val displayName: String,
    val version: String,
    val description: String,
    val author: String?,
    val category: String,
    val tags: List<String>,
    val sha256: String,
    val minAppVersion: String?,
    val installDir: String,
    val iconPath: String?,
    val isEnabled: Boolean,
    val includeInSearch: Boolean,
    val priority: Int,
    val types: List<String>,
    val compatibilityStatus: ExtensionCompatibilityStatus,
    val compatibilitySummary: String,
    val installedAtMs: Long,
    val updatedAtMs: Long,
    val previousVersion: String? = null,
    val previousInstallDir: String? = null,
) {
    val supportsDownload: Boolean
        get() = types.any { it.contains("download", ignoreCase = true) } ||
            category.equals("download", ignoreCase = true)
}

enum class ExtensionInstallState {
    NOT_INSTALLED,
    INSTALLING,
    INSTALLED,
    UPDATE_AVAILABLE,
    UNSUPPORTED,
}

data class ExtensionCatalogItem(
    val entry: RegistryExtensionEntry,
    val installed: InstalledExtension? = null,
    val installState: ExtensionInstallState,
    val compatibility: ExtensionCompatibilityReport,
)

enum class DiscoveryEntityType(val label: String) {
    TRACK("Track"),
    ALBUM("Album"),
    ARTIST("Artist"),
    PLAYLIST("Playlist"),
}

data class DiscoveryResultItem(
    val id: String,
    val providerId: String,
    val providerName: String,
    val type: DiscoveryEntityType,
    val title: String,
    val artist: String?,
    val album: String?,
    val durationMs: Long?,
    val artworkUrl: String?,
    val audioFormat: String?,
    val qualityLabel: String?,
    val externalUrl: String?,
    val supportsDownload: Boolean,
    val isLosslessVerified: Boolean = false,
    val rawMetadataJson: String? = null,
)

enum class DownloadStatus(val label: String) {
    QUEUED("Queued"),
    RUNNING("Downloading"),
    PAUSED("Paused"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled"),
    ;
}

data class ExtensionDownloadItem(
    val id: String,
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
    val status: DownloadStatus,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val localFilePath: String?,
    val importedTrackId: String?,
    val errorMessage: String?,
    val createdAtMs: Long,
    val updatedAtMs: Long,
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class ExtensionRuntimeResult<T>(
    val value: T? = null,
    val error: String? = null,
    val logs: List<String> = emptyList(),
) {
    val isSuccess: Boolean get() = error == null
}
