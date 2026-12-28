package com.xtreamtv.launcher.data.captions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class CaptionAudioPipelineTest {

    @Test
    fun `pcm16ToMono16k handles empty input and downsamples 48kHz stereo accurately`() {
        val empty = PcmResampler.pcm16ToMono16k(ByteArray(0), 0, 48_000, 2)
        assertEquals(0, empty.size)

        // 480 frames @ 48kHz = 10ms -> 160 frames @ 16kHz
        val frames = 480
        val buf = ByteBuffer.allocate(frames * 2 * 2).order(ByteOrder.LITTLE_ENDIAN)
        repeat(frames) {
            buf.putShort(16384) // L = +0.5
            buf.putShort(16384) // R = +0.5
        }
        val out = PcmResampler.pcm16ToMono16k(buf.array(), buf.capacity(), 48_000, 2)
        assertEquals(160, out.size)
        assertEquals(0.5f, out[80], 0.01f)
    }

    @Test
    fun `pcm16ToMono16k resamples 44100Hz mono to 16kHz`() {
        val frames = 441 // 10ms @ 44.1kHz -> ~160 samples @ 16kHz
        val buf = ByteBuffer.allocate(frames * 2).order(ByteOrder.LITTLE_ENDIAN)
        repeat(frames) { buf.putShort(-8192) } // -0.25
        val out = PcmResampler.pcm16ToMono16k(buf.array(), buf.capacity(), 44_100, 1)
        assertEquals(160, out.size)
        assertEquals(-0.25f, out[50], 0.01f)
    }

    @Test
    fun `pcmFloatToMono16k downmixes 6ch 48kHz float PCM to 16kHz mono`() {
        val frames = 480
        val channels = 6
        val buf = ByteBuffer.allocate(frames * channels * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(frames) {
            repeat(channels) { buf.putFloat(0.4f) }
        }
        val out = PcmResampler.pcmFloatToMono16k(buf.array(), buf.capacity(), 48_000, channels)
        assertEquals(160, out.size)
        assertEquals(0.4f, out[80], 0.01f)
    }

    @Test
    fun `pcm16ToMono16k preserves 5_1 center dialogue and ignores LFE`() {
        val frames = 480
        val channels = 6 // FL, FR, FC, LFE, BL, BR
        val buf = ByteBuffer.allocate(frames * channels * 2).order(ByteOrder.LITTLE_ENDIAN)
        repeat(frames) {
            buf.putShort(0)      // FL
            buf.putShort(0)      // FR
            buf.putShort(16384)  // FC = +0.5 dialogue
            buf.putShort(32767)  // LFE = +1.0 (must be ignored)
            buf.putShort(0)      // BL
            buf.putShort(0)      // BR
        }
        val out = PcmResampler.pcm16ToMono16k(buf.array(), buf.capacity(), 48_000, channels)
        assertEquals(160, out.size)
        // Weighted center-only result: (1.414 * 0.5) / 4.414 = 0.1602 (vs 0.0833 naive /6 average)
        assertEquals((1.414f * 0.5f) / 4.414f, out[80], 0.01f)
    }

    @Test
    fun `RollingCaptionFormatter normalizes casing wraps to two lines and clears`() {
        val formatter = RollingCaptionFormatter(maxCharsPerLine = 24, maxLines = 2)
        formatter.updatePartial("HELLO WORLD FROM LIVE TV")
        val partialLines = formatter.currentDisplayLines()
        assertEquals(1, partialLines.size)
        assertEquals("Hello world from live tv", partialLines[0])

        formatter.commitEndpoint("HELLO WORLD FROM LIVE TV")
        formatter.updatePartial("AND NOW HERE IS BREAKING NEWS ABOUT THE WEATHER")
        val wrapped = formatter.currentDisplayLines()
        assertEquals(2, wrapped.size)
        assertTrue(wrapped.all { it.length <= 24 })
        assertTrue(wrapped.last().contains("weather"))

        formatter.clear()
        assertTrue(formatter.currentDisplayLines().isEmpty())
    }
}
