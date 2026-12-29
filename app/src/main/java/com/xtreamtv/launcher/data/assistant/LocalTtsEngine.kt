package com.xtreamtv.launcher.data.assistant

import android.content.Context
import android.os.Process
import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import com.xtreamtv.launcher.data.captions.CaptionEnginePool
import com.xtreamtv.launcher.data.network.AppHttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

sealed interface LocalTtsState {
    data object NotDownloaded : LocalTtsState
    data class Downloading(val progressPercent: Int, val stage: String) : LocalTtsState
    data class Ready(val totalBytes: Long) : LocalTtsState
    data class Error(val message: String) : LocalTtsState
}

data class LocalTtsPaths(
    val modelFile: File,
    val tokensFile: File,
    val espeakDataDir: File
)

class LocalTtsManager private constructor(private val modelDir: File) {

    private val client = AppHttpClient.shared.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val _state = MutableStateFlow(inspectCurrentState())
    val state: StateFlow<LocalTtsState> = _state.asStateFlow()

    private val ttsDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "XtreamAiTTS").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val runtimeScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var ttsInstance: OfflineTts? = null
    private var idleReleaseJob: Job? = null

    @Volatile
    private var lastSynthDurationMs: Long = 0L

    fun refreshState(): LocalTtsState {
        val current = _state.value
        if (current is LocalTtsState.Downloading) return current
        val next = inspectCurrentState()
        _state.value = next
        return next
    }

    suspend fun downloadModel(): Result<Unit> = withContext(Dispatchers.IO) {
        val existing = inspectCurrentState()
        if (existing is LocalTtsState.Ready) {
            _state.value = existing
            return@withContext Result.success(Unit)
        }
        if (_state.value is LocalTtsState.Downloading) {
            return@withContext Result.failure(IllegalStateException("TTS download already in progress"))
        }

        if (!modelDir.exists() && !modelDir.mkdirs()) {
            val err = "Cannot create TTS directory: ${modelDir.absolutePath}"
            _state.value = LocalTtsState.Error(err)
            return@withContext Result.failure(IOException(err))
        }

        val archiveTmp = File(modelDir.parentFile ?: modelDir, "piper_tts.tar.bz2.tmp")
        return@withContext runCatching {
            _state.value = LocalTtsState.Downloading(0, "Downloading Piper voice…")
            val req = Request.Builder()
                .url(MODEL_ARCHIVE_URL)
                .header("User-Agent", "XtreamTVLauncher/1.0")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("HTTP ${resp.code} downloading Piper TTS model")
                }
                val body = resp.body ?: throw IOException("Empty body downloading Piper TTS model")
                val expectedBytes = body.contentLength().takeIf { it > 0L } ?: APPROX_ARCHIVE_BYTES
                body.byteStream().use { input ->
                    FileOutputStream(archiveTmp).use { output ->
                        val buf = ByteArray(32 * 1024)
                        var downloaded = 0L
                        var lastEmitMs = 0L
                        while (true) {
                            val read = input.read(buf)
                            if (read == -1) break
                            output.write(buf, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 200L) {
                                lastEmitMs = now
                                val pct = ((downloaded * 80L) / expectedBytes).toInt().coerceIn(0, 80)
                                _state.value = LocalTtsState.Downloading(pct, "Downloading Piper voice…")
                            }
                        }
                        output.flush()
                    }
                }
            }

            _state.value = LocalTtsState.Downloading(85, "Extracting voice files…")
            extractTarBz2(archiveTmp, modelDir)
            runCatching { archiveTmp.delete() }

            val paths = locatePaths()
                ?: throw IOException("Extracted Piper archive missing .onnx, tokens.txt, or espeak-ng-data")
            val totalBytes = directorySize(modelDir)
            Log.i(TAG, "Piper TTS ready: ${paths.modelFile.name} (${totalBytes / (1024 * 1024)} MB)")
            _state.value = LocalTtsState.Ready(totalBytes)
            Unit
        }.onFailure { err ->
            runCatching { archiveTmp.delete() }
            Log.w(TAG, "Piper TTS download failed: ${err.message}", err)
            _state.value = LocalTtsState.Error(err.message ?: "Failed to download Piper TTS model")
        }
    }

    suspend fun deleteModel() = withContext(Dispatchers.IO) {
        releaseRuntime()
        if (modelDir.exists()) {
            modelDir.deleteRecursively()
        }
        _state.value = LocalTtsState.NotDownloaded
        Log.i(TAG, "Piper TTS model deleted")
    }

    suspend fun synthesizeToWav(text: String, speed: Float = 1.0f): Result<ByteArray> = withContext(ttsDispatcher) {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_MORE_FAVORABLE) }
        idleReleaseJob?.cancel()
        CaptionEnginePool.setPausedForAssistantSpeech(true)
        try {
            runCatching {
                val cleanText = text.trim()
                if (cleanText.isEmpty()) throw IllegalArgumentException("Empty TTS text")
                val paths = locatePaths() ?: throw IllegalStateException("Piper TTS model not downloaded")
                val tts = ttsInstance ?: run {
                    val initStart = System.currentTimeMillis()
                    val cfg = OfflineTtsConfig(
                        model = OfflineTtsModelConfig(
                            vits = OfflineTtsVitsModelConfig(
                                model = paths.modelFile.absolutePath,
                                tokens = paths.tokensFile.absolutePath,
                                dataDir = paths.espeakDataDir.absolutePath
                            ),
                            numThreads = 3,
                            debug = false,
                            provider = "cpu"
                        )
                    )
                    OfflineTts(assetManager = null, config = cfg).also { created ->
                        ttsInstance = created
                        val initMs = System.currentTimeMillis() - initStart
                        Log.i(TAG, "OfflineTts ready (init=${initMs}ms, sampleRate=${created.sampleRate()})")
                    }
                }

                val genStart = System.currentTimeMillis()
                val generated = tts.generate(text = cleanText, sid = 0, speed = speed)
                val genMs = (System.currentTimeMillis() - genStart).coerceAtLeast(1L)
                lastSynthDurationMs = genMs
                val sampleRate = generated.sampleRate.coerceAtLeast(8_000)
                val samples = generated.samples
                val audioSec = samples.size.toDouble() / sampleRate.toDouble()
                val rtf = if (audioSec > 0.0) (genMs / 1000.0) / audioSec else 0.0
                Log.i(
                    TAG,
                    String.format(
                        Locale.US,
                        "Synthesized %d chars -> %.2fs audio in %dms (RTF=%.2f)",
                        cleanText.length,
                        audioSec,
                        genMs,
                        rtf
                    )
                )
                val pcm = floatSamplesToPcm16(samples)
                VoiceRecorder.encodeWav(pcm, sampleRate, 1, 16)
            }
        } finally {
            CaptionEnginePool.setPausedForAssistantSpeech(false)
            scheduleIdleRelease()
        }
    }

    fun lastSynthesisMs(): Long = lastSynthDurationMs

    fun releaseRuntime() {
        idleReleaseJob?.cancel()
        idleReleaseJob = null
        runtimeScope.launch(ttsDispatcher) {
            runCatching { ttsInstance?.release() }
            if (ttsInstance != null) {
                ttsInstance = null
                Log.i(TAG, "OfflineTts released (idle)")
            }
        }
    }

    private fun scheduleIdleRelease() {
        idleReleaseJob?.cancel()
        idleReleaseJob = runtimeScope.launch {
            delay(IDLE_RELEASE_MS)
            withContext(ttsDispatcher) {
                runCatching { ttsInstance?.release() }
                if (ttsInstance != null) {
                    ttsInstance = null
                    Log.i(TAG, "OfflineTts released after idle timeout")
                }
            }
        }
    }

    private fun extractTarBz2(archiveFile: File, targetDir: File) {
        if (targetDir.exists()) targetDir.deleteRecursively()
        targetDir.mkdirs()
        val canonicalTarget = targetDir.canonicalPath + File.separator

        FileInputStream(archiveFile).use { fis ->
            BufferedInputStream(fis, 64 * 1024).use { bis ->
                BZip2CompressorInputStream(bis).use { bzis ->
                    TarArchiveInputStream(bzis).use { tis ->
                        var entry = tis.nextEntry
                        val buf = ByteArray(32 * 1024)
                        while (entry != null) {
                            val rawName = entry.name.replace('\\', '/')
                            val stripped = rawName.substringAfter('/', missingDelimiterValue = "")
                            if (stripped.isNotBlank()) {
                                val outFile = File(targetDir, stripped)
                                if (!outFile.canonicalPath.startsWith(canonicalTarget)) {
                                    throw IOException("Blocked unsafe tar entry: $rawName")
                                }
                                if (entry.isDirectory) {
                                    outFile.mkdirs()
                                } else {
                                    outFile.parentFile?.mkdirs()
                                    FileOutputStream(outFile).use { fos ->
                                        while (true) {
                                            val read = tis.read(buf)
                                            if (read == -1) break
                                            fos.write(buf, 0, read)
                                        }
                                    }
                                }
                            }
                            entry = tis.nextEntry
                        }
                    }
                }
            }
        }
    }

    private fun inspectCurrentState(): LocalTtsState {
        return if (locatePaths() != null) {
            LocalTtsState.Ready(directorySize(modelDir))
        } else {
            LocalTtsState.NotDownloaded
        }
    }

    private fun locatePaths(): LocalTtsPaths? {
        if (!modelDir.exists()) return null
        val onnx = modelDir.listFiles()?.firstOrNull { it.isFile && it.name.endsWith(".onnx") && it.length() > 100_000L }
            ?: return null
        val tokens = File(modelDir, "tokens.txt")
        val espeak = File(modelDir, "espeak-ng-data")
        if (!tokens.exists() || !espeak.isDirectory) return null
        return LocalTtsPaths(modelFile = onnx, tokensFile = tokens, espeakDataDir = espeak)
    }

    private fun directorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { f -> if (f.isFile) total += f.length() }
        return total
    }

    companion object {
        private const val TAG = "XtreamAiTTS"
        const val LOCAL_MODEL_ID = "on-device"
        private const val MODEL_ARCHIVE_URL =
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-lessac-medium-int8.tar.bz2"
        private const val APPROX_ARCHIVE_BYTES = 21_000_000L
        private const val IDLE_RELEASE_MS = 120_000L

        fun floatSamplesToPcm16(samples: FloatArray): ByteArray {
            val out = ByteArray(samples.size * 2)
            var idx = 0
            for (s in samples) {
                val clamped = if (s.isFinite()) s.coerceIn(-1f, 1f) else 0f
                val pcm = (clamped * 32767f).toInt().coerceIn(-32768, 32767)
                out[idx++] = (pcm and 0xFF).toByte()
                out[idx++] = ((pcm shr 8) and 0xFF).toByte()
            }
            return out
        }

        @Volatile
        private var instance: LocalTtsManager? = null

        fun forContext(context: Context): LocalTtsManager {
            return instance ?: synchronized(this) {
                instance ?: LocalTtsManager(
                    File(context.applicationContext.filesDir, "ai_tts/piper_en_us_lessac_medium_int8")
                ).also { instance = it }
            }
        }
    }
}
