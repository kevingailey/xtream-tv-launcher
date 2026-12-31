package com.xtreamtv.launcher.data.harness

import com.xtreamtv.launcher.data.assistant.AssistantHarness
import com.xtreamtv.launcher.data.assistant.ChatCompletionChoice
import com.xtreamtv.launcher.data.assistant.LocalLlmManager
import com.xtreamtv.launcher.data.assistant.LocalLlmPreset
import com.xtreamtv.launcher.data.assistant.OpenAiAssistantClient
import com.xtreamtv.launcher.data.assistant.ShowReminderStore
import com.xtreamtv.launcher.data.captions.CaptionTimelineCache
import com.xtreamtv.launcher.data.captions.CaptionTranscriptBuffer
import com.xtreamtv.launcher.data.model.EpgProgram
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.settings.InMemorySettingsStore
import com.xtreamtv.launcher.data.web.LocalWebSettingsServer
import com.xtreamtv.launcher.data.web.RemoteNowPlaying
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile

class SoulAndVisionContextTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `CaptionTranscriptBuffer supports 30 minute retention 720 entries and recentTail`() {
        CaptionTranscriptBuffer.clear()
        val t0 = 10_000_000L
        CaptionTranscriptBuffer.recordFinal("Twenty minutes ago they discussed the trade deadline", nowMs = t0)
        CaptionTranscriptBuffer.recordFinal("Most recent touchdown pass into the end zone for Denver", nowMs = t0 + 1_200_000L)

        val thirtyMin = CaptionTranscriptBuffer.recentText(windowSec = 1_800, nowMs = t0 + 1_210_000L)
        assertTrue(thirtyMin.contains("trade deadline"))
        assertTrue(thirtyMin.contains("touchdown pass"))

        val tail = CaptionTranscriptBuffer.recentTail(windowSec = 25, maxChars = 40, nowMs = t0 + 1_210_000L)
        assertTrue(tail.length <= 40)
        assertTrue(tail.contains("Denver"))

        CaptionTranscriptBuffer.clear()
        assertEquals(3_600, CaptionTimelineCache.MAX_CUES_PER_STREAM)
        assertEquals(8, CaptionTimelineCache.MAX_STREAMS)
    }

    @Test
    fun `SoulProfileParser and SoulProfileStore parse update and persist cleanly`() {
        val tmp = File.createTempFile("SOUL", ".md").apply { deleteOnExit() }
        tmp.delete()
        val store = SoulProfileStore(tmp)
        assertTrue(store.current().isEmpty)

        val md = """
            # Assistant Vibe
            Sharp sports-fan tone, 1-2 sentences.

            # Favorite Teams
            - Denver Broncos (NFL)
            - Denver Nuggets (NBA)

            # Favorite Leagues
            NHL, MLB

            # Viewing Taste & Channels
            - Sci-fi and prestige drama
            - Avoid horror

            # Spoilers & Alerts
            - No movie spoilers
        """.trimIndent()
        val parsed = store.saveRaw(md).getOrThrow()
        assertEquals(listOf("Denver Broncos", "Denver Nuggets"), parsed.favoriteTeams)
        assertTrue(parsed.favoriteLeagues.containsAll(listOf("NFL", "NBA", "NHL", "MLB")))
        assertTrue(parsed.viewingTaste.any { it.contains("Sci-fi") })
        assertTrue(parsed.dislikes.any { it.contains("horror", ignoreCase = true) })
        assertTrue(parsed.toCompactDigest(340).contains("Denver Broncos"))
        assertTrue(parsed.toCloudContext(2000).contains("No movie spoilers"))

        val broncosGame = LiveSportsGame(
            league = "NFL", id = "g1", shortName = "KC @ DEN", name = "Chiefs at Broncos",
            state = "in", statusDetail = "4th 2:00",
            homeTeam = "Broncos", homeScore = "24", awayTeam = "Chiefs", awayScore = "21",
            broadcasts = listOf("CBS")
        )
        assertTrue(parsed.matchesTeam(broncosGame))

        // Add & remove via updateSection
        val added = store.updateSection("favorite_teams", "Chicago Cubs (MLB)", "add").getOrThrow()
        assertTrue(added.favoriteTeams.contains("Chicago Cubs"))
        val removed = store.updateSection("favorite_teams", "Chicago Cubs", "remove").getOrThrow()
        assertFalse(removed.favoriteTeams.contains("Chicago Cubs"))

        // Reload from disk
        val reloaded = SoulProfileStore(tmp)
        assertEquals(listOf("Denver Broncos", "Denver Nuggets"), reloaded.current().favoriteTeams)
    }

    @Test
    fun `AssistantHarness exposes 35 tools lifts 90s caption clamp injects SOUL and attaches local VL frame`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/v1").toString().trimEnd('/')
            var requestedCaptionSec = 0
            var updatedSoul = ""
            var sawLocalVisionImage = false
            val soul = SoulProfileParser.parse("# Favorite Teams\n- Denver Broncos (NFL)\n# Assistant Vibe\nKeep it brief.")

            val harness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = ShowReminderStore(null),
                settingsProvider = {
                    LauncherSettings(
                        assistantBaseUrl = base,
                        assistantChatModel = LocalLlmManager.LOCAL_MODEL_ID,
                        assistantTtsModel = ""
                    )
                },
                channelsProvider = { emptyList() },
                hydrateChannels = { it },
                nowPlayingProvider = { RemoteNowPlaying(isPlaying = true, title = "ESPN", aiCcEnabled = true) },
                onTuneChannel = {},
                onGetRecentCaptions = { sec ->
                    requestedCaptionSec = sec
                    true to "word ".repeat(300) // 1500 chars -> should clamp to ~900 on local LFM2
                },
                soulProfileProvider = { soul },
                onUpdateSoul = { sec, entry, mode ->
                    updatedSoul = "$sec:$entry:$mode"
                    Result.success("Saved $entry")
                },
                isLocalVisionReadyProvider = { true },
                onCaptureLocalVisionFrame = { "data:image/jpeg;base64,FAKEFRAME" },
                onLocalChatCompletion = { messages, _ ->
                    val sys = messages[0].jsonObject["content"]!!.jsonPrimitive.content
                    assertTrue(sys.contains("Denver Broncos"))
                    assertFalse(sys.contains("Live captions (last 25s)"))
                    val userContent = messages.last().jsonObject["content"]
                    assertTrue(userContent.toString().contains("Captions:"))
                    if (userContent is kotlinx.serialization.json.JsonArray) {
                        sawLocalVisionImage = userContent.toString().contains("FAKEFRAME")
                    }
                    Result.success(ChatCompletionChoice("Broncos lead by 3.", emptyList(), buildJsonObject { put("role", "assistant") }))
                },
                enableLocalFastPath = false
            )

            assertEquals(36, harness.toolsSchema().size)
            val reply = harness.handleTextTurn("what's happening right now?", synthesizeTts = false)
            assertEquals("Broncos lead by 3.", reply.reply)
            assertTrue("Expected local VL supplemental frame to be attached", sawLocalVisionImage)

            // Verify cloud mode lifts 90s clamp and executes update_soul
            val cloudHarness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = ShowReminderStore(null),
                settingsProvider = { LauncherSettings(assistantBaseUrl = base, assistantChatModel = "gpt-4o-mini", assistantTtsModel = "") },
                channelsProvider = { emptyList() },
                hydrateChannels = { it },
                nowPlayingProvider = { RemoteNowPlaying(isPlaying = true, title = "ESPN", aiCcEnabled = true) },
                onTuneChannel = {},
                onGetRecentCaptions = { sec ->
                    requestedCaptionSec = sec
                    true to "Dialogue line. ".repeat(30)
                },
                onUpdateSoul = { sec, entry, mode ->
                    updatedSoul = "$sec:$entry:$mode"
                    Result.success("Saved $entry")
                }
            )
            server.enqueue(MockResponse().setBody("""
                {"choices":[{"message":{"role":"assistant","tool_calls":[
                  {"id":"1","type":"function","function":{"name":"what_did_they_say","arguments":"{\"seconds\":1200}"}},
                  {"id":"2","type":"function","function":{"name":"update_soul","arguments":"{\"section\":\"favorite_teams\",\"entry\":\"Nuggets (NBA)\"}"}}
                ]}}]}
            """.trimIndent()))
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"role":"assistant","content":"Done."}}]}"""))

            val cloudReply = cloudHarness.handleTextTurn("check last 20 mins and save nuggets", synthesizeTts = false)
            assertEquals("Done.", cloudReply.reply)
            assertEquals(1200, requestedCaptionSec)
            assertEquals("favorite_teams:Nuggets (NBA):add", updatedSoul)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `AiTvIntelligenceService curateTonight boosts SOUL favorite teams deterministically`() = runTest {
        val svc = AiTvIntelligenceService(OpenAiAssistantClient())
        val chOther = LiveChannel("1", "101", "TNT")
        val chFav = LiveChannel("2", "102", "CBS")
        val otherGame = LiveSportsGame("NFL", "g1", "DAL @ PHI", "Cowboys at Eagles", "in", "Q4 5:00", "Eagles", "21", "Cowboys", "17", listOf("TNT"))
        val favGame = LiveSportsGame("NFL", "g2", "KC @ DEN", "Chiefs at Broncos", "in", "Q4 5:00", "Broncos", "24", "Chiefs", "21", listOf("CBS"))
        val badges = mapOf(
            "1" to ChannelSportsBadge(otherGame, "LIVE · DAL 17-21 PHI", "DAL 17-21 PHI", isLive = true),
            "2" to ChannelSportsBadge(favGame, "LIVE · KC 21-24 DEN", "KC 21-24 DEN", isLive = true)
        )
        val soul = SoulProfileParser.parse("# Favorite Teams\n- Denver Broncos (NFL)")
        val res = svc.curateTonight(
            channels = listOf(chOther, chFav),
            favoriteIds = emptySet(),
            sportsGames = listOf(otherGame, favGame),
            sportsByChannelId = badges,
            watchHistory = emptyList(),
            movies = emptyList(),
            series = emptyList(),
            moodPrompt = "Live Sports",
            settings = LauncherSettings(assistantChatModel = "", assistantApiKey = ""),
            soulProfile = soul
        )
        assertEquals("2", res.picks.first().targetId)
    }

    @Test
    fun `SoulProfileStore includes default For You Guidance and supports updateSection curator_guidance`() {
        val store = SoulProfileStore(null)
        val defaultProfile = store.current()
        assertTrue("Default personal sections stay empty for compact local tool turns", defaultProfile.isEmpty)
        assertTrue(defaultProfile.curatorGuidance.isNotEmpty())
        assertTrue(defaultProfile.curatorGuidanceText().contains("live sports", ignoreCase = true))
        assertTrue(defaultProfile.curatorGuidanceText().contains("rerun", ignoreCase = true))

        val updated = store.updateSection("curator_guidance", "Favor close fourth-quarter games over blowouts.", "add").getOrThrow()
        assertTrue(updated.curatorGuidance.any { it.contains("fourth-quarter") })

        val removed = store.updateSection("curator_guidance", "fourth-quarter", "remove").getOrThrow()
        assertFalse(removed.curatorGuidance.any { it.contains("fourth-quarter") })
    }

    @Test
    fun `AiTvIntelligenceService classifies EPG broadcasts deprioritizes reruns and sends guidance and EPG to LLM`() = runTest {
        val now = 1_700_000_000_000L
        val svc = AiTvIntelligenceService(OpenAiAssistantClient(), nowMsProvider = { now })
        val soul = SoulProfileParser.parse(
            """
            # Favorite Teams
            - Denver Broncos (NFL)

            # For You Guidance
            - Prefer live events and championship classics; skip routine reruns.
            """.trimIndent()
        )

        val chLiveSports = LiveChannel(
            streamId = "live_sports",
            number = "10",
            name = "CBS",
            currentProgram = EpgProgram(
                id = "p1",
                title = "NFL Live: Chiefs vs Raiders",
                description = "AFC West divisional showdown with playoff seeding on the line.",
                startTimeMs = now - 30 * 60_000L,
                endTimeMs = now + 90 * 60_000L
            ),
            nextProgram = EpgProgram(
                id = "p1n",
                title = "NFL Postgame Show",
                startTimeMs = now + 20 * 60_000L,
                endTimeMs = now + 80 * 60_000L
            )
        )
        val chLiveEvent = LiveChannel(
            streamId = "live_event",
            number = "11",
            name = "ABC",
            currentProgram = EpgProgram(
                id = "p2",
                title = "Academy Awards Live Red Carpet",
                description = "Live arrivals and interviews ahead of the ceremony.",
                startTimeMs = now - 15 * 60_000L,
                endTimeMs = now + 45 * 60_000L
            )
        )
        val chNotableReplay = LiveChannel(
            streamId = "notable_replay",
            number = "12",
            name = "ESPN Classic",
            currentProgram = EpgProgram(
                id = "p3",
                title = "NBA Finals Game 7 Replay",
                description = "Historic 2016 championship rematch.",
                startTimeMs = now - 10 * 60_000L,
                endTimeMs = now + 50 * 60_000L
            )
        )
        val chFavTeamReplay = LiveChannel(
            streamId = "fav_replay",
            number = "13",
            name = "NFL Network",
            currentProgram = EpgProgram(
                id = "p4",
                title = "Broncos Encore: Week 4",
                description = "Re-air of Denver's comeback.",
                startTimeMs = now - 10 * 60_000L,
                endTimeMs = now + 50 * 60_000L
            )
        )
        val chRoutineRerun = LiveChannel(
            streamId = "routine_rerun",
            number = "14",
            name = "MLB Network",
            currentProgram = EpgProgram(
                id = "p5",
                title = "MLB Replay: Reds vs Pirates",
                description = "Full game re-air from earlier this week.",
                startTimeMs = now - 10 * 60_000L,
                endTimeMs = now + 50 * 60_000L
            )
        )

        assertEquals(BroadcastKind.LIVE_SPORTS, svc.classifyEpgBroadcast(chLiveSports, null, soul))
        assertEquals(BroadcastKind.LIVE_EVENT, svc.classifyEpgBroadcast(chLiveEvent, null, soul))
        assertEquals(BroadcastKind.INTERESTING_REPLAY, svc.classifyEpgBroadcast(chNotableReplay, null, soul))
        assertEquals(BroadcastKind.INTERESTING_REPLAY, svc.classifyEpgBroadcast(chFavTeamReplay, null, soul))
        assertEquals(BroadcastKind.SPORTS_RERUN, svc.classifyEpgBroadcast(chRoutineRerun, null, soul))

        // Deterministic ranking: even with routine rerun favorited, live sports/event and interesting replays beat it
        val offlineRes = svc.curateTonight(
            channels = listOf(chRoutineRerun, chFavTeamReplay, chNotableReplay, chLiveEvent, chLiveSports),
            favoriteIds = setOf("routine_rerun"),
            sportsGames = emptyList(),
            sportsByChannelId = emptyMap(),
            watchHistory = emptyList(),
            movies = emptyList(),
            series = emptyList(),
            moodPrompt = "",
            settings = LauncherSettings(assistantChatModel = "", assistantApiKey = ""),
            soulProfile = soul
        )
        assertEquals("live_sports", offlineRes.picks[0].targetId)
        assertEquals("LIVE GAME", offlineRes.picks[0].badge)
        assertEquals("live_event", offlineRes.picks[1].targetId)
        assertEquals("LIVE EVENT", offlineRes.picks[1].badge)
        val replayIdx = offlineRes.picks.indexOfFirst { it.targetId == "notable_replay" }
        val rerunIdx = offlineRes.picks.indexOfFirst { it.targetId == "routine_rerun" }
        assertTrue(replayIdx in 0 until rerunIdx)
        assertEquals("REPLAY", offlineRes.picks[replayIdx].badge)
        assertEquals("RERUN", offlineRes.picks[rerunIdx].badge)

        // Verify MockWebServer prompt includes EPG description, Next hint, classification tags, and SOUL.md guidance
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse().setBody(
                    """{"choices":[{"message":{"role":"assistant","content":"PICK: 1 | Live AFC West clash with playoff stakes.\nPICK: 2 | Live red carpet before the Oscars."}}]}"""
                )
            )
            val llmRes = svc.curateTonight(
                channels = listOf(chRoutineRerun, chLiveEvent, chLiveSports),
                favoriteIds = setOf("routine_rerun"),
                sportsGames = emptyList(),
                sportsByChannelId = emptyMap(),
                watchHistory = emptyList(),
                movies = emptyList(),
                series = emptyList(),
                moodPrompt = "",
                settings = LauncherSettings(
                    assistantBaseUrl = server.url("/v1").toString().trimEnd('/'),
                    assistantChatModel = "gpt-4o-mini",
                    assistantApiKey = "test-key"
                ),
                soulProfile = soul
            )
            val reqBody = server.takeRequest().body.readUtf8()
            assertTrue("Expected SOUL For You guidance in prompt", reqBody.contains("For You guidance (from SOUL.md)"))
            assertTrue("Expected custom guidance text", reqBody.contains("championship classics"))
            assertTrue("Expected EPG description in prompt", reqBody.contains("AFC West divisional showdown"))
            assertTrue("Expected nextProgram hint in prompt", reqBody.contains("Next in 20m: NFL Postgame Show"))
            assertTrue("Expected SPORTS RERUN tag in prompt", reqBody.contains("SPORTS RERUN"))
            assertTrue(llmRes.usedLlm)
            assertEquals("live_sports", llmRes.picks.first().targetId)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `LocalLlmManager separates main GGUF from mmproj and exposes LFM2_5_VL_450M_Q4 preset`() {
        val dir = File.createTempFile("llm_dir", "").apply { delete(); mkdirs(); deleteOnExit() }
        try {
            val main = File(dir, "LFM2.5-VL-450M-Q4_K_M.gguf")
            val mmproj = File(dir, "mmproj-LFM2.5-VL-450m-Q8_0.gguf")
            RandomAccessFile(main, "rw").use { it.writeBytes("GGUF"); it.setLength(11L * 1024L * 1024L) }
            RandomAccessFile(mmproj, "rw").use { it.writeBytes("GGUF"); it.setLength(5L * 1024L * 1024L) }

            val mgr = LocalLlmManager.forTesting(dir)
            assertEquals("LFM2.5-VL-450M-Q4_K_M.gguf", mgr.locateGgufFile()?.name)
            assertEquals("mmproj-LFM2.5-VL-450m-Q8_0.gguf", mgr.locateMmprojFile()?.name)
            assertTrue(mgr.hasMmproj())
            assertTrue(LocalLlmPreset.LFM2_5_VL_450M_Q4.mmprojUrl.contains("mmproj"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `web server exposes SOUL endpoints and v5 35-tool manifest`() {
        val soulStore = SoulProfileStore(null)
        val server = LocalWebSettingsServer(
            settingsStore = InMemorySettingsStore(),
            preferredPorts = 0..0,
            onGetSoul = { soulStore.current() },
            onSaveSoul = { md -> soulStore.saveRaw(md) },
            onResetSoul = { soulStore.resetToTemplate() }
        )
        val port = server.start()
        val http = OkHttpClient()
        val jsonType = "application/json".toMediaType()
        try {
            val base = "http://127.0.0.1:$port"
            val manifest = json.parseToJsonElement(http.newCall(Request.Builder().url("$base/api/harness/manifest").build()).execute().use { it.body!!.string() }).jsonObject
            assertEquals(6, manifest["version"]!!.jsonPrimitive.int)
            assertEquals(36, manifest["toolCount"]!!.jsonPrimitive.int)
            assertTrue(manifest["tools"]!!.jsonArray.any { it.jsonPrimitive.content == "update_soul" })

            val saved = http.newCall(
                Request.Builder().url("$base/api/harness/soul")
                    .post("""{"markdown":"# Favorite Teams\n- Denver Broncos (NFL)"}""".toRequestBody(jsonType))
                    .build()
            ).execute().use { assertEquals(200, it.code); json.parseToJsonElement(it.body!!.string()).jsonObject }
            assertEquals("Denver Broncos", saved["favoriteTeams"]!!.jsonArray.first().jsonPrimitive.content)

            val fetched = http.newCall(Request.Builder().url("$base/api/harness/soul").build()).execute().use {
                assertEquals(200, it.code); json.parseToJsonElement(it.body!!.string()).jsonObject
            }
            assertNotNull(fetched["compactDigest"])
            assertTrue(fetched["compactDigest"]!!.jsonPrimitive.content.contains("Denver Broncos"))
        } finally {
            server.stop()
        }
    }
}
