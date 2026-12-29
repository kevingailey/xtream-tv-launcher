package com.xtreamtv.launcher.data.captions

import android.os.Process
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import com.xtreamtv.launcher.data.model.AiCaptionModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/**
 * Streaming on-device caption engine combining Silero VAD + sherpa-onnx streaming Zipformer models.
 * All native inference runs on a dedicated background-priority thread off the audio & UI threads
 * via a bounded drop-oldest channel.
 */
class OnDeviceCaptionEngine(private val modelPaths: AiCaptionModelPaths) {

    private val _captionLines = MutableStateFlow<List<String>>(emptyList())
    val captionLines: StateFlow<List<String>> = _captionLines.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private class AudioChunk(val samples: FloatArray, val mediaPosMs: Long)

    private val audioChannel = Channel<AudioChunk>(
        capacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    @Volatile
    var onTimedCueCommitted: ((startMs: Long, endMs: Long, text: String) -> Unit)? = null

    @Volatile
    var onSpanTranscribed: ((startMs: Long, endMs: Long) -> Unit)? = null

    @Volatile
    var onAudioFrameRms: ((rms: Float, frameDurationMs: Long, mediaPosMs: Long) -> Unit)? = null

    @Volatile
    var onSpeechCueForDetector: ((text: String, mediaPosMs: Long) -> Unit)? = null
    private val formatter = RollingCaptionFormatter(maxCharsPerLine = 48, maxLines = 2)
    private val inferenceDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "XtreamAiCC").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + inferenceDispatcher)

    @Volatile
    private var released = false

    val model: AiCaptionModel
        get() = modelPaths.model

    val isReleased: Boolean
        get() = released

    @Volatile
    private var resetRequested = false

    private var recognizer: OnlineRecognizer? = null
    private var stream: OnlineStream? = null
    private var vad: Vad? = null

    init {
        scope.launch {
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
            try {
                initNative()
                runInferenceLoop()
            } catch (err: Throwable) {
                if (!released) {
                    Log.w(TAG, "AI Caption engine failed: ${err.message}", err)
                    _statusMessage.value = "AI CC error: ${err.message ?: "init failed"}"
                }
            } finally {
                releaseNative()
                scope.cancel()
                inferenceDispatcher.close()
            }
        }
    }

    fun submitPcmChunk(
        pcmBytes: ByteArray,
        length: Int,
        sampleRate: Int,
        channelCount: Int,
        isFloat: Boolean = false,
        mediaPosMs: Long = -1L
    ) {
        if (released || CaptionEnginePool.isPausedForAssistantSpeech()) return
        val mono16k = if (isFloat) {
            PcmResampler.pcmFloatToMono16k(pcmBytes, length, sampleRate, channelCount)
        } else {
            PcmResampler.pcm16ToMono16k(pcmBytes, length, sampleRate, channelCount)
        }
        if (mono16k.isNotEmpty()) {
            audioChannel.trySend(AudioChunk(mono16k, mediaPosMs))
        }
    }

    fun resetStream() {
        resetRequested = true
        while (audioChannel.tryReceive().isSuccess) {
            // Drop stale audio buffered from previous channel or session.
        }
        formatter.clear()
        CaptionTranscriptBuffer.clear()
        _captionLines.value = emptyList()
    }

    fun release() {
        if (released) return
        released = true
        audioChannel.close()
        _captionLines.value = emptyList()
    }

    private fun releaseNative() {
        runCatching { stream?.release() }
        runCatching { recognizer?.release() }
        runCatching { vad?.release() }
        stream = null
        recognizer = null
        vad = null
        Log.i(TAG, "OnDeviceCaptionEngine released")
    }

    private fun initNative() {
        if (released) return
        val initStartMs = System.currentTimeMillis()
        val asrThreads = if (modelPaths.model == AiCaptionModel.ZIPFORMER_20M) 1 else 2
        _statusMessage.value = "Loading AI CC model…"
        val vadConfig = VadModelConfig(
            sileroVadModelConfig = SileroVadModelConfig(
                model = modelPaths.vad.absolutePath,
                threshold = 0.50f,
                minSilenceDuration = 0.35f,
                minSpeechDuration = 0.2f,
                windowSize = VAD_WINDOW_SIZE,
                maxSpeechDuration = 12f
            ),
            sampleRate = PcmResampler.TARGET_SAMPLE_RATE,
            numThreads = 1,
            provider = "cpu",
            debug = false
        )
        val localVad = Vad(assetManager = null, config = vadConfig)
        if (released) {
            localVad.release()
            return
        }

        val asrConfig = OnlineRecognizerConfig(
            featConfig = FeatureConfig(
                sampleRate = PcmResampler.TARGET_SAMPLE_RATE,
                featureDim = 80
            ),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = modelPaths.encoder.absolutePath,
                    decoder = modelPaths.decoder.absolutePath,
                    joiner = modelPaths.joiner.absolutePath
                ),
                tokens = modelPaths.tokens.absolutePath,
                numThreads = asrThreads,
                provider = "cpu",
                debug = false,
                modelType = modelPaths.model.sherpaModelType
            ),
            enableEndpoint = true,
            decodingMethod = "greedy_search"
        )
        val localRecognizer = OnlineRecognizer(assetManager = null, config = asrConfig)
        val localStream = localRecognizer.createStream()

        if (released) {
            localStream.release()
            localRecognizer.release()
            localVad.release()
            return
        }

        vad = localVad
        recognizer = localRecognizer
        stream = localStream
        _statusMessage.value = null
        val elapsedMs = System.currentTimeMillis() - initStartMs
        Log.i(TAG, "OnDeviceCaptionEngine ready (${modelPaths.model.name}, threads=$asrThreads, init=${elapsedMs}ms)")
    }

    private suspend fun runInferenceLoop() {
        val localVad = vad ?: return
        val localRecognizer = recognizer ?: return
        val localStream = stream ?: return

        val pendingSamples = FloatArray(VAD_WINDOW_SIZE)
        var pendingLen = 0
        var lastSpeechMs = 0L
        var lastCaptionEmitMs = 0L
        var lastDetectorPartialMs = 0L
        var lastText = ""
        var utteranceStartPosMs = -1L
        var utteranceLastPosMs = -1L
        var spanStartPosMs = -1L
        var spanLastPosMs = -1L
        var spanLastFlushPosMs = -1L

        for (audioChunk in audioChannel) {
            val chunk = audioChunk.samples
            val chunkMediaPosMs = audioChunk.mediaPosMs
            if (released) break
            if (resetRequested) {
                resetRequested = false
                localVad.reset()
                localRecognizer.reset(localStream)
                pendingLen = 0
                lastText = ""
                lastSpeechMs = 0L
                lastCaptionEmitMs = 0L
                utteranceStartPosMs = -1L
                utteranceLastPosMs = -1L
                spanStartPosMs = -1L
                spanLastPosMs = -1L
                spanLastFlushPosMs = -1L
            }

            if (chunkMediaPosMs >= 0L) {
                if (spanStartPosMs < 0L || chunkMediaPosMs < spanLastPosMs || chunkMediaPosMs - spanLastPosMs > 3_000L) {
                    if (spanStartPosMs >= 0L && spanLastPosMs > spanStartPosMs) {
                        onSpanTranscribed?.invoke(spanStartPosMs, spanLastPosMs)
                    }
                    spanStartPosMs = chunkMediaPosMs
                    spanLastPosMs = chunkMediaPosMs
                    spanLastFlushPosMs = chunkMediaPosMs
                } else {
                    spanLastPosMs = chunkMediaPosMs
                    if (spanLastPosMs - spanLastFlushPosMs >= 2_000L) {
                        onSpanTranscribed?.invoke(spanStartPosMs, spanLastPosMs)
                        spanLastFlushPosMs = spanLastPosMs
                    }
                }
            }

            var idx = 0
            while (idx < chunk.size) {
                if (released) break
                val copyCount = minOf(VAD_WINDOW_SIZE - pendingLen, chunk.size - idx)
                System.arraycopy(chunk, idx, pendingSamples, pendingLen, copyCount)
                pendingLen += copyCount
                idx += copyCount

                if (pendingLen == VAD_WINDOW_SIZE) {
                    pendingLen = 0
                    val nowMs = System.currentTimeMillis()
                    val rmsCallback = onAudioFrameRms
                    if (rmsCallback != null) {
                        var sumSq = 0f
                        for (sIdx in 0 until VAD_WINDOW_SIZE) {
                            val s = pendingSamples[sIdx]
                            sumSq += s * s
                        }
                        val rms = kotlin.math.sqrt((sumSq / VAD_WINDOW_SIZE).coerceAtLeast(0f))
                        rmsCallback.invoke(rms, 32L, chunkMediaPosMs)
                    }
                    localVad.acceptWaveform(pendingSamples)
                    val speechNow = localVad.isSpeechDetected()
                    if (speechNow) lastSpeechMs = nowMs

                    val inHangover = lastSpeechMs > 0L && (nowMs - lastSpeechMs) <= SPEECH_HANGOVER_MS
                    if (inHangover) {
                        localStream.acceptWaveform(pendingSamples, PcmResampler.TARGET_SAMPLE_RATE)
                        while (localRecognizer.isReady(localStream)) {
                            localRecognizer.decode(localStream)
                        }
                        val text = localRecognizer.getResult(localStream).text.trim()
                        if (text.isNotEmpty() && chunkMediaPosMs >= 0L) {
                            if (utteranceStartPosMs < 0L) utteranceStartPosMs = chunkMediaPosMs
                            utteranceLastPosMs = chunkMediaPosMs
                        }
                        if (text.isNotEmpty() && text != lastText) {
                            lastText = text
                            formatter.updatePartial(text)
                            CaptionTranscriptBuffer.updatePartial(text)
                            _captionLines.value = formatter.currentDisplayLines()
                            lastCaptionEmitMs = nowMs
                            if (text.length >= 16 && (nowMs - lastDetectorPartialMs) >= 2_500L) {
                                lastDetectorPartialMs = nowMs
                                onSpeechCueForDetector?.invoke(text, chunkMediaPosMs)
                            }
                        }
                        if (localRecognizer.isEndpoint(localStream)) {
                            if (text.isNotEmpty()) {
                                Log.i(TAG, "Caption: $text")
                                formatter.commitEndpoint(text)
                                CaptionTranscriptBuffer.recordFinal(text)
                                onSpeechCueForDetector?.invoke(text, chunkMediaPosMs)
                                if (utteranceStartPosMs >= 0L) {
                                    onTimedCueCommitted?.invoke(
                                        utteranceStartPosMs,
                                        maxOf(utteranceLastPosMs, utteranceStartPosMs + 900L),
                                        text
                                    )
                                }
                                _captionLines.value = formatter.currentDisplayLines()
                                lastCaptionEmitMs = nowMs
                            }
                            lastText = ""
                            utteranceStartPosMs = -1L
                            utteranceLastPosMs = -1L
                            localRecognizer.reset(localStream)
                        }
                    } else if (lastText.isNotEmpty()) {
                        Log.i(TAG, "Caption: $lastText")
                        formatter.commitEndpoint(lastText)
                        CaptionTranscriptBuffer.recordFinal(lastText)
                        onSpeechCueForDetector?.invoke(lastText, chunkMediaPosMs)
                        if (utteranceStartPosMs >= 0L) {
                            onTimedCueCommitted?.invoke(
                                utteranceStartPosMs,
                                maxOf(utteranceLastPosMs, utteranceStartPosMs + 900L),
                                lastText
                            )
                        }
                        _captionLines.value = formatter.currentDisplayLines()
                        lastText = ""
                        utteranceStartPosMs = -1L
                        utteranceLastPosMs = -1L
                        lastCaptionEmitMs = nowMs
                        localRecognizer.reset(localStream)
                    } else if (lastCaptionEmitMs > 0L && (nowMs - lastCaptionEmitMs) >= STALE_CLEAR_MS) {
                        formatter.clear()
                        _captionLines.value = emptyList()
                        lastCaptionEmitMs = 0L
                    }
                }
            }
        }
        if (spanStartPosMs >= 0L && spanLastPosMs > spanStartPosMs) {
            onSpanTranscribed?.invoke(spanStartPosMs, spanLastPosMs)
        }
    }

    companion object {
        private const val TAG = "XtreamAiCC"
        private const val VAD_WINDOW_SIZE = 512 // 32 ms @ 16 kHz
        private const val SPEECH_HANGOVER_MS = 850L
        private const val STALE_CLEAR_MS = 5_000L
    }
}

object CaptionEnginePool {
    private val lock = Any()
    private val idleScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var idleReleaseJob: Job? = null
    private var cached: OnDeviceCaptionEngine? = null

    @Volatile
    private var pausedForAssistantSpeech: Boolean = false

    fun isPausedForAssistantSpeech(): Boolean = pausedForAssistantSpeech

    fun setPausedForAssistantSpeech(paused: Boolean) {
        pausedForAssistantSpeech = paused
    }

    fun acquire(paths: AiCaptionModelPaths): OnDeviceCaptionEngine = synchronized(lock) {
        idleReleaseJob?.cancel()
        idleReleaseJob = null
        val existing = cached
        if (existing != null && existing.model == paths.model && !existing.isReleased) {
            existing.resetStream()
            Log.i("XtreamAiCC", "Reusing warm OnDeviceCaptionEngine (${paths.model.name})")
            return existing
        }
        existing?.release()
        val created = OnDeviceCaptionEngine(paths)
        cached = created
        created
    }

    fun preload(paths: AiCaptionModelPaths) = synchronized(lock) {
        idleReleaseJob?.cancel()
        idleReleaseJob = null
        val existing = cached
        if (existing != null && existing.model == paths.model && !existing.isReleased) {
            return
        }
        existing?.release()
        Log.i("XtreamAiCC", "Preloading OnDeviceCaptionEngine (${paths.model.name})")
        cached = OnDeviceCaptionEngine(paths)
    }

    fun scheduleIdleRelease(delayMs: Long = 60_000L) = synchronized(lock) {
        if (cached == null) return
        idleReleaseJob?.cancel()
        idleReleaseJob = idleScope.launch {
            delay(delayMs)
            releaseAll()
        }
    }

    fun cancelIdleRelease() = synchronized(lock) {
        idleReleaseJob?.cancel()
        idleReleaseJob = null
    }

    fun releaseIfMatching(model: AiCaptionModel) = synchronized(lock) {
        val existing = cached
        if (existing != null && existing.model == model) {
            idleReleaseJob?.cancel()
            idleReleaseJob = null
            existing.release()
            cached = null
        }
    }

    fun releaseAll() = synchronized(lock) {
        idleReleaseJob?.cancel()
        idleReleaseJob = null
        cached?.release()
        cached = null
    }
}
