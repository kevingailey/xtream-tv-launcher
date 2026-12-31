package com.xtreamtv.launcher

import com.xtreamtv.launcher.data.captions.CaptionEnginePool
import com.xtreamtv.launcher.data.harness.LiveSportsGame
import com.xtreamtv.launcher.data.harness.SportsEpgEnricher
import com.xtreamtv.launcher.data.harness.WatchTriggerEvaluator
import com.xtreamtv.launcher.data.model.ChannelEpgData
import com.xtreamtv.launcher.data.model.EpgProgram
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.web.WebSettingsHtml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PerfAuditWaveTest {

    @Test
    fun captionPauseRefCountHandlesOverlappingRequests() {
        // Reset any leftover state
        repeat(4) { CaptionEnginePool.setPausedForAssistantSpeech(false) }
        assertFalse(CaptionEnginePool.isPausedForAssistantSpeech())

        CaptionEnginePool.setPausedForAssistantSpeech(true)
        CaptionEnginePool.setPausedForAssistantSpeech(true)
        assertTrue(CaptionEnginePool.isPausedForAssistantSpeech())

        CaptionEnginePool.setPausedForAssistantSpeech(false)
        assertTrue("Should remain paused until matching release", CaptionEnginePool.isPausedForAssistantSpeech())

        CaptionEnginePool.setPausedForAssistantSpeech(false)
        assertFalse(CaptionEnginePool.isPausedForAssistantSpeech())

        // Extra release clamps cleanly at 0
        CaptionEnginePool.setPausedForAssistantSpeech(false)
        assertFalse(CaptionEnginePool.isPausedForAssistantSpeech())
    }

    @Test
    fun isLatePeriodUsesWordBoundariesForOvertimeAndShootout() {
        fun game(league: String, status: String) = LiveSportsGame(
            id = "g1",
            league = league,
            name = "A vs B",
            shortName = "A @ B",
            state = "in",
            statusDetail = status,
            homeTeam = "Home",
            awayTeam = "Away",
            homeAbbrev = "HOM",
            awayAbbrev = "AWY",
            homeScore = "2",
            awayScore = "2",
            broadcasts = emptyList()
        )

        // MLB "Bottom 3rd" contains "ot" substring — must NOT trigger overtime!
        assertFalse(WatchTriggerEvaluator.isLatePeriod(game("MLB", "Bottom 3rd")))
        assertFalse(WatchTriggerEvaluator.isLatePeriod(game("MLB", "Bot 5th · 1 Out")))
        assertTrue(WatchTriggerEvaluator.isLatePeriod(game("MLB", "Top 9th")))

        assertTrue(WatchTriggerEvaluator.isLatePeriod(game("NHL", "OT 2:14")))
        assertTrue(WatchTriggerEvaluator.isLatePeriod(game("NHL", "SO")))
        assertTrue(WatchTriggerEvaluator.isLatePeriod(game("NFL", "4th 1:20")))
        assertFalse(WatchTriggerEvaluator.isLatePeriod(game("NFL", "2nd 8:10")))
        assertTrue(WatchTriggerEvaluator.isLatePeriod(game("EPL", "Penalties")))
        assertFalse(WatchTriggerEvaluator.isLatePeriod(game("EPL", "22'")))
    }

    @Test
    fun liveChannelEpgHelpersPreferDecoupledMapWithInlineFallback() {
        val inlineProg = EpgProgram(id = "inline", title = "Inline Show", startTimeMs = 100L, endTimeMs = 200L)
        val lruProg = EpgProgram(id = "lru", title = "LRU Show", startTimeMs = 300L, endTimeMs = 400L)
        val ch = LiveChannel(
            streamId = "42",
            number = "42",
            name = "Sports HD",
            currentProgram = inlineProg,
            guidePrograms = listOf(inlineProg)
        )
        val epgMap = mapOf(
            "42" to ChannelEpgData(
                currentProgram = lruProg,
                allPrograms = listOf(lruProg)
            )
        )

        assertEquals("LRU Show", ch.resolvedCurrentProgram(epgMap)?.title)
        assertEquals(listOf(lruProg), ch.resolvedGuidePrograms(epgMap))
        assertEquals("Inline Show", ch.resolvedCurrentProgram(emptyMap())?.title)
        assertEquals(listOf(inlineProg), ch.resolvedGuidePrograms(emptyMap()))
        assertEquals("LRU Show", ch.withEpg(epgMap["42"]).currentProgram?.title)
    }

    @Test
    fun sportsEpgEnricherMatchesViaDecoupledEpgMapAndBroadcastNetwork() {
        val channels = listOf(
            LiveChannel(streamId = "1", number = "1", name = "Regional Feed"),
            LiveChannel(streamId = "2", number = "2", name = "ESPN HD")
        )
        val epgMap = mapOf(
            "1" to ChannelEpgData(
                currentProgram = EpgProgram(
                    id = "p1",
                    title = "Los Angeles Lakers at Denver Nuggets",
                    startTimeMs = 0L,
                    endTimeMs = 100_000L
                )
            )
        )
        val games = listOf(
            LiveSportsGame(
                id = "nba1",
                league = "NBA",
                name = "Los Angeles Lakers at Denver Nuggets",
                shortName = "LAL @ DEN",
                state = "in",
                statusDetail = "Q4 2:10",
                homeTeam = "Denver Nuggets",
                awayTeam = "Los Angeles Lakers",
                homeAbbrev = "DEN",
                awayAbbrev = "LAL",
                homeScore = "102",
                awayScore = "100",
                broadcasts = listOf("ESPN")
            )
        )

        val map = SportsEpgEnricher.buildChannelSportsMap(games, channels, epgMap)
        assertNotNull(map["1"])
        assertEquals("EPG", map["1"]?.matchSource)
        assertNotNull(map["2"])
        assertEquals("Broadcast", map["2"]?.matchSource)
    }

    @Test
    fun webSettingsHtmlLoadsFromResourceAndEscapesClosingTags() {
        val html = WebSettingsHtml.render(
            schemaJson = """[{"key":"k","hint":"</script>"}]""",
            initialStateJson = """{"ok":true,"note":"</head>"}"""
        )
        assertTrue(html.contains("<!DOCTYPE html>"))
        assertTrue(html.contains("""window.__SETTINGS_SCHEMA__ = [{"key":"k","hint":"<\/script>"}];"""))
        assertTrue(html.contains("""window.__INITIAL_STATE__ = {"ok":true,"note":"<\/head>"};"""))
        assertFalse(html.contains("{{__SETTINGS_SCHEMA__}}"))
        assertFalse(html.contains("{{__INITIAL_STATE__}}"))
    }
}
