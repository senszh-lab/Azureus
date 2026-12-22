package com.example.data.extensions

import android.util.Base64
import com.example.data.local.ExtensionStorageEntity
import com.example.data.local.InstalledExtensionDao
import com.example.domain.model.ExtensionRuntimeResult
import com.example.domain.model.MornyeOfficialConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.javascript.BaseFunction
import org.mozilla.javascript.ClassShutter
import org.mozilla.javascript.Context
import org.mozilla.javascript.ContextFactory
import org.mozilla.javascript.Function
import org.mozilla.javascript.NativeJSON
import org.mozilla.javascript.NativeObject
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

interface SandboxHttpClient {
    fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
        allowedDomains: List<String>,
    ): SandboxHttpResponse
}

data class SandboxHttpResponse(
    val statusCode: Int,
    val body: String,
    val contentType: String? = null,
    val ok: Boolean = statusCode in 200..299,
)

class ControlledOkHttpSandboxClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build(),
    private val minIntervalMs: Long = 200L,
) : SandboxHttpClient {

    private val lastRequestAtMs = AtomicLong(0L)

    override fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
        allowedDomains: List<String>,
    ): SandboxHttpResponse {
        val validated = NetworkGuard.validateHttpsUrl(
            rawUrl = url,
            allowHttp = false,
            allowedDomains = allowedDomains,
            resolveDns = true,
        )
        if (validated.isFailure) {
            throw SecurityException(validated.exceptionOrNull()?.message ?: "Blocked URL")
        }

        // Gentle per-client rate limiting to respect provider servers
        val now = System.currentTimeMillis()
        val prev = lastRequestAtMs.get()
        val waitMs = (prev + minIntervalMs) - now
        if (waitMs > 0L) {
            Thread.sleep(waitMs.coerceAtMost(1_500L))
        }
        lastRequestAtMs.set(System.currentTimeMillis())

        val upper = method.uppercase()
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", "AzureusMusicPlayer/1.0")
        headers.forEach { (k, v) ->
            if (!k.equals("Host", ignoreCase = true) && !k.equals("Content-Length", ignoreCase = true)) {
                reqBuilder.header(k, v)
            }
        }
        if (upper == "POST" || upper == "PUT" || upper == "PATCH") {
            val mediaType = (headers.entries.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }?.value
                ?: "application/json").toMediaTypeOrNull()
            reqBuilder.method(upper, (body ?: "").toRequestBody(mediaType))
        } else {
            reqBuilder.method("GET", null)
        }

        client.newCall(reqBuilder.build()).execute().use { response ->
            val respBody = response.body
                ?.byteStream()
                ?.use { NetworkGuard.readBoundedBytes(it, MornyeOfficialConfig.MAX_HTTP_RESPONSE_BYTES).toString(Charsets.UTF_8) }
                ?: ""
            return SandboxHttpResponse(
                statusCode = response.code,
                body = respBody,
                contentType = response.header("Content-Type"),
            )
        }
    }
}

interface ExtensionStorageBridge {
    fun get(extensionId: String, key: String): String?
    fun set(extensionId: String, key: String, value: String)
    fun remove(extensionId: String, key: String)
}

class RoomExtensionStorageBridge(
    private val dao: InstalledExtensionDao,
) : ExtensionStorageBridge {
    override fun get(extensionId: String, key: String): String? = runBlocking {
        dao.getStorageValue(extensionId, key)
    }

    override fun set(extensionId: String, key: String, value: String) {
        if (value.length > MAX_VALUE_CHARS) {
            throw IllegalArgumentException("Storage value exceeds $MAX_VALUE_CHARS character limit.")
        }
        runBlocking {
            dao.putStorageValue(
                ExtensionStorageEntity(
                    extensionId = extensionId,
                    storageKey = key.take(128),
                    storageValue = value,
                    updatedAtMs = System.currentTimeMillis(),
                )
            )
        }
    }

    override fun remove(extensionId: String, key: String) = runBlocking {
        dao.removeStorageKey(extensionId, key)
    }

    private companion object {
        const val MAX_VALUE_CHARS = 64 * 1024
    }
}

private class SandboxedRhinoContext(factory: ContextFactory) : Context(factory) {
    var deadlineEpochMs: Long = Long.MAX_VALUE
    var maxInstructions: Long = 2_000_000L
    var executedInstructions: Long = 0L
}

private class SandboxedContextFactory : ContextFactory() {
    override fun makeContext(): Context = SandboxedRhinoContext(this).apply {
        optimizationLevel = -1 // Interpreted mode: zero runtime bytecode / Play DCL compliant
        languageVersion = Context.VERSION_ES6
        instructionObserverThreshold = 10_000
        setClassShutter(ClassShutter { false }) // Deny all Java/Android class access
        maximumInterpreterStackDepth = 128
    }

    override fun observeInstructionCount(cx: Context, instructionCount: Int) {
        val scx = cx as? SandboxedRhinoContext ?: return
        scx.executedInstructions += instructionCount
        if (scx.executedInstructions > scx.maxInstructions) {
            throw SecurityException("Extension exceeded maximum execution instruction budget.")
        }
        if (System.currentTimeMillis() > scx.deadlineEpochMs) {
            throw SecurityException("Extension execution timed out.")
        }
    }
}

/**
 * Sandboxed Mozilla Rhino JavaScript runtime executing the verified Mornye extension
 * host API subset without WebView, filesystem access, or Java/Android reflection.
 */
class ExtensionJsRuntime(
    private val httpClient: SandboxHttpClient = ControlledOkHttpSandboxClient(),
    private val storageBridge: ExtensionStorageBridge? = null,
    private val defaultTimeoutMs: Long = 8_000L,
) {
    private val contextFactory = SandboxedContextFactory()

    suspend fun evaluateScript(
        extensionId: String,
        jsSource: String,
        allowNetwork: Boolean = true,
        allowStorage: Boolean = true,
        allowedDomains: List<String> = emptyList(),
        timeoutMs: Long = defaultTimeoutMs,
    ): ExtensionRuntimeResult<String> = withContext(Dispatchers.IO) {
        val logs = mutableListOf<String>()
        val cx = contextFactory.enterContext() as SandboxedRhinoContext
        cx.deadlineEpochMs = System.currentTimeMillis() + timeoutMs
        try {
            val scope = createIsolatedScope(
                cx = cx,
                extensionId = extensionId,
                logs = logs,
                allowNetwork = allowNetwork,
                allowStorage = allowStorage,
                allowedDomains = allowedDomains,
            )
            val result = cx.evaluateString(scope, jsSource, "$extensionId/index.js", 1, null)
            ExtensionRuntimeResult(
                value = if (result == null || result === Context.getUndefinedValue()) null else Context.toString(result),
                logs = logs,
            )
        } catch (e: Throwable) {
            ExtensionRuntimeResult(error = e.message ?: "JavaScript execution error", logs = logs)
        } finally {
            Context.exit()
        }
    }

    suspend fun invokeProviderHook(
        extensionId: String,
        jsSource: String,
        hookCandidates: List<String>,
        args: List<Any?>,
        allowNetwork: Boolean = true,
        allowStorage: Boolean = true,
        allowedDomains: List<String> = emptyList(),
        timeoutMs: Long = defaultTimeoutMs,
    ): ExtensionRuntimeResult<String> = withContext(Dispatchers.IO) {
        val logs = mutableListOf<String>()
        val cx = contextFactory.enterContext() as SandboxedRhinoContext
        cx.deadlineEpochMs = System.currentTimeMillis() + timeoutMs
        try {
            val scope = createIsolatedScope(
                cx = cx,
                extensionId = extensionId,
                logs = logs,
                allowNetwork = allowNetwork,
                allowStorage = allowStorage,
                allowedDomains = allowedDomains,
            )
            cx.evaluateString(scope, jsSource, "$extensionId/index.js", 1, null)

            val registered = scope.get("__azureusRegisteredExt", scope) as? Scriptable
            val targetFn = findHookFunction(registered, scope, hookCandidates)
                ?: return@withContext ExtensionRuntimeResult(
                    error = "Extension '$extensionId' does not implement ${hookCandidates.joinToString(" / ")}.",
                    logs = logs,
                )

            val thisObj = registered ?: scope
            val jsArgs = args.map { arg -> Context.javaToJS(arg, scope) }.toTypedArray()
            val rawResult = targetFn.call(cx, scope, thisObj, jsArgs)
            val json = serializeJsValueToJson(cx, scope, rawResult)
            ExtensionRuntimeResult(value = json, logs = logs)
        } catch (e: Throwable) {
            ExtensionRuntimeResult(error = e.message ?: "Provider hook execution failed", logs = logs)
        } finally {
            Context.exit()
        }
    }

    private fun findHookFunction(
        registered: Scriptable?,
        scope: Scriptable,
        candidates: List<String>,
    ): Function? {
        for (name in candidates) {
            val fromReg = registered?.get(name, registered)
            if (fromReg is Function) return fromReg
            val fromGlobal = scope.get(name, scope)
            if (fromGlobal is Function) return fromGlobal
        }
        return null
    }

    private fun createIsolatedScope(
        cx: Context,
        extensionId: String,
        logs: MutableList<String>,
        allowNetwork: Boolean,
        allowStorage: Boolean,
        allowedDomains: List<String>,
    ): ScriptableObject {
        val scope = cx.initSafeStandardObjects()

        // Explicitly strip any host/Java interop globals
        val blockedGlobals = listOf(
            "Packages", "java", "javax", "com", "org", "net", "edu", "android",
            "JavaAdapter", "JavaImporter", "importClass", "importPackage", "getClass",
            "load", "loadWithNewGlobal", "readFile", "readUrl", "runCommand",
        )
        blockedGlobals.forEach { scope.delete(it) }

        // registerExtension(spec)
        ScriptableObject.putProperty(
            scope,
            "registerExtension",
            object : BaseFunction() {
                override fun call(
                    cx: Context,
                    scope: Scriptable,
                    thisObj: Scriptable,
                    args: Array<out Any?>,
                ): Any {
                    val spec = args.firstOrNull() as? Scriptable
                    if (spec != null) {
                        ScriptableObject.putProperty(scope, "__azureusRegisteredExt", spec)
                    }
                    return Context.getUndefinedValue()
                }
            },
        )

        // console.log / info / warn / error
        val consoleObj = cx.newObject(scope) as ScriptableObject
        listOf("log", "info", "warn", "error").forEach { level ->
            ScriptableObject.putProperty(
                consoleObj,
                level,
                object : BaseFunction() {
                    override fun call(
                        cx: Context,
                        scope: Scriptable,
                        thisObj: Scriptable,
                        args: Array<out Any?>,
                    ): Any {
                        if (logs.size < 64) {
                            val msg = args.joinToString(" ") {
                                if (it == null || it === Context.getUndefinedValue()) "undefined" else Context.toString(it)
                            }
                            logs += "[$level] ${msg.take(400)}"
                        }
                        return Context.getUndefinedValue()
                    }
                },
            )
        }
        ScriptableObject.putProperty(scope, "console", consoleObj)

        // Controlled HTTP bridge: http.get / http.post / fetch
        val httpObj = cx.newObject(scope) as ScriptableObject
        ScriptableObject.putProperty(
            httpObj,
            "get",
            object : BaseFunction() {
                override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<out Any?>): Any {
                    if (!allowNetwork) throw SecurityException("Network permission is disabled for this extension.")
                    val url = Context.toString(args.getOrNull(0))
                    val headers = extractHeaders(args.getOrNull(1))
                    val resp = httpClient.request("GET", url, headers, null, allowedDomains)
                    return buildJsHttpResponse(cx, scope, resp)
                }
            },
        )
        ScriptableObject.putProperty(
            httpObj,
            "post",
            object : BaseFunction() {
                override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<out Any?>): Any {
                    if (!allowNetwork) throw SecurityException("Network permission is disabled for this extension.")
                    val url = Context.toString(args.getOrNull(0))
                    val body = args.getOrNull(1)?.let { Context.toString(it) } ?: ""
                    val headers = extractHeaders(args.getOrNull(2))
                    val resp = httpClient.request("POST", url, headers, body, allowedDomains)
                    return buildJsHttpResponse(cx, scope, resp)
                }
            },
        )
        ScriptableObject.putProperty(scope, "http", httpObj)

        ScriptableObject.putProperty(
            scope,
            "fetch",
            object : BaseFunction() {
                override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<out Any?>): Any {
                    if (!allowNetwork) throw SecurityException("Network permission is disabled for this extension.")
                    val url = Context.toString(args.getOrNull(0))
                    val options = args.getOrNull(1) as? Scriptable
                    val method = options?.get("method", options)
                        ?.takeIf { it !== Scriptable.NOT_FOUND && it !== Context.getUndefinedValue() }
                        ?.let { Context.toString(it) } ?: "GET"
                    val body = options?.get("body", options)
                        ?.takeIf { it !== Scriptable.NOT_FOUND && it !== Context.getUndefinedValue() }
                        ?.let { Context.toString(it) }
                    val headers = extractHeaders(options?.get("headers", options))
                    val resp = httpClient.request(method, url, headers, body, allowedDomains)
                    return buildJsHttpResponse(cx, scope, resp)
                }
            },
        )

        // Isolated per-extension storage: storage.get / set / remove
        val storageObj = cx.newObject(scope) as ScriptableObject
        ScriptableObject.putProperty(
            storageObj,
            "get",
            object : BaseFunction() {
                override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<out Any?>): Any? {
                    if (!allowStorage) throw SecurityException("Storage permission is disabled for this extension.")
                    val key = Context.toString(args.getOrNull(0))
                    return storageBridge?.get(extensionId, key)
                }
            },
        )
        ScriptableObject.putProperty(
            storageObj,
            "set",
            object : BaseFunction() {
                override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<out Any?>): Any {
                    if (!allowStorage) throw SecurityException("Storage permission is disabled for this extension.")
                    val key = Context.toString(args.getOrNull(0))
                    val value = args.getOrNull(1)?.let { Context.toString(it) } ?: ""
                    storageBridge?.set(extensionId, key, value)
                    return Context.getUndefinedValue()
                }
            },
        )
        ScriptableObject.putProperty(
            storageObj,
            "remove",
            object : BaseFunction() {
                override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<out Any?>): Any {
                    if (!allowStorage) throw SecurityException("Storage permission is disabled for this extension.")
                    val key = Context.toString(args.getOrNull(0))
                    storageBridge?.remove(extensionId, key)
                    return Context.getUndefinedValue()
                }
            },
        )
        ScriptableObject.putProperty(scope, "storage", storageObj)

        // Verified pure Kotlin utilities: utils.md5 / sha256 / base64Encode / base64Decode / urlEncode
        val utilsObj = cx.newObject(scope) as ScriptableObject
        ScriptableObject.putProperty(utilsObj, "md5", simpleStringFn { input ->
            MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        })
        ScriptableObject.putProperty(utilsObj, "sha256", simpleStringFn { input ->
            NetworkGuard.sha256Hex(input.toByteArray(Charsets.UTF_8))
        })
        ScriptableObject.putProperty(utilsObj, "base64Encode", simpleStringFn { input ->
            Base64.encodeToString(input.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        })
        ScriptableObject.putProperty(utilsObj, "base64Decode", simpleStringFn { input ->
            Base64.decode(input, Base64.DEFAULT).toString(Charsets.UTF_8)
        })
        ScriptableObject.putProperty(utilsObj, "urlEncode", simpleStringFn { input ->
            URLEncoder.encode(input, Charsets.UTF_8.name())
        })
        ScriptableObject.putProperty(scope, "utils", utilsObj)

        return scope
    }

    private fun simpleStringFn(transform: (String) -> String) = object : BaseFunction() {
        override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<out Any?>): Any {
            val input = args.getOrNull(0)?.let { Context.toString(it) } ?: ""
            return transform(input)
        }
    }

    private fun buildJsHttpResponse(cx: Context, scope: Scriptable, resp: SandboxHttpResponse): Scriptable {
        val obj = cx.newObject(scope) as ScriptableObject
        ScriptableObject.putProperty(obj, "status", resp.statusCode)
        ScriptableObject.putProperty(obj, "ok", resp.ok)
        ScriptableObject.putProperty(obj, "body", resp.body)
        ScriptableObject.putProperty(obj, "contentType", resp.contentType ?: "")
        ScriptableObject.putProperty(obj, "text", object : BaseFunction() {
            override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<out Any?>): Any = resp.body
        })
        ScriptableObject.putProperty(obj, "json", object : BaseFunction() {
            override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<out Any?>): Any? {
                return NativeJSON.parse(cx, scope, resp.body) { _, _, _, value -> value }
            }
        })
        return obj
    }

    private fun extractHeaders(raw: Any?): Map<String, String> {
        val obj = raw as? NativeObject ?: return emptyMap()
        val out = mutableMapOf<String, String>()
        for (id in obj.ids) {
            val key = id?.toString() ?: continue
            val value = obj.get(key, obj)
            if (value != null && value !== Scriptable.NOT_FOUND && value !== Context.getUndefinedValue()) {
                out[key] = Context.toString(value)
            }
        }
        return out
    }

    private fun serializeJsValueToJson(cx: Context, scope: Scriptable, value: Any?): String? {
        if (value == null || value === Context.getUndefinedValue()) return null
        if (value is String) return value
        return try {
            val str = NativeJSON.stringify(cx, scope, value, null, null)
            str?.toString()?.takeUnless { it == "undefined" }
        } catch (_: Exception) {
            Context.toString(value)
        }
    }
}
