package com.example.data.extensions

import com.example.data.local.RegistryExtensionEntity
import com.example.data.local.RepositoryDao
import com.example.data.local.RepositoryEntity
import com.example.domain.model.ExtensionRepositoryInfo
import com.example.domain.model.MornyeOfficialConfig
import com.example.domain.model.RegistryExtensionEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.util.concurrent.TimeUnit

interface RegistryHttpTransport {
    suspend fun fetchText(url: String, maxBytes: Int): Result<String>
}

class OkHttpRegistryTransport(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build(),
) : RegistryHttpTransport {
    override suspend fun fetchText(url: String, maxBytes: Int): Result<String> = withContext(Dispatchers.IO) {
        val validated = NetworkGuard.validateHttpsUrl(url, allowHttp = false, resolveDns = true)
        if (validated.isFailure) return@withContext Result.failure(validated.exceptionOrNull()!!)

        try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "AzureusMusicPlayer/1.0")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${response.code} fetching registry."))
                }
                val body = response.body ?: return@withContext Result.failure(IllegalStateException("Empty registry response."))
                val bytes = NetworkGuard.readBoundedBytes(body.byteStream(), maxBytes)
                Result.success(bytes.toString(Charsets.UTF_8))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

/**
 * Manages the preconfigured official Mornye Extension repository and optional
 * validated user-added repositories, caching parsed entries in Room.
 */
class RepositoryManager(
    private val repositoryDao: RepositoryDao,
    private val transport: RegistryHttpTransport = OkHttpRegistryTransport(),
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    val repositories: Flow<List<ExtensionRepositoryInfo>> =
        combine(
            repositoryDao.observeAll(),
            repositoryDao.observeAllEntries(),
        ) { repos, entries ->
            val counts = entries.groupingBy { it.repositoryId }.eachCount()
            repos.map { entity ->
                ExtensionRepositoryInfo(
                    id = entity.id,
                    name = entity.name,
                    registryUrl = entity.registryUrl,
                    sourceUrl = entity.sourceUrl,
                    isOfficial = entity.isOfficial,
                    enabled = entity.enabled,
                    schemaVersion = entity.schemaVersion,
                    extensionCount = counts[entity.id] ?: 0,
                    lastSyncedAtMs = entity.lastSyncedAtMs,
                    lastUpdatedLabel = entity.lastUpdatedLabel,
                    lastError = entity.lastError,
                )
            }
        }

    val registryEntries: Flow<List<RegistryExtensionEntry>> =
        repositoryDao.observeAllEntries().combine(repositoryDao.observeAll()) { entries, repos ->
            val enabledIds = repos.filter { it.enabled }.map { it.id }.toSet()
            entries
                .filter { it.repositoryId in enabledIds }
                .map { it.toDomain() }
        }

    suspend fun ensureOfficialRepositorySeeded() = withContext(Dispatchers.IO) {
        if (repositoryDao.findById(MornyeOfficialConfig.OFFICIAL_REPO_ID) == null) {
            repositoryDao.upsert(
                RepositoryEntity(
                    id = MornyeOfficialConfig.OFFICIAL_REPO_ID,
                    name = MornyeOfficialConfig.OFFICIAL_REPO_NAME,
                    registryUrl = MornyeOfficialConfig.OFFICIAL_REGISTRY_URL,
                    sourceUrl = MornyeOfficialConfig.OFFICIAL_REPO_URL,
                    isOfficial = true,
                    enabled = true,
                    schemaVersion = null,
                    lastSyncedAtMs = null,
                    lastUpdatedLabel = null,
                    lastError = null,
                    cachedJson = null,
                )
            )
        }
    }

    suspend fun refreshRepository(repositoryId: String): Result<ParsedMornyeRegistry> = withContext(Dispatchers.IO) {
        ensureOfficialRepositorySeeded()
        val repo = repositoryDao.findById(repositoryId)
            ?: return@withContext Result.failure(IllegalArgumentException("Repository '$repositoryId' not found."))

        val fetchResult = transport.fetchText(repo.registryUrl, MornyeOfficialConfig.MAX_REGISTRY_BYTES)
        if (fetchResult.isFailure) {
            val message = fetchResult.exceptionOrNull()?.message ?: "Network error while syncing repository."
            repositoryDao.upsert(repo.copy(lastError = message))
            return@withContext Result.failure(fetchResult.exceptionOrNull()!!)
        }

        val rawJson = fetchResult.getOrThrow()
        val parseResult = MornyeRegistryParser.parseRegistry(rawJson, repo.id, repo.registryUrl)
        if (parseResult.isFailure) {
            val message = parseResult.exceptionOrNull()?.message ?: "Invalid repository registry."
            repositoryDao.upsert(repo.copy(lastError = message))
            return@withContext Result.failure(parseResult.exceptionOrNull()!!)
        }

        val parsed = parseResult.getOrThrow()
        val entities = parsed.extensions.map { it.toEntity() }
        repositoryDao.replaceRepoEntries(repo.id, entities)
        repositoryDao.upsert(
            repo.copy(
                schemaVersion = parsed.schemaVersion,
                lastSyncedAtMs = clockMs(),
                lastUpdatedLabel = parsed.updatedAt,
                lastError = if (parsed.rejectedPythonCount > 0) {
                    "Skipped ${parsed.rejectedPythonCount} Python runtime extension(s) (unsupported)."
                } else {
                    null
                },
                cachedJson = rawJson,
            )
        )
        Result.success(parsed)
    }

    suspend fun refreshAllEnabled(): Map<String, Result<ParsedMornyeRegistry>> = withContext(Dispatchers.IO) {
        ensureOfficialRepositorySeeded()
        repositoryDao.getAllSnapshot()
            .filter { it.enabled }
            .associate { repo -> repo.id to refreshRepository(repo.id) }
    }

    suspend fun addCustomRepository(name: String, registryUrl: String): Result<ExtensionRepositoryInfo> =
        withContext(Dispatchers.IO) {
            val trimmedUrl = registryUrl.trim()
            val trimmedName = name.trim().ifBlank { "Custom Repository" }
            if (MornyeRegistryParser.isPythonRegistryUrl(trimmedUrl)) {
                return@withContext Result.failure(
                    IllegalArgumentException("Python registries are not supported. Provide a JavaScript Mornye registry.json URL.")
                )
            }
            val urlCheck = NetworkGuard.validateHttpsUrl(trimmedUrl, allowHttp = false, resolveDns = true)
            if (urlCheck.isFailure) {
                return@withContext Result.failure(urlCheck.exceptionOrNull()!!)
            }
            val existing = repositoryDao.findByUrl(trimmedUrl)
            if (existing != null) {
                return@withContext Result.failure(IllegalArgumentException("This repository URL is already added."))
            }

            // Validate remote schema before accepting the repository
            val fetchResult = transport.fetchText(trimmedUrl, MornyeOfficialConfig.MAX_REGISTRY_BYTES)
            if (fetchResult.isFailure) {
                return@withContext Result.failure(fetchResult.exceptionOrNull()!!)
            }
            val id = "custom_${NetworkGuard.sha256Hex(trimmedUrl.toByteArray()).take(12)}"
            val rawJson = fetchResult.getOrThrow()
            val parseResult = MornyeRegistryParser.parseRegistry(rawJson, id, trimmedUrl)
            if (parseResult.isFailure) {
                return@withContext Result.failure(parseResult.exceptionOrNull()!!)
            }
            val parsed = parseResult.getOrThrow()
            val repoEntity = RepositoryEntity(
                id = id,
                name = trimmedName,
                registryUrl = trimmedUrl,
                sourceUrl = null,
                isOfficial = false,
                enabled = true,
                schemaVersion = parsed.schemaVersion,
                lastSyncedAtMs = clockMs(),
                lastUpdatedLabel = parsed.updatedAt,
                lastError = null,
                cachedJson = rawJson,
            )
            repositoryDao.upsert(repoEntity)
            repositoryDao.replaceRepoEntries(id, parsed.extensions.map { it.toEntity() })
            Result.success(
                ExtensionRepositoryInfo(
                    id = id,
                    name = trimmedName,
                    registryUrl = trimmedUrl,
                    isOfficial = false,
                    enabled = true,
                    schemaVersion = parsed.schemaVersion,
                    extensionCount = parsed.extensions.size,
                    lastSyncedAtMs = repoEntity.lastSyncedAtMs,
                    lastUpdatedLabel = parsed.updatedAt,
                )
            )
        }

    suspend fun removeCustomRepository(repositoryId: String) = withContext(Dispatchers.IO) {
        if (repositoryId == MornyeOfficialConfig.OFFICIAL_REPO_ID) return@withContext
        repositoryDao.clearEntriesForRepo(repositoryId)
        repositoryDao.deleteCustomById(repositoryId)
    }

    private fun RegistryExtensionEntry.toEntity() = RegistryExtensionEntity(
        repositoryId = repositoryId,
        extensionId = id,
        name = name,
        displayName = displayName,
        version = version,
        description = description,
        author = author,
        downloadUrl = downloadUrl,
        sha256 = sha256,
        category = category,
        tagsJson = JSONArray(tags).toString(),
        iconUrl = iconUrl,
        minAppVersion = minAppVersion,
        updatedAt = updatedAt,
        runtime = runtime,
        downloads = downloads,
    )

    private fun RegistryExtensionEntity.toDomain(): RegistryExtensionEntry {
        val parsedTags = try {
            val arr = JSONArray(tagsJson)
            List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
        return RegistryExtensionEntry(
            repositoryId = repositoryId,
            id = extensionId,
            name = name,
            displayName = displayName,
            version = version,
            description = description,
            author = author,
            downloadUrl = downloadUrl,
            sha256 = sha256,
            category = category,
            tags = parsedTags,
            iconUrl = iconUrl,
            minAppVersion = minAppVersion,
            updatedAt = updatedAt,
            runtime = runtime,
            downloads = downloads,
        )
    }
}
