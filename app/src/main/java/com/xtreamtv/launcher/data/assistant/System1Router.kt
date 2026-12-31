package com.xtreamtv.launcher.data.assistant

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.sqrt

enum class RoutingTarget {
    INSTANT_APP,
    LOCAL_LFM,
    CLOUD_API
}

data class System1ContextFeatures(
    val wordCount: Int,
    val shortlistedToolCount: Int,
    val conjunctionCount: Int,
    val isVisualQuery: Boolean,
    val isMultiFrameLookback: Boolean,
    val historyDepth: Int,
    val hasLongTranscriptContext: Boolean,
    val isLocalServerWarm: Boolean
) {
    fun toFloatArray(): FloatArray = floatArrayOf(
        (wordCount / 20f).coerceIn(0f, 2f),
        (shortlistedToolCount / 14f).coerceIn(0f, 1.5f),
        (conjunctionCount / 3f).coerceIn(0f, 1.5f),
        if (isVisualQuery) 1f else 0f,
        if (isMultiFrameLookback) 1f else 0f,
        (historyDepth / 6f).coerceIn(0f, 1.5f),
        if (hasLongTranscriptContext) 1f else 0f,
        if (isLocalServerWarm) 1f else 0f
    )
}

data class System1RoutingDecision(
    val target: RoutingTarget,
    val pLocal: Float,
    val usedNeuralModel: Boolean,
    val reason: String,
    val pInstant: Float = 0f
)

/**
 * Zero-dependency System-1 Cognitive Router that decides in <0.15 ms whether an assistant
 * turn should execute as an instant direct app command (`INSTANT_APP`), locally on
 * `LFM2.5-VL-450M` (`LOCAL_LFM`), or escalate to the cloud OpenAI-compatible API (`CLOUD_API`).
 *
 * Hot-loads `system1_router_int8.bin` (`SRT1` format, 2-class or 3-class) from [setModelDir] first
 * (so pushing a newly trained Colab router takes effect with zero APK rebuild), then falls back to
 * classpath resource `/ml/system1_router_int8.bin`, and finally to a calibrated heuristic policy.
 */
object System1Router {
    const val MODEL_FILE_NAME = "system1_router_int8.bin"
    private const val RESOURCE_PATH = "/ml/system1_router_int8.bin"
    private const val MAGIC = "SRT1"
    private const val MAX_TOKENS = 48
    private const val LAYER_NORM_EPS = 1e-5f
    private const val DEFAULT_LOCAL_THRESHOLD = 0.72f

    private val TOKEN_REGEX = Regex("""[a-z0-9']+""")
    private val COMPOUND_CONNECTOR_REGEX = Regex("""\b(?:and\s+then|then|also|plus|after\s+that|as\s+well\s+as)\b""")
    private val STANDALONE_AND_REGEX = Regex("""\band\b""")
    private val CLOUD_REASONING_PHRASES = listOf(
        "explain",
        "why did",
        "why is",
        "why are",
        "compare ",
        "summarize the",
        "main arguments",
        "difference between",
        "history of",
        "filmography",
        "who directed",
        "recommend some",
        "give me a detailed",
        "deep dive",
        "analyze",
        "what happened in the last 1",
        "what happened in the last 2",
        "what happened in the last 3",
        "last 15 min",
        "last 20 min",
        "last 30 min",
        "plot summary",
        "write a"
    )

    private class QuantMatrix(
        val scale: Float,
        val zeroPoint: Int,
        val weights: ByteArray,
        val inDim: Int,
        val outDim: Int
    ) {
        fun matmulAddBias(input: FloatArray, bias: FloatArray, out: FloatArray) {
            System.arraycopy(bias, 0, out, 0, outDim)
            val zp = zeroPoint
            val sc = scale
            val w = weights
            for (k in 0 until inDim) {
                val vk = input[k] * sc
                if (vk == 0f) continue
                val off = k * outDim
                for (o in 0 until outDim) {
                    val q = (w[off + o].toInt() and 0xFF) - zp
                    out[o] += vk * q
                }
            }
        }
    }

    private class RouterWeights(
        val buckets: Int,
        val embDim: Int,
        val featDim: Int,
        val featOut: Int,
        val hiddenDim: Int,
        val numClasses: Int,
        val localThreshold: Float,
        val fnWeight: FloatArray,
        val fnBias: FloatArray,
        val emb: QuantMatrix,
        val ff: QuantMatrix,
        val hd0: QuantMatrix,
        val hd2: QuantMatrix,
        val ffBias: FloatArray,
        val hd0Bias: FloatArray,
        val hd2Bias: FloatArray
    )

    private val lock = Any()
    @Volatile
    private var modelDir: File? = null
    @Volatile
    private var cachedFileMtime: Long = -1L
    @Volatile
    private var cachedWeights: RouterWeights? = null
    @Volatile
    private var resourceChecked: Boolean = false
    @Volatile
    private var cachedSourceLabel: String = "heuristic"

    fun setModelDir(dir: File?) {
        synchronized(lock) {
            if (modelDir?.absolutePath != dir?.absolutePath) {
                modelDir = dir
                cachedFileMtime = -1L
                cachedWeights = null
                resourceChecked = false
                cachedSourceLabel = "heuristic"
            }
        }
    }

    fun clearLoadedModel() {
        synchronized(lock) {
            cachedFileMtime = -1L
            cachedWeights = null
            resourceChecked = false
            cachedSourceLabel = "heuristic"
        }
    }

    fun loadFromBytes(bytes: ByteArray): Boolean {
        return synchronized(lock) {
            val parsed = runCatching { parseSrt1(bytes) }.getOrNull() ?: return@synchronized false
            cachedWeights = parsed
            cachedFileMtime = Long.MAX_VALUE
            resourceChecked = true
            cachedSourceLabel = "neural_int8"
            true
        }
    }

    fun statusSnapshot(): Triple<Boolean, String, String> {
        val w = ensureWeightsLoaded()
        val path = modelDir?.let { File(it, MODEL_FILE_NAME) }
            ?.takeIf { it.exists() && it.isFile }?.absolutePath.orEmpty()
        return Triple(w != null, cachedSourceLabel, path)
    }

    fun isNeuralModelLoaded(): Boolean = ensureWeightsLoaded() != null

    internal fun fnv1a1Based(token: String, numBuckets: Int = 8192): Int {
        var h = 2166136261L
        for (b in token.toByteArray(Charsets.UTF_8)) {
            h = ((h xor (b.toLong() and 0xFFL)) * 16777619L) and 0xFFFFFFFFL
        }
        return 1 + (h % (numBuckets - 1).toLong()).toInt()
    }

    fun extractFeatures(
        query: String,
        shortlistedToolCount: Int,
        isVisualQuery: Boolean,
        isMultiFrameLookback: Boolean,
        historyDepth: Int,
        hasLongTranscriptContext: Boolean,
        isLocalServerWarm: Boolean
    ): System1ContextFeatures {
        val lower = query.trim().lowercase()
        val words = TOKEN_REGEX.findAll(lower).map { it.value }.toList()
        val wordCount = words.size
        var conjunctions = COMPOUND_CONNECTOR_REGEX.findAll(lower).count()
        if (wordCount >= 9) {
            // Count standalone "and" outside "and then"
            val cleaned = lower.replace("and then", " ")
            conjunctions += STANDALONE_AND_REGEX.findAll(cleaned).count()
        }
        return System1ContextFeatures(
            wordCount = wordCount,
            shortlistedToolCount = shortlistedToolCount,
            conjunctionCount = conjunctions,
            isVisualQuery = isVisualQuery,
            isMultiFrameLookback = isMultiFrameLookback,
            historyDepth = historyDepth,
            hasLongTranscriptContext = hasLongTranscriptContext,
            isLocalServerWarm = isLocalServerWarm
        )
    }

    fun decide(
        query: String,
        features: System1ContextFeatures,
        localReady: Boolean,
        cloudReady: Boolean,
        hasInstantMatch: Boolean = false
    ): System1RoutingDecision {
        if (hasInstantMatch) {
            return System1RoutingDecision(
                target = RoutingTarget.INSTANT_APP,
                pLocal = 1.0f,
                usedNeuralModel = ensureWeightsLoaded() != null,
                reason = "instant_app_command",
                pInstant = 1.0f
            )
        }
        if (!cloudReady && localReady) {
            return System1RoutingDecision(RoutingTarget.LOCAL_LFM, 1.0f, false, "cloud_unavailable")
        }
        if (!localReady && cloudReady) {
            return System1RoutingDecision(RoutingTarget.CLOUD_API, 0.0f, false, "local_unavailable")
        }
        if (!localReady && !cloudReady) {
            return System1RoutingDecision(RoutingTarget.CLOUD_API, 0.0f, false, "no_backend_ready")
        }

        val w = ensureWeightsLoaded()
        if (w != null) {
            val (pInstant, pLocalRaw, _) = inferProbabilities(w, query, features)
            val combinedLocal = if (w.numClasses == 3) {
                (pInstant + pLocalRaw).coerceIn(0f, 1f)
            } else {
                pLocalRaw
            }
            val lower = query.trim().lowercase()
            val hardCloudReason = when {
                features.isMultiFrameLookback -> "multi_frame_lookback"
                features.hasLongTranscriptContext -> "long_transcript_synthesis"
                CLOUD_REASONING_PHRASES.any { lower.contains(it) } -> "open_reasoning_cue"
                else -> null
            }
            val effectiveLocal = if (hardCloudReason != null) minOf(combinedLocal, 0.35f) else combinedLocal
            val useLocal = effectiveLocal >= w.localThreshold
            val reason = hardCloudReason ?: when {
                w.numClasses == 3 && pInstant >= pLocalRaw && useLocal -> "neural_instant_to_local"
                useLocal -> "neural_local"
                else -> "neural_cloud"
            }
            return System1RoutingDecision(
                target = if (useLocal) RoutingTarget.LOCAL_LFM else RoutingTarget.CLOUD_API,
                pLocal = effectiveLocal,
                usedNeuralModel = true,
                reason = reason,
                pInstant = pInstant
            )
        }

        val (pLocal, reason) = heuristicLocalScore(query, features)
        val useLocal = pLocal >= DEFAULT_LOCAL_THRESHOLD
        return System1RoutingDecision(
            target = if (useLocal) RoutingTarget.LOCAL_LFM else RoutingTarget.CLOUD_API,
            pLocal = pLocal,
            usedNeuralModel = false,
            reason = reason
        )
    }

    internal fun heuristicLocalScore(query: String, features: System1ContextFeatures): Pair<Float, String> {
        val lower = query.trim().lowercase()
        if (features.isMultiFrameLookback) return 0.22f to "multi_frame_lookback"
        if (features.hasLongTranscriptContext) return 0.25f to "long_transcript_synthesis"
        if (CLOUD_REASONING_PHRASES.any { lower.contains(it) }) return 0.24f to "open_reasoning_cue"
        if (features.conjunctionCount >= 1 && features.wordCount >= 10) return 0.30f to "compound_multi_step"
        if (features.wordCount >= 18) return 0.35f to "long_complex_query"
        var score = 0.86f
        if (features.isLocalServerWarm) score += 0.05f
        if (features.conjunctionCount >= 1) score -= 0.08f
        if (features.isVisualQuery) score -= 0.04f
        if (features.shortlistedToolCount >= 13) score -= 0.05f
        val clamped = score.coerceIn(0.05f, 0.96f)
        return clamped to (if (clamped >= DEFAULT_LOCAL_THRESHOLD) "heuristic_local" else "heuristic_cloud")
    }

    private fun inferProbabilities(w: RouterWeights, text: String, features: System1ContextFeatures): Triple<Float, Float, Float> {
        val words = TOKEN_REGEX.findAll(text.lowercase()).map { it.value }.toList()
        val tokens = ArrayList<String>((words.size * 2).coerceAtMost(MAX_TOKENS + 2))
        for (word in words) {
            if (tokens.size >= MAX_TOKENS) break
            tokens.add(word)
        }
        var j = 0
        while (j + 1 < words.size && tokens.size < MAX_TOKENS) {
            tokens.add("${words[j]}_${words[j + 1]}")
            j++
        }

        val concat = FloatArray(w.embDim + w.featOut)
        if (tokens.isNotEmpty()) {
            val embBytes = w.emb.weights
            val zp = w.emb.zeroPoint
            val sc = w.emb.scale
            val dim = w.embDim
            for (tok in tokens) {
                val tid = fnv1a1Based(tok, w.buckets)
                val off = tid * dim
                for (d in 0 until dim) {
                    concat[d] += ((embBytes[off + d].toInt() and 0xFF) - zp) * sc
                }
            }
            val inv = 1f / tokens.size.toFloat()
            for (d in 0 until dim) concat[d] *= inv
        }

        val rawFeat = features.toFloatArray()
        val normFeat = FloatArray(w.featDim)
        var mean = 0f
        for (i in 0 until w.featDim) mean += rawFeat[i]
        mean /= w.featDim.toFloat()
        var variance = 0f
        for (i in 0 until w.featDim) {
            val d = rawFeat[i] - mean
            variance += d * d
        }
        val invStd = 1f / sqrt(variance / w.featDim.toFloat() + LAYER_NORM_EPS)
        for (i in 0 until w.featDim) {
            normFeat[i] = (rawFeat[i] - mean) * invStd * w.fnWeight[i] + w.fnBias[i]
        }

        val featVec = FloatArray(w.featOut)
        w.ff.matmulAddBias(normFeat, w.ffBias, featVec)
        for (i in featVec.indices) {
            concat[w.embDim + i] = if (featVec[i] > 0f) featVec[i] else 0f
        }

        val hidden = FloatArray(w.hiddenDim)
        w.hd0.matmulAddBias(concat, w.hd0Bias, hidden)
        for (i in hidden.indices) {
            if (hidden[i] < 0f) hidden[i] = 0f
        }
        val logits = FloatArray(w.numClasses)
        w.hd2.matmulAddBias(hidden, w.hd2Bias, logits)

        // 2-class SRT1: [LOCAL_LFM, CLOUD_API]
        // 3-class SRT1: [INSTANT_APP, LOCAL_LFM, CLOUD_API]
        if (w.numClasses == 3) {
            val maxLogit = maxOf(logits[0], maxOf(logits[1], logits[2]))
            val e0 = exp((logits[0] - maxLogit).toDouble())
            val e1 = exp((logits[1] - maxLogit).toDouble())
            val e2 = exp((logits[2] - maxLogit).toDouble())
            val sum = e0 + e1 + e2
            return Triple((e0 / sum).toFloat(), (e1 / sum).toFloat(), (e2 / sum).toFloat())
        }
        val maxLogit = maxOf(logits[0], logits[1])
        val e0 = exp((logits[0] - maxLogit).toDouble())
        val e1 = exp((logits[1] - maxLogit).toDouble())
        val sum = e0 + e1
        return Triple(0f, (e0 / sum).toFloat(), (e1 / sum).toFloat())
    }

    private fun ensureWeightsLoaded(): RouterWeights? {
        // Explicit in-memory test load
        if (cachedFileMtime == Long.MAX_VALUE && cachedWeights != null) return cachedWeights

        val extFile = modelDir?.let { File(it, MODEL_FILE_NAME) }
        if (extFile != null && extFile.exists() && extFile.isFile) {
            val mtime = extFile.lastModified()
            if (cachedWeights != null && cachedFileMtime == mtime) return cachedWeights
            synchronized(lock) {
                if (cachedWeights != null && cachedFileMtime == mtime) return cachedWeights
                val parsed = runCatching { parseSrt1(extFile.readBytes()) }.getOrNull()
                if (parsed != null) {
                    cachedWeights = parsed
                    cachedFileMtime = mtime
                    cachedSourceLabel = "neural_int8"
                    return parsed
                }
            }
        } else if (cachedFileMtime > 0L) {
            synchronized(lock) {
                cachedFileMtime = -1L
                cachedWeights = null
                resourceChecked = false
                cachedSourceLabel = "heuristic"
            }
        }

        if (resourceChecked) return cachedWeights
        return synchronized(lock) {
            if (resourceChecked) return@synchronized cachedWeights
            val bytes = System1Router::class.java.getResourceAsStream(RESOURCE_PATH)?.use { it.readBytes() }
            if (bytes != null) {
                val parsed = runCatching { parseSrt1(bytes) }.getOrNull()
                if (parsed != null) {
                    cachedWeights = parsed
                    cachedSourceLabel = "neural_int8"
                }
            }
            resourceChecked = true
            cachedWeights
        }
    }

    private fun parseSrt1(bytes: ByteArray): RouterWeights {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magicBytes = ByteArray(4)
        buf.get(magicBytes)
        require(String(magicBytes, Charsets.US_ASCII) == MAGIC) { "Invalid SRT1 header" }
        val version = buf.int
        require(version == 1) { "Unsupported SRT1 version $version" }

        val buckets = buf.int
        val embDim = buf.int
        val featDim = buf.int
        val featOut = buf.int
        val hiddenDim = buf.int
        val numClasses = buf.int
        val localThreshold = buf.float.coerceIn(0.35f, 0.95f)
        require(numClasses == 2 || numClasses == 3) { "Expected 2 or 3 classes, got $numClasses" }

        fun readFloats(count: Int): FloatArray = FloatArray(count) { buf.float }
        fun readQuant(inDim: Int, outDim: Int): QuantMatrix {
            val scale = buf.float
            val zp = buf.get().toInt() and 0xFF
            val raw = ByteArray(inDim * outDim)
            buf.get(raw)
            return QuantMatrix(scale, zp, raw, inDim, outDim)
        }

        val fnWeight = readFloats(featDim)
        val fnBias = readFloats(featDim)
        val emb = readQuant(buckets, embDim)
        val ff = readQuant(featDim, featOut)
        val hd0 = readQuant(embDim + featOut, hiddenDim)
        val hd2 = readQuant(hiddenDim, numClasses)
        val ffBias = readFloats(featOut)
        val hd0Bias = readFloats(hiddenDim)
        val hd2Bias = readFloats(numClasses)

        return RouterWeights(
            buckets, embDim, featDim, featOut, hiddenDim, numClasses, localThreshold,
            fnWeight, fnBias, emb, ff, hd0, hd2, ffBias, hd0Bias, hd2Bias
        )
    }
}
