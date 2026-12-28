package com.xtreamtv.launcher.data.captions

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer

/**
 * Zero-overhead passthrough Media3 [androidx.media3.common.audio.AudioProcessor] that taps
 * raw 16-bit integer or 32-bit float PCM audio for on-device AI captions only when [tapEnabled] is true.
 */
@OptIn(UnstableApi::class)
class CaptionAudioTapProcessor(
    private val onPcmChunk: (pcmBytes: ByteArray, length: Int, sampleRate: Int, channelCount: Int, isFloat: Boolean) -> Unit
) : BaseAudioProcessor() {

    @Volatile
    var tapEnabled: Boolean = false

    private var reusableBuffer = ByteArray(0)
    private var isFloatEncoding = false

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        return when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> {
                isFloatEncoding = false
                Log.i(TAG, "Audio tap configured: PCM_16BIT ${inputAudioFormat.sampleRate}Hz ${inputAudioFormat.channelCount}ch")
                inputAudioFormat
            }
            C.ENCODING_PCM_FLOAT -> {
                isFloatEncoding = true
                Log.i(TAG, "Audio tap configured: PCM_FLOAT ${inputAudioFormat.sampleRate}Hz ${inputAudioFormat.channelCount}ch")
                inputAudioFormat
            }
            else -> {
                Log.i(TAG, "Audio tap skipped unsupported encoding=${inputAudioFormat.encoding}")
                AudioFormat.NOT_SET
            }
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val origPosition = inputBuffer.position()
        if (tapEnabled) {
            if (reusableBuffer.size < remaining) {
                reusableBuffer = ByteArray(remaining)
            }
            inputBuffer.get(reusableBuffer, 0, remaining)
            inputBuffer.position(origPosition)
            onPcmChunk(
                reusableBuffer.copyOf(remaining),
                remaining,
                inputAudioFormat.sampleRate,
                inputAudioFormat.channelCount,
                isFloatEncoding
            )
        }

        val out = replaceOutputBuffer(remaining)
        out.put(inputBuffer)
        out.flip()
    }

    override fun onReset() {
        reusableBuffer = ByteArray(0)
    }

    companion object {
        private const val TAG = "XtreamAiCC"
    }
}
