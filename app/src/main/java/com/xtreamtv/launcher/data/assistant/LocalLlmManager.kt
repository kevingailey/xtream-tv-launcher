package com.xtreamtv.launcher.data.assistant

import android.content.Context
import android.util.Log
import com.xtreamtv.launcher.data.captions.CaptionEnginePool
import com.xtreamtv.launcher.data.network.AppHttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface LocalLlmState {
    data object NotDownloaded : LocalLlmState
    data class Downloading(val progressPercent: Int, val stage: String) : LocalLlmState
    data class Ready(
        val totalBytes: Long,
        val fileName: String,
        val serverRunning: Boolean = false,
        val hasMmproj: Boolean = false,
        val mmprojFileName: String = ""
    ) : LocalLlmState
    data class Error(val message: String) : LocalLlmState
}

enum class LocalLlmPreset(
    val id: String,
    val label: String,
    val approxSizeMb: Int,
    val url: String,
    val mmprojUrl: String = ""
) {
    LFM2_5_VL_450M_Q4(
        id = "lfm2.5-vl-450m-q4",
        label = "LFM2.5-VL-450M Q4_K_M + Vision · ~320 MB (Screen + OCR)",
        approxSizeMb = 320,
        url = "https://huggingface.co/LiquidAI/LFM2.5-VL-450M-GGUF/resolve/main/LFM2.5-VL-450M-Q4_K_M.gguf",
        mmprojUrl = "https://huggingface.co/LiquidAI/LFM2.5-VL-450M-GGUF/resolve/main/mmproj-LFM2.5-VL-450m-Q8_0.gguf"
    ),
    LFM2_5_350M_Q4(
        id = "lfm2.5-350m-q4",
        label = "LFM2.5-350M Q4_K_M · ~230 MB (Text Only)",
        approxSizeMb = 230,
        url = "https://huggingface.co/LiquidAI/LFM2.5-350M-GGUF/resolve/main/LFM2.5-350M-Q4_K_M.gguf"
    ),
    LFM2_350M_Q4(
        id = "lfm2-350m-q4",
        label = "LFM2-350M Q4_K_M · ~230 MB (Legacy)",
        approxSizeMb = 230,
        url = "https://huggingface.co/LiquidAI/LFM2-350M-GGUF/resolve/main/LFM2-350M-Q4_K_M.gguf"
    ),
    LFM2_700M_Q4(
        id = "lfm2-700m-q4",
        label = "LFM2-700M Q4_K_M · ~450 MB (64-bit TV)",
        approxSizeMb = 450,
        url = "https://huggingface.co/LiquidAI/LFM2-700M-GGUF/resolve/main/LFM2-700M-Q4_K_M.gguf"
    )
}

enum class InferencePriority {
    INTERACTIVE,
    MANUAL_AI,
    BACKGROUND_RECAP,
    BACKGROUND_XRAY,
    BACKGROUND_WARMUP
}

data class LocalPromptWarmupSpec(
    val systemPrompt: String,
    val tools: JsonArray,
    val cacheKey: String
)

data class LocalLlmTestResult(
    val reply: String,
    val toolCalls: List<String>,
    val durationMs: Long,
    val telemetry: String = ""
)

class LocalLlmManager private constructor(
    private val modelDir: File,
    private val nativeLibDir: File,
    private val slotCacheDir: File,
    private val tailnetProxyProvider: () -> String?
) {
    private val baseClient = AppHttpClient.shared.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val healthClient = AppHttpClient.shared.newBuilder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .build()

    private val slotClient = AppHttpClient.shared.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .build()

    private val serverMutex = Mutex()
    private val runtimeScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow(inspectCurrentState())
    val state: StateFlow<LocalLlmState> = _state.asStateFlow()

    @Volatile
    private var serverProcess: Process? = null
    @Volatile
    private var serverReady: Boolean = false
    @Volatile
    private var activePort: Int = 0
    @Volatile
    private var activeModelPath: String = ""
    @Volatile
    private var activeWithMmproj: Boolean = false
    @Volatile
    private var lastInferenceMs: Long = 0L
    @Volatile
    private var lastTelemetry: String = ""
    @Volatile
    private var promptSlotStatus: String = ""
    @Volatile
    private var inferenceInFlight: Boolean = false
    @Volatile
    private var keepWarmInForeground: Boolean = true
    @Volatile
    private var activeBackgroundJob: Job? = null
    @Volatile
    private var pendingSevereMemoryRelease: Boolean = false
    @Volatile
    private var pendingPromptPrecache: Boolean = false
    @Volatile
    private var onServerStartedCallback: (() -> Unit)? = null
    @Volatile
    private var warmupSpecProvider: (() -> LocalPromptWarmupSpec?)? = null

    private var warmupJob: Job? = null
    private var idleReleaseJob: Job? = null
    private val logLock = Any()
    private val stderrTail = ArrayDeque<String>()

    fun lastInferenceDurationMs(): Long = lastInferenceMs

    fun lastTelemetrySummary(): String = lastTelemetry

    fun lastSlotCacheStatus(): String = promptSlotStatus

    fun isInferenceInFlight(): Boolean = inferenceInFlight

    fun setForegroundWarm(keepWarm: Boolean) {
        keepWarmInForeground = keepWarm
        if (keepWarm) {
            idleReleaseJob?.cancel()
            idleReleaseJob = null
        } else if (serverProcess != null) {
            scheduleIdleRelease()
        }
    }

    fun setOnServerStarted(callback: (() -> Unit)?) {
        onServerStartedCallback = callback
    }

    fun setWarmupSpecProvider(provider: (() -> LocalPromptWarmupSpec?)?) {
        warmupSpecProvider = provider
    }

    fun refreshState(): LocalLlmState {
        val current = _state.value
        if (current is LocalLlmState.Downloading) return current
        val next = inspectCurrentState()
        _state.value = next
        return next
    }

    fun hasBinary(): Boolean {
        val bin = serverBinaryFile()
        return bin.exists() && bin.canExecute()
    }

    fun isModelReady(): Boolean = locateGgufFile() != null

    fun isServerRunning(): Boolean = serverReady && serverProcess?.isAlive == true

    fun hasMmproj(): Boolean = locateMmprojFile() != null

    fun installLocalGgufFile(sourceFile: File): Result<String> {
        if (!sourceFile.exists() || !sourceFile.isFile) {
            return Result.failure(IllegalArgumentException("Source GGUF file missing"))
        }
        if (!hasGgufMagicHeader(sourceFile)) {
            return Result.failure(IllegalArgumentException("File '${sourceFile.name}' is not a valid GGUF file"))
        }
        if (!modelDir.exists() && !modelDir.mkdirs()) {
            return Result.failure(IOException("Cannot create LLM directory"))
        }
        val incomingIsMmproj = isMmprojFile(sourceFile)
        val targetFile = File(modelDir, sourceFile.name)
        modelDir.listFiles()?.forEach { f ->
            if (f.isFile && f.name.endsWith(".gguf", ignoreCase = true) &&
                isMmprojFile(f) == incomingIsMmproj &&
                f.canonicalPath != targetFile.canonicalPath
            ) {
                runCatching { f.delete() }
            }
        }
        if (targetFile.exists()) targetFile.delete()
        sourceFile.copyTo(targetFile, overwrite = true)
        sourceFile.delete()
        clearSlotCache()
        refreshState()
        val label = if (incomingIsMmproj) "vision projector" else "local LLM"
        return Result.success("Installed $label: ${targetFile.name}")
    }

    suspend fun downloadModel(rawUrl: String, mmprojUrlOverride: String? = null): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanUrl = rawUrl.trim()
        if (cleanUrl.isBlank()) {
            val err = "On-device LLM GGUF URL is empty"
            _state.value = LocalLlmState.Error(err)
            return@withContext Result.failure(IllegalArgumentException(err))
        }
        if (_state.value is LocalLlmState.Downloading) {
            return@withContext Result.failure(IllegalStateException("Local LLM download already in progress"))
        }
        if (!modelDir.exists() && !modelDir.mkdirs()) {
            val err = "Cannot create LLM directory: ${modelDir.absolutePath}"
            _state.value = LocalLlmState.Error(err)
            return@withContext Result.failure(IOException(err))
        }

        stopServerAwait()
        val fileName = deriveGgufFileName(cleanUrl)
        val tmpFile = File(modelDir, "$fileName.tmp")
        val targetFile = File(modelDir, fileName)

        return@withContext runCatching {
            _state.value = LocalLlmState.Downloading(0, "Downloading $fileName…")
            val req = Request.Builder()
                .url(cleanUrl)
                .header("User-Agent", "XtreamTVLauncher/1.0")
                .get()
                .build()
            downloadClientForUrl(cleanUrl).newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("HTTP ${resp.code} downloading GGUF model")
                }
                val body = resp.body ?: throw IOException("Empty response body downloading GGUF model")
                val expectedBytes = body.contentLength().takeIf { it > 0L } ?: APPROX_FALLBACK_BYTES
                body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buf = ByteArray(64 * 1024)
                        var downloaded = 0L
                        var lastEmitMs = 0L
                        while (true) {
                            val read = input.read(buf)
                            if (read == -1) break
                            output.write(buf, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 250L) {
                                lastEmitMs = now
                                val pct = ((downloaded * 98L) / expectedBytes).toInt().coerceIn(0, 98)
                                val mbDone = downloaded / (1024L * 1024L)
                                _state.value = LocalLlmState.Downloading(pct, "Downloading $fileName (${mbDone} MB)…")
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (!hasGgufMagicHeader(tmpFile)) {
                throw IOException("Downloaded file is not a valid GGUF model (bad magic header)")
            }

            // Replace any previous main .gguf (preserve companion mmproj vision projector!)
            modelDir.listFiles()?.forEach { f ->
                if (f.isFile && f.name.endsWith(".gguf", ignoreCase = true) && !isMmprojFile(f) && f.canonicalPath != targetFile.canonicalPath) {
                    runCatching { f.delete() }
                }
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }

            val companionMmprojUrl = mmprojUrlOverride?.trim()?.takeIf { it.isNotBlank() }
                ?: LocalLlmPreset.entries.firstOrNull { it.url.equals(cleanUrl, ignoreCase = true) }?.mmprojUrl?.takeIf { it.isNotBlank() }
            if (companionMmprojUrl != null) {
                downloadMmprojLocked(companionMmprojUrl).getOrElse { err ->
                    Log.w(TAG, "Companion mmproj download skipped/failed: ${err.message}")
                }
            }

            val size = targetFile.length()
            val mm = locateMmprojFile()
            Log.i(TAG, "Local GGUF ready: ${targetFile.name} (${size / (1024 * 1024)} MB, mmproj=${mm?.name ?: "none"})")
            _state.value = LocalLlmState.Ready(
                totalBytes = size,
                fileName = targetFile.name,
                serverRunning = false,
                hasMmproj = mm != null,
                mmprojFileName = mm?.name.orEmpty()
            )
            Unit
        }.onFailure { err ->
            runCatching { tmpFile.delete() }
            Log.w(TAG, "Local GGUF download failed: ${err.message}", err)
            _state.value = LocalLlmState.Error(err.message ?: "Failed to download GGUF model")
        }
    }

    suspend fun downloadMmproj(rawUrl: String): Result<Unit> = withContext(Dispatchers.IO) {
        stopServerAwait()
        val res = downloadMmprojLocked(rawUrl)
        refreshState()
        res
    }

    private fun downloadMmprojLocked(rawUrl: String): Result<Unit> {
        val cleanUrl = rawUrl.trim()
        if (cleanUrl.isBlank()) {
            return Result.failure(IllegalArgumentException("mmproj URL is empty"))
        }
        if (!modelDir.exists() && !modelDir.mkdirs()) {
            return Result.failure(IOException("Cannot create LLM directory"))
        }
        val derived = deriveGgufFileName(cleanUrl)
        val fileName = if (derived.contains("mmproj", ignoreCase = true)) derived else "mmproj-$derived"
        val tmpFile = File(modelDir, "$fileName.tmp")
        val targetFile = File(modelDir, fileName)
        return runCatching {
            _state.value = LocalLlmState.Downloading(0, "Downloading vision projector $fileName…")
            val req = Request.Builder()
                .url(cleanUrl)
                .header("User-Agent", "XtreamTVLauncher/1.0")
                .get()
                .build()
            downloadClientForUrl(cleanUrl).newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} downloading mmproj")
                val body = resp.body ?: throw IOException("Empty response body downloading mmproj")
                val expectedBytes = body.contentLength().takeIf { it > 0L } ?: (95L * 1024L * 1024L)
                body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buf = ByteArray(64 * 1024)
                        var downloaded = 0L
                        var lastEmitMs = 0L
                        while (true) {
                            val read = input.read(buf)
                            if (read == -1) break
                            output.write(buf, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 250L) {
                                lastEmitMs = now
                                val pct = ((downloaded * 98L) / expectedBytes).toInt().coerceIn(0, 98)
                                val mbDone = downloaded / (1024L * 1024L)
                                _state.value = LocalLlmState.Downloading(pct, "Downloading vision projector (${mbDone} MB)…")
                            }
                        }
                        output.flush()
                    }
                }
            }
            if (!hasGgufMagicHeader(tmpFile)) {
                throw IOException("Downloaded mmproj is not a valid GGUF file")
            }
            modelDir.listFiles()?.forEach { f ->
                if (f.isFile && isMmprojFile(f) && f.canonicalPath != targetFile.canonicalPath) {
                    runCatching { f.delete() }
                }
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            Unit
        }.onFailure { runCatching { tmpFile.delete() } }
    }

    suspend fun deleteMmproj() = withContext(Dispatchers.IO) {
        stopServerAwait()
        modelDir.listFiles()?.forEach { f ->
            if (f.isFile && isMmprojFile(f)) runCatching { f.delete() }
        }
        clearSlotCache()
        refreshState()
    }

    suspend fun deleteModel() = withContext(Dispatchers.IO) {
        stopServerAwait()
        if (modelDir.exists()) {
            modelDir.deleteRecursively()
        }
        clearSlotCache()
        _state.value = LocalLlmState.NotDownloaded
        Log.i(TAG, "Local LLM model deleted")
    }

    suspend fun ensureServerRunning(): Result<String> = serverMutex.withLock {
        runCatching { ensureServerRunningLocked() }
    }

    private suspend fun ensureServerRunningLocked(requireVision: Boolean = false): String = withContext(Dispatchers.IO) {
        val bin = serverBinaryFile()
        if (!bin.exists()) {
            throw IllegalStateException("libllama_server.so missing from native library dir")
        }
        if (!bin.canExecute()) {
            runCatching { bin.setExecutable(true) }
        }
        val modelFile = locateGgufFile()
            ?: throw IllegalStateException("No local GGUF model downloaded. Open Settings → Voice Assistant to download LFM2-350M.")

        val mmprojFile = locateMmprojFile()
        val attachMmproj = requireVision && mmprojFile != null

        val existing = serverProcess
        if (existing != null &&
            existing.isAlive &&
            serverReady &&
            activePort > 0 &&
            activeModelPath == modelFile.absolutePath &&
            (!attachMmproj || activeWithMmproj)
        ) {
            scheduleIdleRelease()
            return@withContext "http://127.0.0.1:$activePort/v1"
        }

        destroyProcessLocked()
        serverReady = false

        val port = findFreeLocalPort()
        runCatching { slotCacheDir.mkdirs() }
        val serverCmd = mutableListOf(
            bin.absolutePath,
            "--host", "127.0.0.1",
            "--port", port.toString(),
            "-m", modelFile.absolutePath
        ).apply {
            if (attachMmproj) {
                add("--mmproj")
                add(mmprojFile!!.absolutePath)
            }
            addAll(
                listOf(
                    "-c", CONTEXT_SIZE.toString(),
                    "-t", INFERENCE_THREADS.toString(),
                    "-tb", BATCH_THREADS.toString(),
                    "-b", BATCH_SIZE.toString(),
                    "-ub", UBATCH_SIZE.toString(),
                    "--parallel", "1",
                    "--jinja",
                    "--no-webui",
                    "--no-warmup",
                    "--flash-attn", "off",
                    "--cache-type-k", KV_CACHE_TYPE_K,
                    "--cache-type-v", KV_CACHE_TYPE_V,
                    "--cache-reuse", "64",
                    "--slot-save-path", slotCacheDir.absolutePath,
                    "--cache-ram", PROMPT_CACHE_RAM_MIB.toString(),
                    "--ctx-checkpoints", CTX_CHECKPOINTS.toString(),
                    "--checkpoint-min-step", CHECKPOINT_MIN_STEP.toString()
                )
            )
        }
        val cmd = if (File("/system/bin/sh").canExecute()) {
            mutableListOf(
                "/system/bin/sh",
                "-c",
                "command -v nice >/dev/null 2>&1 && exec nice -n 4 \"\$@\" || exec \"\$@\"",
                "llama-server"
            ).apply {
                addAll(serverCmd)
            }
        } else {
            serverCmd
        }
        synchronized(logLock) { stderrTail.clear() }
        Log.i(TAG, "Starting llama-server on 127.0.0.1:$port with ${modelFile.name}")
        val startMs = System.currentTimeMillis()
        val pb = ProcessBuilder(cmd)
            .directory(modelDir.takeIf { it.exists() })
            .redirectErrorStream(true)
        pb.environment()["LD_LIBRARY_PATH"] = nativeLibDir.absolutePath
        val proc = pb.start()
        serverProcess = proc
        activePort = port
        activeModelPath = modelFile.absolutePath
        activeWithMmproj = attachMmproj
        startLogDrainThread(proc)

        val healthUrl = "http://127.0.0.1:$port/health"
        val deadlineMs = startMs + STARTUP_TIMEOUT_MS
        var healthy = false
        while (System.currentTimeMillis() < deadlineMs) {
            if (!proc.isAlive) {
                val exit = runCatching { proc.exitValue() }.getOrDefault(-1)
                val tail = recentStderr()
                destroyProcessLocked()
                throw IOException("llama-server exited early (code=$exit): $tail")
            }
            val ok = runCatching {
                healthClient.newCall(Request.Builder().url(healthUrl).get().build()).execute().use { r ->
                    r.code == 200 && !r.body?.string().orEmpty().contains("loading", ignoreCase = true)
                }
            }.getOrDefault(false)
            if (ok) {
                healthy = true
                break
            }
            delay(250L)
        }
        if (!healthy) {
            val tail = recentStderr()
            destroyProcessLocked()
            throw IOException("llama-server failed to become healthy within ${STARTUP_TIMEOUT_MS / 1000}s: $tail")
        }

        serverReady = true
        runCatching { onServerStartedCallback?.invoke() }
        val bootMs = System.currentTimeMillis() - startMs
        Log.i(TAG, "llama-server ready in ${bootMs}ms on port $port (ctx=$CONTEXT_SIZE, ctk=$KV_CACHE_TYPE_K, mmproj=${if (attachMmproj) mmprojFile?.name else "on-demand"})")
        val spec = runCatching { warmupSpecProvider?.invoke() }.getOrNull()
        if (spec != null && spec.systemPrompt.isNotBlank()) {
            val slotName = buildSlotFileName(modelFile, spec.cacheKey, withMmproj = activeWithMmproj)
            val slotFile = File(slotCacheDir, slotName)
            if (slotFile.isFile && slotFile.length() > 0L) {
                val restoreStartMs = System.currentTimeMillis()
                val restored = postSlotAction(slotClient, "http://127.0.0.1:$port", "restore", slotName)
                val restoreMs = System.currentTimeMillis() - restoreStartMs
                if (restored) {
                    val sizeKb = slotFile.length() / 1024L
                    promptSlotStatus = "restored:$slotName (${sizeKb}KB)"
                    pendingPromptPrecache = false
                    Log.i(TAG, "Restored prompt slot $slotName (${sizeKb}KB) in ${restoreMs}ms")
                } else {
                    Log.w(TAG, "Failed to restore prompt slot $slotName; deleting and scheduling rebuild")
                    runCatching { slotFile.delete() }
                    promptSlotStatus = "restore_failed:$slotName"
                    pendingPromptPrecache = true
                    schedulePromptPrecache()
                }
            } else {
                pendingPromptPrecache = true
                schedulePromptPrecache()
            }
        }
        _state.value = LocalLlmState.Ready(
            totalBytes = modelFile.length(),
            fileName = modelFile.name,
            serverRunning = true,
            hasMmproj = mmprojFile != null,
            mmprojFileName = mmprojFile?.name.orEmpty()
        )
        scheduleIdleRelease()
        "http://127.0.0.1:$port/v1"
    }

    suspend fun completeWithLocalServer(
        client: OpenAiAssistantClient,
        messages: JsonArray,
        tools: JsonArray,
        maxTokens: Int = 256,
        readTimeoutSec: Long? = null,
        priority: InferencePriority = InferencePriority.INTERACTIVE
    ): Result<ChatCompletionChoice> {
        val isBackground = priority == InferencePriority.BACKGROUND_RECAP ||
            priority == InferencePriority.BACKGROUND_XRAY ||
            priority == InferencePriority.BACKGROUND_WARMUP
        if (isBackground && (serverMutex.isLocked || inferenceInFlight)) {
            return Result.failure(CancellationException("Skipped $priority: llama-server busy"))
        }
        if (!isBackground) {
            warmupJob?.cancel(CancellationException("Preempted by $priority"))
            activeBackgroundJob?.cancel(CancellationException("Preempted by $priority"))
        }
        idleReleaseJob?.cancel()
        val queueStartMs = System.currentTimeMillis()
        val callerJob = currentCoroutineContext()[Job]
        return serverMutex.withLock {
            val queueWaitMs = (System.currentTimeMillis() - queueStartMs).coerceAtLeast(0L)
            idleReleaseJob?.cancel()
            inferenceInFlight = true
            if (isBackground) {
                activeBackgroundJob = callerJob
            }
            try {
                val bootStartMs = System.currentTimeMillis()
                val requireVision = messagesContainImage(messages)
                val baseUrl = try {
                    ensureServerRunningLocked(requireVision = requireVision)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    return@withLock Result.failure(t)
                }
                val bootMs = (System.currentTimeMillis() - bootStartMs).coerceAtLeast(0L)
                val t0 = System.currentTimeMillis()
                var result = client.chatCompletion(
                    baseUrl = baseUrl,
                    apiKey = "",
                    model = "lfm2",
                    messages = messages,
                    tools = tools,
                    temperature = 0.1,
                    maxTokens = maxTokens,
                    readTimeoutSec = readTimeoutSec
                )
                var retry = 0
                while (retry < 2 && result.exceptionOrNull()?.message?.contains("HTTP 503") == true) {
                    retry++
                    Log.w(TAG, "llama-server returned HTTP 503; retrying ($retry/2) after 500ms")
                    delay(500L)
                    result = client.chatCompletion(
                        baseUrl = baseUrl,
                        apiKey = "",
                        model = "lfm2",
                        messages = messages,
                        tools = tools,
                        temperature = 0.1,
                        maxTokens = maxTokens,
                        readTimeoutSec = readTimeoutSec
                    )
                }
                val elapsed = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                lastInferenceMs = elapsed
                val choice = result.getOrNull()
                val tm = choice?.timings
                val summary = String.format(
                    Locale.US,
                    "priority=%s queue=%dms boot=%dms ok=%s p=%d cached=%d pMs=%.0f gen=%d genMs=%.0f elapsed=%dms toolCalls=%d",
                    priority.name,
                    queueWaitMs,
                    bootMs,
                    result.isSuccess,
                    tm?.promptTokens ?: 0,
                    tm?.cachedPromptTokens ?: 0,
                    tm?.promptEvalMs ?: 0.0,
                    tm?.generatedTokens ?: 0,
                    tm?.generationMs ?: 0.0,
                    elapsed,
                    choice?.toolCalls?.size ?: 0
                )
                lastTelemetry = summary
                Log.i(TAG, "Local LLM $summary")
                result
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                if (activeBackgroundJob === callerJob) {
                    activeBackgroundJob = null
                }
                inferenceInFlight = false
                if (pendingSevereMemoryRelease) {
                    pendingSevereMemoryRelease = false
                    Log.i(TAG, "Executing deferred severe memory-pressure llama-server release")
                    withContext(Dispatchers.IO) {
                        destroyProcessLocked()
                    }
                    publishStoppedState()
                } else {
                    if (pendingPromptPrecache && serverReady) {
                        schedulePromptPrecache()
                    }
                    scheduleIdleRelease()
                }
            }
        }
    }

    fun requestDeferredMemoryRelease() {
        if (!inferenceInFlight && !serverMutex.isLocked) {
            stopServer()
        } else {
            pendingSevereMemoryRelease = true
        }
    }

    private fun publishStoppedState() {
        val file = locateGgufFile()
        if (file != null && _state.value !is LocalLlmState.Downloading) {
            val mm = locateMmprojFile()
            _state.value = LocalLlmState.Ready(
                totalBytes = file.length(),
                fileName = file.name,
                serverRunning = false,
                hasMmproj = mm != null,
                mmprojFileName = mm?.name.orEmpty()
            )
        }
    }

    private fun schedulePromptPrecache() {
        warmupJob?.cancel()
        warmupJob = runtimeScope.launch(Dispatchers.IO) {
            delay(400L)
            if (!isActive || !serverReady || inferenceInFlight || pendingSevereMemoryRelease) return@launch
            if (!serverMutex.tryLock()) return@launch
            val job = currentCoroutineContext()[Job]
            activeBackgroundJob = job
            inferenceInFlight = true
            try {
                val proc = serverProcess
                val port = activePort
                if (proc == null || !proc.isAlive || !serverReady || port <= 0) return@launch
                val modelFile = locateGgufFile() ?: return@launch
                val spec = runCatching { warmupSpecProvider?.invoke() }.getOrNull() ?: return@launch
                if (spec.systemPrompt.isBlank()) {
                    pendingPromptPrecache = false
                    return@launch
                }
                val slotName = buildSlotFileName(modelFile, spec.cacheKey, withMmproj = activeWithMmproj)
                val slotFile = File(slotCacheDir, slotName)
                if (slotFile.isFile && slotFile.length() > 0L) {
                    pendingPromptPrecache = false
                    return@launch
                }
                val t0 = System.currentTimeMillis()
                val ok = prefillPromptLocked(port, spec)
                if (ok && isActive && serverProcess?.isAlive == true) {
                    pruneStaleSlotFiles(keepName = slotName)
                    val saved = postSlotAction(slotClient, "http://127.0.0.1:$port", "save", slotName)
                    val elapsed = System.currentTimeMillis() - t0
                    if (saved) {
                        pendingPromptPrecache = false
                        val sizeKb = slotFile.length() / 1024L
                        promptSlotStatus = "saved:$slotName (${sizeKb}KB)"
                        Log.i(TAG, "Saved prompt slot $slotName (${sizeKb}KB) in ${elapsed}ms")
                    } else {
                        pendingPromptPrecache = false
                        promptSlotStatus = "save_failed:$slotName"
                        Log.w(TAG, "Failed to save prompt slot $slotName after prefill (${elapsed}ms)")
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w(TAG, "Prompt precache failed: ${t.message}")
            } finally {
                if (activeBackgroundJob === job) {
                    activeBackgroundJob = null
                }
                inferenceInFlight = false
                if (pendingSevereMemoryRelease) {
                    pendingSevereMemoryRelease = false
                    withContext(Dispatchers.IO) { destroyProcessLocked() }
                    publishStoppedState()
                }
                serverMutex.unlock()
            }
        }
    }

    private suspend fun prefillPromptLocked(port: Int, spec: LocalPromptWarmupSpec): Boolean {
        val url = "http://127.0.0.1:$port/v1/chat/completions"
        val payload = buildJsonObject {
            put("model", "lfm2")
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", spec.systemPrompt)
                })
            })
            if (spec.tools.isNotEmpty()) {
                put("tools", spec.tools)
                put("tool_choice", "auto")
            }
            put("temperature", 0.0)
            put("max_tokens", 1)
            put("cache_prompt", true)
            put("add_generation_prompt", false)
        }.toString()
        val req = Request.Builder()
            .url(url)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val call = slotClient.newCall(req)
        return try {
            val (code, body) = suspendCancellableCoroutine<Pair<Int, String>> { cont ->
                cont.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) cont.resumeWithException(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        response.use { resp ->
                            try {
                                val text = resp.body?.string().orEmpty()
                                if (cont.isActive) cont.resume(resp.code to text)
                            } catch (e: IOException) {
                                if (cont.isActive) cont.resumeWithException(e)
                            }
                        }
                    }
                })
            }
            if (code !in 200..299) {
                Log.w(TAG, "Prompt prefill returned HTTP $code: ${body.take(180)}")
                false
            } else {
                true
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(TAG, "Prompt prefill failed: ${t.message}")
            false
        }
    }

    private fun pruneStaleSlotFiles(keepName: String) {
        if (!slotCacheDir.exists()) return
        slotCacheDir.listFiles()?.forEach { f ->
            if (f.isFile && f.name.startsWith("sys_") && f.name.endsWith(".slot") && f.name != keepName) {
                runCatching { f.delete() }
            }
        }
    }

    private fun clearSlotCache() {
        pendingPromptPrecache = false
        promptSlotStatus = ""
        if (!slotCacheDir.exists()) return
        slotCacheDir.listFiles()?.forEach { f ->
            if (f.isFile && f.name.endsWith(".slot")) {
                runCatching { f.delete() }
            }
        }
    }

    suspend fun stopServerAwait() {
        idleReleaseJob?.cancel()
        idleReleaseJob = null
        warmupJob?.cancel(CancellationException("Server stop requested"))
        warmupJob = null
        activeBackgroundJob?.cancel(CancellationException("Server stop requested"))
        serverMutex.withLock {
            withContext(Dispatchers.IO) {
                destroyProcessLocked()
            }
            pendingSevereMemoryRelease = false
            publishStoppedState()
        }
    }

    fun stopServer() {
        idleReleaseJob?.cancel()
        idleReleaseJob = null
        warmupJob?.cancel(CancellationException("Server stop requested"))
        warmupJob = null
        activeBackgroundJob?.cancel(CancellationException("Server stop requested"))
        runtimeScope.launch {
            stopServerAwait()
        }
    }

    fun releaseRuntime() {
        stopServer()
    }

    private fun scheduleIdleRelease() {
        idleReleaseJob?.cancel()
        idleReleaseJob = null
        if (keepWarmInForeground) return
        idleReleaseJob = runtimeScope.launch {
            delay(IDLE_RELEASE_MS)
            serverMutex.withLock {
                if (isActive && serverProcess != null) {
                    Log.i(TAG, "Stopping llama-server after idle timeout to reclaim RAM")
                    withContext(Dispatchers.IO) {
                        destroyProcessLocked()
                    }
                    val file = locateGgufFile()
                    if (file != null && _state.value !is LocalLlmState.Downloading) {
                        val mm = locateMmprojFile()
                        _state.value = LocalLlmState.Ready(
                            totalBytes = file.length(),
                            fileName = file.name,
                            serverRunning = false,
                            hasMmproj = mm != null,
                            mmprojFileName = mm?.name.orEmpty()
                        )
                    }
                }
            }
        }
    }

    private fun destroyProcessLocked() {
        val proc = serverProcess
        serverProcess = null
        serverReady = false
        activePort = 0
        activeModelPath = ""
        activeWithMmproj = false
        if (proc != null) {
            runCatching { proc.destroy() }
            val exited = runCatching { proc.waitFor(2, TimeUnit.SECONDS) }.getOrDefault(false)
            if (!exited) {
                runCatching { proc.destroyForcibly() }
                runCatching { proc.waitFor(2, TimeUnit.SECONDS) }
            }
            Log.i(TAG, "llama-server stopped")
        }
    }

    private fun startLogDrainThread(proc: Process) {
        Thread({
            runCatching {
                BufferedReader(InputStreamReader(proc.inputStream)).use { br ->
                    while (true) {
                        val line = br.readLine() ?: break
                        synchronized(logLock) {
                            stderrTail.addLast(line)
                            while (stderrTail.size > MAX_STDERR_LINES) stderrTail.removeFirst()
                        }
                        if (line.contains("error", ignoreCase = true) || line.contains("warn", ignoreCase = true)) {
                            Log.d(TAG, "[llama-server] $line")
                        }
                    }
                }
            }
        }, "XtreamLlamaLog").apply {
            isDaemon = true
            start()
        }
    }

    private fun recentStderr(): String = synchronized(logLock) {
        stderrTail.takeLast(8).joinToString(" | ").take(420)
    }

    private fun serverBinaryFile(): File = File(nativeLibDir, "libllama_server.so")

    internal fun locateGgufFile(): File? {
        if (!modelDir.exists()) return null
        return modelDir.listFiles()
            ?.filter {
                it.isFile &&
                    it.name.endsWith(".gguf", ignoreCase = true) &&
                    !isMmprojFile(it) &&
                    it.length() >= MIN_GGUF_BYTES
            }
            ?.maxByOrNull { it.lastModified() }
    }

    internal fun locateMmprojFile(): File? {
        if (!modelDir.exists()) return null
        return modelDir.listFiles()
            ?.filter {
                it.isFile &&
                    it.name.endsWith(".gguf", ignoreCase = true) &&
                    isMmprojFile(it) &&
                    it.length() >= MIN_MMPROJ_BYTES
            }
            ?.maxByOrNull { it.lastModified() }
    }

    private fun inspectCurrentState(): LocalLlmState {
        val file = locateGgufFile() ?: return LocalLlmState.NotDownloaded
        val mm = locateMmprojFile()
        val running = serverProcess?.isAlive == true && serverReady && activePort > 0
        return LocalLlmState.Ready(
            totalBytes = file.length(),
            fileName = file.name,
            serverRunning = running,
            hasMmproj = mm != null,
            mmprojFileName = mm?.name.orEmpty()
        )
    }

    private fun downloadClientForUrl(url: String): OkHttpClient {
        if (OpenAiAssistantClient.isLoopbackHostUrl(url)) return baseClient
        val proxyAddr = tailnetProxyProvider()?.trim().orEmpty()
        if (proxyAddr.isBlank() || !OpenAiAssistantClient.isTailnetHostUrl(url)) return baseClient
        val host = proxyAddr.substringBefore(':').trim()
        val port = proxyAddr.substringAfter(':', "").toIntOrNull() ?: return baseClient
        if (host.isBlank() || port !in 1..65535) return baseClient
        return baseClient.newBuilder()
            .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(host, port)))
            .build()
    }

    private fun findFreeLocalPort(): Int = ServerSocket(0).use { it.localPort }

    companion object {
        private const val TAG = "XtreamLocalLLM"
        const val LOCAL_MODEL_ID = "on-device"
        private const val MIN_GGUF_BYTES = 10L * 1024L * 1024L
        private const val MIN_MMPROJ_BYTES = 4L * 1024L * 1024L

        fun isMmprojFile(file: File): Boolean = file.name.contains("mmproj", ignoreCase = true)

        fun forTesting(modelDir: File): LocalLlmManager = LocalLlmManager(
            modelDir = modelDir,
            nativeLibDir = modelDir,
            slotCacheDir = File(modelDir, "slot_cache"),
            tailnetProxyProvider = { null }
        )
        private const val APPROX_FALLBACK_BYTES = 240L * 1024L * 1024L
        private const val STARTUP_TIMEOUT_MS = 60_000L
        private const val IDLE_RELEASE_MS = 90_000L
        internal const val CONTEXT_SIZE = 4096
        internal const val KV_CACHE_TYPE_K = "q8_0"
        internal const val KV_CACHE_TYPE_V = "f16"
        internal const val PROMPT_CACHE_RAM_MIB = 24
        internal const val CTX_CHECKPOINTS = 8
        internal const val CHECKPOINT_MIN_STEP = 128
        private const val INFERENCE_THREADS = 3
        private const val BATCH_THREADS = 3
        private const val BATCH_SIZE = 128
        private const val UBATCH_SIZE = 64
        private const val MAX_STDERR_LINES = 40
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        internal fun sha256Hex16(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            val sb = StringBuilder(16)
            for (i in 0 until 8) {
                sb.append(String.format(Locale.US, "%02x", digest[i]))
            }
            return sb.toString()
        }

        internal fun messagesContainImage(messages: JsonArray): Boolean {
            for (elem in messages) {
                val obj = elem as? JsonObject ?: continue
                val content = obj["content"] as? JsonArray ?: continue
                for (part in content) {
                    val pObj = part as? JsonObject ?: continue
                    val type = (pObj["type"] as? JsonPrimitive)?.content?.lowercase(Locale.US)
                    if (type == "image_url" || type == "image" || pObj.containsKey("image_url")) {
                        return true
                    }
                }
            }
            return false
        }

        internal fun buildSlotFileName(modelFile: File, cacheKey: String, withMmproj: Boolean = false): String {
            val mode = if (withMmproj) "vision" else "text"
            val identity = "${modelFile.name}|${modelFile.length()}|${modelFile.lastModified()}|c=$CONTEXT_SIZE|ctk=$KV_CACHE_TYPE_K|m=$mode|$cacheKey"
            return "sys_${sha256Hex16(identity)}.slot"
        }

        internal fun postSlotAction(
            client: OkHttpClient,
            baseUrl: String,
            action: String,
            filename: String
        ): Boolean {
            if (filename.contains('/') || filename.contains('\\') || filename.isBlank()) return false
            val url = "${baseUrl.trimEnd('/')}/slots/0?action=$action"
            val bodyJson = buildJsonObject { put("filename", filename) }.toString()
            val req = Request.Builder()
                .url(url)
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            return runCatching {
                client.newCall(req).execute().use { resp -> resp.isSuccessful }
            }.getOrDefault(false)
        }

        fun deriveGgufFileName(url: String): String {
            val cleanPath = url.substringBefore('?').substringBefore('#').trimEnd('/')
            val last = cleanPath.substringAfterLast('/').trim()
            val sanitized = last.replace(Regex("""[^A-Za-z0-9._-]"""), "_")
            return if (sanitized.endsWith(".gguf", ignoreCase = true) && sanitized.length > 5) {
                sanitized
            } else {
                "local-model.gguf"
            }
        }

        fun hasGgufMagicHeader(file: File): Boolean {
            if (!file.exists() || file.length() < 4L) return false
            val magic = ByteArray(4)
            val read = runCatching { FileInputStream(file).use { it.read(magic) } }.getOrDefault(0)
            return read == 4 &&
                magic[0] == 'G'.code.toByte() &&
                magic[1] == 'G'.code.toByte() &&
                magic[2] == 'U'.code.toByte() &&
                magic[3] == 'F'.code.toByte()
        }

        @Volatile
        private var instance: LocalLlmManager? = null

        fun forContext(
            context: Context,
            tailnetProxyProvider: () -> String? = { null }
        ): LocalLlmManager {
            return instance ?: synchronized(this) {
                instance ?: LocalLlmManager(
                    modelDir = File(context.applicationContext.filesDir, "ai_llm"),
                    nativeLibDir = File(context.applicationContext.applicationInfo.nativeLibraryDir),
                    slotCacheDir = File(context.applicationContext.cacheDir, "llama_slots"),
                    tailnetProxyProvider = tailnetProxyProvider
                ).also { instance = it }
            }
        }
    }
}
