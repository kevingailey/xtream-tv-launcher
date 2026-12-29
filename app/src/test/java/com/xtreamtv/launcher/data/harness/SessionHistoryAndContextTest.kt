package com.xtreamtv.launcher.data.harness

import com.xtreamtv.launcher.data.assistant.AssistantHarness
import com.xtreamtv.launcher.data.assistant.ChatCompletionChoice
import com.xtreamtv.launcher.data.assistant.OpenAiAssistantClient
import com.xtreamtv.launcher.data.assistant.ShowReminderStore
import com.xtreamtv.launcher.data.captions.CaptionTranscriptBuffer
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.settings.InMemorySettingsStore
import com.xtreamtv.launcher.data.web.LocalWebSettingsServer
import com.xtreamtv.launcher.data.web.RemoteNowPlaying
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionHistoryAndContextTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `CaptionTranscriptBuffer preserves prior channel quotes across switches and scopes recentText`() {
        CaptionTranscriptBuffer.clear()
        val t0 = 5_000_000L
        CaptionTranscriptBuffer.setActiveSource("10", "ESPN", "SportsCenter")
        CaptionTranscriptBuffer.recordFinal("Big news ahead of the trade deadline in Los Angeles", nowMs = t0, mediaPosMs = 10_000L)

        // Simulate channel switch (uses clearPartial, NOT clear)
        CaptionTranscriptBuffer.clearPartial()
        CaptionTranscriptBuffer.setActiveSource("20", "TNT", "Inside the NBA")
        CaptionTranscriptBuffer.recordFinal("Shaq just picked Boston to win Game 7 tonight", nowMs = t0 + 300_000L, mediaPosMs = 5_000L)

        // recentText stays scoped to active channel (TNT)
        val curText = CaptionTranscriptBuffer.recentText(windowSec = 600, nowMs = t0 + 310_000L)
        assertTrue(curText.contains("Shaq"))
        assertFalse(curText.contains("trade deadline"))

        // Cross-channel search finds ESPN quote even after switching to TNT
        val hits = CaptionTranscriptBuffer.searchAcrossChannels("trade deadline", windowMinutes = 60, nowMs = t0 + 310_000L)
        assertEquals(1, hits.size)
        assertEquals("10", hits.first().streamId)
        assertEquals("ESPN", hits.first().channelName)
        assertEquals("SportsCenter", hits.first().showTitle)

        CaptionTranscriptBuffer.clear()
    }

    @Test
    fun `SessionHistoryStore filters short surf hops from breadcrumb and tracks interactions`() {
        var nowMs = 1_000_000L
        val store = SessionHistoryStore { nowMs }

        store.recordChannelTune("1", "FS1", "104", "Speak")
        nowMs += 120_000L // 2m dwell on FS1 (kept)
        store.recordChannelTune("2", "MTV", "180", "Surf Hop")
        nowMs += 4_000L // 4s surf hop (filtered from breadcrumb)
        store.recordChannelTune("3", "TNT", "108", "NBA Tip-Off")
        nowMs += 300_000L // 5m dwell on TNT (kept)
        store.recordChannelTune("4", "ESPN", "101", "SportsCenter")
        store.recordInteraction("APP_LAUNCH", "YouTube", "com.google.android.youtube.tv")

        val crumb = store.recentChannelsBreadcrumb(maxItems = 4, minDwellMs = 15_000L)
        assertTrue(crumb.contains("FS1"))
        assertTrue(crumb.contains("TNT"))
        assertTrue(crumb.contains("ESPN (now)"))
        assertFalse("Short 4s surf hop should be excluded", crumb.contains("MTV"))

        val appEvents = store.recentInteractions(windowMinutes = 60, query = "youtube")
        assertEquals(1, appEvents.size)
        assertEquals("APP_LAUNCH", appEvents.first().kind)
        assertEquals(4, store.recentChannelVisits(windowMinutes = 60).size)
    }

    @Test
    fun `AssistantHarness orders KV-cache prefix before dynamic ambient footer and executes recall_history`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/v1").toString().trimEnd('/')
            var capturedSysPrompt = ""
            var recalledKind = ""
            var recalledQuery = ""
            val soul = SoulProfileParser.parse("# Favorite Teams\n- Denver Broncos (NFL)")
            val harness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = ShowReminderStore(null),
                settingsProvider = { LauncherSettings(assistantBaseUrl = base, assistantChatModel = "gpt-4o-mini", assistantTtsModel = "") },
                channelsProvider = { emptyList() },
                hydrateChannels = { it },
                nowPlayingProvider = { RemoteNowPlaying(isPlaying = true, title = "ESPN", aiCcEnabled = true) },
                onTuneChannel = {},
                soulProfileProvider = { soul },
                onListRoutines = { listOf(TvRoutine("bedtime", "Bedtime", "", emptyList(), true)) },
                ambientContextProvider = { "Recent: FS1 (12m ago) → ESPN (now)\nState: Audio: Night Mode" },
                onGetRecentCaptions = { _ -> true to "Third and four at midfield" },
                onRecallHistory = { kind, q, _ ->
                    recalledKind = kind
                    recalledQuery = q
                    Result.success(buildJsonObject {
                        put("ok", true)
                        put("kind", kind)
                        put("hits", buildJsonArray {
                            add(buildJsonObject { put("channelName", "FS1"); put("text", "trade deadline deal") })
                        })
                    })
                }
            )

            assertEquals(36, harness.toolsSchema().size)
            server.enqueue(MockResponse().setBody("""
                {"choices":[{"message":{"role":"assistant","tool_calls":[
                  {"id":"1","type":"function","function":{"name":"recall_history","arguments":"{\"kind\":\"quote\",\"query\":\"trade deadline\",\"minutes\":60}"}}
                ]}}]}
            """.trimIndent()))
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"role":"assistant","content":"You were watching FS1."}}]}"""))

            val reply = harness.handleTextTurn("what channel was I watching when they said trade deadline?", synthesizeTts = false)
            assertEquals("You were watching FS1.", reply.reply)
            assertEquals("quote", recalledKind)
            assertEquals("trade deadline", recalledQuery)

            val firstReqBody = server.takeRequest().body.readUtf8()
            capturedSysPrompt = json.parseToJsonElement(firstReqBody).jsonObject["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonPrimitive.content
            val soulIdx = capturedSysPrompt.indexOf("Denver Broncos")
            val routineIdx = capturedSysPrompt.indexOf("Bedtime")
            val timeIdx = capturedSysPrompt.indexOf("Local time:")
            val recentIdx = capturedSysPrompt.indexOf("Recent: FS1")
            val capIdx = capturedSysPrompt.indexOf("Live captions (last 25s):")
            assertTrue(soulIdx in 0 until timeIdx)
            assertTrue(routineIdx in 0 until timeIdx)
            assertTrue(recentIdx > timeIdx)
            assertTrue(capIdx > recentIdx)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `web server exposes history endpoint and v6 36-tool manifest`() {
        val server = LocalWebSettingsServer(
            settingsStore = InMemorySettingsStore(),
            preferredPorts = 0..0,
            onRecallHistory = { kind, q, mins ->
                Result.success(buildJsonObject {
                    put("ok", true)
                    put("kind", kind)
                    put("query", q)
                    put("minutes", mins)
                })
            }
        )
        val port = server.start()
        val http = OkHttpClient()
        try {
            val base = "http://127.0.0.1:$port"
            val manifest = json.parseToJsonElement(http.newCall(Request.Builder().url("$base/api/harness/manifest").build()).execute().use { it.body!!.string() }).jsonObject
            assertEquals(6, manifest["version"]!!.jsonPrimitive.int)
            assertEquals(36, manifest["toolCount"]!!.jsonPrimitive.int)
            assertTrue(manifest["tools"]!!.jsonArray.any { it.jsonPrimitive.content == "recall_history" })
            assertTrue(manifest["endpoints"]!!.jsonArray.any { it.jsonPrimitive.content == "GET /api/harness/history" })

            val hist = json.parseToJsonElement(http.newCall(Request.Builder().url("$base/api/harness/history?kind=quote&q=trade&minutes=30").build()).execute().use { it.body!!.string() }).jsonObject
            assertEquals("quote", hist["kind"]!!.jsonPrimitive.content)
            assertEquals("trade", hist["query"]!!.jsonPrimitive.content)
            assertEquals(30, hist["minutes"]!!.jsonPrimitive.int)
        } finally {
            server.stop()
        }
    }

    @Test
    fun `AssistantHarness injects ambient captions when aiCcListening is true and preserves listening on subtitle hide`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/v1").toString().trimEnd('/')
            var lastToggleVal: Boolean? = null
            val harness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = ShowReminderStore(null),
                settingsProvider = {
                    LauncherSettings(
                        assistantBaseUrl = base,
                        assistantChatModel = "gpt-4o-mini",
                        assistantTtsModel = "",
                        aiCcAlwaysListen = true
                    )
                },
                channelsProvider = { emptyList() },
                hydrateChannels = { it },
                nowPlayingProvider = {
                    RemoteNowPlaying(
                        isPlaying = true,
                        title = "ESPN",
                        aiCcEnabled = false,
                        aiCcListening = true
                    )
                },
                onTuneChannel = {},
                onToggleAiCc = { en -> lastToggleVal = en },
                onGetRecentCaptions = { _ -> true to "Fourth down and goal from the two" }
            )

            server.enqueue(MockResponse().setBody("""
                {"choices":[{"message":{"role":"assistant","tool_calls":[
                  {"id":"1","type":"function","function":{"name":"toggle_ai_cc","arguments":"{\"enabled\":false}"}}
                ]}}]}
            """.trimIndent()))
            val reply = harness.handleTextTurn("hide subtitles", synthesizeTts = false)
            assertEquals(false, lastToggleVal)
            assertTrue(reply.reply.contains("background listening still on"))

            val reqBody = server.takeRequest().body.readUtf8()
            val sys = json.parseToJsonElement(reqBody).jsonObject["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonPrimitive.content
            assertTrue("Expected live captions tail even with subtitles hidden", sys.contains("Fourth down and goal"))
        } finally {
            server.shutdown()
        }
    }
}
