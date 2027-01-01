package com.xtreamtv.launcher.data.harness

import com.xtreamtv.launcher.data.assistant.AssistantHarness
import com.xtreamtv.launcher.data.assistant.LocalVoiceIntentRouter
import com.xtreamtv.launcher.data.assistant.OpenAiAssistantClient
import com.xtreamtv.launcher.data.assistant.ShowReminderStore
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.TvAppInfo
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
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class FastPathRoutinesPinTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val channels = listOf(
        LiveChannel("10", "206", "ESPN HD"),
        LiveChannel("20", "200", "CNN")
    )
    private val apps = listOf(
        TvAppInfo("com.netflix.ninja", "Netflix", true),
        TvAppInfo("com.disney.disneyplus", "Disney+", true),
        TvAppInfo("com.espn.gtv", "ESPN", true)
    )
    private val routines = TvRoutineStore.defaultRoutines()

    @Test
    fun `LocalVoiceIntentRouter matches simple commands and avoids conversational queries`() {
        assertEquals("change_channel", LocalVoiceIntentRouter.match("Switch to ESPN", channels, apps, routines)?.toolName)
        assertEquals("previous_channel", LocalVoiceIntentRouter.match("Previous channel", channels, apps, routines)?.toolName)
        assertEquals("toggle_ai_cc", LocalVoiceIntentRouter.match("Turn AI captions on", channels, apps, routines)?.toolName)
        assertEquals("tv_power", LocalVoiceIntentRouter.match("Turn off the TV", channels, apps, routines)?.toolName)
        assertEquals("playback_control", LocalVoiceIntentRouter.match("Volume up 3", channels, apps, routines)?.toolName)
        assertEquals("playback_control", LocalVoiceIntentRouter.match("Pause", channels, apps, routines)?.toolName)
        assertEquals("sleep_timer", LocalVoiceIntentRouter.match("Sleep timer 30 minutes", channels, apps, routines)?.toolName)
        assertEquals("launch_app", LocalVoiceIntentRouter.match("Open Netflix", channels, apps, routines)?.toolName)
        assertEquals("run_routine", LocalVoiceIntentRouter.match("Bedtime", channels, apps, routines)?.toolName)
        assertEquals("run_routine", LocalVoiceIntentRouter.match("Run game night mode", channels, apps, routines)?.toolName)
        assertEquals("pin_game_score", LocalVoiceIntentRouter.match("Unpin scores", channels, apps, routines)?.toolName)

        // Safety: multi-clause, conversational, and unknown channels fall through to LLM
        assertEquals("find_live_sports", LocalVoiceIntentRouter.match("What live games are on?", channels, apps, routines)?.toolName)
        assertNull(LocalVoiceIntentRouter.match("Switch to ESPN and then set a reminder", channels, apps, routines))
        assertNull(LocalVoiceIntentRouter.match("Tell me a joke about ESPN", channels, apps, routines))
        assertNull(LocalVoiceIntentRouter.match("Switch to Mars TV", channels, apps, routines))
    }

    @Test
    fun `LocalVoiceIntentRouter matches expanded tier-0 commands and safe read-only queries`() {
        val hooks = listOf(TvWebhook("game_lights", "Game Lights", "http://127.0.0.1/lights"))

        // Expanded channel tuning
        val ch1 = LocalVoiceIntentRouter.match("Change the channel to ESPN", channels, apps, routines, hooks)
        assertEquals("change_channel", ch1?.toolName)
        assertEquals("espn", json.parseToJsonElement(ch1!!.argumentsJson).jsonObject.getValue("query").jsonPrimitive.content)

        assertEquals("change_channel", LocalVoiceIntentRouter.match("Switch the channel to CNN", channels, apps, routines, hooks)?.toolName)
        assertEquals("change_channel", LocalVoiceIntentRouter.match("Put ESPN on", channels, apps, routines, hooks)?.toolName)
        assertEquals("change_channel", LocalVoiceIntentRouter.match("Switch to ESPN", channels, apps, routines, hooks)?.toolName)
        assertEquals("launch_app", LocalVoiceIntentRouter.match("Open ESPN", channels, apps, routines, hooks)?.toolName)
        assertEquals("change_channel", LocalVoiceIntentRouter.match("Channel 206", channels, apps, routines, hooks)?.toolName)
        assertEquals("playback_control", LocalVoiceIntentRouter.match("Channel up", channels, apps, routines, hooks)?.toolName)
        assertEquals("playback_control", LocalVoiceIntentRouter.match("Channel down", channels, apps, routines, hooks)?.toolName)

        // Native CC, caption styling, language
        val natCc = LocalVoiceIntentRouter.match("Turn on native captions", channels, apps, routines, hooks)
        assertEquals("player_settings", natCc?.toolName)
        assertEquals(true, json.parseToJsonElement(natCc!!.argumentsJson).jsonObject.getValue("native_cc").jsonPrimitive.boolean)

        val size = LocalVoiceIntentRouter.match("Make captions large", channels, apps, routines, hooks)
        assertEquals("LARGE", json.parseToJsonElement(size!!.argumentsJson).jsonObject.getValue("caption_size").jsonPrimitive.content)

        val color = LocalVoiceIntentRouter.match("Set caption color to yellow", channels, apps, routines, hooks)
        assertEquals("YELLOW", json.parseToJsonElement(color!!.argumentsJson).jsonObject.getValue("caption_color").jsonPrimitive.content)

        val pos = LocalVoiceIntentRouter.match("Move captions to top", channels, apps, routines, hooks)
        assertEquals("TOP", json.parseToJsonElement(pos!!.argumentsJson).jsonObject.getValue("caption_position").jsonPrimitive.content)

        val lang = LocalVoiceIntentRouter.match("Switch audio to Spanish", channels, apps, routines, hooks)
        assertEquals("spanish", json.parseToJsonElement(lang!!.argumentsJson).jsonObject.getValue("audio_language").jsonPrimitive.content)

        // Network / Tailscale / Reminders / Score / Pin / Highlights / Webhooks
        val wifi = LocalVoiceIntentRouter.match("Check wifi status", channels, apps, routines, hooks)
        assertEquals("device_network", wifi?.toolName)
        assertEquals("wifi_status", json.parseToJsonElement(wifi!!.argumentsJson).jsonObject.getValue("action").jsonPrimitive.content)

        val ts = LocalVoiceIntentRouter.match("Tailscale status", channels, apps, routines, hooks)
        assertEquals("tailscale_status", json.parseToJsonElement(ts!!.argumentsJson).jsonObject.getValue("action").jsonPrimitive.content)

        val tsOn = LocalVoiceIntentRouter.match("Connect Tailscale", channels, apps, routines, hooks)
        assertEquals("tailscale_connect", json.parseToJsonElement(tsOn!!.argumentsJson).jsonObject.getValue("action").jsonPrimitive.content)

        assertEquals("list_reminders", LocalVoiceIntentRouter.match("Show my reminders", channels, apps, routines, hooks)?.toolName)

        val score = LocalVoiceIntentRouter.match("What is the Broncos score?", channels, apps, routines, hooks)
        assertEquals("find_live_sports", score?.toolName)
        assertEquals("broncos", json.parseToJsonElement(score!!.argumentsJson).jsonObject.getValue("team").jsonPrimitive.content)

        val pin = LocalVoiceIntentRouter.match("Pin the Nuggets score", channels, apps, routines, hooks)
        assertEquals("pin_game_score", pin?.toolName)
        assertEquals("nuggets", json.parseToJsonElement(pin!!.argumentsJson).jsonObject.getValue("query").jsonPrimitive.content)

        assertEquals("jump_to_moment", LocalVoiceIntentRouter.match("Next highlight", channels, apps, routines, hooks)?.toolName)

        val hook = LocalVoiceIntentRouter.match("Trigger game lights webhook", channels, apps, routines, hooks)
        assertEquals("call_webhook", hook?.toolName)
        assertEquals("Game Lights", json.parseToJsonElement(hook!!.argumentsJson).jsonObject.getValue("name").jsonPrimitive.content)

        // Direct read-only queries promoted to tier-0
        assertEquals("get_game_stats", LocalVoiceIntentRouter.match("What is the score?", channels, apps, routines, hooks)?.toolName)
        assertEquals("find_live_sports", LocalVoiceIntentRouter.match("What live games are on?", channels, apps, routines, hooks)?.toolName)
        assertEquals("now_playing_status", LocalVoiceIntentRouter.match("What's playing?", channels, apps, routines, hooks)?.toolName)
        assertEquals("what_did_they_say", LocalVoiceIntentRouter.match("What did they just say?", channels, apps, routines, hooks)?.toolName)
        assertEquals("catch_me_up", LocalVoiceIntentRouter.match("Catch me up on what I missed", channels, apps, routines, hooks)?.toolName)

        // Still reject truly conversational/open-ended questions
        assertNull(LocalVoiceIntentRouter.match("Why did the coach punt on fourth down?", channels, apps, routines, hooks))
        assertNull(LocalVoiceIntentRouter.match("What should I watch after dinner?", channels, apps, routines, hooks))
    }

    @Test
    fun `AssistantHarness runs expanded tier-0 commands with zero LLM calls`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/v1").toString().trimEnd('/')
            var localCalls = 0
            var tuned = ""
            val game = LiveSportsGame("NFL", "g1", "DEN @ KC", "Broncos at Chiefs", "in", "Q4 2:14", "Chiefs", "21", "Broncos", "24", listOf("CBS"))
            val harness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = ShowReminderStore(null),
                settingsProvider = {
                    LauncherSettings(
                        assistantBaseUrl = base,
                        assistantChatModel = "gpt-4o-mini",
                        assistantTtsModel = "",
                        assistantSmartRouting = true
                    )
                },
                channelsProvider = { channels },
                hydrateChannels = { it },
                nowPlayingProvider = { RemoteNowPlaying() },
                onTuneChannel = { tuned = it.name },
                onFindLiveSports = { _, _, _ -> listOf(SportsMatchSuggestion(game, listOf("10" to "ESPN HD"), emptyList())) },
                onLocalChatCompletion = { _, _ ->
                    localCalls++
                    error("Local LLM should not be called for Tier-0 commands")
                },
                enableLocalFastPath = true
            )

            val r1 = harness.handleTextTurn("Change the channel to ESPN", synthesizeTts = false)
            assertEquals("ESPN HD", tuned)
            assertEquals("Switched to ESPN HD.", r1.reply)

            val r2 = harness.handleTextTurn("What is the Broncos score?", synthesizeTts = false)
            assertTrue(r2.reply.contains("Broncos 24 - Chiefs 21"))

            assertEquals(0, localCalls)
            assertEquals(0, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `AssistantHarness fast-path executes with zero LLM calls`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/v1").toString().trimEnd('/')
            var tunedName = ""
            var aiCc: Boolean? = null
            var ranRoutine = ""
            var pinnedAction = ""
            val harness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = ShowReminderStore(null),
                settingsProvider = { LauncherSettings(assistantBaseUrl = base, assistantChatModel = "gpt-4o-mini", assistantTtsModel = "") },
                channelsProvider = { channels },
                hydrateChannels = { it },
                nowPlayingProvider = { RemoteNowPlaying() },
                onTuneChannel = { ch -> tunedName = ch.name },
                onToggleAiCc = { en -> aiCc = en },
                onListApps = { apps },
                onListRoutines = { routines },
                onRunRoutine = { q ->
                    ranRoutine = q
                    RoutineRunResult(true, q, "Bedtime", listOf("AI CC on"), "Ran Bedtime: AI CC on")
                },
                onPinGameScore = { _, act ->
                    pinnedAction = act
                    Result.success("Cleared pinned scores")
                },
                enableLocalFastPath = true
            )

            val r1 = harness.handleTextTurn("Switch to ESPN", synthesizeTts = false)
            assertEquals("ESPN HD", tunedName)
            assertEquals("Switched to ESPN HD.", r1.reply)

            val r2 = harness.handleTextTurn("Please turn on AI captions!", synthesizeTts = false)
            assertEquals(true, aiCc)
            assertEquals("AI subtitles shown.", r2.reply)

            val r3 = harness.handleTextTurn("Bedtime", synthesizeTts = false)
            assertEquals("bedtime", ranRoutine)
            assertEquals("Ran Bedtime: AI CC on.", r3.reply)

            val r4 = harness.handleTextTurn("Clear pinned scores", synthesizeTts = false)
            assertEquals("clear", pinnedAction)
            assertEquals("Cleared pinned scores.", r4.reply)

            assertEquals(0, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `TvRoutineStore persists custom routines and includes built-ins`() {
        val tempFile = File.createTempFile("tv_routines_test", ".json")
        tempFile.deleteOnExit()
        try {
            val s1 = TvRoutineStore(tempFile)
            assertEquals(4, s1.listAll().size)
            assertNotNull(s1.findMatching("bedtime"))

            val saved = s1.upsertCustom(
                name = "Sunday Football",
                description = "Wake TV and jump to sports",
                steps = listOf(RoutineStep("wake_tv"), RoutineStep("tune_best_sports"))
            ).getOrThrow()
            assertEquals("custom_sunday_football", saved.id)

            val s2 = TvRoutineStore(tempFile)
            assertNotNull(s2.findMatching("Sunday Football"))
            assertTrue(s2.deleteCustom(saved.id))
            assertNull(s2.findMatching("Sunday Football"))
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun `web server exposes routines and pinned score endpoints`() {
        val routineStore = TvRoutineStore(null)
        val pinned = mutableListOf<LiveSportsGame>()
        val sampleGame = LiveSportsGame("NBA", "g1", "MIN @ DEN", "Wolves at Nuggets", "in", "2:10 - 4th", "Nuggets", "99", "Timberwolves", "97", listOf("ESPN"))

        val server = LocalWebSettingsServer(
            settingsStore = InMemorySettingsStore(),
            preferredPorts = 0..0,
            onListRoutines = { routineStore.listAll() },
            onUpsertRoutine = { n, d, st, id -> routineStore.upsertCustom(n, d, st, id) },
            onDeleteRoutine = { id -> routineStore.deleteCustom(id) },
            onRunRoutine = { q -> RoutineRunResult(true, q, q, listOf("done"), "Ran $q") },
            onPinnedScoreGames = { pinned.toList() },
            onPinGameScore = { _, act ->
                if (act == "clear") {
                    pinned.clear()
                    Result.success("Cleared")
                } else {
                    pinned.clear()
                    pinned.add(sampleGame)
                    Result.success("Pinned")
                }
            }
        )
        val port = server.start()
        try {
            val base = "http://127.0.0.1:$port"

            val listResp = json.parseToJsonElement(httpGet("$base/api/harness/routines").body).jsonObject
            assertEquals(4, listResp.getValue("routines").jsonArray.size)

            val runResp = httpPostJson("$base/api/harness/routines/run", """{"routine":"bedtime"}""")
            assertEquals(200, runResp.code)
            assertTrue(json.parseToJsonElement(runResp.body).jsonObject.getValue("ok").jsonPrimitive.boolean)

            val pinResp = httpPostJson("$base/api/harness/sports/pin", """{"eventId":"g1","action":"pin"}""")
            assertEquals(200, pinResp.code)
            assertEquals(1, json.parseToJsonElement(pinResp.body).jsonObject.getValue("count").jsonPrimitive.int)

            val getPinned = json.parseToJsonElement(httpGet("$base/api/harness/sports/pinned").body).jsonObject
            assertEquals(1, getPinned.getValue("count").jsonPrimitive.int)

            val clearResp = httpPostJson("$base/api/harness/sports/pin", """{"action":"clear"}""")
            assertEquals(200, clearResp.code)
            assertEquals(0, json.parseToJsonElement(clearResp.body).jsonObject.getValue("count").jsonPrimitive.int)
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
