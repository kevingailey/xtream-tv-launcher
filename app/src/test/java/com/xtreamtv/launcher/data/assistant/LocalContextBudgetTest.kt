package com.xtreamtv.launcher.data.assistant

import com.xtreamtv.launcher.data.harness.DeepLinkShortcut
import com.xtreamtv.launcher.data.harness.LiveSportsGame
import com.xtreamtv.launcher.data.harness.SoulProfileParser
import com.xtreamtv.launcher.data.harness.SportsMatchSuggestion
import com.xtreamtv.launcher.data.harness.TvRoutine
import com.xtreamtv.launcher.data.harness.TvWebhook
import com.xtreamtv.launcher.data.model.EpgProgram
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.TailscaleTvPeer
import com.xtreamtv.launcher.data.model.TvAppInfo
import com.xtreamtv.launcher.data.web.RemoteNowPlaying
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalContextBudgetTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `LocalToolShortlister covers all 36 tools within MAX_LOCAL_TOOLS 14`() {
        val cases = mapOf(
            "change_channel" to "put on ESPN",
            "playback_control" to "mute the TV",
            "search_guide" to "when is Jeopardy on tonight",
            "find_live_sports" to "what's the Celtics score",
            "what_did_they_say" to "what did they just say",
            "recall_history" to "what channel was I watching earlier",
            "previous_channel" to "go back to the last channel",
            "toggle_favorite" to "add ESPN to favorites",
            "whats_on_favorites" to "what's on my favorites",
            "restart_show" to "restart this show from the start",
            "get_game_stats" to "box score and passing leaders for Chiefs",
            "catch_me_up" to "catch me up on what happened",
            "pin_game_score" to "pin the Nuggets game score to the corner",
            "set_reminder" to "remind me when Sunday Night Football starts",
            "list_reminders" to "what reminders do I have",
            "cancel_reminder" to "forget reminding me about South Park",
            "watch_automation" to "switch to the Celtics game if it's within 3 points late",
            "sleep_timer" to "sleep when the game finishes",
            "search_vod" to "do we have Blade Runner 2049",
            "play_vod" to "put on True Detective",
            "tv_intelligence" to "recommend something to watch tonight",
            "jump_to_moment" to "previous big play",
            "list_apps" to "what apps are installed",
            "launch_app" to "open Netflix",
            "play_in_app" to "search Dune on HBO Max",
            "open_deep_link" to "open deep link channels://tv/101",
            "run_shortcut" to "run shortcut MLB Live Game",
            "toggle_ai_cc" to "turn on AI subtitles",
            "tv_power" to "wake the TV with hdmi",
            "player_settings" to "switch audio to night mode",
            "control_other_tv" to "turn off the bedroom tv",
            "run_routine" to "start News Brief mode",
            "call_webhook" to "dim the living room lights webhook",
            "device_network" to "kill background apps and check connection health",
            "update_soul" to "add NCAAF to my favorite leagues",
            "web_lookup" to "what's the weather in Denver"
        )
        assertEquals(36, cases.size)
        for ((expectedTool, utterance) in cases) {
            val selected = LocalToolShortlister.selectToolNames(utterance)
            assertTrue("Expected <= 14 tools for '$utterance', got ${selected.size}: $selected", selected.size <= LocalToolShortlister.MAX_LOCAL_TOOLS)
            assertTrue("Expected '$expectedTool' in shortlist for '$utterance', got $selected", expectedTool in selected)
        }
    }

    @Test
    fun `AssistantHarness shortlists local tools omits irrelevant static lists and keeps cloud at 36 tools`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/v1").toString().trimEnd('/')
            var seenLocalToolCount = -1
            var seenLocalSys = ""

            val apps = (1..18).map { TvAppInfo("com.app.$it", "App$it", true) }
            val shortcuts = (1..15).map { DeepLinkShortcut("s$it", "Shortcut$it", uriTemplate = "app://s$it") }
            val routines = (1..10).map { TvRoutine("r$it", "Routine$it", steps = emptyList()) }
            val webhooks = (1..10).map { TvWebhook("w$it", "Hook$it", url = "http://127.0.0.1/h$it") }
            val peers = (1..8).map { TailscaleTvPeer("p$it", "peer-$it", ip = "100.64.0.$it", online = true, webUrl = "http://100.64.0.$it:8765") }

            val localHarness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = ShowReminderStore(null),
                settingsProvider = {
                    LauncherSettings(assistantBaseUrl = base, assistantChatModel = LocalLlmManager.LOCAL_MODEL_ID, assistantTtsModel = "")
                },
                channelsProvider = { emptyList() },
                hydrateChannels = { it },
                nowPlayingProvider = { RemoteNowPlaying(isPlaying = true, title = "ESPN") },
                onTuneChannel = {},
                onListApps = { apps },
                onListShortcuts = { shortcuts },
                onListRoutines = { routines },
                onListWebhooks = { webhooks },
                onListTvPeers = { peers },
                onLocalChatCompletion = { messages, tools ->
                    seenLocalToolCount = tools.size
                    seenLocalSys = messages[0].jsonObject["content"]!!.jsonPrimitive.content
                    Result.success(ChatCompletionChoice("It's tied 21-21.", emptyList(), buildJsonObject { put("role", "assistant") }))
                },
                enableLocalFastPath = false
            )

            // Sports query: should shortlist <=14 tools AND omit apps/shortcuts/routines/webhooks/peers
            localHarness.handleTextTurn("what's the score?", synthesizeTts = false)
            assertTrue("Expected <=14 local tools, got $seenLocalToolCount", seenLocalToolCount in 1..14)
            assertFalse(seenLocalSys.contains("Installed apps:"))
            assertFalse(seenLocalSys.contains("Saved deep-link shortcuts:"))
            assertFalse(seenLocalSys.contains("Saved routines:"))
            assertFalse(seenLocalSys.contains("Saved webhooks:"))
            assertFalse(seenLocalSys.contains("Other online TVs on tailnet:"))

            // App launch query: should include Installed apps (capped at 12)
            localHarness.handleTextTurn("open Netflix", synthesizeTts = false)
            assertTrue("Expected Installed apps line for app query", seenLocalSys.contains("Installed apps:"))
            assertFalse("Expected local apps list capped at 12", seenLocalSys.contains("App15"))

            // Cloud mode keeps all 36 tools + static lists
            val cloudHarness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = ShowReminderStore(null),
                settingsProvider = {
                    LauncherSettings(assistantBaseUrl = base, assistantChatModel = "gpt-4o-mini", assistantTtsModel = "")
                },
                channelsProvider = { emptyList() },
                hydrateChannels = { it },
                nowPlayingProvider = { RemoteNowPlaying(isPlaying = true, title = "ESPN") },
                onTuneChannel = {},
                onListApps = { apps },
                onListShortcuts = { shortcuts },
                enableLocalFastPath = false
            )
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"role":"assistant","content":"Done."}}]}"""))
            cloudHarness.handleTextTurn("what's the score?", synthesizeTts = false)
            val req = json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
            assertEquals(36, req["tools"]!!.jsonArray.size)
            assertTrue(req["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonPrimitive.content.contains("Installed apps:"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `AssistantHarness compacts local tool outputs enforces 2 rounds and caps local history`() = runTest {
        val now = 1_700_000_000_000L
        val channels = (1..20).map { i ->
            LiveChannel(
                streamId = "s$i",
                number = "$i",
                name = "Sports Channel $i",
                guidePrograms = listOf(
                    EpgProgram(
                        id = "p$i",
                        title = "Championship Showdown Part $i With A Very Long Title",
                        description = "Detailed program description ".repeat(10),
                        startTimeMs = now + i * 60_000L,
                        endTimeMs = now + (i + 60) * 60_000L
                    )
                )
            )
        }
        val games = (1..12).map { i ->
            SportsMatchSuggestion(
                game = LiveSportsGame("NFL", "g$i", "T$i @ H$i", "Team $i at Home $i", "in", "Q4 1:00", "Home$i", "21", "Away$i", "17", listOf("CBS", "FOX")),
                matchedChannels = listOf("s$i" to "Sports Channel $i"),
                suggestedApps = listOf("Paramount+", "NFL")
            )
        }
        val apps = (1..30).map { TvAppInfo("com.very.long.package.name.app$it", "App$it", true) }
        val shortcuts = (1..25).map { DeepLinkShortcut("sc$it", "Shortcut$it", description = "Desc".repeat(20), uriTemplate = "app://deep/$it") }

        var roundsSeen = 0
        val capturedToolOutputs = mutableListOf<String>()
        var capturedHistoryCount = -1
        var capturedFirstHistLen = 0

        val harness = AssistantHarness(
            client = OpenAiAssistantClient(),
            reminderStore = ShowReminderStore(null),
            settingsProvider = { LauncherSettings(assistantChatModel = LocalLlmManager.LOCAL_MODEL_ID, assistantTtsModel = "") },
            channelsProvider = { channels },
            hydrateChannels = { it },
            nowPlayingProvider = { RemoteNowPlaying(isPlaying = true, title = "ESPN") },
            onTuneChannel = {},
            onListApps = { apps },
            onListShortcuts = { shortcuts },
            onFindLiveSports = { _, _, _ -> games },
            onRecallHistory = { _, _, _ ->
                Result.success(buildJsonObject {
                    put("ok", true)
                    put("count", 15)
                    put("hits", JsonArray((1..15).map { idx ->
                        buildJsonObject {
                            put("channelName", "ESPN $idx")
                            put("text", "Very long transcript line repeated ".repeat(8))
                        }
                    }))
                })
            },
            nowMsProvider = { now },
            onLocalChatCompletion = { messages, _ ->
                roundsSeen++
                messages.filter { it.jsonObject["role"]?.jsonPrimitive?.content == "tool" }.forEach {
                    capturedToolOutputs.add(it.jsonObject["content"]!!.jsonPrimitive.content)
                }
                if (roundsSeen == 1 && messages.size > 2) {
                    capturedHistoryCount = messages.size - 2 // minus system & current user
                    capturedFirstHistLen = messages[1].jsonObject["content"]!!.jsonPrimitive.content.length
                }
                if (roundsSeen == 1) {
                    Result.success(
                        ChatCompletionChoice(
                            content = null,
                            toolCalls = listOf(
                                ChatToolCall("c1", "search_guide", """{"query":"Showdown"}"""),
                                ChatToolCall("c2", "find_live_sports", """{"league":"nfl"}"""),
                                ChatToolCall("c3", "list_apps", """{}"""),
                                ChatToolCall("c4", "recall_history", """{"kind":"quote","query":"line"}""")
                            ),
                            rawMessage = buildJsonObject {
                                put("role", "assistant")
                                put("content", "")
                                put("tool_calls", JsonArray(emptyList()))
                            }
                        )
                    )
                } else {
                    // Attempt another tool call on round 2 — loop MUST stop at MAX_LOCAL_TOOL_ROUNDS = 2
                    Result.success(
                        ChatCompletionChoice(
                            content = null,
                            toolCalls = listOf(ChatToolCall("c5", "search_guide", """{"query":"Again"}""")),
                            rawMessage = buildJsonObject {
                                put("role", "assistant")
                                put("content", "")
                            }
                        )
                    )
                }
            },
            enableLocalFastPath = false
        )

        harness.handleTextTurn("what apps are installed and show me sports guide and recall line", synthesizeTts = false)
        assertEquals("Local mode must stop at MAX_LOCAL_TOOL_ROUNDS = 2", 2, roundsSeen)
        assertTrue("Expected 4 tool outputs captured", capturedToolOutputs.size >= 4)
        for (out in capturedToolOutputs) {
            assertTrue("Expected tool output <= 1100 chars, got ${out.length}: ${out.take(120)}", out.length <= AssistantHarness.MAX_LOCAL_TOOL_OUTPUT_CHARS)
            assertTrue("Expected valid JSON tool output", runCatching { json.parseToJsonElement(out).jsonObject }.isSuccess)
        }
        assertTrue("list_apps local output should use compact appNames", capturedToolOutputs.any { it.contains("appNames") && !it.contains("com.very.long.package") })

        // Verify local history cap (2 turns max, each <= 160 chars) & pre-flight context guard
        roundsSeen = 0
        val conv = mutableListOf<JsonObject>(
            buildJsonObject {
                put("role", "system")
                put("content", "System prompt\nRecent: A → B → C\nLive captions (last 25s): " + "blah ".repeat(40))
            },
            buildJsonObject { put("role", "user"); put("content", "older question " + "x".repeat(300)) },
            buildJsonObject { put("role", "assistant"); put("content", "older answer " + "y".repeat(300)) },
            buildJsonObject { put("role", "user"); put("content", "current question") },
            buildJsonObject { put("role", "tool"); put("tool_call_id", "t1"); put("content", """{"ok":true,"summary":"${"z".repeat(1000)}"}""") }
        )
        harness.enforceLocalContextBudget(conv, JsonArray(emptyList()), hasImage = true, maxContextTokens = 650)
        assertTrue("Current user message must be preserved", conv.any { it["content"]?.jsonPrimitive?.content == "current question" })
        assertFalse("Old history should be dropped under tight budget", conv.any { it["content"]?.jsonPrimitive?.content?.startsWith("older question") == true })
        assertFalse("Live captions tail should be stripped under tight budget", conv[0]["content"]!!.jsonPrimitive.content.contains("Live captions (last 25s):"))
        val trimmedTool = conv.first { it["role"]?.jsonPrimitive?.content == "tool" }["content"]!!.jsonPrimitive.content
        assertTrue("Tool content should be tightened <= 550 chars under tight budget (got ${trimmedTool.length})", trimmedTool.length <= 550)
        assertEquals(6144, LocalLlmManager.CONTEXT_SIZE)
    }

    @Test
    fun `AssistantHarness runs Vision-to-Text and Zero-Tool Round-2 Synthesizer subagents on local turns`() = runTest {
        val visionSubagentCalls = mutableListOf<Pair<JsonArray, Int>>()
        var mainCalls = 0
        var sawImageInMain = true
        var mainUserText = ""

        val visionHarness = AssistantHarness(
            client = OpenAiAssistantClient(),
            reminderStore = ShowReminderStore(null),
            settingsProvider = { LauncherSettings(assistantChatModel = LocalLlmManager.LOCAL_MODEL_ID, assistantTtsModel = "") },
            channelsProvider = { emptyList() },
            hydrateChannels = { it },
            nowPlayingProvider = { RemoteNowPlaying(isPlaying = true, title = "ESPN") },
            onTuneChannel = {},
            isLocalVisionReadyProvider = { true },
            onCaptureLocalVisionFrame = { "data:image/jpeg;base64,FRAME123" },
            onLocalSubagentCompletion = { msgs, maxTok ->
                visionSubagentCalls.add(msgs to maxTok)
                Result.success(
                    ChatCompletionChoice(
                        "ESPN scorebug shows DEN 24, KC 21 with 2:14 left in Q4.",
                        emptyList(),
                        buildJsonObject { put("role", "assistant") }
                    )
                )
            },
            onLocalChatCompletion = { msgs, _ ->
                mainCalls++
                val content = msgs.last().jsonObject["content"]!!
                sawImageInMain = content is JsonArray && content.toString().contains("image_url")
                mainUserText = content.jsonPrimitive.content
                Result.success(ChatCompletionChoice("Broncos lead Chiefs 24 to 21 late in the fourth.", emptyList(), buildJsonObject { put("role", "assistant") }))
            },
            enableLocalFastPath = false
        )

        val vReply = visionHarness.handleTextTurn("what's on screen right now?", synthesizeTts = false)
        assertEquals("Broncos lead Chiefs 24 to 21 late in the fourth.", vReply.reply)
        assertEquals(1, visionSubagentCalls.size)
        assertEquals(80, visionSubagentCalls[0].second)
        assertTrue(visionSubagentCalls[0].first.toString().contains("FRAME123"))
        assertFalse("Main tool-calling turn must receive plain text with zero visual tokens", sawImageInMain)
        assertTrue(mainUserText.startsWith("[Screen: ESPN scorebug shows DEN 24, KC 21"))

        // Subagent #2: Zero-Tool Round-2 Synthesizer skips bloated Round 2 with tool schemas
        var synthCalls = 0
        var synthMaxTokens = 0
        var synthSystem = ""
        var synthUser = ""
        var toolLoopCalls = 0
        val soul = SoulProfileParser.parse("# Assistant Vibe\nPunchy sports-fan tone.")

        val synthHarness = AssistantHarness(
            client = OpenAiAssistantClient(),
            reminderStore = ShowReminderStore(null),
            settingsProvider = { LauncherSettings(assistantChatModel = LocalLlmManager.LOCAL_MODEL_ID, assistantTtsModel = "") },
            channelsProvider = { emptyList() },
            hydrateChannels = { it },
            nowPlayingProvider = { RemoteNowPlaying(isPlaying = true, title = "ESPN") },
            onTuneChannel = {},
            soulProfileProvider = { soul },
            onFindLiveSports = { _, _, _ ->
                listOf(
                    SportsMatchSuggestion(
                        game = LiveSportsGame("NFL", "g1", "KC @ DEN", "Chiefs at Broncos", "in", "Q4 2:14", "Broncos", "24", "Chiefs", "21", listOf("CBS")),
                        matchedChannels = listOf("1" to "CBS"),
                        suggestedApps = emptyList()
                    ),
                    SportsMatchSuggestion(
                        game = LiveSportsGame("NFL", "g2", "DAL @ PHI", "Cowboys at Eagles", "in", "Q3 6:10", "Eagles", "17", "Cowboys", "14", listOf("FOX")),
                        matchedChannels = listOf("2" to "FOX"),
                        suggestedApps = emptyList()
                    ),
                    SportsMatchSuggestion(
                        game = LiveSportsGame("NFL", "g3", "BUF @ MIA", "Bills at Dolphins", "in", "Q2 1:05", "Bills", "10", "Dolphins", "7", listOf("NBC")),
                        matchedChannels = listOf("3" to "NBC"),
                        suggestedApps = emptyList()
                    )
                )
            },
            onLocalSubagentCompletion = { msgs, maxTok ->
                synthCalls++
                synthMaxTokens = maxTok
                synthSystem = msgs[0].jsonObject["content"]!!.jsonPrimitive.content
                synthUser = msgs[1].jsonObject["content"]!!.jsonPrimitive.content
                Result.success(
                    ChatCompletionChoice(
                        "<|tool_call_start|>[junk()]<|tool_call_end|> Broncos lead Chiefs 24 to 21 on CBS with 2:14 left.",
                        emptyList(),
                        buildJsonObject { put("role", "assistant") }
                    )
                )
            },
            onLocalChatCompletion = { _, _ ->
                toolLoopCalls++
                Result.success(
                    ChatCompletionChoice(
                        content = null,
                        toolCalls = listOf(ChatToolCall("tc1", "find_live_sports", """{"league":"nfl"}""")),
                        rawMessage = buildJsonObject { put("role", "assistant"); put("content", "") }
                    )
                )
            },
            enableLocalFastPath = false
        )

        val sReply = synthHarness.handleTextTurn("what NFL games are on?", synthesizeTts = false)
        assertEquals(1, toolLoopCalls)
        assertEquals(1, synthCalls)
        assertEquals(128, synthMaxTokens)
        assertTrue(synthSystem.contains("Punchy sports-fan tone"))
        assertTrue(synthUser.contains("find_live_sports"))
        assertEquals("Broncos lead Chiefs 24 to 21 on CBS with 2:14 left.", sReply.reply)

        // Fallback check: when synthesizer fails, loop falls back cleanly to standard Round 2
        var fallbackLoopCalls = 0
        val fallbackHarness = AssistantHarness(
            client = OpenAiAssistantClient(),
            reminderStore = ShowReminderStore(null),
            settingsProvider = { LauncherSettings(assistantChatModel = LocalLlmManager.LOCAL_MODEL_ID, assistantTtsModel = "") },
            channelsProvider = { emptyList() },
            hydrateChannels = { it },
            nowPlayingProvider = { RemoteNowPlaying(isPlaying = true, title = "ESPN") },
            onTuneChannel = {},
            onFindLiveSports = { _, _, _ ->
                listOf(
                    SportsMatchSuggestion(
                        game = LiveSportsGame("NFL", "g1", "KC @ DEN", "Chiefs at Broncos", "in", "Q4 2:14", "Broncos", "24", "Chiefs", "21", listOf("CBS")),
                        matchedChannels = listOf("1" to "CBS"),
                        suggestedApps = emptyList()
                    ),
                    SportsMatchSuggestion(
                        game = LiveSportsGame("NFL", "g2", "DAL @ PHI", "Cowboys at Eagles", "in", "Q3 6:10", "Eagles", "17", "Cowboys", "14", listOf("FOX")),
                        matchedChannels = listOf("2" to "FOX"),
                        suggestedApps = emptyList()
                    ),
                    SportsMatchSuggestion(
                        game = LiveSportsGame("NFL", "g3", "BUF @ MIA", "Bills at Dolphins", "in", "Q2 1:05", "Bills", "10", "Dolphins", "7", listOf("NBC")),
                        matchedChannels = listOf("3" to "NBC"),
                        suggestedApps = emptyList()
                    )
                )
            },
            onLocalSubagentCompletion = { _, _ -> Result.failure(IllegalStateException("busy")) },
            onLocalChatCompletion = { _, _ ->
                fallbackLoopCalls++
                if (fallbackLoopCalls == 1) {
                    Result.success(
                        ChatCompletionChoice(
                            content = null,
                            toolCalls = listOf(ChatToolCall("tc1", "find_live_sports", """{"league":"nfl"}""")),
                            rawMessage = buildJsonObject { put("role", "assistant"); put("content", "") }
                        )
                    )
                } else {
                    Result.success(ChatCompletionChoice("No Broncos game live right now.", emptyList(), buildJsonObject { put("role", "assistant") }))
                }
            },
            enableLocalFastPath = false
        )
        val fbReply = fallbackHarness.handleTextTurn("what NFL games are on?", synthesizeTts = false)
        assertEquals(2, fallbackLoopCalls)
        assertEquals("No Broncos game live right now.", fbReply.reply)
    }

    @Test
    fun `LocalToolShortlister compactToolsSchema shrinks prompt size while preserving schema keys`() {
        val sampleTools = JsonArray(
            listOf(
                buildJsonObject {
                    put("type", "function")
                    put("function", buildJsonObject {
                        put("name", "search_guide")
                        put("description", "Search the full TV EPG guide across all live channels for shows, movies, teams, or events airing soon.")
                        put("parameters", buildJsonObject {
                            put("type", "object")
                            put("properties", buildJsonObject {
                                put("query", buildJsonObject {
                                    put("type", "string")
                                    put("description", "Show title, channel name, sports team, or keyword to search in the guide.")
                                })
                                put("hours_ahead", buildJsonObject {
                                    put("type", "integer")
                                    put("description", "How many hours ahead from now to search in the schedule.")
                                })
                            })
                            put("required", JsonArray(listOf(kotlinx.serialization.json.JsonPrimitive("query"))))
                        })
                    })
                }
            )
        )
        val rawStr = sampleTools.toString()
        val compacted = LocalToolShortlister.compactToolsSchema(sampleTools)
        val compactStr = compacted.toString()
        assertTrue("Expected >= 40% reduction (raw=${rawStr.length}, compact=${compactStr.length})", compactStr.length <= rawStr.length * 0.6)
        val fn = compacted[0].jsonObject["function"]!!.jsonObject
        assertEquals("search_guide", fn["name"]!!.jsonPrimitive.content)
        val params = fn["parameters"]!!.jsonObject
        assertEquals("string", params["properties"]!!.jsonObject["query"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("integer", params["properties"]!!.jsonObject["hours_ahead"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("query", params["required"]!!.jsonArray[0].jsonPrimitive.content)
    }

    @Test
    fun `LocalVoiceIntentRouter handles explicit guide searches and skips ambiguous requests`() {
        val m1 = LocalVoiceIntentRouter.match("search the guide for SportsCenter", emptyList(), emptyList(), emptyList())
        assertEquals("search_guide", m1?.toolName)
        assertTrue(m1!!.argumentsJson.contains("sportscenter"))

        val m2 = LocalVoiceIntentRouter.match("when is Jeopardy on tonight?", emptyList(), emptyList(), emptyList())
        assertEquals("search_guide", m2?.toolName)
        assertTrue(m2!!.argumentsJson.contains("jeopardy"))

        val m3 = LocalVoiceIntentRouter.match("find Monday Night Football on the guide", emptyList(), emptyList(), emptyList())
        assertEquals("search_guide", m3?.toolName)
        assertTrue(m3!!.argumentsJson.contains("monday night football"))

        // Ambiguous / recommendation questions stay on LLM
        assertEquals(null, LocalVoiceIntentRouter.match("what's worth watching after the Broncos game?", emptyList(), emptyList(), emptyList()))
        assertEquals(null, LocalVoiceIntentRouter.match("is there something good on tonight?", emptyList(), emptyList(), emptyList()))
    }

    @Test
    fun `LocalToolShortlister emits compact single families in deterministic order`() {
        val guideTools = LocalToolShortlister.selectToolNames("when is Jeopardy on")
        assertTrue("Expected compact guide family (<=5), got $guideTools", guideTools.size <= 5)
        assertEquals(listOf("search_guide", "set_reminder", "change_channel"), guideTools.toList())

        val fullReversed = JsonArray(
            listOf("change_channel", "find_live_sports", "set_reminder", "search_guide").map { n ->
                buildJsonObject {
                    put("type", "function")
                    put("function", buildJsonObject { put("name", n) })
                }
            }
        )
        val filtered = LocalToolShortlister.filterToolsSchema(fullReversed, guideTools)
        val orderedNames = filtered.map { it.jsonObject["function"]!!.jsonObject["name"]!!.jsonPrimitive.content }
        assertEquals(listOf("search_guide", "set_reminder", "change_channel"), orderedNames)
    }

    @Test
    fun `AssistantHarness local-to-cloud failover survives history trimming without index crash`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/v1").toString().trimEnd('/')
            var cloudSawUserPrompt = ""
            val harness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = ShowReminderStore(null),
                settingsProvider = {
                    LauncherSettings(
                        assistantBaseUrl = base,
                        assistantApiKey = "sk-test",
                        assistantChatModel = "gpt-4o-mini",
                        assistantSmartRouting = true,
                        assistantTtsModel = ""
                    )
                },
                channelsProvider = { emptyList() },
                hydrateChannels = { it },
                nowPlayingProvider = { RemoteNowPlaying(isPlaying = true, title = "ESPN") },
                onTuneChannel = {},
                enableLocalFastPath = false,
                onLocalChatCompletion = { _, _ -> Result.failure(IllegalStateException("timeout")) }
            )
            // Seed history so trimming mutates indices
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"role":"assistant","content":"Previous answer."}}]}"""))
            harness.handleTextTurn("Explain the rules of curling in great detail please", synthesizeTts = false)

            // Next call fails locally and fails over to cloud
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"role":"assistant","content":"Cloud fallback worked."}}]}"""))
            val reply = harness.handleTextTurn("what did they just say about the playoffs", synthesizeTts = false)
            // Ignore first request
            server.takeRequest()
            val req2 = server.takeRequest()
            cloudSawUserPrompt = req2.body.readUtf8()
            assertTrue("Expected valid reply from either local or cloud: ${reply.reply}", reply.reply.isNotBlank())
            assertTrue("Expected user prompt preserved", cloudSawUserPrompt.contains("playoffs"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `CatchMeUpService quality gate rejects fragments and accepts real recaps`() {
        assertTrue(com.xtreamtv.launcher.data.harness.CatchMeUpService.isLowQualitySummary("MISS 97%, MISS 8-24."))
        assertTrue(com.xtreamtv.launcher.data.harness.CatchMeUpService.isLowQualitySummary("Short."))
        assertTrue(com.xtreamtv.launcher.data.harness.CatchMeUpService.isLowQualitySummary("DEN 21, KC 17, 4TH 2:14"))
        assertFalse(
            com.xtreamtv.launcher.data.harness.CatchMeUpService.isLowQualitySummary(
                "Denver leads Kansas City 21 to 17 late in the fourth quarter. The Broncos just intercepted a pass near midfield."
            )
        )
    }

    @Test
    fun `AssistantHarness buildLocalWarmupSpec stays stable across nowPlaying and changes with SOUL, prompt, and date`() {
        var customPrompt = ""
        var nowPlaying = RemoteNowPlaying(isPlaying = true, title = "ESPN", subtitle = "SportsCenter")
        var soul = com.xtreamtv.launcher.data.harness.SoulProfile(favoriteTeams = listOf("Broncos"))

        val harness = AssistantHarness(
            client = OpenAiAssistantClient(),
            reminderStore = ShowReminderStore(null),
            settingsProvider = { LauncherSettings(assistantCustomPrompt = customPrompt) },
            channelsProvider = { emptyList() },
            hydrateChannels = { it },
            nowPlayingProvider = { nowPlaying },
            onTuneChannel = {},
            soulProfileProvider = { soul }
        )

        val day1Morning = 1_767_268_800_000L // 2026-01-01 ~12:00 UTC
        val day1Evening = day1Morning + 3_600_000L * 4
        val day2 = day1Morning + 86_400_000L

        val spec1 = harness.buildLocalWarmupSpec(day1Morning)
        nowPlaying = RemoteNowPlaying(isPlaying = true, title = "HBO", subtitle = "Dune")
        val spec2 = harness.buildLocalWarmupSpec(day1Evening)

        assertEquals(spec1.systemPrompt, spec2.systemPrompt)
        assertEquals(spec1.tools.toString(), spec2.tools.toString())
        assertEquals(spec1.cacheKey, spec2.cacheKey)
        val toolNames = spec1.tools.map { it.jsonObject["function"]!!.jsonObject["name"]!!.jsonPrimitive.content }
        assertEquals(LocalToolShortlister.CORE_TOOLS, toolNames)

        // Changing calendar date invalidates cacheKey
        val specNextDay = harness.buildLocalWarmupSpec(day2)
        assertTrue("Expected cacheKey to change across date boundary", specNextDay.cacheKey != spec1.cacheKey)

        // Changing SOUL.md invalidates cacheKey
        soul = com.xtreamtv.launcher.data.harness.SoulProfile(favoriteTeams = listOf("Nuggets"))
        val specSoulChanged = harness.buildLocalWarmupSpec(day1Morning)
        assertTrue("Expected cacheKey to change when SOUL changes", specSoulChanged.cacheKey != spec1.cacheKey)

        // Changing custom prompt invalidates cacheKey
        customPrompt = "Prefer brief answers."
        val specPromptChanged = harness.buildLocalWarmupSpec(day1Morning)
        assertTrue("Expected cacheKey to change when custom prompt changes", specPromptChanged.cacheKey != specSoulChanged.cacheKey)
    }

    @Test
    fun `LocalLlmManager buildSlotFileName produces safe hash and tracks model identity`() {
        val dir = java.nio.file.Files.createTempDirectory("slot_name_test").toFile()
        try {
            val f1 = java.io.File(dir, "lfm2.5-vl-450m.gguf").apply {
                writeBytes(ByteArray(128))
                setLastModified(1_700_000_000_000L)
            }
            val n1 = LocalLlmManager.buildSlotFileName(f1, "keyA")
            assertTrue("Expected sys_<16hex>.slot, got $n1", Regex("""^sys_[0-9a-f]{16}\.slot$""").matches(n1))
            assertFalse(n1.contains('/'))
            assertFalse(n1.contains('\\'))
            assertEquals(n1, LocalLlmManager.buildSlotFileName(f1, "keyA"))
            assertTrue(n1 != LocalLlmManager.buildSlotFileName(f1, "keyB"))

            f1.setLastModified(1_700_000_010_000L)
            assertTrue("Expected mtime change to alter slot filename", n1 != LocalLlmManager.buildSlotFileName(f1, "keyA"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `LocalLlmManager postSlotAction sends expected save and restore requests`() {
        val server = MockWebServer()
        server.start()
        try {
            val client = okhttp3.OkHttpClient()
            val base = server.url("").toString().trimEnd('/')

            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id_slot":0,"filename":"sys_0123456789abcdef.slot"}"""))
            assertTrue(LocalLlmManager.postSlotAction(client, base, "save", "sys_0123456789abcdef.slot"))
            val saveReq = server.takeRequest()
            assertEquals("POST", saveReq.method)
            assertEquals("/slots/0?action=save", saveReq.path)
            assertEquals("""{"filename":"sys_0123456789abcdef.slot"}""", saveReq.body.readUtf8())

            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id_slot":0,"filename":"sys_0123456789abcdef.slot"}"""))
            assertTrue(LocalLlmManager.postSlotAction(client, base, "restore", "sys_0123456789abcdef.slot"))
            val restoreReq = server.takeRequest()
            assertEquals("POST", restoreReq.method)
            assertEquals("/slots/0?action=restore", restoreReq.path)
            assertEquals("""{"filename":"sys_0123456789abcdef.slot"}""", restoreReq.body.readUtf8())

            server.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":"failed"}"""))
            assertFalse(LocalLlmManager.postSlotAction(client, base, "restore", "sys_0123456789abcdef.slot"))

            // Reject unsafe filenames containing path separators
            assertFalse(LocalLlmManager.postSlotAction(client, base, "restore", "../evil.slot"))
            assertEquals(3, server.requestCount)
        } finally {
            server.shutdown()
        }
    }
}
