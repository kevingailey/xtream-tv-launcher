package com.xtreamtv.launcher.data.captions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CaptionTimelineCacheTest {

    @Before
    fun setup() {
        CaptionTimelineCache.clearAll()
    }

    @Test
    fun `recordSpeechCue and linesAt replay captions at exact media timestamps`() {
        val key = "movie_42"
        CaptionTimelineCache.recordSpeechCue(key, startMs = 10_000L, endMs = 13_000L, text = "Hello world from the past")
        CaptionTimelineCache.recordSpeechCue(key, startMs = 15_000L, endMs = 18_000L, text = "We just rewound cleanly")

        assertEquals(emptyList<String>(), CaptionTimelineCache.linesAt(key, 5_000L))
        assertEquals(listOf("Hello world from the past"), CaptionTimelineCache.linesAt(key, 11_500L))
        assertEquals(emptyList<String>(), CaptionTimelineCache.linesAt(key, 14_000L))
        assertEquals(listOf("We just rewound cleanly"), CaptionTimelineCache.linesAt(key, 16_000L))
        assertEquals(emptyList<String>(), CaptionTimelineCache.linesAt(key, 20_000L))
    }

    @Test
    fun `deduplicates overlapping identical cues and wraps long lines`() {
        val key = "ep_9"
        CaptionTimelineCache.recordSpeechCue(key, 1_000L, 2_500L, "Same sentence")
        CaptionTimelineCache.recordSpeechCue(key, 1_800L, 3_000L, "same sentence")
        assertEquals(1, CaptionTimelineCache.cueCount(key))

        val longText = "This is a deliberately long subtitle sentence that should wrap neatly across two readable television lines"
        CaptionTimelineCache.recordSpeechCue(key, 5_000L, 8_000L, longText)
        val wrapped = CaptionTimelineCache.linesAt(key, 6_000L, maxCharsPerLine = 48, maxLines = 2)
        assertEquals(2, wrapped.size)
        assertTrue(wrapped.all { it.length <= 48 })
    }

    @Test
    fun `covered span merging and frontier handoff work correctly`() {
        val key = "catchup_10_55"
        CaptionTimelineCache.markTranscribedSpan(key, 10_000L, 20_000L)
        CaptionTimelineCache.markTranscribedSpan(key, 21_500L, 35_000L) // within 2s merge gap

        assertFalse(CaptionTimelineCache.isPositionCached(key, 9_500L))
        assertTrue(CaptionTimelineCache.isPositionCached(key, 15_000L))
        assertTrue(CaptionTimelineCache.isPositionCached(key, 20_500L))
        assertTrue(CaptionTimelineCache.isPositionCached(key, 34_400L))
        // Within 500ms frontier margin -> resume live ASR seamlessly
        assertFalse(CaptionTimelineCache.isPositionCached(key, 34_700L))
        assertFalse(CaptionTimelineCache.isPositionCached(key, 36_000L))
    }

    @Test
    fun `LRU eviction caps cached streams at MAX_STREAMS`() {
        for (i in 1..(CaptionTimelineCache.MAX_STREAMS + 2)) {
            CaptionTimelineCache.recordSpeechCue("movie_$i", 1_000L, 3_000L, "Line $i")
        }
        assertEquals(0, CaptionTimelineCache.cueCount("movie_1"))
        assertEquals(0, CaptionTimelineCache.cueCount("movie_2"))
        assertEquals(1, CaptionTimelineCache.cueCount("movie_8"))
    }
}
