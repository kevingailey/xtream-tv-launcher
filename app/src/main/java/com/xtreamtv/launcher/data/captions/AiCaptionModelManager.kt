package com.xtreamtv.launcher.data.captions

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

data class AiCaptionModelPaths(
    val encoder: File,
    val decoder: File,
    val joiner: File,
    val tokens: File,
    val vad: File
)

sealed interface ModelDownloadState {
    data object NotDownloaded : ModelDownloadState
    data class Downloading(val progressPercent: Int, val currentFile: String) : ModelDownloadState
    data class Ready(val paths: AiCaptionModelPaths, val totalBytes: Long) : ModelDownloadState
    data class Error(val message: String) : ModelDownloadState
}

class AiCaptionModelManager private constructor(private val modelDir: File) {

    private data class ModelFileSpec(
        val fileName: String,
        val url: String,
        val approxBytes: Long
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val _state = MutableStateFlow(inspectCurrentState())
    val state: StateFlow<ModelDownloadState> = _state.asStateFlow()

    fun refreshState(): ModelDownloadState {
        val current = _state.value
        if (current is ModelDownloadState.Downloading) return current
        val next = inspectCurrentState()
        _state.value = next
        return next
    }

    suspend fun downloadModels(): Result<AiCaptionModelPaths> = withContext(Dispatchers.IO) {
        val existing = inspectCurrentState()
        if (existing is ModelDownloadState.Ready) {
            _state.value = existing
            return@withContext Result.success(existing.paths)
        }
        if (_state.value is ModelDownloadState.Downloading) {
            return@withContext Result.failure(IllegalStateException("Download already in progress"))
        }

        if (!modelDir.exists() && !modelDir.mkdirs()) {
            val err = "Cannot create model directory: ${modelDir.absolutePath}"
            _state.value = ModelDownloadState.Error(err)
            return@withContext Result.failure(IOException(err))
        }

        val totalApproxBytes = MODEL_FILES.sumOf { it.approxBytes }.coerceAtLeast(1L)
        var completedBytes = 0L

        return@withContext runCatching {
            MODEL_FILES.forEach { spec ->
                val target = File(modelDir, spec.fileName)
                if (target.exists() && target.length() > 1_000L) {
                    completedBytes += target.length()
                    return@forEach
                }
                _state.value = ModelDownloadState.Downloading(
                    progressPercent = ((completedBytes * 100L) / totalApproxBytes).toInt().coerceIn(0, 99),
                    currentFile = spec.fileName
                )
                downloadSingleFile(spec, target) { downloadedInFile ->
                    val pct = (((completedBytes + downloadedInFile) * 100L) / totalApproxBytes).toInt().coerceIn(0, 99)
                    _state.value = ModelDownloadState.Downloading(pct, spec.fileName)
                }
                completedBytes += target.length()
            }

            val paths = buildPaths()
            val totalBytes = listOf(paths.encoder, paths.decoder, paths.joiner, paths.tokens, paths.vad).sumOf { it.length() }
            _state.value = ModelDownloadState.Ready(paths, totalBytes)
            paths
        }.onFailure { err ->
            _state.value = ModelDownloadState.Error(err.message ?: "Failed to download AI caption model")
        }
    }

    suspend fun deleteModels() = withContext(Dispatchers.IO) {
        if (modelDir.exists()) {
            modelDir.listFiles()?.forEach { runCatching { it.delete() } }
        }
        _state.value = ModelDownloadState.NotDownloaded
    }

    private fun downloadSingleFile(
        spec: ModelFileSpec,
        target: File,
        onProgress: (Long) -> Unit
    ) {
        val tmp = File(modelDir, "${spec.fileName}.tmp")
        val req = Request.Builder()
            .url(spec.url)
            .header("User-Agent", "XtreamTVLauncher/1.0")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("HTTP ${resp.code} downloading ${spec.fileName}")
            }
            val body = resp.body ?: throw IOException("Empty body downloading ${spec.fileName}")
            body.byteStream().use { input ->
                FileOutputStream(tmp).use { output ->
                    val buf = ByteArray(32 * 1024)
                    var readTotal = 0L
                    var lastEmitMs = 0L
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        output.write(buf, 0, read)
                        readTotal += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs >= 200L) {
                            lastEmitMs = now
                            onProgress(readTotal)
                        }
                    }
                    output.flush()
                }
            }
        }
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            throw IOException("Failed to finalize ${spec.fileName}")
        }
    }

    private fun inspectCurrentState(): ModelDownloadState {
        val paths = buildPaths()
        val allPresent = listOf(paths.encoder, paths.decoder, paths.joiner, paths.tokens, paths.vad)
            .all { it.exists() && it.length() > 1_000L }
        return if (allPresent) {
            val total = listOf(paths.encoder, paths.decoder, paths.joiner, paths.tokens, paths.vad).sumOf { it.length() }
            ModelDownloadState.Ready(paths, total)
        } else {
            ModelDownloadState.NotDownloaded
        }
    }

    private fun buildPaths() = AiCaptionModelPaths(
        encoder = File(modelDir, ENCODER_FILE),
        decoder = File(modelDir, DECODER_FILE),
        joiner = File(modelDir, JOINER_FILE),
        tokens = File(modelDir, TOKENS_FILE),
        vad = File(modelDir, VAD_FILE)
    )

    companion object {
        private const val HF_BASE =
            "https://huggingface.co/csukuangfj/sherpa-onnx-streaming-zipformer-en-20M-2023-02-17/resolve/main"
        private const val ENCODER_FILE = "encoder-epoch-99-avg-1.int8.onnx"
        private const val DECODER_FILE = "decoder-epoch-99-avg-1.int8.onnx"
        private const val JOINER_FILE = "joiner-epoch-99-avg-1.int8.onnx"
        private const val TOKENS_FILE = "tokens.txt"
        private const val VAD_FILE = "silero_vad.onnx"

        private val MODEL_FILES = listOf(
            ModelFileSpec(ENCODER_FILE, "$HF_BASE/$ENCODER_FILE", 42_844_160L),
            ModelFileSpec(DECODER_FILE, "$HF_BASE/$DECODER_FILE", 538_624L),
            ModelFileSpec(JOINER_FILE, "$HF_BASE/$JOINER_FILE", 259_072L),
            ModelFileSpec(TOKENS_FILE, "$HF_BASE/$TOKENS_FILE", 4_096L),
            ModelFileSpec(
                VAD_FILE,
                "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx",
                643_854L
            )
        )

        @Volatile
        private var instance: AiCaptionModelManager? = null

        fun forContext(context: Context): AiCaptionModelManager {
            return instance ?: synchronized(this) {
                instance ?: AiCaptionModelManager(
                    File(context.applicationContext.filesDir, "ai_captions/zipformer_en_20m")
                ).also { instance = it }
            }
        }
    }
}
