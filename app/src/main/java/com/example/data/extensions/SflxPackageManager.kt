package com.example.data.extensions

import android.content.Context
import com.example.data.local.ExtensionPermissionEntity
import com.example.data.local.InstalledExtensionDao
import com.example.data.local.InstalledExtensionEntity
import com.example.domain.model.ExtensionCompatibilityReport
import com.example.domain.model.ExtensionManifest
import com.example.domain.model.MornyeOfficialConfig
import com.example.domain.model.RegistryExtensionEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

interface PackageByteTransport {
    suspend fun downloadBytes(url: String, maxBytes: Int, onProgress: (Long, Long) -> Unit = { _, _ -> }): Result<ByteArray>
}

class OkHttpPackageTransport(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build(),
) : PackageByteTransport {
    override suspend fun downloadBytes(
        url: String,
        maxBytes: Int,
        onProgress: (Long, Long) -> Unit,
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        val validated = NetworkGuard.validateHttpsUrl(url, allowHttp = false, resolveDns = true)
        if (validated.isFailure) return@withContext Result.failure(validated.exceptionOrNull()!!)

        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "AzureusMusicPlayer/1.0")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${response.code} downloading package."))
                }
                val body = response.body ?: return@withContext Result.failure(IllegalStateException("Empty response body."))
                val contentLength = body.contentLength()
                if (contentLength > maxBytes) {
                    return@withContext Result.failure(IllegalArgumentException("Package exceeds $maxBytes byte safety limit."))
                }
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8 * 1024)
                var total = 0L
                body.byteStream().use { input ->
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > maxBytes) {
                            return@withContext Result.failure(IllegalArgumentException("Package exceeded $maxBytes byte safety limit."))
                        }
                        out.write(buf, 0, read)
                        onProgress(total, contentLength)
                    }
                }
                Result.success(out.toByteArray())
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

data class SflxInstallResult(
    val entity: InstalledExtensionEntity,
    val manifest: ExtensionManifest,
    val compatibility: ExtensionCompatibilityReport,
    val computedSha256: String,
)

/**
 * Downloads, verifies, validates, and safely extracts `.sflx` extension archives into
 * isolated per-extension directories. Never executes extension JavaScript during installation.
 */
class SflxPackageManager(
    private val context: Context,
    private val installedDao: InstalledExtensionDao,
    private val transport: PackageByteTransport = OkHttpPackageTransport(),
    private val extensionsRootDir: File = File(context.filesDir, "extensions"),
) {
    private val blockedExtensions = setOf(
        ".so", ".exe", ".dll", ".dylib", ".dex", ".jar", ".apk",
        ".sh", ".bat", ".cmd", ".ps1", ".py", ".pyc", ".elf", ".bin",
    )

    suspend fun installFromRegistry(
        entry: RegistryExtensionEntry,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): Result<SflxInstallResult> = withContext(Dispatchers.IO) {
        if (entry.isPythonRuntime) {
            return@withContext Result.failure(
                IllegalArgumentException("Python runtime extensions are not supported in Azureus.")
            )
        }
        val safeId = try {
            NetworkGuard.sanitizeIdentifier(entry.id)
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }

        val urlLower = entry.downloadUrl.lowercase()
        if (!urlLower.endsWith(".sflx") && !urlLower.endsWith(".spotiflac-ext") && !urlLower.endsWith(".zip")) {
            return@withContext Result.failure(
                IllegalArgumentException("Unsupported package format. Expected a .sflx archive.")
            )
        }

        val bytesResult = transport.downloadBytes(entry.downloadUrl, MornyeOfficialConfig.MAX_SFLX_BYTES, onProgress)
        if (bytesResult.isFailure) return@withContext Result.failure(bytesResult.exceptionOrNull()!!)

        installFromBytes(entry, safeId, bytesResult.getOrThrow())
    }

    suspend fun installFromBytes(
        entry: RegistryExtensionEntry,
        sanitizedId: String,
        packageBytes: ByteArray,
    ): Result<SflxInstallResult> = withContext(Dispatchers.IO) {
        val computedSha = NetworkGuard.sha256Hex(packageBytes)
        if (entry.sha256.isNotBlank() && !entry.sha256.equals(computedSha, ignoreCase = true)) {
            return@withContext Result.failure(
                SecurityException("SHA-256 verification failed. Expected ${entry.sha256.take(12)}…, got ${computedSha.take(12)}….")
            )
        }

        // Inspect archive strictly before writing anything to disk
        val extractedEntries = try {
            inspectAndReadZip(packageBytes)
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }

        val manifestBytes = extractedEntries["manifest.json"]
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid .sflx package: missing manifest.json."))
        val manifestRaw = manifestBytes.toString(Charsets.UTF_8)
        val manifestResult = MornyeRegistryParser.parseManifest(manifestRaw)
        if (manifestResult.isFailure) {
            return@withContext Result.failure(manifestResult.exceptionOrNull()!!)
        }
        val manifest = manifestResult.getOrThrow()

        if (!manifest.name.equals(sanitizedId, ignoreCase = true)) {
            return@withContext Result.failure(
                SecurityException("Extension ID mismatch: manifest declares '${manifest.name}', registry lists '$sanitizedId'.")
            )
        }

        val jsBytes = extractedEntries[manifest.entryPoint]
            ?: return@withContext Result.failure(
                IllegalArgumentException("Invalid .sflx package: missing JS entry point '${manifest.entryPoint}'.")
            )
        val jsSource = jsBytes.toString(Charsets.UTF_8)
        val compatibility = MornyeRegistryParser.evaluatePackageCompatibility(manifest, jsSource)

        val safeVersionDir = manifest.version.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "1.0.0" }
        val extRoot = File(extensionsRootDir, sanitizedId)
        val targetDir = File(extRoot, "v$safeVersionDir")
        val stagingDir = File(extRoot, ".staging_${System.currentTimeMillis()}")

        val targetCanonical = stagingDir.canonicalPath
        if (!stagingDir.canonicalFile.startsWith(extensionsRootDir.canonicalFile)) {
            return@withContext Result.failure(SecurityException("Resolved extension path escapes sandbox root."))
        }

        try {
            stagingDir.mkdirs()
            extractedEntries.forEach { (relativePath, content) ->
                val outFile = File(stagingDir, relativePath)
                if (!outFile.canonicalPath.startsWith(targetCanonical + File.separator)) {
                    throw SecurityException("Path traversal blocked for '$relativePath'.")
                }
                outFile.parentFile?.mkdirs()
                FileOutputStream(outFile).use { it.write(content) }
            }

            if (targetDir.exists()) targetDir.deleteRecursively()
            targetDir.parentFile?.mkdirs()
            if (!stagingDir.renameTo(targetDir)) {
                stagingDir.copyRecursively(targetDir, overwrite = true)
                stagingDir.deleteRecursively()
            }

            val existing = installedDao.findById(sanitizedId)
            val now = System.currentTimeMillis()
            val iconPath = manifest.iconFile
                ?.takeIf { !it.contains("..") && extractedEntries.containsKey(it) }
                ?.let { File(targetDir, it).absolutePath }

            val entity = InstalledExtensionEntity(
                id = sanitizedId,
                repositoryId = entry.repositoryId,
                name = manifest.name,
                displayName = manifest.displayName,
                version = manifest.version,
                description = manifest.description.ifBlank { entry.description },
                author = manifest.author ?: entry.author,
                category = entry.category,
                tagsJson = JSONArray(entry.tags).toString(),
                sha256 = computedSha,
                minAppVersion = manifest.minAppVersion ?: entry.minAppVersion,
                installDir = targetDir.absolutePath,
                iconPath = iconPath,
                manifestJson = manifestRaw,
                typesJson = JSONArray(manifest.types).toString(),
                isEnabled = existing?.isEnabled ?: true,
                includeInSearch = existing?.includeInSearch ?: true,
                priority = existing?.priority ?: nextPriority(),
                compatibilityStatus = compatibility.status.name,
                compatibilitySummary = compatibility.summary,
                installedAtMs = existing?.installedAtMs ?: now,
                updatedAtMs = now,
                previousVersion = existing?.takeIf { it.version != manifest.version }?.version,
                previousInstallDir = existing?.takeIf { it.installDir != targetDir.absolutePath }?.installDir,
            )

            installedDao.upsert(entity)
            if (installedDao.getPermission(sanitizedId) == null) {
                installedDao.upsertPermission(
                    ExtensionPermissionEntity(
                        extensionId = sanitizedId,
                        allowNetwork = true,
                        allowStorage = true,
                        allowDownloads = manifest.supportsDownload,
                        allowedDomainsJson = JSONArray(manifest.allowedDomains).toString(),
                    )
                )
            }

            Result.success(
                SflxInstallResult(
                    entity = entity,
                    manifest = manifest,
                    compatibility = compatibility,
                    computedSha256 = computedSha,
                )
            )
        } catch (e: Exception) {
            stagingDir.deleteRecursively()
            Result.failure(e)
        }
    }

    suspend fun rollback(extensionId: String): Result<InstalledExtensionEntity> = withContext(Dispatchers.IO) {
        val current = installedDao.findById(extensionId)
            ?: return@withContext Result.failure(IllegalArgumentException("Extension '$extensionId' is not installed."))
        val prevDir = current.previousInstallDir?.let(::File)
        val prevVersion = current.previousVersion
        if (prevDir == null || prevVersion == null || !prevDir.exists()) {
            return@withContext Result.failure(IllegalStateException("No previous version is available to roll back to."))
        }
        val manifestFile = File(prevDir, "manifest.json")
        if (!manifestFile.exists()) {
            return@withContext Result.failure(IllegalStateException("Previous version manifest is missing."))
        }
        val restored = current.copy(
            version = prevVersion,
            installDir = prevDir.absolutePath,
            manifestJson = manifestFile.readText(Charsets.UTF_8),
            previousVersion = null,
            previousInstallDir = null,
            updatedAtMs = System.currentTimeMillis(),
        )
        installedDao.upsert(restored)
        Result.success(restored)
    }

    suspend fun uninstall(extensionId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val safeId = try {
            NetworkGuard.sanitizeIdentifier(extensionId)
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        installedDao.deleteById(safeId)
        installedDao.deletePermission(safeId)
        installedDao.clearStorageForExtension(safeId)
        val extRoot = File(extensionsRootDir, safeId)
        if (extRoot.exists() && extRoot.canonicalFile.startsWith(extensionsRootDir.canonicalFile)) {
            extRoot.deleteRecursively()
        }
        Result.success(Unit)
    }

    private suspend fun nextPriority(): Int {
        val all = installedDao.getAllSnapshot()
        return (all.maxOfOrNull { it.priority } ?: -1) + 1
    }

    private fun inspectAndReadZip(zipBytes: ByteArray): Map<String, ByteArray> {
        val files = linkedMapOf<String, ByteArray>()
        var entryCount = 0
        var totalUncompressed = 0L

        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            while (true) {
                val zipEntry = zis.nextEntry ?: break
                entryCount += 1
                if (entryCount > MornyeOfficialConfig.MAX_SFLX_ENTRIES) {
                    throw SecurityException("Archive contains too many entries (limit ${MornyeOfficialConfig.MAX_SFLX_ENTRIES}).")
                }
                val rawName = zipEntry.name.replace('\\', '/')
                if (rawName.startsWith("/") || rawName.contains("../") || rawName == ".." || rawName.contains(":")) {
                    throw SecurityException("Path traversal rejected in archive entry '$rawName'.")
                }
                val cleanName = rawName.trimStart('/')
                if (zipEntry.isDirectory || cleanName.isEmpty()) {
                    zis.closeEntry()
                    continue
                }
                val lower = cleanName.lowercase()
                if (blockedExtensions.any { lower.endsWith(it) }) {
                    throw SecurityException("Unexpected executable or binary file rejected: '$cleanName'.")
                }

                val remainingBudget = (MornyeOfficialConfig.MAX_UNCOMPRESSED_SFLX_BYTES - totalUncompressed).coerceAtLeast(0L)
                val entryBytes = NetworkGuard.readBoundedBytes(zis, remainingBudget.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                totalUncompressed += entryBytes.size
                if (totalUncompressed > MornyeOfficialConfig.MAX_UNCOMPRESSED_SFLX_BYTES) {
                    throw SecurityException("Archive uncompressed size exceeds safety ceiling.")
                }
                files[cleanName] = entryBytes
                zis.closeEntry()
            }
        }
        return files
    }
}
