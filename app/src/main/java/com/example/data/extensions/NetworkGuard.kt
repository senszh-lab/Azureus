package com.example.data.extensions

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.URI
import java.security.MessageDigest

/**
 * Shared network safety guard used by RepositoryManager, SflxPackageManager,
 * ExtensionJsRuntime's controlled HTTP bridge, and ExtensionDownloadManager.
 */
object NetworkGuard {

    fun validateHttpsUrl(
        rawUrl: String,
        allowHttp: Boolean = false,
        allowedDomains: List<String> = emptyList(),
        resolveDns: Boolean = false,
    ): Result<URI> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("URL must not be empty."))
        }
        val uri = try {
            URI(trimmed)
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("Malformed URL: ${e.message}"))
        }
        val scheme = uri.scheme?.lowercase()
        val allowedScheme = scheme == "https" || (allowHttp && scheme == "http")
        if (!allowedScheme) {
            return Result.failure(
                SecurityException(
                    if (allowHttp) "Only HTTP/HTTPS URLs are permitted."
                    else "Only HTTPS URLs are permitted."
                )
            )
        }
        val host = uri.host?.lowercase()?.trimEnd('.')
            ?: return Result.failure(IllegalArgumentException("URL is missing a host."))

        if (isBlockedHostLiteral(host)) {
            return Result.failure(SecurityException("Requests to private or local hosts are blocked."))
        }

        if (allowedDomains.isNotEmpty() && !matchesDomainAllowlist(host, allowedDomains)) {
            return Result.failure(SecurityException("Host '$host' is not in the extension's allowed domains."))
        }

        if (resolveDns) {
            try {
                val addresses = InetAddress.getAllByName(host)
                for (addr in addresses) {
                    if (isBlockedAddress(addr)) {
                        return Result.failure(SecurityException("Resolved address for '$host' is private or loopback."))
                    }
                }
            } catch (_: Exception) {
                // DNS resolution failures are surfaced by the HTTP client itself
            }
        }
        return Result.success(uri)
    }

    internal fun isBlockedHostLiteral(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")) return true
        if (host == "0.0.0.0" || host == "::1" || host == "[::1]" || host == "169.254.169.254") return true
        val cleaned = host.removePrefix("[").removeSuffix("]")
        val ipv4Parts = cleaned.split(".")
        if (ipv4Parts.size == 4 && ipv4Parts.all { it.toIntOrNull() in 0..255 }) {
            val a = ipv4Parts[0].toInt()
            val b = ipv4Parts[1].toInt()
            if (a == 0 || a == 10 || a == 127) return true
            if (a == 169 && b == 254) return true
            if (a == 172 && b in 16..31) return true
            if (a == 192 && b == 168) return true
            if (a == 100 && b in 64..127) return true
        }
        if (cleaned.startsWith("fe80:") || cleaned.startsWith("fc") || cleaned.startsWith("fd")) {
            if (cleaned.contains(":")) return true
        }
        return false
    }

    internal fun isBlockedAddress(addr: InetAddress): Boolean {
        if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isSiteLocalAddress) {
            return true
        }
        val bytes = addr.address
        if (bytes.size == 4) {
            val a = bytes[0].toInt() and 0xFF
            val b = bytes[1].toInt() and 0xFF
            if (a == 100 && b in 64..127) return true
            if (a == 169 && b == 254) return true
        }
        return false
    }

    fun matchesDomainAllowlist(host: String, allowlist: List<String>): Boolean {
        val normalizedHost = host.lowercase().trimEnd('.')
        return allowlist.any { rawPattern ->
            val pattern = rawPattern.trim().lowercase().trimEnd('.')
            when {
                pattern.isEmpty() -> false
                pattern == "*" -> true
                pattern.startsWith("*.") -> {
                    val suffix = pattern.removePrefix("*.")
                    normalizedHost == suffix || normalizedHost.endsWith(".$suffix")
                }
                else -> normalizedHost == pattern || normalizedHost.endsWith(".$pattern")
            }
        }
    }

    fun readBoundedBytes(stream: InputStream, maxBytes: Int): ByteArray {
        val buffer = ByteArray(8 * 1024)
        val output = ByteArrayOutputStream()
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("Response exceeds maximum allowed size ($maxBytes bytes).")
            }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun sanitizeIdentifier(raw: String): String {
        val cleaned = raw.trim().lowercase()
        val valid = Regex("^[a-z0-9][a-z0-9._-]{0,63}$").matches(cleaned)
        require(valid) { "Invalid extension identifier '$raw'." }
        require(!cleaned.contains("..")) { "Extension identifier must not contain '..'." }
        return cleaned
    }
}
