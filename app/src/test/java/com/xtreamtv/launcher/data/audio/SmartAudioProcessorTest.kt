package com.xtreamtv.launcher.data.audio

import com.xtreamtv.launcher.data.model.SmartAudioProfile
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SmartAudioProcessorTest {

    @Test
    fun `5_1 Smart 2_1 downmix boosts center dialogue over neutral downmix`() {
        val frames = 256
        val input = FloatArray(frames * 6)
        for (i in 0 until frames) {
            input[i * 6 + 2] = 0.25f // Center channel (FC) dialogue signal
        }

        val offDsp = SmartAudioDsp(48_000)
        val outOff = FloatArray(frames * 2)
        offDsp.processBlock(input, frames, 6, outOff, SmartAudioProfile.OFF)

        val smartDsp = SmartAudioDsp(48_000)
        val outSmart = FloatArray(frames * 2)
        smartDsp.processBlock(input, frames, 6, outSmart, SmartAudioProfile.SMART_TV_2_1)

        val avgOff = outOff.takeLast(128).map { abs(it) }.average()
        val avgSmart = outSmart.takeLast(128).map { abs(it) }.average()
        assertTrue("Expected Smart 2.1 dialogue ($avgSmart) > neutral downmix ($avgOff)", avgSmart > avgOff * 2.0)
        assertTrue("Output must never clip", outSmart.all { abs(it) <= 1.0f })
    }

    @Test
    fun `stereo Smart 2_1 boosts center mid image without clipping`() {
        val frames = 256
        val input = FloatArray(frames * 2)
        for (i in 0 until frames) {
            // Identical L/R -> pure center dialogue
            input[i * 2] = 0.20f
            input[i * 2 + 1] = 0.20f
        }
        val dsp = SmartAudioDsp(48_000)
        val out = FloatArray(frames * 2)
        dsp.processBlock(input, frames, 2, out, SmartAudioProfile.SMART_TV_2_1)

        val avg = out.takeLast(128).map { abs(it) }.average()
        assertTrue("Expected center boost ($avg) > 0.22", avg > 0.22)
        assertTrue(out.all { abs(it) <= 1.0f })
    }

    @Test
    fun `Night Mode DRC compresses loud peaks while boosting quiet dialogue and never clips`() {
        val frames = 2_000
        val quietIn = FloatArray(frames * 2) { 0.05f }
        val loudIn = FloatArray(frames * 2) { 0.90f }

        val quietDsp = SmartAudioDsp(48_000)
        val quietOut = FloatArray(frames * 2)
        quietDsp.processBlock(quietIn, frames, 2, quietOut, SmartAudioProfile.NIGHT_MODE)

        val loudDsp = SmartAudioDsp(48_000)
        val loudOut = FloatArray(frames * 2)
        loudDsp.processBlock(loudIn, frames, 2, loudOut, SmartAudioProfile.NIGHT_MODE)

        val quietGain = quietOut.takeLast(200).map { abs(it) }.average() / 0.05
        val loudGain = loudOut.takeLast(200).map { abs(it) }.average() / 0.90
        assertTrue("Quiet gain ($quietGain) should exceed loud gain ($loudGain)", quietGain > loudGain * 1.4)
        assertTrue("Night Mode must never clip", loudOut.all { abs(it) <= 1.0f })
    }
}
