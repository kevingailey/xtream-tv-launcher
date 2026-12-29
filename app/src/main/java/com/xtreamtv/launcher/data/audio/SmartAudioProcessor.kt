package com.xtreamtv.launcher.data.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.xtreamtv.launcher.data.model.SmartAudioProfile
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * Lightweight, allocation-free Media3 [BaseAudioProcessor] implementing:
 * - **SMART_TV_2_1**: Dialogue-forward 5.1 -> 2.1 stereo downmix (FC +3.5 dB, LFE 120 Hz low-pass
 *   fold-in, tamed surrounds), stereo mid/side vocal boost, 2.4 kHz presence EQ (+2.0 dB), and
 *   soft-knee peak limiter.
 * - **NIGHT_MODE**: Same Smart 2.1 vocal clarity plus 2.4 kHz EQ (+2.5 dB), fast-attack/smooth-release
 *   4:1 dynamic range compressor (threshold -18 dBFS, +4.5 dB makeup gain), and peak limiter.
 */
@OptIn(UnstableApi::class)
class SmartAudioProcessor : BaseAudioProcessor() {

    @Volatile
    var profile: SmartAudioProfile = SmartAudioProfile.OFF

    private var inputIsFloat = false
    private var inputChannels = 2
    private var outputChannels = 2
    private var dsp = SmartAudioDsp(48_000)
    private var scratchIn = FloatArray(0)
    private var scratchOut = FloatArray(0)

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val encoding = inputAudioFormat.encoding
        if (encoding != C.ENCODING_PCM_16BIT && encoding != C.ENCODING_PCM_FLOAT) {
            return AudioFormat.NOT_SET
        }
        val ch = inputAudioFormat.channelCount
        if (ch != 2 && ch != 6) {
            return AudioFormat.NOT_SET
        }
        inputIsFloat = encoding == C.ENCODING_PCM_FLOAT
        inputChannels = ch
        outputChannels = 2
        dsp = SmartAudioDsp(inputAudioFormat.sampleRate.coerceAtLeast(8_000))
        return AudioFormat(inputAudioFormat.sampleRate, outputChannels, encoding)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val activeProfile = profile
        if (activeProfile == SmartAudioProfile.OFF && inputChannels == outputChannels) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val bytesPerSample = if (inputIsFloat) 4 else 2
        val bytesPerInFrame = inputChannels * bytesPerSample
        val frameCount = remaining / bytesPerInFrame
        if (frameCount <= 0) return

        val inSampleCount = frameCount * inputChannels
        val outSampleCount = frameCount * outputChannels
        if (scratchIn.size < inSampleCount) scratchIn = FloatArray(inSampleCount)
        if (scratchOut.size < outSampleCount) scratchOut = FloatArray(outSampleCount)

        if (inputIsFloat) {
            for (i in 0 until inSampleCount) {
                val s = inputBuffer.float
                scratchIn[i] = if (s.isFinite()) s else 0f
            }
        } else {
            for (i in 0 until inSampleCount) {
                scratchIn[i] = inputBuffer.short / 32768f
            }
        }
        // Discard any partial trailing bytes safely
        val leftover = remaining - (frameCount * bytesPerInFrame)
        if (leftover > 0) inputBuffer.position(inputBuffer.position() + leftover)

        dsp.processBlock(
            input = scratchIn,
            frameCount = frameCount,
            inputChannels = inputChannels,
            outputStereo = scratchOut,
            profile = activeProfile
        )

        val outBytes = outSampleCount * bytesPerSample
        val out = replaceOutputBuffer(outBytes)
        if (inputIsFloat) {
            for (i in 0 until outSampleCount) {
                out.putFloat(scratchOut[i])
            }
        } else {
            for (i in 0 until outSampleCount) {
                val pcm = (scratchOut[i] * 32767f).toInt().coerceIn(-32768, 32767)
                out.putShort(pcm.toShort())
            }
        }
        out.flip()
    }

    override fun onReset() {
        dsp.reset()
        scratchIn = FloatArray(0)
        scratchOut = FloatArray(0)
    }
}

/**
 * Pure Kotlin DSP core (100% JVM unit-testable with zero Android dependencies).
 */
class SmartAudioDsp(private val sampleRate: Int) {

    private val lfeAlpha: Float = (1.0 - exp(-2.0 * PI * 120.0 / sampleRate.coerceAtLeast(8_000))).toFloat()
    private var lfeLpState = 0f

    private val eqSmart = PeakingBiquad(sampleRate, centerHz = 2_400.0, q = 1.0, gainDb = 2.0)
    private val eqNight = PeakingBiquad(sampleRate, centerHz = 2_400.0, q = 1.0, gainDb = 2.5)
    private var eqL1 = 0f
    private var eqL2 = 0f
    private var eqR1 = 0f
    private var eqR2 = 0f

    private val attackCoeff: Float = exp(-1.0 / (0.008 * sampleRate.coerceAtLeast(8_000))).toFloat()
    private val releaseCoeff: Float = exp(-1.0 / (0.180 * sampleRate.coerceAtLeast(8_000))).toFloat()
    private var env = 0f

    fun reset() {
        lfeLpState = 0f
        eqL1 = 0f; eqL2 = 0f
        eqR1 = 0f; eqR2 = 0f
        env = 0f
    }

    fun processBlock(
        input: FloatArray,
        frameCount: Int,
        inputChannels: Int,
        outputStereo: FloatArray,
        profile: SmartAudioProfile
    ) {
        val activeEq = if (profile == SmartAudioProfile.NIGHT_MODE) eqNight else eqSmart
        var inIdx = 0
        var outIdx = 0

        for (f in 0 until frameCount) {
            var l: Float
            var r: Float
            if (inputChannels == 6) {
                val fl = input[inIdx]
                val fr = input[inIdx + 1]
                val fc = input[inIdx + 2]
                val lfe = input[inIdx + 3]
                val bl = input[inIdx + 4]
                val br = input[inIdx + 5]
                inIdx += 6

                lfeLpState += lfeAlpha * (lfe - lfeLpState)
                if (profile == SmartAudioProfile.OFF) {
                    // Neutral ITU downmix when profile is OFF and sink needs stereo
                    l = fl * 0.707f + fc * 0.50f + bl * 0.50f
                    r = fr * 0.707f + fc * 0.50f + br * 0.50f
                    outputStereo[outIdx++] = l.coerceIn(-0.99f, 0.99f)
                    outputStereo[outIdx++] = r.coerceIn(-0.99f, 0.99f)
                    continue
                } else {
                    // Smart 2.1 dialogue-boosted downmix with low-passed sub fold-in
                    val sub = lfeLpState * 0.35f
                    val center = fc * 1.50f
                    l = fl * 0.90f + center + bl * 0.55f + sub
                    r = fr * 0.90f + center + br * 0.55f + sub
                }
            } else {
                val rawL = input[inIdx]
                val rawR = input[inIdx + 1]
                inIdx += 2
                if (profile == SmartAudioProfile.OFF) {
                    outputStereo[outIdx++] = rawL
                    outputStereo[outIdx++] = rawR
                    continue
                }
                // Stereo mid/side center-image vocal enhancement
                val mid = (rawL + rawR) * 0.5f
                val side = (rawL - rawR) * 0.5f
                val boostedMid = mid * 1.22f
                val tonedSide = side * 0.92f
                l = boostedMid + tonedSide
                r = boostedMid - tonedSide
            }

            // Vocal presence peaking EQ (2.4 kHz)
            val eqLOut = activeEq.b0 * l + eqL1
            eqL1 = activeEq.b1 * l - activeEq.a1 * eqLOut + eqL2
            eqL2 = activeEq.b2 * l - activeEq.a2 * eqLOut
            l = eqLOut

            val eqROut = activeEq.b0 * r + eqR1
            eqR1 = activeEq.b1 * r - activeEq.a1 * eqROut + eqR2
            eqR2 = activeEq.b2 * r - activeEq.a2 * eqROut
            r = eqROut

            // Night Mode DRC (4:1 above -18 dBFS + 4.5 dB makeup gain)
            if (profile == SmartAudioProfile.NIGHT_MODE) {
                val peak = maxOf(abs(l), abs(r))
                val coeff = if (peak > env) attackCoeff else releaseCoeff
                env = coeff * env + (1f - coeff) * peak
                val gain = if (env > DRC_THRESHOLD) {
                    val compressed = DRC_THRESHOLD + (env - DRC_THRESHOLD) / DRC_RATIO
                    (compressed / env).coerceIn(0.15f, 1.0f)
                } else {
                    1.0f
                } * NIGHT_MAKEUP_GAIN
                l *= gain
                r *= gain
            }

            outputStereo[outIdx++] = softLimit(l)
            outputStereo[outIdx++] = softLimit(r)
        }
    }

    private class PeakingBiquad(sampleRate: Int, centerHz: Double, q: Double, gainDb: Double) {
        val b0: Float
        val b1: Float
        val b2: Float
        val a1: Float
        val a2: Float

        init {
            val a = 10.0.pow(gainDb / 40.0)
            val omega = 2.0 * PI * centerHz / sampleRate.coerceAtLeast(8_000)
            val sn = sin(omega)
            val cs = cos(omega)
            val alpha = sn / (2.0 * q)

            val rawB0 = 1.0 + alpha * a
            val rawB1 = -2.0 * cs
            val rawB2 = 1.0 - alpha * a
            val rawA0 = 1.0 + alpha / a
            val rawA1 = -2.0 * cs
            val rawA2 = 1.0 - alpha / a

            b0 = (rawB0 / rawA0).toFloat()
            b1 = (rawB1 / rawA0).toFloat()
            b2 = (rawB2 / rawA0).toFloat()
            a1 = (rawA1 / rawA0).toFloat()
            a2 = (rawA2 / rawA0).toFloat()
        }
    }

    companion object {
        private const val DRC_THRESHOLD = 0.125f // ~ -18 dBFS
        private const val DRC_RATIO = 4.0f
        private const val NIGHT_MAKEUP_GAIN = 1.68f // ~ +4.5 dB
        private const val LIMIT_KNEE = 0.88f

        fun softLimit(sample: Float): Float {
            if (!sample.isFinite()) return 0f
            val absVal = abs(sample)
            if (absVal <= LIMIT_KNEE) return sample
            val sign = if (sample >= 0f) 1f else -1f
            val excess = absVal - LIMIT_KNEE
            val shaped = LIMIT_KNEE + (excess / (1f + excess)) * (0.99f - LIMIT_KNEE)
            return (sign * shaped).coerceIn(-0.99f, 0.99f)
        }
    }
}
