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

    @Test
    fun supportsPreferLocalOnlyPreGenAndForceCloudRefresh() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val svc = CatchMeUpService(OpenAiAssistantClient())
            val settings = LauncherSettings(
                assistantBaseUrl = server.url("/v1").toString().trimEnd('/'),
                assistantApiKey = "sk-test",
                assistantChatModel = "deepseek-flash:coral"
            )
            val summary = GameStatsSummary(
                eventId = "g1",
                league = "NFL",
                statusDetail = "Q4 2:14",
                state = "in",
                awayTeam = "Broncos",
                awayAbbrev = "DEN",
                awayScore = "24",
                homeTeam = "Chiefs",
                homeAbbrev = "KC",
                homeScore = "21"
            )
            var localCalls = 0
            val localRunner: suspend (kotlinx.serialization.json.JsonArray) -> Result<com.xtreamtv.launcher.data.assistant.ChatCompletionChoice> = {
                localCalls++
                Result.success(
                    com.xtreamtv.launcher.data.assistant.ChatCompletionChoice(
                        content = "Broncos lead Chiefs 24 to 21 late in the fourth.",
                        rawMessage = kotlinx.serialization.json.buildJsonObject {}
                    )
                )
            }

            // 1. preferLocalOnly uses local LLM with 0 cloud calls
            val localRes = svc.buildGameRecap(summary, "Broncos drive.", settings, preferLocalOnly = true, localLlmRunner = localRunner)
            assertEquals(1, localCalls)
            assertEquals(0, server.requestCount)
            assertEquals("Live Stats + Local AI", localRes.source)
            assertTrue(localRes.usedLlm)

            // 2. forceCloud bypasses local LLM and calls cloud API directly
            server.enqueue(
                MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"choices":[{"message":{"role":"assistant","content":"Cloud recap: Broncos hold a 3-point lead with 2:14 left."}}]}""")
            )
            val cloudRes = svc.buildGameRecap(summary, "Broncos drive.", settings, forceCloud = true, localLlmRunner = localRunner)
            assertEquals(1, localCalls)
            assertEquals(1, server.requestCount)
            assertTrue(cloudRes.summary.contains("Cloud recap"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun buildSmartRecapSkipsLlmWhenNoContextAvailable() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val svc = CatchMeUpService(OpenAiAssistantClient())
            val settings = LauncherSettings(
                assistantBaseUrl = server.url("/v1").toString().trimEnd('/'),
                assistantApiKey = "sk-test",
                assistantChatModel = "deepseek-flash:coral"
            )
            var localCalls = 0
            val localRunner: suspend (kotlinx.serialization.json.JsonArray) -> Result<com.xtreamtv.launcher.data.assistant.ChatCompletionChoice> = {
                localCalls++
                Result.success(
                    com.xtreamtv.launcher.data.assistant.ChatCompletionChoice(
                        content = "ESPN (1080p) is now available in 1080p resolution.",
                        rawMessage = kotlinx.serialization.json.buildJsonObject {}
                    )
                )
            }

            val localRes = svc.buildSmartRecap(
                title = "ESPN (1080p)",
                subtitle = "ESPN (1080p)",
                description = "",
                transcript = "",
                settings = settings,
                preferLocalOnly = true,
                localLlmRunner = localRunner
            )
            assertEquals(0, localCalls)
            assertEquals(0, server.requestCount)
            assertFalse(localRes.usedLlm)
            assertEquals("Waiting for Context", localRes.source)
            assertTrue(localRes.summary.contains("no recent captions or program details"))

            val cloudRes = svc.buildSmartRecap(
                title = "ESPN (1080p)",
                subtitle = "ESPN (1080p)",
                description = "",
                transcript = "",
                settings = settings,
                preferLocalOnly = false,
                localLlmRunner = localRunner
            )
            assertEquals(0, localCalls)
            assertEquals(0, server.requestCount)
            assertFalse(cloudRes.usedLlm)
            assertEquals("Waiting for Context", cloudRes.source)
            assertTrue(cloudRes.summary.contains("no recent captions or program details"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun buildSmartRecapUsesLlmWhenCaptionsOrDescriptionPresent() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val svc = CatchMeUpService(OpenAiAssistantClient())
            val settings = LauncherSettings(
                assistantBaseUrl = server.url("/v1").toString().trimEnd('/'),
                assistantApiKey = "sk-test",
                assistantChatModel = "deepseek-flash:coral"
            )
            var localCalls = 0
            val localRunner: suspend (kotlinx.serialization.json.JsonArray) -> Result<com.xtreamtv.launcher.data.assistant.ChatCompletionChoice> = {
                localCalls++
                Result.success(
                    com.xtreamtv.launcher.data.assistant.ChatCompletionChoice(
                        content = "SUMMARY: Hosts are breaking down the playoff bracket and injury updates.",
                        rawMessage = kotlinx.serialization.json.buildJsonObject {}
                    )
                )
            }

            val captionRes = svc.buildSmartRecap(
                title = "SportsCenter",
                subtitle = "ESPN",
                description = "",
                transcript = "The anchors are breaking down tonight's playoff bracket and latest injury report.",
                settings = settings,
                preferLocalOnly = true,
                localLlmRunner = localRunner
            )
            assertEquals(1, localCalls)
            assertTrue(captionRes.usedLlm)
            assertTrue(captionRes.summary.contains("playoff bracket"))

            server.enqueue(
                MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"choices":[{"message":{"role":"assistant","content":"SUMMARY: Live studio coverage recapping tonight's key matchups."}}]}""")
            )
            val descRes = svc.buildSmartRecap(
                title = "SportsCenter",
                subtitle = "ESPN",
                description = "Highlights, scores, and news from around the world of sports.",
                transcript = "",
                settings = settings,
                preferLocalOnly = false,
                localLlmRunner = localRunner
            )
            assertEquals(1, localCalls)
            assertEquals(1, server.requestCount)
            assertTrue(descRes.usedLlm)
            assertTrue(descRes.summary.contains("key matchups"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun extractBroadcastNetworkKeyNormalizesDuplicatesAndRespectsSpecificity() {
        assertEquals("ABC", CatchMeUpService.extractBroadcastNetworkKey("US: ABC"))
        assertEquals("ABC", CatchMeUpService.extractBroadcastNetworkKey("ABC (KMGH) Denver CO"))
        assertEquals("ABC", CatchMeUpService.extractBroadcastNetworkKey("CO | Denver | ABC KMGH"))
        assertEquals("FOX NEWS", CatchMeUpService.extractBroadcastNetworkKey("FOX NEWS HD"))
        assertEquals("FOX", CatchMeUpService.extractBroadcastNetworkKey("US: FOX"))
        assertEquals("ESPN2", CatchMeUpService.extractBroadcastNetworkKey("ESPN2 (1080p)"))
        assertEquals("ESPN", CatchMeUpService.extractBroadcastNetworkKey("ESPN (1080p)"))
        assertEquals("USA", CatchMeUpService.extractBroadcastNetworkKey("USA Network HD"))
        assertEquals(null, CatchMeUpService.extractBroadcastNetworkKey("Random PPV Event"))
    }

    @Test
    fun fallbackEntitiesExcludeConversationalStopWords() = runTest {
        val svc = CatchMeUpService(OpenAiAssistantClient())
        val res = svc.buildSmartRecap(
            title = "US: ABC",
            subtitle = "US: ABC",
            description = "",
            transcript = "Did he give you any details? They said Denver might trade for Jokic tonight.",
            settings = LauncherSettings(assistantChatModel = "", assistantApiKey = "")
        )
        val names = res.entities.map { it.name }
        assertFalse("Common starter 'Did' must not be an entity", names.contains("Did"))
        assertFalse("Common starter 'They' must not be an entity", names.contains("They"))
        assertTrue("Proper nouns should still be extracted", names.contains("Denver") || names.contains("Jokic"))
    }
}
