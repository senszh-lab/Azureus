package com.example.data.extensions

import com.example.domain.model.ExtensionCompatibilityReport
import com.example.domain.model.ExtensionCompatibilityStatus
import com.example.domain.model.ExtensionManifest
import com.example.domain.model.MornyeOfficialConfig
import com.example.domain.model.RegistryExtensionEntry
import org.json.JSONArray
import org.json.JSONObject

data class ParsedMornyeRegistry(
    val schemaVersion: Int,
    val updatedAt: String?,
    val extensions: List<RegistryExtensionEntry>,
    val rejectedPythonCount: Int,
)

/**
 * Strict parser and compatibility evaluator for the official Mornye Extension registry
 * (`registry.json`) and `.sflx` `manifest.json` files.
 */
object MornyeRegistryParser {

    val SUPPORTED_HOST_APIS: List<String> = listOf(
        "registerExtension",
        "console.log / warn / error / info",
        "http.get / http.post / fetch (controlled HTTPS)",
        "storage.get / set / remove (isolated per extension)",
        "utils.md5 / sha256 / base64 / urlEncode",
    )

    private val UNSUPPORTED_RUNTIME_MARKERS = listOf(
        "gobackend",
        "child_process",
        "require('fs')",
        "require(\"fs\")",
        "process.env",
        "python",
    )

    fun isPythonRegistryUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("registry-python") || lower.contains("python-registry")
    }

    fun parseRegistry(
        rawJson: String,
        repositoryId: String,
        sourceRegistryUrl: String = "",
    ): Result<ParsedMornyeRegistry> {
        if (isPythonRegistryUrl(sourceRegistryUrl)) {
            return Result.failure(
                IllegalArgumentException(
                    "Python registries (registry-python.json) are not supported because Azureus runs JavaScript extensions only."
                )
            )
        }
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Registry response is empty."))
        }
        return try {
            val root = JSONObject(trimmed)
            if (!root.has("extensions") || root.optJSONArray("extensions") == null) {
                return Result.failure(
                    IllegalArgumentException("Invalid Mornye registry schema: missing 'extensions' array.")
                )
            }
            val schemaVersion = root.optInt("version", 1).coerceAtLeast(1)
            val updatedAt = root.optString("updated_at").takeIf { it.isNotBlank() && it != "null" }
            val array = root.getJSONArray("extensions")

            val parsed = mutableListOf<RegistryExtensionEntry>()
            var rejectedPython = 0

            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { obj.optString("name") }.trim()
                val name = obj.optString("name").ifBlank { id }.trim()
                val downloadUrl = obj.optString("download_url").trim()
                val version = obj.optString("version").trim()
                val sha256 = obj.optString("sha256").trim().lowercase()

                if (id.isEmpty() || downloadUrl.isEmpty() || version.isEmpty()) continue
                if (!isSafeIdSyntax(id)) continue

                val runtime = obj.optString("runtime").trim().ifBlank { "javascript" }
                val tags = obj.optJSONArray("tags").toStringList()
                if (runtime.equals("python", ignoreCase = true)) {
                    rejectedPython += 1
                }

                // Validate download_url is HTTPS before storing
                if (NetworkGuard.validateHttpsUrl(downloadUrl, allowHttp = false).isFailure) {
                    continue
                }

                val iconRaw = obj.optString("icon_url")
                    .ifBlank { obj.optString("icon") }
                    .takeIf { it.isNotBlank() && it != "null" && NetworkGuard.validateHttpsUrl(it).isSuccess }

                parsed += RegistryExtensionEntry(
                    repositoryId = repositoryId,
                    id = id.lowercase(),
                    name = name,
                    displayName = obj.optString("display_name")
                        .ifBlank { obj.optString("displayName") }
                        .ifBlank { name },
                    version = version,
                    description = obj.optString("description").trim(),
                    author = obj.optString("author").takeIf { it.isNotBlank() && it != "null" },
                    downloadUrl = downloadUrl,
                    sha256 = sha256,
                    category = obj.optString("category").trim().ifBlank { "integration" },
                    tags = tags,
                    iconUrl = iconRaw,
                    minAppVersion = obj.optString("min_app_version")
                        .ifBlank { obj.optString("minAppVersion") }
                        .takeIf { it.isNotBlank() && it != "null" },
                    updatedAt = obj.optString("updated_at").takeIf { it.isNotBlank() && it != "null" },
                    runtime = runtime,
                    downloads = obj.optInt("downloads", 0),
                )
            }

            Result.success(
                ParsedMornyeRegistry(
                    schemaVersion = schemaVersion,
                    updatedAt = updatedAt,
                    extensions = parsed,
                    rejectedPythonCount = rejectedPython,
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Malformed registry JSON: ${e.message ?: "parse error"}"))
        }
    }

    fun parseManifest(rawJson: String): Result<ExtensionManifest> {
        return try {
            val obj = JSONObject(rawJson)
            val name = obj.optString("name").ifBlank { obj.optString("id") }.trim()
            val version = obj.optString("version").trim()
            if (name.isEmpty()) {
                return Result.failure(IllegalArgumentException("manifest.json is missing required 'name' field."))
            }
            if (!isSafeIdSyntax(name)) {
                return Result.failure(IllegalArgumentException("manifest.json contains invalid identifier '$name'."))
            }
            if (version.isEmpty()) {
                return Result.failure(IllegalArgumentException("manifest.json is missing required 'version' field."))
            }
            val runtime = obj.optString("runtime").trim().ifBlank { "javascript" }
            if (runtime.equals("python", ignoreCase = true)) {
                return Result.failure(IllegalArgumentException("Python runtime extensions are not supported in Azureus."))
            }

            val types = when {
                obj.optJSONArray("type") != null -> obj.getJSONArray("type").toStringList()
                obj.optJSONArray("types") != null -> obj.getJSONArray("types").toStringList()
                obj.optString("type").isNotBlank() -> listOf(obj.getString("type"))
                else -> emptyList()
            }

            val permissionsObj = obj.optJSONObject("permissions")
            val domains = mutableListOf<String>()
            obj.optJSONArray("allowedDomains")?.let { domains += it.toStringList() }
            obj.optJSONArray("domains")?.let { domains += it.toStringList() }
            permissionsObj?.optJSONArray("network")?.let { domains += it.toStringList() }
            permissionsObj?.optJSONArray("domains")?.let { domains += it.toStringList() }
            if (permissionsObj == null) {
                obj.optJSONArray("permissions")?.let { arr ->
                    arr.toStringList()
                        .filter { it.contains('.') && !it.contains(' ') }
                        .let { domains += it }
                }
            }

            val urlHandlers = obj.optJSONArray("urlHandlers").toStringList()
            val entryPoint = obj.optString("main").ifBlank { obj.optString("entry") }.ifBlank { "index.js" }.trim()
            if (entryPoint.contains("..") || entryPoint.startsWith("/") || !entryPoint.endsWith(".js")) {
                return Result.failure(IllegalArgumentException("Invalid manifest JS entry point '$entryPoint'."))
            }

            Result.success(
                ExtensionManifest(
                    name = name.lowercase(),
                    displayName = obj.optString("displayName")
                        .ifBlank { obj.optString("display_name") }
                        .ifBlank { name },
                    version = version,
                    description = obj.optString("description").trim(),
                    author = obj.optString("author").takeIf { it.isNotBlank() && it != "null" },
                    types = types,
                    minAppVersion = obj.optString("minAppVersion")
                        .ifBlank { obj.optString("min_app_version") }
                        .takeIf { it.isNotBlank() && it != "null" },
                    iconFile = obj.optString("icon").takeIf { it.isNotBlank() && it != "null" },
                    entryPoint = entryPoint,
                    allowedDomains = domains.distinct(),
                    urlHandlers = urlHandlers,
                    runtime = runtime,
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Invalid manifest.json: ${e.message ?: "parse error"}"))
        }
    }

    fun evaluateRegistryCompatibility(entry: RegistryExtensionEntry): ExtensionCompatibilityReport {
        if (entry.isPythonRuntime) {
            return ExtensionCompatibilityReport(
                status = ExtensionCompatibilityStatus.UNSUPPORTED_RUNTIME,
                runtime = entry.runtime,
                supportedApis = emptyList(),
                unsupportedFeatures = listOf("Python runtime required (not bundled in Azureus)"),
                summary = "Requires a Python runtime. Azureus supports JavaScript extensions only.",
            )
        }
        val unsupported = mutableListOf<String>()
        if (entry.minAppVersion != null) {
            unsupported += "Targets Mornye v${entry.minAppVersion}+ (API differences possible)"
        }
        if (entry.supportsDownloads) {
            unsupported += "Authorized direct downloads only (no DRM/paywall bypass)"
        }
        return ExtensionCompatibilityReport(
            status = ExtensionCompatibilityStatus.PARTIAL,
            runtime = entry.runtime,
            supportedApis = SUPPORTED_HOST_APIS,
            unsupportedFeatures = unsupported + "Desktop/Go backend helpers (gobackend) and custom OAuth flows",
            summary = "Runs inside Azureus's ${MornyeOfficialConfig.JS_RUNTIME_ENGINE} compatibility subset. Compatibility is verified upon package inspection and execution.",
        )
    }

    fun evaluatePackageCompatibility(
        manifest: ExtensionManifest,
        jsSource: String,
    ): ExtensionCompatibilityReport {
        if (!manifest.runtime.equals("javascript", ignoreCase = true)) {
            return ExtensionCompatibilityReport(
                status = ExtensionCompatibilityStatus.UNSUPPORTED_RUNTIME,
                runtime = manifest.runtime,
                supportedApis = emptyList(),
                unsupportedFeatures = listOf("Runtime '${manifest.runtime}' is unsupported"),
                summary = "Only JavaScript extensions can execute in Azureus.",
            )
        }
        val lower = jsSource.lowercase()
        val missing = UNSUPPORTED_RUNTIME_MARKERS.filter { lower.contains(it) }
            .map { marker ->
                when (marker) {
                    "gobackend" -> "Calls Mornye desktop 'gobackend' bridge (not available on Android)"
                    "child_process" -> "Attempts process execution (blocked by sandbox)"
                    "require('fs')", "require(\"fs\")" -> "Attempts Node filesystem access (blocked by sandbox)"
                    "process.env" -> "Reads host environment variables (blocked by sandbox)"
                    "python" -> "References Python helper runtime (not available)"
                    else -> marker
                }
            }
        val status = if (missing.isEmpty()) {
            ExtensionCompatibilityStatus.COMPATIBLE
        } else {
            ExtensionCompatibilityStatus.PARTIAL
        }
        val summary = if (missing.isEmpty()) {
            "Uses Azureus-supported JavaScript APIs (${MornyeOfficialConfig.JS_RUNTIME_ENGINE})."
        } else {
            "Installed, but uses ${missing.size} unsupported desktop/Node feature(s) that may limit behavior."
        }
        return ExtensionCompatibilityReport(
            status = status,
            runtime = manifest.runtime,
            supportedApis = SUPPORTED_HOST_APIS,
            unsupportedFeatures = missing,
            summary = summary,
        )
    }

    fun isNewerVersion(candidate: String, installed: String): Boolean {
        val a = parseVersionParts(candidate)
        val b = parseVersionParts(installed)
        val len = maxOf(a.size, b.size)
        for (i in 0 until len) {
            val av = a.getOrElse(i) { 0 }
            val bv = b.getOrElse(i) { 0 }
            if (av != bv) return av > bv
        }
        return false
    }

    private fun parseVersionParts(raw: String): List<Int> =
        raw.trim()
            .removePrefix("v")
            .split(".", "-", "+")
            .mapNotNull { part -> part.takeWhile { it.isDigit() }.toIntOrNull() }

    private fun isSafeIdSyntax(id: String): Boolean =
        Regex("^[a-zA-Z0-9][a-zA-Z0-9._-]{0,63}$").matches(id) && !id.contains("..")

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until length()) {
            val v = optString(i).trim()
            if (v.isNotEmpty() && v != "null") out += v
        }
        return out
    }
}
