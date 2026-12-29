package com.xtreamtv.launcher.data.assistant

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.UUID

const val SYSTEM_MODEL_ID = "system"

class SystemTtsEngine(private val context: Context) {
    private val initMutex = Mutex()
    private var tts: TextToSpeech? = null
    private var initSuccess = false
    private var activeEnginePkg: String? = null
    private var failedEnginePkgs = mutableSetOf<String>()

    @Volatile
    private var lastSynthDurationMs: Long = 0L

    fun lastSynthesisMs(): Long = lastSynthDurationMs

    private suspend fun ensureInitialized(preferredEnginePkg: String? = null): TextToSpeech? = initMutex.withLock {
        if (tts != null && initSuccess && (preferredEnginePkg == null || preferredEnginePkg == activeEnginePkg)) {
            return tts
        }
        val previous = tts
        tts = null
        initSuccess = false
        if (previous != null) {
            withContext(Dispatchers.Main) { runCatching { previous.shutdown() } }
        }
        val ready = CompletableDeferred<Boolean>()
        val initStart = System.currentTimeMillis()
        val instance = withContext(Dispatchers.Main) {
            runCatching {
                if (preferredEnginePkg != null) {
                    TextToSpeech(context.applicationContext, { status ->
                        ready.complete(status == TextToSpeech.SUCCESS)
                    }, preferredEnginePkg)
                } else {
                    TextToSpeech(context.applicationContext) { status ->
                        ready.complete(status == TextToSpeech.SUCCESS)
                    }
                }
            }.getOrNull()
        } ?: return null

        val ok = withTimeoutOrNull(6_000L) { ready.await() } ?: false
        if (!ok) {
            withContext(Dispatchers.Main) { runCatching { instance.shutdown() } }
            Log.w(TAG, "Android TextToSpeech failed to initialize (pkg=${preferredEnginePkg ?: "default"})")
            return null
        }

        val initMs = System.currentTimeMillis() - initStart
        runCatching {
            val langResult = instance.setLanguage(Locale.US)
            if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                instance.setLanguage(Locale.getDefault())
            }
        }
        val resolvedPkg = preferredEnginePkg ?: instance.defaultEngine
        activeEnginePkg = resolvedPkg
        Log.i(TAG, "SystemTts ready (engine=$resolvedPkg, init=${initMs}ms)")
        tts = instance
        initSuccess = true
        return instance
    }

    private suspend fun nextFallbackEnginePkg(currentPkg: String?): String? {
        val current = ensureInitialized() ?: return null
        val engines = runCatching { current.engines.map { it.name } }.getOrDefault(emptyList())
        if (currentPkg != null) failedEnginePkgs.add(currentPkg)
        return engines.firstOrNull { it !in failedEnginePkgs }
    }

    suspend fun synthesizeToWav(text: String, preferredVoice: String = ""): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            val cleanText = text.trim()
            if (cleanText.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Empty TTS text"))
            var lastError: Throwable? = null
            var tryPkg: String? = activeEnginePkg
            for (attempt in 0..2) {
                val engine = ensureInitialized(tryPkg)
                    ?: return@withContext Result.failure(
                        lastError ?: IllegalStateException("Android system TextToSpeech is unavailable on this device")
                    )
                val currentPkg = activeEnginePkg ?: engine.defaultEngine
                val attemptRes = runCatching {
                    val voiceName = preferredVoice.trim()
                    if (voiceName.isNotEmpty()) {
                        runCatching {
                            val match = engine.voices?.firstOrNull {
                                it.name.equals(voiceName, ignoreCase = true)
                            }
                            if (match != null) engine.voice = match
                        }
                    }
                    val outFile = File(context.cacheDir, "system_tts_${UUID.randomUUID().toString().take(8)}.wav")
                    val utteranceId = "utt_${UUID.randomUUID().toString().take(8)}"
                    val done = CompletableDeferred<Boolean>()
                    val startMs = System.currentTimeMillis()

                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) {}
                        override fun onDone(id: String?) {
                            if (id == utteranceId) done.complete(true)
                        }
                        @Deprecated("Deprecated in Java")
                        override fun onError(id: String?) {
                            if (id == utteranceId) done.complete(false)
                        }
                        override fun onError(id: String?, errorCode: Int) {
                            if (id == utteranceId) done.complete(false)
                        }
                    })

                    val queued = engine.synthesizeToFile(cleanText, Bundle(), outFile, utteranceId)
                    if (queued != TextToSpeech.SUCCESS) {
                        runCatching { outFile.delete() }
                        throw IllegalStateException("System TTS synthesizeToFile failed (code=$queued, engine=$currentPkg)")
                    }

                    val ok = withTimeoutOrNull(15_000L) { done.await() } ?: false
                    if (!ok || !outFile.exists() || outFile.length() == 0L) {
                        runCatching { outFile.delete() }
                        throw IllegalStateException("System TTS did not produce audio output (engine=$currentPkg)")
                    }

                    val bytes = outFile.readBytes()
                    runCatching { outFile.delete() }
                    val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                    lastSynthDurationMs = elapsed
                    Log.i(
                        TAG,
                        "SystemTts synthesized ${cleanText.length} chars -> ${bytes.size} bytes in ${elapsed}ms (engine=$currentPkg)"
                    )
                    bytes
                }
                if (attemptRes.isSuccess) return@withContext attemptRes
                lastError = attemptRes.exceptionOrNull()
                Log.w(TAG, "SystemTts attempt $attempt failed on $currentPkg: ${lastError?.message}")
                val fallback = nextFallbackEnginePkg(currentPkg) ?: break
                Log.i(TAG, "Falling back to system TTS engine: $fallback")
                tryPkg = fallback
            }
            Result.failure(lastError ?: IllegalStateException("No working Android system TTS engine found"))
        }

    suspend fun speakDirect(
        text: String,
        preferredVoice: String = "",
        onComplete: () -> Unit = {}
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanText = text.trim()
            if (cleanText.isEmpty()) throw IllegalArgumentException("Empty TTS text")
            val engine = ensureInitialized()
                ?: throw IllegalStateException("Android system TextToSpeech is unavailable on this device")

            val voiceName = preferredVoice.trim()
            if (voiceName.isNotEmpty()) {
                runCatching {
                    val match = engine.voices?.firstOrNull {
                        it.name.equals(voiceName, ignoreCase = true)
                    }
                    if (match != null) engine.voice = match
                }
            }

            runCatching {
                engine.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
            }

            val utteranceId = "spk_${UUID.randomUUID().toString().take(8)}"
            val started = CompletableDeferred<Boolean>()
            val startMs = System.currentTimeMillis()

            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {
                    if (id == utteranceId) started.complete(true)
                }
                override fun onDone(id: String?) {
                    if (id == utteranceId) {
                        started.complete(true)
                        onComplete()
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    if (id == utteranceId) {
                        started.complete(false)
                        onComplete()
                    }
                }
                override fun onError(id: String?, errorCode: Int) {
                    if (id == utteranceId) {
                        started.complete(false)
                        onComplete()
                    }
                }
            })

            val queued = engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId)
            if (queued != TextToSpeech.SUCCESS) {
                throw IllegalStateException("System TTS speak() failed (code=$queued, engine=${engine.defaultEngine})")
            }

            val ok = withTimeoutOrNull(5_000L) { started.await() } ?: false
            val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            lastSynthDurationMs = elapsed
            if (!ok) {
                throw IllegalStateException("System TTS speak() reported error (engine=${engine.defaultEngine})")
            }
            Log.i(
                TAG,
                "SystemTts speakDirect started ${cleanText.length} chars in ${elapsed}ms (engine=${engine.defaultEngine})"
            )
            elapsed
        }
    }

    fun release() {
        val current = tts
        tts = null
        initSuccess = false
        if (current != null) {
            runCatching { current.stop() }
            runCatching { current.shutdown() }
            Log.i(TAG, "SystemTts released")
        }
    }

    companion object {
        private const val TAG = "XtreamSystemTTS"
    }
}

class SystemSttRecognizer(private val context: Context) {
    private var recognizer: SpeechRecognizer? = null

    @Volatile
    var isListening: Boolean = false
        private set

    fun isAvailable(): Boolean = runCatching {
        SpeechRecognizer.isRecognitionAvailable(context.applicationContext)
    }.getOrDefault(false)

    fun start(
        onRms: (Float) -> Unit,
        onPartial: (String) -> Unit,
        onFinal: (String) -> Unit,
        onError: (String) -> Unit
    ): Result<Unit> = runCatching {
        if (!isAvailable()) {
            throw IllegalStateException(
                "Android system speech recognition is not installed on this TV — use 'on-device' or an OpenAI STT model."
            )
        }
        cancel()
        val sr = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                onRms(norm)
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                isListening = false
            }
            override fun onError(error: Int) {
                isListening = false
                val msg = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                    SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized — try again"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission denied"
                    else -> "Speech recognition error ($error)"
                }
                onError(msg)
            }
            override fun onResults(results: Bundle?) {
                isListening = false
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                val text = matches.firstOrNull().orEmpty().trim()
                if (text.isNotEmpty()) {
                    onFinal(text)
                } else {
                    onError("No speech recognized — try again")
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                val text = matches.firstOrNull().orEmpty().trim()
                if (text.isNotEmpty()) onPartial(text)
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
        }
        isListening = true
        sr.startListening(intent)
    }

    fun stop() {
        isListening = false
        runCatching { recognizer?.stopListening() }
    }

    fun cancel() {
        isListening = false
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }
}
