package com.xtreamtv.launcher.data.harness

import com.xtreamtv.launcher.data.assistant.AssistantHarness
import com.xtreamtv.launcher.data.assistant.OpenAiAssistantClient
import com.xtreamtv.launcher.data.assistant.ShowReminderStore
import com.xtreamtv.launcher.data.captions.CaptionTranscriptBuffer
import com.xtreamtv.launcher.data.model.EpgProgram
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.VodMovie
import com.xtreamtv.launcher.data.model.VodSeries
import com.xtreamtv.launcher.data.model.WatchHistoryItem
import com.xtreamtv.launcher.data.model.WatchHistoryKind
import com.xtreamtv.launcher.data.settings.InMemorySettingsStore
import com.xtreamtv.launcher.data.web.LocalWebSettingsServer
import com.xtreamtv.launcher.data.web.RemoteNowPlaying
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

class HarnessPhase3ToolsTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `CaptionTranscriptBuffer retains rolling window and clears cleanly`() {
        CaptionTranscriptBuffer.clear()
        val t0 = 1_000_000L
        CaptionTranscriptBuffer.recordFinal("Old line", nowMs = t0)
        CaptionTranscriptBuffer.recordFinal("Touchdown Yankees!", nowMs = t0 + 80_000L)
        CaptionTranscriptBuffer.updatePartial("and the crowd goes wild")

        val recent = CaptionTranscriptBuffer.recentText(windowSec = 60, nowMs = t0 + 95_000L)
        assertFalse(recent.contains("Old line"))
        assertTrue(recent.contains("Touchdown Yankees!"))
        assertTrue(recent.contains("and the crowd goes wild"))

        CaptionTranscriptBuffer.clear()
        assertEquals("", CaptionTranscriptBuffer.recentText(windowSec = 60, nowMs = t0 + 95_000L))
    }

    @Test
    fun `LiveSportsClient parses ESPN scoreboard and matches channels and apps`() = runTest {
        val sampleJson = """
            {
              "events": [
                {
                  "id": "401",
                  "shortName": "NYY @ BOS",
                  "name": "New York Yankees at Boston Red Sox",
                  "date": "2026-12-28T23:00Z",
                  "competitions": [
                    {
                      "status": {"type": {"state": "in", "shortDetail": "Top 7th"}},
                      "competitors": [
                        {"homeAway": "home", "score": "2", "team": {"shortDisplayName": "Red Sox"}},
                        {"homeAway": "away", "score": "4", "team": {"shortDisplayName": "Yankees"}}
                      ],
                      "broadcasts": [{"names": ["ESPN", "MLB.TV"]}],
                      "geoBroadcasts": [{"media": {"shortName": "TNT"}}]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setBody(sampleJson))
            val client = LiveSportsClient(baseUrl = server.url("/sports").toString().trimEnd('/'))
            val games = client.fetchGames(league = "mlb", teamQuery = "Yankees", liveOnly = true)
            assertEquals(1, games.size)
            val g = games.first()
            assertEquals("MLB", g.league)
            assertEquals("Top 7th", g.statusDetail)
            assertEquals("4", g.awayScore)
            assertEquals("2", g.homeScore)
            assertTrue(g.broadcasts.contains("ESPN"))
            assertTrue(g.broadcasts.contains("TNT"))

            val channels = listOf(
                LiveChannel("10", "206", "ESPN HD"),
                LiveChannel("20", "245", "TNT East")
            )
            val matched = LiveSportsClient.matchGameToChannelsAndApps(g, channels)
            assertEquals(2, matched.matchedChannels.size)
            assertTrue(matched.suggestedApps.contains("ESPN"))
            assertTrue(matched.suggestedApps.contains("MLB"))
            assertTrue(matched.suggestedApps.contains("HBO Max"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `AssistantHarness executes all 10 new tools`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/v1").toString().trimEnd('/')
            val nowMs = 1_700_000_000_000L
            val log = mutableListOf<String>()
            val channels = listOf(
                LiveChannel(
                    streamId = "10",
                    number = "206",
                    name = "ESPN",
                    currentProgram = EpgProgram("p1", "SportsCenter", "", nowMs - 600_000L, nowMs + 1_200_000L)
                )
            )
            val harness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = ShowReminderStore(null),
                settingsProvider = {
                    LauncherSettings(
                        assistantBaseUrl = base,
                        assistantChatModel = "gpt-4o-mini",
                        assistantTtsModel = "",
                        favoriteChannelIds = setOf("10")
                    )
                },
                channelsProvider = { channels },
                hydrateChannels = { it },
                nowPlayingProvider = { RemoteNowPlaying(isPlaying = true, title = "ESPN") },
                onTuneChannel = {},
                onPlaybackControl = { act, steps -> log.add("playback:$act:$steps"); Result.success("ok") },
                onRestartShow = { ch -> log.add("restart:$ch"); Result.success("restarted") },
                onSleepTimer = { act, mins, end -> log.add("sleep:$act:$mins:$end"); Result.success("timer ok") },
                onPreviousChannel = { log.add("prev"); Result.success("prev ok") },
                onToggleFavorite = { ch -> log.add("fav:$ch"); Result.success("fav ok") },
                vodMoviesProvider = { listOf(VodMovie("m1", "Dune Part Two", releaseDate = "2024")) },
                vodSeriesProvider = { listOf(VodSeries("s1", "Severance", releaseDate = "2022")) },
                continueWatchingProvider = {
                    listOf(WatchHistoryItem("movie_m1", WatchHistoryKind.MOVIE, "m1", title = "Dune Part Two", streamUrl = "http://x"))
                },
                onPlayVod = { kind, q, latest -> log.add("vod:$kind:$q:$latest"); Result.success("playing") },
                onFindLiveSports = { lg, tm, live ->
                    log.add("sports:$lg:$tm:$live")
                    listOf(SportsMatchSuggestion(LiveSportsGame("NBA", "1", "LAL @ BOS", "Lakers at Celtics", "in", "Q4 2:00", "Celtics", "99", "Lakers", "98", listOf("ESPN")), listOf("10" to "ESPN"), listOf("ESPN")))
                },
                onGetGameStats = { q, lg, eid ->
                    log.add("stats:$q:$lg:$eid")
                    GameStatsSummary(
                        eventId = eid.ifBlank { "1" },
                        league = lg.ifBlank { "NBA" }.uppercase(),
                        statusDetail = "Q4 2:00",
                        state = "in",
                        awayTeam = "Lakers",
                        awayAbbrev = "LAL",
                        awayScore = "98",
                        homeTeam = "Celtics",
                        homeAbbrev = "BOS",
                        homeScore = "99"
                    )
                },
                onCatchMeUp = { q, mins ->
                    log.add("catchup:$q:$mins")
                    CatchMeUpResult(
                        headline = "NBA · LAL 98–99 BOS",
                        summary = "One-point game with two minutes left.",
                        bullets = listOf("Tied late in 4th"),
                        source = "Live Stats",
                        usedLlm = false
                    )
                },
                onGetRecentCaptions = { sec -> log.add("captions:$sec"); true to "Final two minutes" },
                nowMsProvider = { nowMs }
            )

            server.enqueue(MockResponse().setBody("""
                {"choices":[{"message":{"role":"assistant","tool_calls":[
                  {"id":"1","type":"function","function":{"name":"playback_control","arguments":"{\"action\":\"volume_up\",\"steps\":2}"}},
                  {"id":"2","type":"function","function":{"name":"restart_show","arguments":"{}"}},
                  {"id":"3","type":"function","function":{"name":"sleep_timer","arguments":"{\"action\":\"set\",\"minutes\":45}"}},
                  {"id":"4","type":"function","function":{"name":"whats_on_favorites","arguments":"{}"}},
                  {"id":"5","type":"function","function":{"name":"previous_channel","arguments":"{}"}},
                  {"id":"6","type":"function","function":{"name":"toggle_favorite","arguments":"{\"channel\":\"ESPN\"}"}},
                  {"id":"7","type":"function","function":{"name":"search_vod","arguments":"{\"query\":\"Dune\"}"}},
                  {"id":"8","type":"function","function":{"name":"play_vod","arguments":"{\"resume_latest\":true}"}},
                  {"id":"9","type":"function","function":{"name":"find_live_sports","arguments":"{\"league\":\"nba\",\"live_only\":true}"}},
                  {"id":"10","type":"function","function":{"name":"what_did_they_say","arguments":"{\"seconds\":45}"}},
                  {"id":"11","type":"function","function":{"name":"get_game_stats","arguments":"{\"query\":\"Lakers\",\"league\":\"nba\"}"}},
                  {"id":"12","type":"function","function":{"name":"catch_me_up","arguments":"{\"query\":\"Lakers\",\"minutes\":5}"}}
                ]}}]}
            """.trimIndent()))
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"role":"assistant","content":"Done."}}]}"""))

            val reply = harness.handleTextTurn("Run all tools", synthesizeTts = false)
            assertEquals("Done.", reply.reply)
            assertTrue(log.contains("playback:volume_up:2"))
            assertTrue(log.contains("restart:"))
            assertTrue(log.contains("sleep:set:45:false"))
            assertTrue(log.contains("prev"))
            assertTrue(log.contains("fav:ESPN"))
            assertTrue(log.contains("vod:auto::true"))
            assertTrue(log.contains("sports:nba::true"))
            assertTrue(log.contains("captions:45"))
            assertTrue(log.contains("stats:Lakers:nba:"))
            assertTrue(log.contains("catchup:Lakers:5"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `web server exposes sports captions sleep-timer and v3 manifest`() {
        var timerEnds: Long? = null
        var timerLabel = ""
        val server = LocalWebSettingsServer(
            settingsStore = InMemorySettingsStore(),
            preferredPorts = 0..0,
            onFindLiveSports = { _, _, _ ->
                listOf(SportsMatchSuggestion(LiveSportsGame("NFL", "9", "KC @ BUF", "Chiefs at Bills", "in", "3rd Qtr", "Bills", "21", "Chiefs", "17", listOf("CBS")), emptyList(), listOf("Paramount+")))
            },
            onGetGameStats = { q, lg, eid ->
                GameStatsSummary(
                    eventId = eid.ifBlank { "9" },
                    league = lg.ifBlank { "NFL" }.uppercase(),
                    statusDetail = "3rd Qtr",
                    state = "in",
                    awayTeam = "Chiefs",
                    awayAbbrev = "KC",
                    awayScore = "17",
                    homeTeam = "Bills",
                    homeAbbrev = "BUF",
                    homeScore = "21",
                    situationText = "3rd & 4 · BUF 38",
                    awayWinPct = 35,
                    homeWinPct = 65,
                    teamStats = listOf(TeamStatComparison("Total Yds", "240", "288")),
                    leaders = listOf(SportsStatLeader("KC", "PASS", "P. Mahomes", "190 YDS")),
                    recentPlays = listOf(PlayByPlayItem("5:12", "3rd", "Mahomes pass short right"))
                )
            },
            onCatchMeUp = { q, _, _, _ ->
                CatchMeUpResult(
                    headline = "NFL · KC 17–21 BUF",
                    summary = "Bills lead by 4 late in the 3rd.",
                    bullets = listOf("3rd & 4 · BUF 38"),
                    source = "Live Stats",
                    usedLlm = false
                )
            },
            onCrunchTimeAlerts = {
                listOf(
                    CrunchTimeAlert(
                        game = LiveSportsGame("NFL", "9", "KC @ BUF", "Chiefs at Bills", "in", "2:10 - 4th", "Bills", "21", "Chiefs", "17", listOf("CBS")),
                        reason = "4-pt game · 2:10 - 4th",
                        scoreText = "KC 17-21 BUF",
                        channelId = "10",
                        channelName = "CBS HD"
                    )
                )
            },
            onGetRecentCaptions = { _ -> true to "Touchdown Chiefs!" },
            onSleepTimer = { action, minutes, _ ->
                if (action == "set") {
                    timerEnds = System.currentTimeMillis() + (minutes ?: 30) * 60_000L
                    timerLabel = "${minutes ?: 30}m timer"
                    Result.success("Set $timerLabel")
                } else {
                    timerEnds = null
                    timerLabel = ""
                    Result.success("Cancelled")
                }
            },
            onSleepTimerInfo = { timerEnds to timerLabel }
        )

        val port = server.start()
        try {
            val base = "http://127.0.0.1:$port"

            val manifest = json.parseToJsonElement(httpGet("$base/api/harness/manifest").body).jsonObject
            assertEquals(6, manifest.getValue("version").jsonPrimitive.int)
            val toolsList = manifest.getValue("tools").jsonArray.map { it.jsonPrimitive.content }
            assertEquals(36, toolsList.size)
            assertTrue(toolsList.contains("get_game_stats"))
            assertTrue(toolsList.contains("catch_me_up"))
            assertTrue(toolsList.contains("run_routine"))
            assertTrue(toolsList.contains("pin_game_score"))
            val endpointsList = manifest.getValue("endpoints").jsonArray.map { it.jsonPrimitive.content }
            assertTrue(endpointsList.contains("GET /api/harness/sports/stats"))
            assertTrue(endpointsList.contains("GET /api/harness/sports/crunch-time"))
            assertTrue(endpointsList.contains("GET /api/harness/catch-me-up"))
            assertTrue(endpointsList.contains("GET /api/harness/routines"))
            assertTrue(endpointsList.contains("POST /api/harness/routines/run"))
            assertTrue(endpointsList.contains("GET /api/harness/sports/pinned"))
            assertTrue(endpointsList.contains("POST /api/harness/sports/pin"))

            val crunch = json.parseToJsonElement(httpGet("$base/api/harness/sports/crunch-time").body).jsonObject
            assertEquals(1, crunch.getValue("count").jsonPrimitive.int)
            assertEquals("CBS HD", crunch.getValue("alerts").jsonArray.first().jsonObject.getValue("channelName").jsonPrimitive.content)

            val recap = json.parseToJsonElement(httpGet("$base/api/harness/catch-me-up?query=Chiefs&minutes=5").body).jsonObject
            assertTrue(recap.getValue("ok").jsonPrimitive.boolean)
            assertEquals("NFL · KC 17–21 BUF", recap.getValue("headline").jsonPrimitive.content)

            val sports = json.parseToJsonElement(httpGet("$base/api/harness/sports?league=nfl").body).jsonObject
            assertEquals(1, sports.getValue("count").jsonPrimitive.int)

            val stats = json.parseToJsonElement(httpGet("$base/api/harness/sports/stats?eventId=9&league=nfl").body).jsonObject
            assertTrue(stats.getValue("ok").jsonPrimitive.boolean)
            assertEquals("9", stats.getValue("eventId").jsonPrimitive.content)
            assertEquals("3rd & 4 · BUF 38", stats.getValue("situation").jsonPrimitive.content)
            assertEquals(1, stats.getValue("teamStats").jsonArray.size)
            assertEquals(1, stats.getValue("leaders").jsonArray.size)
            assertEquals(1, stats.getValue("recentPlays").jsonArray.size)

            val caps = json.parseToJsonElement(httpGet("$base/api/harness/captions?seconds=60").body).jsonObject
            assertTrue(caps.getValue("aiCcEnabled").jsonPrimitive.boolean)
            assertEquals("Touchdown Chiefs!", caps.getValue("transcript").jsonPrimitive.content)

            val setTimer = httpPostJson("$base/api/harness/sleep-timer", """{"action":"set","minutes":30}""")
            assertEquals(200, setTimer.code)
            assertTrue(json.parseToJsonElement(setTimer.body).jsonObject.getValue("active").jsonPrimitive.boolean)

            val statusTimer = json.parseToJsonElement(httpGet("$base/api/harness/sleep-timer").body).jsonObject
            assertTrue(statusTimer.getValue("active").jsonPrimitive.boolean)

            val cancelTimer = httpPostJson("$base/api/harness/sleep-timer", """{"action":"cancel"}""")
            assertEquals(200, cancelTimer.code)
            assertFalse(json.parseToJsonElement(cancelTimer.body).jsonObject.getValue("active").jsonPrimitive.boolean)
        } finally {
            server.stop()
        }
    }

    private data class HttpResp(val code: Int, val body: String)

    private fun httpGet(url: String): HttpResp {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5_000
            readTimeout = 5_000
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        return HttpResp(code, stream?.bufferedReader()?.use { it.readText() }.orEmpty())
    }

    private fun httpPostJson(url: String, jsonBody: String): HttpResp {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 5_000
            readTimeout = 5_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        return HttpResp(code, stream?.bufferedReader()?.use { it.readText() }.orEmpty())
    }
}
