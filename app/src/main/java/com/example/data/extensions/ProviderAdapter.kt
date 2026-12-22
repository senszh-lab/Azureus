package com.example.data.extensions

import com.example.data.local.InstalledExtensionDao
import com.example.data.local.InstalledExtensionEntity
import com.example.domain.model.DiscoveryEntityType
import com.example.domain.model.DiscoveryResultItem
import com.example.domain.model.ExtensionCompatibilityStatus
import com.example.domain.model.ExtensionRuntimeResult
import com.example.domain.model.InstalledExtension
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ResolvedDownloadSource(
    val downloadUrl: String,
    val expectedSha256: String? = null,
    val expectedCodec: String? = null,
    val isDrmProtected: Boolean = false,
)

/**
 * Translates Azureus discovery/metadata/download requests into Mornye JS provider calls.
 * Never fabricates missing metadata and never assumes every extension supports downloads.
 */
class ProviderAdapter(
    private val installedDao: InstalledExtensionDao,
    private val jsRuntime: ExtensionJsRuntime,
) {
    val installedExtensions: Flow<List<InstalledExtension>> =
        installedDao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun searchAcrossProviders(
        query: String,
        entityType: DiscoveryEntityType = DiscoveryEntityType.TRACK,
        providerFilterId: String? = null,
    ): Pair<List<DiscoveryResultItem>, List<String>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList<DiscoveryResultItem>() to emptyList()

        val candidates = installedDao.getAllSnapshot()
            .filter { it.isEnabled && it.includeInSearch }
            .filter { providerFilterId == null || it.id == providerFilterId }
            .sortedBy { it.priority }

        val results = mutableListOf<DiscoveryResultItem>()
        val errors = mutableListOf<String>()

        for (ext in candidates) {
            val res = searchSingleProvider(ext, trimmed, entityType)
            if (res.isSuccess && res.value != null) {
                results += res.value
            } else if (res.error != null) {
                errors += "${ext.displayName}: ${res.error}"
            }
        }
        results to errors
    }

    suspend fun searchSingleProvider(
        ext: InstalledExtensionEntity,
        query: String,
        entityType: DiscoveryEntityType,
    ): ExtensionRuntimeResult<List<DiscoveryResultItem>> = withContext(Dispatchers.IO) {
        val jsSource = readEntryScript(ext)
            ?: return@withContext ExtensionRuntimeResult(error = "Missing JS entry point on disk.")
        val perm = installedDao.getPermission(ext.id)
        val allowNetwork = perm?.allowNetwork ?: true
        val allowStorage = perm?.allowStorage ?: true
        val allowedDomains = parseStringArray(perm?.allowedDomainsJson)

        val hooks = when (entityType) {
            DiscoveryEntityType.TRACK -> listOf("customSearch", "searchTracks", "search")
            DiscoveryEntityType.ALBUM -> listOf("searchAlbums", "customSearch", "search")
            DiscoveryEntityType.ARTIST -> listOf("searchArtists", "customSearch", "search")
            DiscoveryEntityType.PLAYLIST -> listOf("searchPlaylists", "customSearch", "search")
        }

        val runtimeRes = jsRuntime.invokeProviderHook(
            extensionId = ext.id,
            jsSource = jsSource,
            hookCandidates = hooks,
            args = listOf(query, entityType.name.lowercase()),
            allowNetwork = allowNetwork,
            allowStorage = allowStorage,
            allowedDomains = allowedDomains,
        )
        if (!runtimeRes.isSuccess) {
            return@withContext ExtensionRuntimeResult(error = runtimeRes.error, logs = runtimeRes.logs)
        }
        val items = parseDiscoveryResultsJson(
            rawJson = runtimeRes.value,
            providerId = ext.id,
            providerName = ext.displayName,
            defaultType = entityType,
            providerSupportsDownload = ext.toDomain().supportsDownload && (perm?.allowDownloads ?: false),
        )
        ExtensionRuntimeResult(value = items, logs = runtimeRes.logs)
    }

    suspend fun resolveAuthorizedDownload(
        providerId: String,
        sourceTrackId: String,
    ): ExtensionRuntimeResult<ResolvedDownloadSource> = withContext(Dispatchers.IO) {
        val ext = installedDao.findById(providerId)
            ?: return@withContext ExtensionRuntimeResult(error = "Provider '$providerId' is not installed.")
        if (!ext.isEnabled) {
            return@withContext ExtensionRuntimeResult(error = "Provider '${ext.displayName}' is disabled.")
        }
        val perm = installedDao.getPermission(providerId)
        val domain = ext.toDomain()
        if (!domain.supportsDownload || perm?.allowDownloads == false) {
            return@withContext ExtensionRuntimeResult(
                error = "Provider '${ext.displayName}' does not have authorized download capability enabled."
            )
        }
        val jsSource = readEntryScript(ext)
            ?: return@withContext ExtensionRuntimeResult(error = "Missing JS entry point on disk.")

        val runtimeRes = jsRuntime.invokeProviderHook(
            extensionId = ext.id,
            jsSource = jsSource,
            hookCandidates = listOf("resolveDownload", "getDownloadUrl", "downloadTrack"),
            args = listOf(sourceTrackId),
            allowNetwork = perm?.allowNetwork ?: true,
            allowStorage = perm?.allowStorage ?: true,
            allowedDomains = parseStringArray(perm?.allowedDomainsJson),
        )
        if (!runtimeRes.isSuccess || runtimeRes.value.isNullOrBlank()) {
            return@withContext ExtensionRuntimeResult(
                error = runtimeRes.error ?: "Provider did not return a downloadable source."
            )
        }
        try {
            val obj = JSONObject(runtimeRes.value)
            val isDrm = obj.optBoolean("drm", false) || obj.optBoolean("encrypted", false)
            if (isDrm) {
                return@withContext ExtensionRuntimeResult(
                    error = "Protected/DRM streams cannot be downloaded by Azureus."
                )
            }
            val url = obj.optString("downloadUrl").ifBlank { obj.optString("url") }.trim()
            if (NetworkGuard.validateHttpsUrl(url, allowHttp = false).isFailure) {
                return@withContext ExtensionRuntimeResult(
                    error = "Provider returned an invalid or non-HTTPS download URL."
                )
            }
            ExtensionRuntimeResult(
                value = ResolvedDownloadSource(
                    downloadUrl = url,
                    expectedSha256 = obj.optString("sha256").takeIf { it.isNotBlank() && it != "null" },
                    expectedCodec = obj.optString("codec").ifBlank { obj.optString("format") }
                        .takeIf { it.isNotBlank() && it != "null" },
                    isDrmProtected = false,
                )
            )
        } catch (e: Exception) {
            ExtensionRuntimeResult(error = "Malformed download resolution payload: ${e.message}")
        }
    }

    internal fun parseDiscoveryResultsJson(
        rawJson: String?,
        providerId: String,
        providerName: String,
        defaultType: DiscoveryEntityType,
        providerSupportsDownload: Boolean,
    ): List<DiscoveryResultItem> {
        if (rawJson.isNullOrBlank()) return emptyList()
        val array = try {
            val trimmed = rawJson.trim()
            when {
                trimmed.startsWith("[") -> JSONArray(trimmed)
                trimmed.startsWith("{") -> {
                    val obj = JSONObject(trimmed)
                    obj.optJSONArray("items")
                        ?: obj.optJSONArray("results")
                        ?: obj.optJSONArray("tracks")
                        ?: JSONArray().put(obj)
                }
                else -> return emptyList()
            }
        } catch (_: Exception) {
            return emptyList()
        }

        val out = mutableListOf<DiscoveryResultItem>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val title = obj.optString("title").ifBlank { obj.optString("name") }.trim()
            if (title.isEmpty()) continue
            val id = obj.optString("id").ifBlank { "${providerId}_${title.hashCode()}" }.trim()
            val durationMs = when {
                obj.has("durationMs") -> obj.optLong("durationMs").takeIf { it > 0L }
                obj.has("duration_ms") -> obj.optLong("duration_ms").takeIf { it > 0L }
                obj.has("duration") -> {
                    val d = obj.optLong("duration")
                    when {
                        d <= 0L -> null
                        d < 10_000L -> d * 1000L // seconds -> ms
                        else -> d
                    }
                }
                else -> null
            }
            val artworkUrl = obj.optString("artworkUrl")
                .ifBlank { obj.optString("cover") }
                .ifBlank { obj.optString("image") }
                .takeIf { it.isNotBlank() && it != "null" && NetworkGuard.validateHttpsUrl(it).isSuccess }

            out += DiscoveryResultItem(
                id = id,
                providerId = providerId,
                providerName = providerName,
                type = defaultType,
                title = title,
                artist = obj.optString("artist").takeIf { it.isNotBlank() && it != "null" },
                album = obj.optString("album").takeIf { it.isNotBlank() && it != "null" },
                durationMs = durationMs,
                artworkUrl = artworkUrl,
                audioFormat = obj.optString("format").ifBlank { obj.optString("codec") }
                    .takeIf { it.isNotBlank() && it != "null" },
                qualityLabel = obj.optString("quality").takeIf { it.isNotBlank() && it != "null" },
                externalUrl = obj.optString("url").takeIf { it.isNotBlank() && it != "null" },
                supportsDownload = providerSupportsDownload && obj.optBoolean("downloadable", true),
                isLosslessVerified = false, // Never claim lossless until actual downloaded bytes are inspected
                rawMetadataJson = obj.toString(),
            )
        }
        return out
    }

    private fun readEntryScript(ext: InstalledExtensionEntity): String? {
        val manifest = MornyeRegistryParser.parseManifest(ext.manifestJson).getOrNull() ?: return null
        val entryFile = File(ext.installDir, manifest.entryPoint)
        val rootCanonical = File(ext.installDir).canonicalFile
        if (!entryFile.exists() || !entryFile.canonicalFile.startsWith(rootCanonical)) return null
        return entryFile.readText(Charsets.UTF_8)
    }

    private fun InstalledExtensionEntity.toDomain(): InstalledExtension {
        val status = runCatching { ExtensionCompatibilityStatus.valueOf(compatibilityStatus) }
            .getOrDefault(ExtensionCompatibilityStatus.PARTIAL)
        return InstalledExtension(
            id = id,
            repositoryId = repositoryId,
            name = name,
            displayName = displayName,
            version = version,
            description = description,
            author = author,
            category = category,
            tags = parseStringArray(tagsJson),
            sha256 = sha256,
            minAppVersion = minAppVersion,
            installDir = installDir,
            iconPath = iconPath,
            isEnabled = isEnabled,
            includeInSearch = includeInSearch,
            priority = priority,
            types = parseStringArray(typesJson),
            compatibilityStatus = status,
            compatibilitySummary = compatibilitySummary,
            installedAtMs = installedAtMs,
            updatedAtMs = updatedAtMs,
            previousVersion = previousVersion,
            previousInstallDir = previousInstallDir,
        )
    }

    private fun parseStringArray(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
