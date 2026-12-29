package com.xtreamtv.launcher.data.assistant

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.xtreamtv.launcher.data.captions.AiCaptionModelPaths
import com.xtreamtv.launcher.data.captions.PcmResampler
import com.xtreamtv.launcher.data.model.AiCaptionModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder

object LocalSttTranscriber {

    suspend fun transcribeWav(paths: AiCaptionModelPaths, wavBytes: ByteArray): Result<String> =
        withContext(Dispatchers.Default) {
            runCatching {
                val (pcmBytes, sampleRate, channels) = parseWavPcm16(wavBytes)
                    ?: throw IllegalArgumentException("Expected 16-bit PCM WAV audio for on-device STT")
                val mono16k = PcmResampler.pcm16ToMono16k(pcmBytes, pcmBytes.size, sampleRate, channels)
                if (mono16k.isEmpty()) return@runCatching ""

                val asrConfig = OnlineRecognizerConfig(
                    featConfig = FeatureConfig(
                        sampleRate = PcmResampler.TARGET_SAMPLE_RATE,
                        featureDim = 80
                    ),
                    modelConfig = OnlineModelConfig(
                        transducer = OnlineTransducerModelConfig(
                            encoder = paths.encoder.absolutePath,
                            decoder = paths.decoder.absolutePath,
                            joiner = paths.joiner.absolutePath
                        ),
                        tokens = paths.tokens.absolutePath,
                        numThreads = if (paths.model == AiCaptionModel.ZIPFORMER_20M) 1 else 2,
                        provider = "cpu",
                        debug = false,
                        modelType = paths.model.sherpaModelType
                    ),
                    enableEndpoint = false,
                    decodingMethod = "greedy_search"
                )
                val recognizer = OnlineRecognizer(assetManager = null, config = asrConfig)
                val stream = recognizer.createStream()
                try {
                    stream.acceptWaveform(mono16k, PcmResampler.TARGET_SAMPLE_RATE)
                    val tailPadding = FloatArray(8_000) // 0.5s silence flush
                    stream.acceptWaveform(tailPadding, PcmResampler.TARGET_SAMPLE_RATE)
                    stream.inputFinished()
                    while (recognizer.isReady(stream)) {
                        recognizer.decode(stream)
                    }
                    recognizer.getResult(stream).text.trim()
                } finally {
                    runCatching { stream.release() }
                    runCatching { recognizer.release() }
                }
            }
        }

    private data class ParsedWav(val pcm: ByteArray, val sampleRate: Int, val channels: Int)

    private fun parseWavPcm16(wav: ByteArray): ParsedWav? {
        if (wav.size < 44) return null
        val riff = String(wav, 0, 4, Charsets.US_ASCII)
        val wave = String(wav, 8, 4, Charsets.US_ASCII)
        if (riff != "RIFF" || wave != "WAVE") return null

        val buf = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        var offset = 12
        var channels = 1
        var sampleRate = 16_000
        var bitsPerSample = 16

        while (offset + 8 <= wav.size) {
            val chunkId = String(wav, offset, 4, Charsets.US_ASCII)
            val chunkSize = buf.getInt(offset + 4)
            val dataStart = offset + 8
            if (chunkId == "fmt " && chunkSize >= 16 && dataStart + 16 <= wav.size) {
                channels = buf.getShort(dataStart + 2).toInt() and 0xFFFF
                sampleRate = buf.getInt(dataStart + 4)
                bitsPerSample = buf.getShort(dataStart + 14).toInt() and 0xFFFF
            } else if (chunkId == "data" && chunkSize >= 0) {
                if (bitsPerSample != 16) return null
                val end = (dataStart + chunkSize).coerceAtMost(wav.size)
                return ParsedWav(
                    pcm = wav.copyOfRange(dataStart, end),
                    sampleRate = sampleRate.coerceAtLeast(8_000),
                    channels = channels.coerceAtLeast(1)
                )
            }
            if (chunkSize < 0) break
            offset = dataStart + chunkSize + (chunkSize and 1)
        }
        return null
    }
}
