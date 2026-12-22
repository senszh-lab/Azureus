package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.extensions.ExtensionDownloadManager
import com.example.data.extensions.ExtensionJsRuntime
import com.example.data.extensions.ExtensionStorageBridge
import com.example.data.extensions.MornyeRegistryParser
import com.example.data.extensions.NetworkGuard
import com.example.data.extensions.PackageByteTransport
import com.example.data.extensions.ProviderAdapter
import com.example.data.extensions.RegistryHttpTransport
import com.example.data.extensions.RepositoryManager
import com.example.data.extensions.RoomExtensionStorageBridge
import com.example.data.extensions.SandboxHttpClient
import com.example.data.extensions.SandboxHttpResponse
import com.example.data.extensions.SflxPackageManager
import com.example.data.local.AzureusDatabase
import com.example.domain.model.DiscoveryEntityType
import com.example.domain.model.DiscoveryResultItem
import com.example.domain.model.MornyeOfficialConfig
import com.example.domain.model.RegistryExtensionEntry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Step09MornyeExtensionTest {

    private lateinit var context: Context
    private lateinit var db: AzureusDatabase
    private lateinit var tempExtDir: File

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AzureusDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tempExtDir = File(context.cacheDir, "test_ext_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        db.close()
        tempExtDir.deleteRecursively()
    }

    private fun buildZip(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            entries.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content)
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun sampleRegistryJson(sha256: String, runtime: String = "javascript"): String = """
        {
          "version": 1,
          "updated_at": "2026-12-20T00:00:00Z",
          "extensions": [
            {
              "id": "demo-provider",
              "name": "demo-provider",
              "display_name": "Demo Audio Provider",
              "version": "1.0.0",
              "description": "Test metadata & search extension",
              "author": "Test Author",
              "download_url": "https://raw.githubusercontent.com/mornyeapp/Mornye-Extension/main/extensions/demo-provider.sflx",
              "sha256": "$sha256",
              "category": "integration",
              "tags": ["metadata", "search"],
              "min_app_version": "4.9.1",
              "runtime": "$runtime"
            }
          ]
        }
    """.trimIndent()

    private fun samplePackageBytes(
        id: String = "demo-provider",
        version: String = "1.0.0",
        types: String = """["metadata_provider", "download_provider"]""",
        jsCode: String = """
            registerExtension({
                customSearch: function(query, type) {
                    return JSON.stringify([
                        { id: "trk_1", title: "Echo of " + query, artist: "Test Artist", album: "Test LP", duration: 215, format: "FLAC", downloadable: true }
                    ]);
                },
                resolveDownload: function(trackId) {
                    return JSON.stringify({ url: "https://cdn.example.org/audio/" + trackId + ".flac", codec: "FLAC" });
                }
            });
        """.trimIndent(),
        extraEntries: Map<String, ByteArray> = emptyMap(),
    ): ByteArray {
        val manifest = """
            {
              "name": "$id",
              "displayName": "Demo Audio Provider",
              "version": "$version",
              "description": "Test JS provider",
              "author": "Test Author",
              "type": $types,
              "minAppVersion": "4.9.1"
            }
        """.trimIndent()
        val entries = linkedMapOf(
            "manifest.json" to manifest.toByteArray(Charsets.UTF_8),
            "index.js" to jsCode.toByteArray(Charsets.UTF_8),
        )
        entries.putAll(extraEntries)
        return buildZip(entries)
    }

    @Test
    fun registryParsingAndRetrievalCachesValidEntries() = runBlocking {
        val pkg = samplePackageBytes()
        val sha = NetworkGuard.sha256Hex(pkg)
        val json = sampleRegistryJson(sha)
        val transport = object : RegistryHttpTransport {
            override suspend fun fetchText(url: String, maxBytes: Int): Result<String> = Result.success(json)
        }
        val manager = RepositoryManager(db.repositoryDao(), transport)
        val res = manager.refreshRepository(MornyeOfficialConfig.OFFICIAL_REPO_ID)
        assertTrue(res.isSuccess)
        val cached = manager.registryEntries.first()
        assertEquals(1, cached.size)
        assertEquals("demo-provider", cached.first().id)
        assertEquals(sha, cached.first().sha256)
    }

    @Test
    fun invalidAndPythonRegistriesAreRejected() {
        val bad = MornyeRegistryParser.parseRegistry("""{"invalid": true}""", "repo1")
        assertTrue(bad.isFailure)

        val malformed = MornyeRegistryParser.parseRegistry("not json", "repo1")
        assertTrue(malformed.isFailure)

        val pyUrl = MornyeRegistryParser.parseRegistry(
            rawJson = """{"version":1,"extensions":[]}""",
            repositoryId = "repo1",
            sourceRegistryUrl = "https://raw.githubusercontent.com/mornyeapp/Mornye-Extension/main/registry-python.json",
        )
        assertTrue(pyUrl.isFailure)
    }

    @Test
    fun packageInstallVerifiesSha256UpdatesRollsBackAndUninstalls() = runBlocking {
        val v1Bytes = samplePackageBytes(version = "1.0.0")
        val v1Sha = NetworkGuard.sha256Hex(v1Bytes)
        val v2Bytes = samplePackageBytes(version = "1.1.0")
        val v2Sha = NetworkGuard.sha256Hex(v2Bytes)

        var currentBytes = v1Bytes
        val transport = object : PackageByteTransport {
            override suspend fun downloadBytes(url: String, maxBytes: Int, onProgress: (Long, Long) -> Unit) =
                Result.success(currentBytes)
        }
        val mgr = SflxPackageManager(context, db.installedExtensionDao(), transport, tempExtDir)

        val entryV1 = RegistryExtensionEntry(
            repositoryId = MornyeOfficialConfig.OFFICIAL_REPO_ID,
            id = "demo-provider",
            name = "demo-provider",
            displayName = "Demo Audio Provider",
            version = "1.0.0",
            description = "v1",
            author = "Test",
            downloadUrl = "https://example.org/demo-provider.sflx",
            sha256 = v1Sha,
            category = "integration",
            tags = listOf("metadata", "search"),
            iconUrl = null,
            minAppVersion = "4.9.1",
            updatedAt = null,
            runtime = "javascript",
        )

        // Wrong SHA-256 rejected
        val badSha = mgr.installFromRegistry(entryV1.copy(sha256 = "0".repeat(64)))
        assertTrue(badSha.isFailure)

        // Valid v1 installs cleanly
        val installV1 = mgr.installFromRegistry(entryV1)
        assertTrue(installV1.isSuccess)
        assertEquals("1.0.0", installV1.getOrThrow().manifest.version)

        // Update to v2 preserves v1 for rollback
        currentBytes = v2Bytes
        val installV2 = mgr.installFromRegistry(entryV1.copy(version = "1.1.0", sha256 = v2Sha))
        assertTrue(installV2.isSuccess)
        assertEquals("1.1.0", db.installedExtensionDao().findById("demo-provider")?.version)

        // Rollback restores v1
        val rolled = mgr.rollback("demo-provider")
        assertTrue(rolled.isSuccess)
        assertEquals("1.0.0", rolled.getOrThrow().version)

        // Uninstall cleans DB & disk
        assertTrue(mgr.uninstall("demo-provider").isSuccess)
        assertNull(db.installedExtensionDao().findById("demo-provider"))
        assertFalse(File(tempExtDir, "demo-provider").exists())
    }

    @Test
    fun zipTraversalAndExecutableBinariesAreRejected() = runBlocking {
        val mgr = SflxPackageManager(context, db.installedExtensionDao(), extensionsRootDir = tempExtDir)
        val baseEntry = RegistryExtensionEntry(
            repositoryId = "r1",
            id = "demo-provider",
            name = "demo-provider",
            displayName = "Demo",
            version = "1.0.0",
            description = "",
            author = null,
            downloadUrl = "https://example.org/demo.sflx",
            sha256 = "",
            category = "integration",
            tags = emptyList(),
            iconUrl = null,
            minAppVersion = null,
            updatedAt = null,
            runtime = "javascript",
        )

        val traversal = samplePackageBytes(extraEntries = mapOf("../escape.txt" to "pwn".toByteArray()))
        assertTrue(mgr.installFromBytes(baseEntry, "demo-provider", traversal).isFailure)

        val binary = samplePackageBytes(extraEntries = mapOf("lib/native.so" to byteArrayOf(1, 2, 3)))
        assertTrue(mgr.installFromBytes(baseEntry, "demo-provider", binary).isFailure)

        val noManifest = buildZip(mapOf("index.js" to "var x = 1;".toByteArray()))
        assertTrue(mgr.installFromBytes(baseEntry, "demo-provider", noManifest).isFailure)

        val idMismatch = samplePackageBytes(id = "other-id")
        assertTrue(mgr.installFromBytes(baseEntry, "demo-provider", idMismatch).isFailure)
    }

    @Test
    fun jsRuntimeIsolatesStorageBlocksJavaReflectionAndEnforcesTimeout() = runBlocking {
        val storage = RoomExtensionStorageBridge(db.installedExtensionDao())
        val runtime = ExtensionJsRuntime(
            httpClient = object : SandboxHttpClient {
                override fun request(method: String, url: String, headers: Map<String, String>, body: String?, allowedDomains: List<String>) =
                    SandboxHttpResponse(200, """{"ok":true}""")
            },
            storageBridge = storage,
            defaultTimeoutMs = 1_500L,
        )

        // Storage isolation between extensions
        val setA = runtime.evaluateScript("ext-a", """storage.set("token", "secret_a"); storage.get("token");""")
        assertTrue(setA.isSuccess)
        assertEquals("secret_a", setA.value)
        val readB = runtime.evaluateScript("ext-b", """storage.get("token");""")
        assertNull(readB.value)

        // Java reflection blocked
        val reflection = runtime.evaluateScript("ext-a", """java.lang.Runtime.getRuntime();""")
        assertFalse(reflection.isSuccess)

        // Infinite loop stopped by instruction/timeout guard
        val loop = runtime.evaluateScript("ext-a", """while (true) {}""", timeoutMs = 400L)
        assertFalse(loop.isSuccess)
    }

    @Test
    fun providerAdapterExecutesSearchAndBlocksDrmDownloads() = runBlocking {
        val pkg = samplePackageBytes()
        val mgr = SflxPackageManager(context, db.installedExtensionDao(), extensionsRootDir = tempExtDir)
        val entry = RegistryExtensionEntry(
            repositoryId = "r1",
            id = "demo-provider",
            name = "demo-provider",
            displayName = "Demo Audio Provider",
            version = "1.0.0",
            description = "",
            author = "Test",
            downloadUrl = "https://example.org/demo-provider.sflx",
            sha256 = NetworkGuard.sha256Hex(pkg),
            category = "download",
            tags = listOf("metadata", "search", "download"),
            iconUrl = null,
            minAppVersion = "4.9.1",
            updatedAt = null,
            runtime = "javascript",
        )
        assertTrue(mgr.installFromBytes(entry, "demo-provider", pkg).isSuccess)

        val adapter = ProviderAdapter(db.installedExtensionDao(), ExtensionJsRuntime())
        val (results, errors) = adapter.searchAcrossProviders("Horizon", DiscoveryEntityType.TRACK)
        assertTrue("Unexpected errors: $errors", errors.isEmpty())
        assertEquals(1, results.size)
        assertEquals("Echo of Horizon", results.first().title)
        assertEquals(215_000L, results.first().durationMs)
        assertFalse("Must never claim lossless before download verification", results.first().isLosslessVerified)

        val resolved = adapter.resolveAuthorizedDownload("demo-provider", "trk_1")
        assertTrue(resolved.isSuccess)
        assertNotNull(resolved.value?.downloadUrl)

        // Duplicate download detection
        val dlMgr = ExtensionDownloadManager(context, db.extensionDownloadDao(), workManager = null)
        val firstDl = dlMgr.enqueueDownload(results.first(), resolved.value!!)
        assertTrue(firstDl.isSuccess)
        val dupDl = dlMgr.enqueueDownload(results.first(), resolved.value!!)
        assertTrue(dupDl.isFailure)

        // NetworkGuard blocks localhost/private IPs & HTTP
        assertTrue(NetworkGuard.validateHttpsUrl("http://example.org/a").isFailure)
        assertTrue(NetworkGuard.validateHttpsUrl("https://127.0.0.1/secret").isFailure)
        assertTrue(NetworkGuard.validateHttpsUrl("https://192.168.1.1/admin").isFailure)
    }
}
