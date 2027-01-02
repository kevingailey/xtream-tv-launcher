package com.xtreamtv.launcher.data.assistant

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.sqrt

class VoiceRecorder {
    private val _micLevel = MutableStateFlow(0f)
    val micLevel: StateFlow<Float> = _micLevel.asStateFlow()

    @Volatile
    private var recording = false
    private var workerThread: Thread? = null
    private var pcmBuffer = ByteArrayOutputStream()

    val isRecording: Boolean
        get() = recording

    @SuppressLint("MissingPermission")
    fun start(): Result<Unit> = runCatching {
        if (recording) return@runCatching
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            throw IllegalStateException("Microphone input unavailable on this device")
        }
        val bufSize = maxOf(minBuf * 2, SAMPLE_RATE)
        val record = createAudioRecord(bufSize)
            ?: throw IllegalStateException("Could not initialize AudioRecord (check mic permission)")
        pcmBuffer = ByteArrayOutputStream()
        recording = true
        record.startRecording()
        workerThread = thread(start = true, isDaemon = true, name = "XtreamVoiceMic") {
            val chunk = ByteArray(2048)
            try {
                while (recording) {
                    val read = record.read(chunk, 0, chunk.size)
                    if (read > 0) {
                        synchronized(pcmBuffer) {
                            pcmBuffer.write(chunk, 0, read)
                        }
                        _micLevel.value = computeRms(chunk, read)
                    }
                }
            } finally {
                _micLevel.value = 0f
                runCatching { record.stop() }
                runCatching { record.release() }
            }
        }
    }

    fun stopAndEncodeWav(): ByteArray {
        recording = false
        runCatching { workerThread?.join(1_000L) }
        workerThread = null
        val pcmBytes = synchronized(pcmBuffer) { pcmBuffer.toByteArray() }
        pcmBuffer = ByteArrayOutputStream()
        _micLevel.value = 0f
        return encodeWav(pcmBytes, SAMPLE_RATE, 1, 16)
    }

    fun cancel() {
        recording = false
        runCatching { workerThread?.join(500L) }
        workerThread = null
        synchronized(pcmBuffer) { pcmBuffer.reset() }
        _micLevel.value = 0f
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(bufSize: Int): AudioRecord? {
        val sources = listOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)
        for (src in sources) {
            val ar = runCatching {
                AudioRecord(
                    src,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize
                )
            }.getOrNull()
            if (ar != null && ar.state == AudioRecord.STATE_INITIALIZED) {
                return ar
            }
            runCatching { ar?.release() }
        }
        return null
    }

    private fun computeRms(bytes: ByteArray, length: Int): Float {
        val samples = length / 2
        if (samples <= 0) return 0f
        var sumSq = 0.0
        var i = 0
        while (i + 1 < length) {
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt()
            val sample = ((hi shl 8) or lo).toShort() / 32768.0
            sumSq += sample * sample
            i += 2
        }
        return (sqrt(sumSq / samples).toFloat() * 4.5f).coerceIn(0f, 1f)
    }

    companion object {
        const val SAMPLE_RATE = 16_000

        fun encodeWav(
            pcmData: ByteArray,
            sampleRate: Int,
            channels: Int,
            bitsPerSample: Int
        ): ByteArray {
            val byteRate = sampleRate * channels * (bitsPerSample / 8)
            val blockAlign = channels * (bitsPerSample / 8)
            val totalDataLen = pcmData.size + 36
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray(Charsets.US_ASCII))
                putInt(totalDataLen)
                put("WAVE".toByteArray(Charsets.US_ASCII))
                put("fmt ".toByteArray(Charsets.US_ASCII))
                putInt(16) // PCM chunk size
                putShort(1) // PCM format
                putShort(channels.toShort())
                putInt(sampleRate)
                putInt(byteRate)
                putShort(blockAlign.toShort())
                putShort(bitsPerSample.toShort())
                put("data".toByteArray(Charsets.US_ASCII))
                putInt(pcmData.size)
            }.array()
            return header + pcmData
        }
    }
}

class AssistantAudioPlayer(private val context: Context) {
    private var mediaPlayer: MediaPlayer? = null
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var watchdogRunnable: Runnable? = null

    fun playMp3(bytes: ByteArray, onComplete: () -> Unit = {}) {
        playAudio(bytes, extension = "mp3", onComplete = onComplete)
    }

    fun playAudio(bytes: ByteArray, extension: String = "mp3", onComplete: () -> Unit = {}) {
        stop()
        val finished = AtomicBoolean(false)
        val finishOnce: () -> Unit = {
            if (finished.compareAndSet(false, true)) {
                onComplete()
            }
        }
        if (bytes.isEmpty()) {
            finishOnce()
            return
        }
        runCatching {
            val cleanExt = extension.trim().trimStart('.').ifBlank { "mp3" }
            val outFile = File(context.cacheDir, "assistant_tts.$cleanExt")
            FileOutputStream(outFile).use { it.write(bytes) }
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .build()
            focusRequest = req
            audioManager.requestAudioFocus(req)

            val mp = MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(outFile.absolutePath)
                setOnCompletionListener {
                    stop()
                    finishOnce()
                }
                setOnErrorListener { _, _, _ ->
                    stop()
                    finishOnce()
                    true
                }
                prepare()
                start()
            }
            mediaPlayer = mp
            val timeoutMs = (runCatching { mp.duration }.getOrDefault(0).takeIf { it > 0 }?.toLong()?.plus(5_000L) ?: 20_000L)
                .coerceIn(10_000L, 45_000L)
            val watchdog = Runnable {
                if (mediaPlayer === mp) {
                    stop()
                    finishOnce()
                }
            }
            watchdogRunnable = watchdog
            mainHandler.postDelayed(watchdog, timeoutMs)
        }.onFailure {
            stop()
            finishOnce()
        }
    }

    fun stop() {
        watchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        watchdogRunnable = null
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        focusRequest?.let { req -> runCatching { audioManager.abandonAudioFocusRequest(req) } }
        focusRequest = null
    }
}
