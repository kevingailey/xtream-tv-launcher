package com.xtreamtv.launcher.data.captions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MultimodalBroadcastClassifierTest {

    @Test
    fun loadsExportedBinaryAndMatchesStage7Hashing() {
        assertTrue(MultimodalBroadcastClassifier.isAvailable())
        assertEquals(5656, MultimodalBroadcastClassifier.fnv1a1Based("touchdown"))
    }

    @Test
    fun classifiesAllFourBroadcastClassesFastAndNormalized() {
        val samples = listOf(
            "lining up in shotgun formation on second down" to BroadcastMlClass.PROGRAM,
            "ask your doctor if this prescription is right for you" to BroadcastMlClass.COMMERCIAL,
            "we will be right back after these brief messages" to BroadcastMlClass.STUDIO_BANTER,
            "touchdown unbelievable catch in the end zone" to BroadcastMlClass.BIG_PLAY_HIGHLIGHT
        )
        val t0 = System.nanoTime()
        for ((text, expected) in samples) {
            val pred = MultimodalBroadcastClassifier.classify(text)
            assertNotNull(pred)
            pred!!
            val sum = pred.probs.sum()
            assertTrue("Probabilities must sum to 1 (got $sum)", abs(sum - 1f) < 1e-3f)
            assertEquals("Misclassified: $text", expected, pred.topClass)
        }
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0
        assertTrue("Expected < 20ms for 4 inferences (got ${elapsedMs}ms)", elapsedMs < 20.0)
    }

    @Test
    fun commercialDetectorAndHighlightDetectorUseMlSignalConservatively() {
        val hl = HighlightDetector.detectFromCaption(
            text = "steps back fires for three at the buzzer",
            wasInCommercial = false,
            nowInCommercial = false,
            silenceGapMs = 0L
        )
        assertNotNull(hl)
        assertEquals(HighlightKind.SPORTS_PLAY, hl?.first)

        val noHl = HighlightDetector.detectFromCaption(
            text = "lining up in shotgun formation on second down",
            wasInCommercial = false,
            nowInCommercial = false,
            silenceGapMs = 0L
        )
        assertNull(noHl)
    }
}
