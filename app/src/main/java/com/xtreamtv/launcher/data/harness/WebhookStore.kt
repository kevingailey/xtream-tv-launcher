package com.xtreamtv.launcher.data.harness

import com.xtreamtv.launcher.data.assistant.OpenAiAssistantClient
import com.xtreamtv.launcher.data.network.AppHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

@Serializable
data class TvWebhook(
    val id: String,
    val name: String,
    val url: String,
    val method: String = "POST",
    val headers: Map<String, String> = emptyMap(),
    val bodyTemplate: String = "",
    val description: String = ""
)

data class WebhookExecutionResult(
    val ok: Boolean,
    val webhookId: String,
    val webhookName: String,
    val httpCode: Int = 0,
    val message: String,
    val responsePreview: String = ""
)

class WebhookStore(
    private val storageFile: File?,
    private val baseClient: OkHttpClient = AppHttpClient.shared,
    private val tailnetProxyProvider: () -> String? = { null }
) {
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }
    private val webhooks = mutableListOf<TvWebhook>()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val textMediaType = "text/plain; charset=utf-8".toMediaType()

    init {
        loadFromDisk()
    }

    fun listAll(maskSecrets: Boolean = false): List<TvWebhook> = synchronized(lock) {
        if (!maskSecrets) return webhooks.toList()
        webhooks.map { wh ->
            wh.copy(
                headers = wh.headers.mapValues { (k, v) ->
                    if (isSecretHeaderKey(k) && v.isNotBlank()) "••••••••" else v
                }
            )
        }
    }

    fun count(): Int = synchronized(lock) { webhooks.size }

    fun findMatching(query: String): TvWebhook? = synchronized(lock) {
        val q = query.trim().lowercase()
        if (q.isBlank()) return null
        webhooks.firstOrNull { it.id.equals(q, ignoreCase = true) }
            ?: webhooks.firstOrNull { it.name.equals(q, ignoreCase = true) }
            ?: webhooks.firstOrNull { it.name.lowercase().startsWith(q) }
            ?: webhooks.firstOrNull { it.name.lowercase().contains(q) }
    }

    fun upsert(
        name: String,
        url: String,
        method: String = "POST",
        headers: Map<String, String> = emptyMap(),
        bodyTemplate: String = "",
        description: String = "",
        id: String? = null
    ): Result<TvWebhook> = synchronized(lock) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("Webhook name is required"))
        }
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://", ignoreCase = true) && !cleanUrl.startsWith("https://", ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("Webhook URL must start with http:// or https://"))
        }
        val cleanMethod = method.trim().uppercase().ifBlank { "POST" }
        if (cleanMethod !in VALID_METHODS) {
            return Result.failure(IllegalArgumentException("Unsupported HTTP method '$method'"))
        }
        val slug = id?.trim()?.takeIf { it.isNotBlank() }
            ?: ("wh_" + cleanName.lowercase().replace(Regex("""[^a-z0-9]+"""), "_").trim('_').ifBlank { "webhook" })
        val existing = webhooks.firstOrNull { it.id == slug }
        if (existing == null && webhooks.size >= MAX_WEBHOOKS) {
            return Result.failure(IllegalStateException("Maximum of $MAX_WEBHOOKS webhooks reached"))
        }
        // Preserve masked secret header values when editing an existing webhook from Web UI
        val mergedHeaders = headers.entries.associate { (k, v) ->
            val key = k.trim()
            val value = if (v == "••••••••" && existing != null) {
                existing.headers[key].orEmpty()
            } else {
                v
            }
            key to value
        }.filterKeys { it.isNotBlank() }

        val webhook = TvWebhook(
            id = slug,
            name = cleanName,
            url = cleanUrl,
            method = cleanMethod,
            headers = mergedHeaders,
            bodyTemplate = bodyTemplate,
            description = description.trim()
        )
        webhooks.removeAll { it.id == slug }
        webhooks.add(webhook)
        persistLocked()
        Result.success(webhook)
    }

    fun delete(idOrName: String): Boolean = synchronized(lock) {
        val target = findMatching(idOrName) ?: return false
        val removed = webhooks.removeAll { it.id == target.id }
        if (removed) persistLocked()
        removed
    }

    suspend fun execute(
        query: String,
        payload: String = "",
        contextVars: Map<String, String> = emptyMap()
    ): WebhookExecutionResult = withContext(Dispatchers.IO) {
        val webhook = findMatching(query)
            ?: return@withContext WebhookExecutionResult(
                ok = false,
                webhookId = "",
                webhookName = query,
                message = "No saved webhook matched '$query'."
            )

        val vars = buildMap {
            put("value", payload)
            put("channel", contextVars["channel"].orEmpty())
            put("show", contextVars["show"].orEmpty())
            contextVars.forEach { (k, v) -> put(k, v) }
        }

        val resolvedUrl = substituteTemplate(webhook.url, vars, urlEncode = true)
        val rawBody = when {
            webhook.bodyTemplate.isNotBlank() -> substituteTemplate(webhook.bodyTemplate, vars, urlEncode = false)
            payload.isNotBlank() -> payload
            else -> ""
        }

        val reqBuilder = Request.Builder().url(resolvedUrl)
        var hasContentType = false
        webhook.headers.forEach { (k, v) ->
            if (k.equals("content-type", ignoreCase = true)) hasContentType = true
            if (k.isNotBlank() && v.isNotBlank()) {
                reqBuilder.header(k, v)
            }
        }

        val method = webhook.method.uppercase()
        if (method == "GET" || method == "DELETE") {
            reqBuilder.method(method, null)
        } else {
            val trimmedBody = rawBody.trim()
            val mediaType = if (trimmedBody.startsWith("{") || trimmedBody.startsWith("[")) jsonMediaType else textMediaType
            val body = rawBody.toRequestBody(if (hasContentType) null else mediaType)
            reqBuilder.method(method, body)
        }

        val client = clientForUrl(resolvedUrl)
        runCatching {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val preview = resp.body?.string().orEmpty().replace(Regex("""\s+"""), " ").trim().take(200)
                if (resp.isSuccessful) {
                    WebhookExecutionResult(
                        ok = true,
                        webhookId = webhook.id,
                        webhookName = webhook.name,
                        httpCode = resp.code,
                        message = "Triggered '${webhook.name}' (HTTP ${resp.code}).",
                        responsePreview = preview
                    )
                } else {
                    WebhookExecutionResult(
                        ok = false,
                        webhookId = webhook.id,
                        webhookName = webhook.name,
                        httpCode = resp.code,
                        message = "Webhook '${webhook.name}' returned HTTP ${resp.code}.",
                        responsePreview = preview
                    )
                }
            }
        }.getOrElse { err ->
            WebhookExecutionResult(
                ok = false,
                webhookId = webhook.id,
                webhookName = webhook.name,
                message = "Webhook '${webhook.name}' failed: ${err.message}"
            )
        }
    }

    private fun clientForUrl(url: String): OkHttpClient {
        val builder = baseClient.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .writeTimeout(6, TimeUnit.SECONDS)
        if (!OpenAiAssistantClient.isLoopbackHostUrl(url) && OpenAiAssistantClient.isTailnetHostUrl(url)) {
            val proxyAddr = tailnetProxyProvider()?.trim().orEmpty()
            val host = proxyAddr.substringBefore(':').trim()
            val port = proxyAddr.substringAfter(':', "").toIntOrNull()
            if (host.isNotBlank() && port != null && port in 1..65535) {
                builder.proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(host, port)))
            }
        }
        return builder.build()
    }

    private fun substituteTemplate(template: String, vars: Map<String, String>, urlEncode: Boolean): String {
        return placeholderRegex.replace(template) { m ->
            val key = m.groupValues[1]
            val value = vars[key].orEmpty()
            if (urlEncode) URLEncoder.encode(value, StandardCharsets.UTF_8.name()) else value
        }
    }

    private fun loadFromDisk() {
        val file = storageFile ?: return
        if (!file.exists()) return
        runCatching {
            val loaded = json.decodeFromString<List<TvWebhook>>(file.readText())
            synchronized(lock) {
                webhooks.clear()
                webhooks.addAll(loaded.filter { it.name.isNotBlank() && it.url.isNotBlank() }.take(MAX_WEBHOOKS))
            }
        }
    }

    private fun persistLocked() {
        val file = storageFile ?: return
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(webhooks))
            tmp.renameTo(file)
        }
    }

    companion object {
        const val MAX_WEBHOOKS = 32
        val VALID_METHODS = setOf("GET", "POST", "PUT", "PATCH", "DELETE")
        private val placeholderRegex = Regex("""\{\{([a-zA-Z0-9_]+)\}\}""")
        private val secretKeyTokens = listOf("auth", "token", "key", "secret", "cookie")

        fun isSecretHeaderKey(key: String): Boolean {
            val lower = key.lowercase()
            return secretKeyTokens.any { lower.contains(it) }
        }
    }
}
