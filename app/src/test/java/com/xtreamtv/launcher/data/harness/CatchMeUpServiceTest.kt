package com.xtreamtv.launcher.data.harness

import com.xtreamtv.launcher.data.assistant.OpenAiAssistantClient
import com.xtreamtv.launcher.data.model.LauncherSettings
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatchMeUpServiceTest {

    @Test
    fun filtersAdCopyDeduplicatesAndTruncatesAtWordBoundary() {
        val raw = "USC drives into the red zone. Ask your doctor if this prescription is right for you! " +
            "Score the seven dollar big deal meal today. USC drives into the red zone. " +
            "Chambliss completes a pass to the sideline."
        val filtered = CatchMeUpService.filterBroadcastCaptions(raw, maxChars = 360)
        assertTrue(filtered.contains("USC drives into the red zone."))
        assertTrue(filtered.contains("Chambliss completes a pass"))
        assertFalse(filtered.lowercase().contains("doctor"))
        assertFalse(filtered.lowercase().contains("big deal meal"))
        // Deduplicated
        assertEquals(filtered.indexOf("USC drives"), filtered.lastIndexOf("USC drives"))

        val truncated = CatchMeUpService.truncateAtWord(
            "(11:34) No Huddle-Shotgun #6 T.Chambliss pass complete short right to #1 D.Alexander for 12 yards",
            88
        )
        assertFalse("Should not cut mid-word (#1 D.Alexa)", truncated.contains("D.Alexa…"))
        assertTrue(truncated.endsWith("…"))
    }

    @Test
    fun stripsThinkBlocksAndSetsMaxTokensAndCleansLeaderUnits() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """{"choices":[{"message":{"role":"assistant","content":"<think>internal reasoning</think>**USC leads 17-14** early in the 3rd quarter. Ole Miss is driving near the red zone."}}]}"""
                    )
            )
            val svc = CatchMeUpService(OpenAiAssistantClient())
            val summary = GameStatsSummary(
                eventId = "cfb1",
                league = "NCAAF",
                statusDetail = "11:06 - 3rd",
                state = "in",
                awayTeam = "USC",
                awayAbbrev = "USC",
                awayScore = "17",
                homeTeam = "Ole Miss",
                homeAbbrev = "MISS",
                homeScore = "14",
                leaders = listOf(SportsStatLeader("MISS", "Passing Yards", "T. Chambliss", "145 YDS"))
            )
            val res = svc.buildGameRecap(
                summary = summary,
                recentCaptions = "Ask your doctor about side effects. Chambliss converts a big third down.",
                settings = LauncherSettings(
                    assistantBaseUrl = server.url("/v1").toString().trimEnd('/'),
                    assistantApiKey = "sk-test",
                    assistantChatModel = "deepseek-flash:coral"
                )
            )
            val reqBody = server.takeRequest().body.readUtf8()
            assertTrue("Expected max_tokens cap in request", reqBody.contains("\"max_tokens\":140"))
            assertFalse("Ad copy must be filtered out of prompt", reqBody.lowercase().contains("doctor"))
            assertFalse("Think block must be stripped", res.summary.contains("internal reasoning"))
            assertFalse("Markdown bold must be stripped", res.summary.contains("**"))
            assertTrue(res.bullets.any { it.contains("145 YDS Passing") && !it.contains("YDS Passing Yards") })
        } finally {
            server.shutdown()
        }
    }
}
