package com.xtreamtv.launcher.data.captions

import java.util.Locale

object PcmResampler {

    const val TARGET_SAMPLE_RATE = 16_000

    /**
     * Converts interleaved signed 16-bit little-endian PCM bytes into normalized mono float
     * samples (-1f..1f) resampled to [TARGET_SAMPLE_RATE] (16 kHz) via linear interpolation.
     */
    fun pcm16ToMono16k(
        pcmBytes: ByteArray,
        length: Int,
        inputSampleRate: Int,
        channelCount: Int
    ): FloatArray {
        val safeChannels = channelCount.coerceAtLeast(1)
        val safeRate = inputSampleRate.coerceAtLeast(1)
        val bytesPerFrame = safeChannels * 2
        val safeLength = length.coerceIn(0, pcmBytes.size)
        val frameCount = safeLength / bytesPerFrame
        if (frameCount <= 0) return FloatArray(0)

        val mono = FloatArray(frameCount)
        var offset = 0
        for (i in 0 until frameCount) {
            if (safeChannels == 6) {
                // ITU-R 5.1 speech-preserving downmix (FL, FR, FC, LFE, BL, BR); skip LFE.
                val fl = readPcm16Sample(pcmBytes, offset)
                val fr = readPcm16Sample(pcmBytes, offset + 2)
                val fc = readPcm16Sample(pcmBytes, offset + 4)
                val bl = readPcm16Sample(pcmBytes, offset + 8)
                val br = readPcm16Sample(pcmBytes, offset + 10)
                offset += 12
                mono[i] = ((fl + fr + 1.414f * fc + 0.5f * bl + 0.5f * br) / 4.414f).coerceIn(-1f, 1f)
            } else {
                var sum = 0f
                for (ch in 0 until safeChannels) {
                    sum += readPcm16Sample(pcmBytes, offset)
                    offset += 2
                }
                mono[i] = (sum / safeChannels).coerceIn(-1f, 1f)
            }
        }

        return resampleMonoTo16k(mono, frameCount, safeRate)
    }

    private fun readPcm16Sample(pcmBytes: ByteArray, offset: Int): Float {
        val lo = pcmBytes[offset].toInt() and 0xFF
        val hi = pcmBytes[offset + 1].toInt()
        val sample = ((hi shl 8) or lo).toShort()
        return sample / 32768f
    }

    /**
     * Converts interleaved 32-bit IEEE float little-endian PCM bytes into normalized mono float
     * samples (-1f..1f) resampled to [TARGET_SAMPLE_RATE] (16 kHz) via linear interpolation.
     */
    fun pcmFloatToMono16k(
        pcmBytes: ByteArray,
        length: Int,
        inputSampleRate: Int,
        channelCount: Int
    ): FloatArray {
        val safeChannels = channelCount.coerceAtLeast(1)
        val safeRate = inputSampleRate.coerceAtLeast(1)
        val bytesPerFrame = safeChannels * 4
        val safeLength = length.coerceIn(0, pcmBytes.size)
        val frameCount = safeLength / bytesPerFrame
        if (frameCount <= 0) return FloatArray(0)

        val mono = FloatArray(frameCount)
        var offset = 0
        for (i in 0 until frameCount) {
            if (safeChannels == 6) {
                // ITU-R 5.1 speech-preserving downmix (FL, FR, FC, LFE, BL, BR); skip LFE.
                val fl = readPcmFloatSample(pcmBytes, offset)
                val fr = readPcmFloatSample(pcmBytes, offset + 4)
                val fc = readPcmFloatSample(pcmBytes, offset + 8)
                val bl = readPcmFloatSample(pcmBytes, offset + 16)
                val br = readPcmFloatSample(pcmBytes, offset + 20)
                offset += 24
                mono[i] = ((fl + fr + 1.414f * fc + 0.5f * bl + 0.5f * br) / 4.414f).coerceIn(-1f, 1f)
            } else {
                var sum = 0f
                for (ch in 0 until safeChannels) {
                    sum += readPcmFloatSample(pcmBytes, offset)
                    offset += 4
                }
                mono[i] = (sum / safeChannels).coerceIn(-1f, 1f)
            }
        }

        return resampleMonoTo16k(mono, frameCount, safeRate)
    }

    private fun readPcmFloatSample(pcmBytes: ByteArray, offset: Int): Float {
        val bits = (pcmBytes[offset].toInt() and 0xFF) or
            ((pcmBytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((pcmBytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((pcmBytes[offset + 3].toInt() and 0xFF) shl 24)
        val sample = Float.fromBits(bits)
        return if (sample.isFinite()) sample else 0f
    }

    private fun resampleMonoTo16k(mono: FloatArray, frameCount: Int, safeRate: Int): FloatArray {
        if (safeRate == TARGET_SAMPLE_RATE) return mono

        val outCount = ((frameCount.toLong() * TARGET_SAMPLE_RATE) / safeRate).toInt().coerceAtLeast(0)
        if (outCount <= 0) return FloatArray(0)
        val out = FloatArray(outCount)
        val ratio = safeRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
        for (i in 0 until outCount) {
            val srcPos = i * ratio
            val idx = srcPos.toInt()
            val nextIdx = (idx + 1).coerceAtMost(frameCount - 1)
            val frac = (srcPos - idx).toFloat()
            out[i] = mono[idx] + (mono[nextIdx] - mono[idx]) * frac
        }
        return out
    }

    /** Reusable scratch buffers for zero-allocation resampling on the XtreamAiCC background thread. */
    class Scratch {
        var mono = FloatArray(0)
        var out = FloatArray(0)
    }

    fun pcm16ToMono16kInto(
        pcmBytes: ByteArray,
        length: Int,
        inputSampleRate: Int,
        channelCount: Int,
        scratch: Scratch
    ): Int {
        val safeChannels = channelCount.coerceAtLeast(1)
        val safeRate = inputSampleRate.coerceAtLeast(1)
        val bytesPerFrame = safeChannels * 2
        val safeLength = length.coerceIn(0, pcmBytes.size)
        val frameCount = safeLength / bytesPerFrame
        if (frameCount <= 0) return 0

        if (scratch.mono.size < frameCount) scratch.mono = FloatArray(frameCount)
        val mono = scratch.mono
        var offset = 0
        for (i in 0 until frameCount) {
            if (safeChannels == 6) {
                val fl = readPcm16Sample(pcmBytes, offset)
                val fr = readPcm16Sample(pcmBytes, offset + 2)
                val fc = readPcm16Sample(pcmBytes, offset + 4)
                val bl = readPcm16Sample(pcmBytes, offset + 8)
                val br = readPcm16Sample(pcmBytes, offset + 10)
                offset += 12
                mono[i] = ((fl + fr + 1.414f * fc + 0.5f * bl + 0.5f * br) / 4.414f).coerceIn(-1f, 1f)
            } else {
                var sum = 0f
                for (ch in 0 until safeChannels) {
                    sum += readPcm16Sample(pcmBytes, offset)
                    offset += 2
                }
                mono[i] = (sum / safeChannels).coerceIn(-1f, 1f)
            }
        }
        return resampleInto(mono, frameCount, safeRate, scratch)
    }

    fun pcmFloatToMono16kInto(
        pcmBytes: ByteArray,
        length: Int,
        inputSampleRate: Int,
        channelCount: Int,
        scratch: Scratch
    ): Int {
        val safeChannels = channelCount.coerceAtLeast(1)
        val safeRate = inputSampleRate.coerceAtLeast(1)
        val bytesPerFrame = safeChannels * 4
        val safeLength = length.coerceIn(0, pcmBytes.size)
        val frameCount = safeLength / bytesPerFrame
        if (frameCount <= 0) return 0

        if (scratch.mono.size < frameCount) scratch.mono = FloatArray(frameCount)
        val mono = scratch.mono
        var offset = 0
        for (i in 0 until frameCount) {
            if (safeChannels == 6) {
                val fl = readPcmFloatSample(pcmBytes, offset)
                val fr = readPcmFloatSample(pcmBytes, offset + 4)
                val fc = readPcmFloatSample(pcmBytes, offset + 8)
                val bl = readPcmFloatSample(pcmBytes, offset + 16)
                val br = readPcmFloatSample(pcmBytes, offset + 20)
                offset += 24
                mono[i] = ((fl + fr + 1.414f * fc + 0.5f * bl + 0.5f * br) / 4.414f).coerceIn(-1f, 1f)
            } else {
                var sum = 0f
                for (ch in 0 until safeChannels) {
                    sum += readPcmFloatSample(pcmBytes, offset)
                    offset += 4
                }
                mono[i] = (sum / safeChannels).coerceIn(-1f, 1f)
            }
        }
        return resampleInto(mono, frameCount, safeRate, scratch)
    }

    private fun resampleInto(mono: FloatArray, frameCount: Int, safeRate: Int, scratch: Scratch): Int {
        if (safeRate == TARGET_SAMPLE_RATE) {
            if (scratch.out.size < frameCount) scratch.out = FloatArray(frameCount)
            System.arraycopy(mono, 0, scratch.out, 0, frameCount)
            return frameCount
        }
        val outCount = ((frameCount.toLong() * TARGET_SAMPLE_RATE) / safeRate).toInt().coerceAtLeast(0)
        if (outCount <= 0) return 0
        if (scratch.out.size < outCount) scratch.out = FloatArray(outCount)
        val out = scratch.out
        val ratio = safeRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
        for (i in 0 until outCount) {
            val srcPos = i * ratio
            val idx = srcPos.toInt()
            val nextIdx = (idx + 1).coerceAtMost(frameCount - 1)
            val frac = (srcPos - idx).toFloat()
            out[i] = mono[idx] + (mono[nextIdx] - mono[idx]) * frac
        }
        return outCount
    }
}

class RollingCaptionFormatter(
    private val maxCharsPerLine: Int = 48,
    private val maxLines: Int = 2,
    private val maxHistoryWords: Int = 32
) {
    private val committedWords = mutableListOf<String>()
    private var currentPartialWords: List<String> = emptyList()

    fun updatePartial(rawText: String) {
        currentPartialWords = tokenize(rawText)
    }

    fun commitEndpoint(rawText: String) {
        val words = tokenize(rawText)
        if (words.isNotEmpty()) {
            committedWords.addAll(words)
            if (committedWords.size > maxHistoryWords) {
                val dropCount = committedWords.size - maxHistoryWords
                repeat(dropCount) { committedWords.removeAt(0) }
            }
        }
        currentPartialWords = emptyList()
    }

    fun clear() {
        committedWords.clear()
        currentPartialWords = emptyList()
    }

    fun currentDisplayLines(): List<String> {
        val combined = buildList {
            addAll(committedWords)
            addAll(currentPartialWords)
        }
        if (combined.isEmpty()) return emptyList()

        val wrapped = mutableListOf<String>()
        var line = StringBuilder()

        for (rawWord in combined) {
            val word = rawWord
            if (line.isEmpty()) {
                line.append(word)
            } else if (line.length + 1 + word.length <= maxCharsPerLine) {
                line.append(' ').append(word)
            } else {
                wrapped.add(line.toString())
                line = StringBuilder(word)
            }
        }
        if (line.isNotEmpty()) wrapped.add(line.toString())

        val tail = if (wrapped.size > maxLines) wrapped.takeLast(maxLines) else wrapped
        return tail.mapIndexed { idx, text ->
            if (idx == 0 && text.isNotEmpty()) {
                text.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
                }
            } else {
                text
            }
        }
    }

    private fun tokenize(raw: String): List<String> {
        val cleaned = raw.trim().replace(whitespaceRegex, " ")
        if (cleaned.isBlank()) return emptyList()
        // Zipformer-20M outputs ALL-CAPS tokens; normalize long all-caps segments while preserving
        // short capitalized tokens like "I", "CNN", or "TV" from mixed-case models like Kroko.
        val normalized = if (cleaned == cleaned.uppercase(Locale.getDefault()) && cleaned.count { it.isLetter() } >= 4) {
            cleaned.lowercase(Locale.getDefault())
        } else {
            cleaned
        }
        return normalized.split(' ').filter { it.isNotBlank() }
    }

    companion object {
        private val whitespaceRegex = Regex("""\s+""")
    }
}
