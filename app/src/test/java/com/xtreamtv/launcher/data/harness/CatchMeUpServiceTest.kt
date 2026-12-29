package com.xtreamtv.launcher.data.harness

import com.xtreamtv.launcher.data.assistant.OpenAiAssistantClient
import com.xtreamtv.launcher.data.captions.CaptionTimelineCache
import com.xtreamtv.launcher.data.captions.CaptionTranscriptBuffer
import com.xtreamtv.launcher.data.model.LauncherSettings
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatchMeUpServiceTest {

    private val sampleGameSummary = GameStatsSummary(
        eventId = "g1",
        league = "NBA",
        statusDetail = "2:10 - 4th",
        state = "in",
        awayTeam = "Timberwolves",
        awayAbbrev = "MIN",
        awayScore = "99",
        homeTeam = "Nuggets",
        homeAbbrev = "DEN",
        homeScore = "101",
        awayLinescores = listOf("25", "28", "24", "22"),
        homeLinescores = listOf("24", "29", "25", "23"),
        awayWinPct = 38,
        homeWinPct = 62,
        teamStats = listOf(TeamStatComparison("FG", "38-80", "40-78")),
        leaders = listOf(SportsStatLeader("DEN", "Pts", "N. Jokic", "31")),
        recentPlays = listOf(PlayByPlayItem("2:10", "4th", "N. Jokic makes turnaround fadeaway"))
    )

    @Test
    fun `deterministic game recap works offline without LLM key`() = runTest {
        val service = CatchMeUpService(OpenAiAssistantClient())
        val settings = LauncherSettings(
            assistantBaseUrl = "https://api.openai.com/v1",
            assistantApiKey = "",
            assistantChatModel = "gpt-4o-mini"
        )
        val recap = service.buildGameRecap(sampleGameSummary, "", settings)
        assertFalse(recap.usedLlm)
        assertEquals("Live Stats", recap.source)
        assertTrue(recap.headline.contains("MIN 99–101 DEN"))
        assertTrue(recap.summary.contains("Jokic"))
        assertTrue(recap.bullets.any { it.contains("Periods:") })
    }

    @Test
    fun `LLM game and show recaps parse cleanly and fall back on 500`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/v1").toString().trimEnd('/')
            val settings = LauncherSettings(
                assistantBaseUrl = base,
                assistantApiKey = "sk-test",
                assistantChatModel = "gpt-4o-mini"
            )
            val service = CatchMeUpService(OpenAiAssistantClient())

            // Game recap with LLM
            server.enqueue(
                MockResponse().setBody(
                    """{"choices":[{"message":{"role":"assistant","content":"Denver leads Minnesota 101-99 with 2:10 left after a Jokic fadeaway. Jokic has 31 points and the Nuggets hold a 62% win probability."}}]}"""
                )
            )
            val gameRecap = service.buildGameRecap(sampleGameSummary, "What a shot by Jokic!", settings)
            assertTrue(gameRecap.usedLlm)
            assertEquals("Live Stats + AI CC", gameRecap.source)
            assertTrue(gameRecap.summary.contains("Jokic fadeaway"))

            // Show recap with bullets
            server.enqueue(
                MockResponse().setBody(
                    """{"choices":[{"message":{"role":"assistant","content":"Mark uncovered the severance floor map and met Helly in the hallway.\n- Found the hidden map\n- Helly warned him about cameras"}}]}"""
                )
            )
            val showRecap = service.buildShowRecap(
                title = "Severance",
                subtitle = "S1E4",
                transcript = "We found the map in the break room. Keep an eye on the hallway cameras.",
                minutesLookback = 5,
                settings = settings
            )
            assertTrue(showRecap.usedLlm)
            assertEquals("AI CC + AI", showRecap.source)
            assertEquals(2, showRecap.bullets.size)
            assertTrue(showRecap.bullets.first().contains("hidden map"))

            // Fallback on HTTP 500
            server.enqueue(MockResponse().setResponseCode(500).setBody("boom"))
            val fallback = service.buildShowRecap(
                title = "Severance",
                subtitle = "S1E4",
                transcript = "First sentence happened earlier. Second sentence happened next. Third sentence just happened!",
                minutesLookback = 5,
                settings = settings
            )
            assertFalse(fallback.usedLlm)
            assertEquals("AI CC Transcript", fallback.source)
            assertTrue(fallback.summary.contains("Third sentence"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `empty show transcript returns helpful AI CC Off hint`() = runTest {
        val service = CatchMeUpService(OpenAiAssistantClient())
        val recap = service.buildShowRecap("News", "CNN", "", 5, LauncherSettings())
        assertEquals("AI CC Off", recap.source)
        assertTrue(recap.summary.contains("Turn on AI CC"))
    }

    @Test
    fun `CaptionTimelineCache recentTextBefore and CaptionTranscriptBuffer 10m lookback work`() {
        CaptionTimelineCache.clearAll()
        CaptionTimelineCache.recordSpeechCue("movie_1", 10_000L, 12_000L, "Opening clue.")
        CaptionTimelineCache.recordSpeechCue("movie_1", 200_000L, 203_000L, "Plot twist.")
        CaptionTimelineCache.recordSpeechCue("movie_1", 350_000L, 353_000L, "Future spoiler.")
        val before = CaptionTimelineCache.recentTextBefore("movie_1", positionMs = 210_000L, windowMs = 60_000L)
        assertTrue(before.contains("Plot twist."))
        assertFalse(before.contains("Opening clue."))
        assertFalse(before.contains("Future spoiler."))
        CaptionTimelineCache.clearAll()

        CaptionTranscriptBuffer.clear()
        val t0 = 1_000_000L
        CaptionTranscriptBuffer.recordFinal("Five minutes ago line.", nowMs = t0)
        CaptionTranscriptBuffer.recordFinal("Right now line.", nowMs = t0 + 300_000L)
        val text10m = CaptionTranscriptBuffer.recentText(windowSec = 600, nowMs = t0 + 305_000L)
        assertTrue(text10m.contains("Five minutes ago line."))
        assertTrue(text10m.contains("Right now line."))
        CaptionTranscriptBuffer.clear()
    }
}
