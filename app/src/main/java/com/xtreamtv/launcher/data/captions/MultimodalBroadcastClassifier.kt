package com.xtreamtv.launcher.data.captions

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.sqrt

enum class BroadcastMlClass {
    PROGRAM,
    COMMERCIAL,
    STUDIO_BANTER,
    BIG_PLAY_HIGHLIGHT
}

data class BroadcastMlPrediction(
    val topClass: BroadcastMlClass,
    val probs: FloatArray
) {
    val pProgram: Float get() = probs[0]
    val pCommercial: Float get() = probs[1]
    val pStudioBanter: Float get() = probs[2]
    val pHighlight: Float get() = probs[3]
}

/**
 * Zero-dependency pure-Kotlin INT8 MLP runner for the Stage-7 `commercial_highlight_multimodal_int8`
 * classifier exported into `/ml/commercial_highlight_int8.bin` (~195 KB).
 *
 * Avoids pulling a duplicate ~12 MB `onnxruntime-android` native `.so` alongside `sherpa-onnx`.
 * Typical CPU inference takes < 0.2 ms per caption utterance.
 */
object MultimodalBroadcastClassifier {
    private const val RESOURCE_PATH = "/ml/commercial_highlight_int8.bin"
    private const val MAGIC = "XMM1"
    private const val MAX_TOKENS = 48
    private const val LAYER_NORM_EPS = 1e-5f
    private val TOKEN_REGEX = Regex("""[a-z0-9']+""")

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

    private class ModelWeights(
        val buckets: Int,
        val embDim: Int,
        val audioDim: Int,
        val audioOut: Int,
        val visDim: Int,
        val visOut: Int,
        val hiddenDim: Int,
        val numClasses: Int,
        val anWeight: FloatArray,
        val anBias: FloatArray,
        val emb: QuantMatrix,
        val af: QuantMatrix,
        val vf: QuantMatrix,
        val hd0: QuantMatrix,
        val hd2: QuantMatrix,
        val afBias: FloatArray,
        val vfBias: FloatArray,
        val hd0Bias: FloatArray,
        val hd2Bias: FloatArray
    )

    @Volatile
    private var loaded: Boolean = false
    private var weightsRef: ModelWeights? = null
    private val loadLock = Any()

    private fun ensureLoaded(): ModelWeights? {
        if (loaded) return weightsRef
        synchronized(loadLock) {
            if (loaded) return weightsRef
            weightsRef = runCatching { readWeights() }.getOrNull()
            loaded = true
            return weightsRef
        }
    }

    fun isAvailable(): Boolean = ensureLoaded() != null

    internal fun fnv1a1Based(token: String, numBuckets: Int = 8192): Int {
        var h = 2166136261L
        val bytes = token.toByteArray(Charsets.UTF_8)
        for (b in bytes) {
            h = ((h xor (b.toLong() and 0xFFL)) * 16777619L) and 0xFFFFFFFFL
        }
        return 1 + (h % (numBuckets - 1).toLong()).toInt()
    }

    fun classify(
        text: String,
        audioFeats: FloatArray? = null,
        visualFeats: FloatArray? = null
    ): BroadcastMlPrediction? {
        val w = ensureLoaded() ?: return null
        val words = TOKEN_REGEX.findAll(text.lowercase()).map { it.value }.toList()
        val features = ArrayList<String>((words.size * 2).coerceAtMost(MAX_TOKENS + 2))
        for (word in words) {
            if (features.size >= MAX_TOKENS) break
            features.add(word)
        }
        var j = 0
        while (j + 1 < words.size && features.size < MAX_TOKENS) {
            features.add("${words[j]}_${words[j + 1]}")
            j++
        }

        // 1. Masked mean embedding
        val concat = FloatArray(w.embDim + w.audioOut + w.visOut)
        if (features.isNotEmpty()) {
            val embBytes = w.emb.weights
            val zp = w.emb.zeroPoint
            val sc = w.emb.scale
            val dim = w.embDim
            for (feat in features) {
                val tid = fnv1a1Based(feat, w.buckets)
                val off = tid * dim
                for (d in 0 until dim) {
                    concat[d] += ((embBytes[off + d].toInt() and 0xFF) - zp) * sc
                }
            }
            val inv = 1f / features.size.toFloat()
            for (d in 0 until dim) concat[d] *= inv
        }

        // 2. Audio LayerNorm + Linear + ReLU
        val normAudio = FloatArray(w.audioDim)
        if (audioFeats != null && audioFeats.size >= w.audioDim) {
            var mean = 0f
            for (i in 0 until w.audioDim) mean += audioFeats[i]
            mean /= w.audioDim.toFloat()
            var variance = 0f
            for (i in 0 until w.audioDim) {
                val diff = audioFeats[i] - mean
                variance += diff * diff
            }
            val invStd = 1f / sqrt(variance / w.audioDim.toFloat() + LAYER_NORM_EPS)
            for (i in 0 until w.audioDim) {
                normAudio[i] = (audioFeats[i] - mean) * invStd * w.anWeight[i] + w.anBias[i]
            }
        } else {
            System.arraycopy(w.anBias, 0, normAudio, 0, w.audioDim)
        }
        val audioVec = FloatArray(w.audioOut)
        w.af.matmulAddBias(normAudio, w.afBias, audioVec)
        for (i in audioVec.indices) {
            concat[w.embDim + i] = if (audioVec[i] > 0f) audioVec[i] else 0f
        }

        // 3. Visual Linear + ReLU
        val visIn = if (visualFeats != null && visualFeats.size >= w.visDim) visualFeats else FloatArray(w.visDim)
        val visVec = FloatArray(w.visOut)
        w.vf.matmulAddBias(visIn, w.vfBias, visVec)
        val visOffset = w.embDim + w.audioOut
        for (i in visVec.indices) {
            concat[visOffset + i] = if (visVec[i] > 0f) visVec[i] else 0f
        }

        // 4. Classification head: Linear(48 -> 48) + ReLU + Linear(48 -> 4)
        val hidden = FloatArray(w.hiddenDim)
        w.hd0.matmulAddBias(concat, w.hd0Bias, hidden)
        for (i in hidden.indices) {
            if (hidden[i] < 0f) hidden[i] = 0f
        }
        val logits = FloatArray(w.numClasses)
        w.hd2.matmulAddBias(hidden, w.hd2Bias, logits)

        // 5. Numerically stable softmax
        var maxLogit = logits[0]
        for (i in 1 until logits.size) {
            if (logits[i] > maxLogit) maxLogit = logits[i]
        }
        var sumExp = 0f
        val probs = FloatArray(w.numClasses)
        for (i in logits.indices) {
            val e = exp((logits[i] - maxLogit).toDouble()).toFloat()
            probs[i] = e
            sumExp += e
        }
        val invSum = if (sumExp > 0f) 1f / sumExp else 1f / logits.size
        var bestIdx = 0
        for (i in probs.indices) {
            probs[i] *= invSum
            if (probs[i] > probs[bestIdx]) bestIdx = i
        }
        return BroadcastMlPrediction(BroadcastMlClass.entries[bestIdx], probs)
    }

    private fun readWeights(): ModelWeights {
        val bytes = MultimodalBroadcastClassifier::class.java.getResourceAsStream(RESOURCE_PATH)?.use { it.readBytes() }
            ?: error("Missing $RESOURCE_PATH")
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magicBytes = ByteArray(4)
        buf.get(magicBytes)
        require(String(magicBytes, Charsets.US_ASCII) == MAGIC) { "Invalid XMM1 header" }
        val version = buf.int
        require(version == 1) { "Unsupported XMM1 version $version" }

        val buckets = buf.int
        val embDim = buf.int
        val audioDim = buf.int
        val audioOut = buf.int
        val visDim = buf.int
        val visOut = buf.int
        val hiddenDim = buf.int
        val numClasses = buf.int

        fun readFloats(count: Int): FloatArray = FloatArray(count) { buf.float }
        fun readQuant(inDim: Int, outDim: Int): QuantMatrix {
            val scale = buf.float
            val zp = buf.get().toInt() and 0xFF
            val raw = ByteArray(inDim * outDim)
            buf.get(raw)
            return QuantMatrix(scale, zp, raw, inDim, outDim)
        }

        val anWeight = readFloats(audioDim)
        val anBias = readFloats(audioDim)
        val emb = readQuant(buckets, embDim)
        val af = readQuant(audioDim, audioOut)
        val vf = readQuant(visDim, visOut)
        val hd0 = readQuant(hiddenDim, hiddenDim)
        val hd2 = readQuant(hiddenDim, numClasses)
        val afBias = readFloats(audioOut)
        val vfBias = readFloats(visOut)
        val hd0Bias = readFloats(hiddenDim)
        val hd2Bias = readFloats(numClasses)

        return ModelWeights(
            buckets, embDim, audioDim, audioOut, visDim, visOut, hiddenDim, numClasses,
            anWeight, anBias, emb, af, vf, hd0, hd2,
            afBias, vfBias, hd0Bias, hd2Bias
        )
    }
}
