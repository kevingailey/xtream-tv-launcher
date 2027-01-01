package com.xtreamtv.launcher.data.assistant

import com.xtreamtv.launcher.data.network.AppHttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class LocalLlmTimings(
    val promptTokens: Int = 0,
    val cachedPromptTokens: Int = 0,
    val promptEvalMs: Double = 0.0,
    val generatedTokens: Int = 0,
    val generationMs: Double = 0.0
)

data class ChatToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String
)

data class ChatCompletionChoice(
    val content: String?,
    val toolCalls: List<ChatToolCall> = emptyList(),
    val rawMessage: JsonObject,
    val timings: LocalLlmTimings? = null
)

class OpenAiAssistantClient(
    private val client: OkHttpClient = AppHttpClient.shared.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build(),
    private val tailnetProxyProvider: () -> String? = { null },
    private val useProxyForAllProvider: () -> Boolean = { false }
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    @Volatile
    private var cachedProxyKey: String? = null
    @Volatile
    private var cachedProxyClient: OkHttpClient? = null

    private fun clientForUrl(url: String): OkHttpClient {
        if (isLoopbackHostUrl(url)) return client
        val proxyAddr = tailnetProxyProvider()?.trim().orEmpty()
        if (proxyAddr.isBlank()) return client
        if (!useProxyForAllProvider() && !isTailnetHostUrl(url)) return client
        if (cachedProxyKey == proxyAddr && cachedProxyClient != null) {
            return cachedProxyClient!!
        }
        val host = proxyAddr.substringBefore(':').trim()
        val port = proxyAddr.substringAfter(':', "").toIntOrNull() ?: return client
        if (host.isBlank() || port !in 1..65535) return client
        return client.newBuilder()
            .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(host, port)))
            .build()
            .also {
                cachedProxyKey = proxyAddr
                cachedProxyClient = it
            }
    }

    private fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        return if (trimmed.isBlank()) "https://api.openai.com/v1" else trimmed
    }

    private fun Request.Builder.withOptionalAuth(apiKey: String): Request.Builder {
        val clean = apiKey.trim()
        if (clean.isNotEmpty()) {
            header("Authorization", "Bearer $clean")
        }
        return this
    }

    suspend fun listModels(baseUrl: String, apiKey: String): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${normalizeBaseUrl(baseUrl)}/models"
            val req = Request.Builder()
                .url(url)
                .withOptionalAuth(apiKey)
                .get()
                .build()
            clientForUrl(url).newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IOException("HTTP ${resp.code} fetching models: ${body.take(180)}")
                }
                val root = json.parseToJsonElement(body).jsonObject
                val data = root["data"]?.jsonArray ?: JsonArray(emptyList())
                data.mapNotNull { item ->
                    runCatching { item.jsonObject["id"]?.jsonPrimitive?.contentOrNull }.getOrNull()
                }.distinct().sorted()
            }
        }
    }

    suspend fun transcribeAudio(
        baseUrl: String,
        apiKey: String,
        model: String,
        audioBytes: ByteArray,
        filename: String = "voice.wav",
        mimeType: String = "audio/wav"
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${normalizeBaseUrl(baseUrl)}/audio/transcriptions"
            val cleanModel = model.trim().ifBlank { "whisper-1" }
            val mediaType = runCatching { mimeType.toMediaType() }.getOrElse { "audio/wav".toMediaType() }
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("model", cleanModel)
                .addFormDataPart("file", filename.ifBlank { "voice.wav" }, audioBytes.toRequestBody(mediaType))
                .build()
            val req = Request.Builder()
                .url(url)
                .withOptionalAuth(apiKey)
                .post(multipart)
                .build()
            clientForUrl(url).newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IOException("STT HTTP ${resp.code}: ${body.take(180)}")
                }
                val parsed = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                val text = parsed?.get("text")?.jsonPrimitive?.contentOrNull ?: body.trim()
                text.trim()
            }
        }
    }

    suspend fun synthesizeSpeech(
        baseUrl: String,
        apiKey: String,
        model: String,
        voice: String,
        text: String
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${normalizeBaseUrl(baseUrl)}/audio/speech"
            val payload = buildJsonObject {
                put("model", model.trim().ifBlank { "tts-1" })
                put("voice", voice.trim().ifBlank { "alloy" })
                put("input", text.trim())
                put("response_format", "mp3")
            }.toString()
            val req = Request.Builder()
                .url(url)
                .withOptionalAuth(apiKey)
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            clientForUrl(url).newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty()
                    throw IOException("TTS HTTP ${resp.code}: ${err.take(180)}")
                }
                resp.body?.bytes() ?: throw IOException("Empty TTS audio response")
            }
        }
    }

    suspend fun chatCompletion(
        baseUrl: String,
        apiKey: String,
        model: String,
        messages: JsonArray,
        tools: JsonArray,
        temperature: Double = 0.3,
        maxTokens: Int? = null,
        readTimeoutSec: Long? = null
    ): Result<ChatCompletionChoice> = withContext(Dispatchers.IO) {
        try {
            val url = "${normalizeBaseUrl(baseUrl)}/chat/completions"
            val isLoopback = isLoopbackHostUrl(url)
            val payload = buildJsonObject {
                put("model", model.trim().ifBlank { "gpt-4o-mini" })
                put("messages", messages)
                if (tools.isNotEmpty()) {
                    put("tools", tools)
                    put("tool_choice", "auto")
                }
                put("temperature", temperature)
                if (isLoopback) {
                    put("cache_prompt", true)
                }
                if (maxTokens != null && maxTokens > 0) {
                    put("max_tokens", maxTokens)
                }
            }.toString()
            val req = Request.Builder()
                .url(url)
                .withOptionalAuth(apiKey)
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            val baseHttp = clientForUrl(url)
            val httpClient = if (readTimeoutSec != null && readTimeoutSec in 5L..120L) {
                baseHttp.newBuilder().readTimeout(readTimeoutSec, TimeUnit.SECONDS).build()
            } else {
                baseHttp
            }
            val call = httpClient.newCall(req)
            val bodyAndSuccess: Pair<Int, String> = suspendCancellableCoroutine { cont ->
                cont.invokeOnCancellation {
                    call.cancel()
                }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) {
                            cont.resumeWithException(e)
                        }
                    }

                    override fun onResponse(call: Call, response: Response) {
                        response.use { resp ->
                            try {
                                val text = resp.body?.string().orEmpty()
                                if (cont.isActive) {
                                    cont.resume(resp.code to text)
                                }
                            } catch (e: IOException) {
                                if (cont.isActive) {
                                    cont.resumeWithException(e)
                                }
                            }
                        }
                    }
                })
            }
            val (code, body) = bodyAndSuccess
            if (code !in 200..299) {
                throw IOException("Chat HTTP $code: ${body.take(220)}")
            }
            val root = json.parseToJsonElement(body).jsonObject
            val timingsObj = root["timings"]?.let { runCatching { it.jsonObject }.getOrNull() }
            val usageObj = root["usage"]?.let { runCatching { it.jsonObject }.getOrNull() }
            val parsedTimings = if (timingsObj != null || usageObj != null) {
                LocalLlmTimings(
                    promptTokens = timingsObj?.get("prompt_n")?.jsonPrimitive?.intOrNull
                        ?: usageObj?.get("prompt_tokens")?.jsonPrimitive?.intOrNull ?: 0,
                    cachedPromptTokens = timingsObj?.get("cache_n")?.jsonPrimitive?.intOrNull ?: 0,
                    promptEvalMs = timingsObj?.get("prompt_ms")?.jsonPrimitive?.doubleOrNull ?: 0.0,
                    generatedTokens = timingsObj?.get("predicted_n")?.jsonPrimitive?.intOrNull
                        ?: usageObj?.get("completion_tokens")?.jsonPrimitive?.intOrNull ?: 0,
                    generationMs = timingsObj?.get("predicted_ms")?.jsonPrimitive?.doubleOrNull ?: 0.0
                )
            } else {
                null
            }
            val choices = root["choices"]?.jsonArray
                ?: throw IOException("Chat response missing 'choices'")
            if (choices.isEmpty()) {
                throw IOException("Chat response returned empty 'choices'")
            }
            val message = choices[0].jsonObject["message"]?.jsonObject
                ?: throw IOException("Chat choice missing 'message'")
            val rawContent = message["content"]?.let { elem ->
                runCatching { elem.jsonPrimitive.contentOrNull }.getOrNull()
            }
            val jsonToolCalls = message["tool_calls"]?.let { elem ->
                runCatching { elem.jsonArray }.getOrNull()
            }.orEmpty().mapIndexedNotNull { idx, item ->
                val tc = runCatching { item.jsonObject }.getOrNull() ?: return@mapIndexedNotNull null
                val fn = tc["function"]?.jsonObject ?: return@mapIndexedNotNull null
                val name = fn["name"]?.jsonPrimitive?.contentOrNull ?: return@mapIndexedNotNull null
                val args = fn["arguments"]?.jsonPrimitive?.contentOrNull ?: "{}"
                val id = tc["id"]?.jsonPrimitive?.contentOrNull ?: "call_$idx"
                ChatToolCall(id = id, name = name, argumentsJson = args)
            }
            val choice = if (jsonToolCalls.isNotEmpty() || rawContent.isNullOrBlank()) {
                ChatCompletionChoice(
                    content = rawContent,
                    toolCalls = jsonToolCalls,
                    rawMessage = message,
                    timings = parsedTimings
                )
            } else {
                val parsed = LocalToolCallParser.parse(rawContent)
                if (parsed.calls.isNotEmpty()) {
                    ChatCompletionChoice(
                        content = parsed.cleanedContent.ifBlank { null },
                        toolCalls = parsed.calls,
                        rawMessage = message,
                        timings = parsedTimings
                    )
                } else {
                    ChatCompletionChoice(
                        content = rawContent,
                        toolCalls = emptyList(),
                        rawMessage = message,
                        timings = parsedTimings
                    )
                }
            }
            Result.success(choice)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    companion object {
        fun buildUserMessage(
            text: String,
            imageDataUrl: String? = null,
            detail: String = "low"
        ): JsonObject = buildUserMessage(
            text = text,
            imageDataUrls = if (imageDataUrl.isNullOrBlank()) emptyList() else listOf(imageDataUrl),
            detail = detail
        )

        fun buildUserMessage(
            text: String,
            imageDataUrls: List<String>,
            detail: String = "low"
        ): JsonObject = buildJsonObject {
            val validImages = imageDataUrls.filter { it.isNotBlank() }
            put("role", "user")
            if (validImages.isEmpty()) {
                put("content", text)
            } else {
                val parts = mutableListOf<JsonObject>(
                    buildJsonObject {
                        put("type", "text")
                        put("text", text)
                    }
                )
                validImages.forEach { url ->
                    parts.add(
                        buildJsonObject {
                            put("type", "image_url")
                            put(
                                "image_url",
                                buildJsonObject {
                                    put("url", url)
                                    put("detail", detail)
                                }
                            )
                        }
                    )
                }
                put("content", JsonArray(parts))
            }
        }

        fun isUnsupportedVisionError(err: Throwable?): Boolean {
            val msg = err?.message.orEmpty()
            return msg.contains("HTTP 400") || msg.contains("HTTP 415") || msg.contains("HTTP 422")
        }

        fun isLoopbackHostUrl(url: String): Boolean {
            val host = runCatching { URI(url.trim()).host.orEmpty() }.getOrDefault("").lowercase()
                .removePrefix("[").removeSuffix("]")
            return host == "127.0.0.1" || host == "localhost" || host == "::1"
        }

        fun isTailnetHostUrl(url: String): Boolean {
            val host = runCatching { URI(url.trim()).host.orEmpty() }.getOrDefault("").lowercase()
            return host.startsWith("100.") || host.endsWith(".ts.net")
        }
    }
}
