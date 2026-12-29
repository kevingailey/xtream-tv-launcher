package com.xtreamtv.launcher.data.captions

import android.content.Context
import com.xtreamtv.launcher.data.model.AiCaptionModel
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
    val model: AiCaptionModel,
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

class AiCaptionModelManager private constructor(private val rootDir: File) {

    private data class ModelFileSpec(
        val fileName: String,
        val url: String,
        val approxBytes: Long
    )

    private data class ModelBundleSpec(
        val encoderFile: String,
        val decoderFile: String,
        val joinerFile: String,
        val tokensFile: String,
        val vadFile: String,
        val files: List<ModelFileSpec>
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val stateMap: Map<AiCaptionModel, MutableStateFlow<ModelDownloadState>> =
        AiCaptionModel.entries.associateWith { model ->
            MutableStateFlow(inspectCurrentState(model))
        }

    fun stateFor(model: AiCaptionModel): StateFlow<ModelDownloadState> =
        stateMap.getValue(model).asStateFlow()

    fun refreshState(model: AiCaptionModel): ModelDownloadState {
        val flow = stateMap.getValue(model)
        val current = flow.value
        if (current is ModelDownloadState.Downloading) return current
        val next = inspectCurrentState(model)
        flow.value = next
        return next
    }

    suspend fun downloadModels(model: AiCaptionModel): Result<AiCaptionModelPaths> = withContext(Dispatchers.IO) {
        val flow = stateMap.getValue(model)
        val existing = inspectCurrentState(model)
        if (existing is ModelDownloadState.Ready) {
            flow.value = existing
            return@withContext Result.success(existing.paths)
        }
        if (flow.value is ModelDownloadState.Downloading) {
            return@withContext Result.failure(IllegalStateException("Download already in progress"))
        }

        val modelDir = dirFor(model)
        if (!modelDir.exists() && !modelDir.mkdirs()) {
            val err = "Cannot create model directory: ${modelDir.absolutePath}"
            flow.value = ModelDownloadState.Error(err)
            return@withContext Result.failure(IOException(err))
        }

        val bundle = bundleFor(model)
        val totalApproxBytes = bundle.files.sumOf { it.approxBytes }.coerceAtLeast(1L)
        var completedBytes = 0L

        return@withContext runCatching {
            bundle.files.forEach { spec ->
                val target = File(modelDir, spec.fileName)
                if (target.exists() && target.length() > 1_000L) {
                    completedBytes += target.length()
                    return@forEach
                }
                flow.value = ModelDownloadState.Downloading(
                    progressPercent = ((completedBytes * 100L) / totalApproxBytes).toInt().coerceIn(0, 99),
                    currentFile = spec.fileName
                )
                downloadSingleFile(modelDir, spec, target) { downloadedInFile ->
                    val pct = (((completedBytes + downloadedInFile) * 100L) / totalApproxBytes).toInt().coerceIn(0, 99)
                    flow.value = ModelDownloadState.Downloading(pct, spec.fileName)
                }
                completedBytes += target.length()
            }

            val paths = buildPaths(model)
            val totalBytes = listOf(paths.encoder, paths.decoder, paths.joiner, paths.tokens, paths.vad).sumOf { it.length() }
            flow.value = ModelDownloadState.Ready(paths, totalBytes)
            paths
        }.onFailure { err ->
            flow.value = ModelDownloadState.Error(err.message ?: "Failed to download ${model.name} model")
        }
    }

    suspend fun deleteModels(model: AiCaptionModel) = withContext(Dispatchers.IO) {
        CaptionEnginePool.releaseIfMatching(model)
        val modelDir = dirFor(model)
        if (modelDir.exists()) {
            modelDir.listFiles()?.forEach { runCatching { it.delete() } }
        }
        stateMap.getValue(model).value = ModelDownloadState.NotDownloaded
    }

    private fun downloadSingleFile(
        modelDir: File,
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

    private fun inspectCurrentState(model: AiCaptionModel): ModelDownloadState {
        val paths = buildPaths(model)
        val allPresent = listOf(paths.encoder, paths.decoder, paths.joiner, paths.tokens, paths.vad)
            .all { it.exists() && it.length() > 1_000L }
        return if (allPresent) {
            val total = listOf(paths.encoder, paths.decoder, paths.joiner, paths.tokens, paths.vad).sumOf { it.length() }
            ModelDownloadState.Ready(paths, total)
        } else {
            ModelDownloadState.NotDownloaded
        }
    }

    private fun dirFor(model: AiCaptionModel): File = File(rootDir, model.dirName)

    private fun buildPaths(model: AiCaptionModel): AiCaptionModelPaths {
        val modelDir = dirFor(model)
        val bundle = bundleFor(model)
        return AiCaptionModelPaths(
            model = model,
            encoder = File(modelDir, bundle.encoderFile),
            decoder = File(modelDir, bundle.decoderFile),
            joiner = File(modelDir, bundle.joinerFile),
            tokens = File(modelDir, bundle.tokensFile),
            vad = File(modelDir, bundle.vadFile)
        )
    }

    companion object {
        private const val VAD_URL =
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx"
        private const val VAD_FILE = "silero_vad.onnx"
        private const val VAD_BYTES = 643_854L

        private const val KROKO_BASE =
            "https://huggingface.co/csukuangfj/sherpa-onnx-streaming-zipformer-en-kroko-2025-08-06/resolve/main"
        private val KROKO_BUNDLE = ModelBundleSpec(
            encoderFile = "encoder.onnx",
            decoderFile = "decoder.onnx",
            joinerFile = "joiner.onnx",
            tokensFile = "tokens.txt",
            vadFile = VAD_FILE,
            files = listOf(
                ModelFileSpec("encoder.onnx", "$KROKO_BASE/encoder.onnx", 70_100_000L),
                ModelFileSpec("decoder.onnx", "$KROKO_BASE/decoder.onnx", 620_000L),
                ModelFileSpec("joiner.onnx", "$KROKO_BASE/joiner.onnx", 335_000L),
                ModelFileSpec("tokens.txt", "$KROKO_BASE/tokens.txt", 10_000L),
                ModelFileSpec(VAD_FILE, VAD_URL, VAD_BYTES)
            )
        )

        private const val ZIPFORMER_20M_BASE =
            "https://huggingface.co/csukuangfj/sherpa-onnx-streaming-zipformer-en-20M-2023-02-17/resolve/main"
        private val ZIPFORMER_20M_BUNDLE = ModelBundleSpec(
            encoderFile = "encoder-epoch-99-avg-1.int8.onnx",
            decoderFile = "decoder-epoch-99-avg-1.int8.onnx",
            joinerFile = "joiner-epoch-99-avg-1.int8.onnx",
            tokensFile = "tokens.txt",
            vadFile = VAD_FILE,
            files = listOf(
                ModelFileSpec("encoder-epoch-99-avg-1.int8.onnx", "$ZIPFORMER_20M_BASE/encoder-epoch-99-avg-1.int8.onnx", 42_844_160L),
                ModelFileSpec("decoder-epoch-99-avg-1.int8.onnx", "$ZIPFORMER_20M_BASE/decoder-epoch-99-avg-1.int8.onnx", 538_624L),
                ModelFileSpec("joiner-epoch-99-avg-1.int8.onnx", "$ZIPFORMER_20M_BASE/joiner-epoch-99-avg-1.int8.onnx", 259_072L),
                ModelFileSpec("tokens.txt", "$ZIPFORMER_20M_BASE/tokens.txt", 4_096L),
                ModelFileSpec(VAD_FILE, VAD_URL, VAD_BYTES)
            )
        )

        private fun bundleFor(model: AiCaptionModel): ModelBundleSpec = when (model) {
            AiCaptionModel.KROKO_65M -> KROKO_BUNDLE
            AiCaptionModel.ZIPFORMER_20M -> ZIPFORMER_20M_BUNDLE
        }

        @Volatile
        private var instance: AiCaptionModelManager? = null

        fun forContext(context: Context): AiCaptionModelManager {
            return instance ?: synchronized(this) {
                instance ?: AiCaptionModelManager(
                    File(context.applicationContext.filesDir, "ai_captions")
                ).also { instance = it }
            }
        }
    }
}
