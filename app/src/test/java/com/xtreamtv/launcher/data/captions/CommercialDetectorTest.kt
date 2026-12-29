package com.xtreamtv.launcher.data.captions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CommercialDetectorTest {

    @Before
    fun setUp() {
        CommercialTimelineCache.clearAll()
    }

    @Test
    fun `break entry triggers commercial and return phrase exits and caches span`() {
        val key = "catchup_101_1"
        val detector = CommercialDetector(
            mediaKey = key,
            isSeekable = true,
            showKeywords = CommercialDetector.extractKeywords("ESPN HD", "SportsCenter Celtics")
        )

        detector.onCaptionText("We'll be right back after this break.", positionMs = 60_000L, wallNowMs = 1_000L)
        assertTrue(detector.state.value.inCommercial)
        assertEquals(60_000L, detector.state.value.activeSpanStartMs)

        // Too soon to exit (< 12s)
        detector.onCaptionText("Welcome back to SportsCenter.", positionMs = 68_000L, wallNowMs = 9_000L)
        assertTrue(detector.state.value.inCommercial)

        // After 12s+, return phrase exits and persists span
        detector.onCaptionText("Welcome back to SportsCenter.", positionMs = 180_000L, wallNowMs = 121_000L)
        assertFalse(detector.state.value.inCommercial)
        val spans = CommercialTimelineCache.spansFor(key)
        assertEquals(1, spans.size)
        assertEquals(60_000L, spans[0].startMs)
        assertEquals(180_000L, spans[0].endMs)
        assertEquals(180_000L, CommercialTimelineCache.nextSkipTargetMs(key, 90_000L))
    }

    @Test
    fun `single weak ad phrase does not trigger but two phrases or phrase plus silence dip do`() {
        val key = "movie_42"
        val detector = CommercialDetector(mediaKey = key, isSeekable = true)

        detector.onCaptionText("Just a free trial mention.", positionMs = 10_000L, wallNowMs = 1_000L)
        assertFalse(detector.state.value.inCommercial)

        // Second ad phrase within seconds crosses threshold
        detector.onCaptionText("Terms apply call 1-800 now.", positionMs = 18_000L, wallNowMs = 9_000L)
        assertTrue(detector.state.value.inCommercial)

        // Silence dip + single ad phrase triggers on fresh detector
        val detector2 = CommercialDetector(mediaKey = "movie_43", isSeekable = true)
        detector2.onCaptionText("Ask your doctor if this works.", positionMs = 20_000L, wallNowMs = 20_000L)
        assertFalse(detector2.state.value.inCommercial)
        detector2.onAudioFrameRms(rms = 0.002f, frameDurationMs = 32L, positionMs = 21_000L, wallNowMs = 21_000L)
        detector2.onAudioFrameRms(rms = 0.05f, frameDurationMs = 32L, positionMs = 21_600L, wallNowMs = 21_600L)
        assertTrue(detector2.state.value.inCommercial)
    }

    @Test
    fun `consecutive show keyword utterances exit commercial after quiet window`() {
        val key = "catchup_202_2"
        val detector = CommercialDetector(
            mediaKey = key,
            isSeekable = true,
            showKeywords = setOf("lakers", "celtics", "tatum")
        )
        detector.onCaptionText("We'll be right back.", positionMs = 100_000L, wallNowMs = 1_000L)
        assertTrue(detector.state.value.inCommercial)

        // Quiet period + show keyword speech exits cleanly without needing "welcome back"
        detector.onCaptionText("Tatum drives past two defenders for the layup.", positionMs = 220_000L, wallNowMs = 25_000L)
        assertFalse(detector.state.value.inCommercial)
        assertEquals(1, CommercialTimelineCache.spansFor(key).size)
    }

    @Test
    fun `5 minute safety timeout exits commercial automatically`() {
        val key = "live_99"
        val detector = CommercialDetector(mediaKey = key, isSeekable = false)

        detector.onCaptionText("Commercial break starting now.", positionMs = -1L, wallNowMs = 10_000L)
        assertTrue(detector.state.value.inCommercial)

        detector.onAudioFrameRms(rms = 0.04f, frameDurationMs = 32L, positionMs = -1L, wallNowMs = 311_000L)
        assertFalse(detector.state.value.inCommercial)
    }

    @Test
    fun `SCTE35 cue out records exact span and cue in exits`() {
        val key = "catchup_303_9"
        val detector = CommercialDetector(mediaKey = key, isSeekable = true)

        detector.onScte35CueOut(positionMs = 300_000L, durationMs = 90_000L, wallNowMs = 5_000L)
        assertTrue(detector.state.value.inCommercial)
        assertEquals(CommercialSource.SCTE35_HLS, detector.state.value.source)
        assertEquals(390_000L, CommercialTimelineCache.nextSkipTargetMs(key, 320_000L))

        detector.onScte35CueIn(positionMs = 390_000L)
        assertFalse(detector.state.value.inCommercial)
    }

    @Test
    fun `cache merges adjacent spans and onSeek re-enters known span`() {
        val key = "episode_77"
        CommercialTimelineCache.recordSpan(key, CommercialSpan(100_000L, 130_000L, CommercialSource.AI_CC_AUDIO))
        CommercialTimelineCache.recordSpan(key, CommercialSpan(138_000L, 190_000L, CommercialSource.AI_CC_AUDIO))

        val spans = CommercialTimelineCache.spansFor(key)
        assertEquals(1, spans.size)
        assertEquals(100_000L, spans[0].startMs)
        assertEquals(190_000L, spans[0].endMs)

        val detector = CommercialDetector(mediaKey = key, isSeekable = true)
        detector.onSeek(150_000L)
        assertTrue(detector.state.value.inCommercial)
        assertNotNull(CommercialTimelineCache.spanContaining(key, 150_000L))

        detector.onSeek(250_000L)
        assertFalse(detector.state.value.inCommercial)
        assertNull(CommercialTimelineCache.spanContaining(key, 250_000L))
    }

    @Test
    fun `single 1-800 mention does not double count into commercial`() {
        val detector = CommercialDetector(mediaKey = "live_dedup", isSeekable = false)
        detector.onCaptionText("Call 1-800-555-1234 for more info.", positionMs = -1L, wallNowMs = 1_000L)
        assertFalse("Single 1-800 mention must not double-count", detector.state.value.inCommercial)
    }
}
