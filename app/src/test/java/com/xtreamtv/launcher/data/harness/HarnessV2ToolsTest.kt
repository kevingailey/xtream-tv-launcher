package com.xtreamtv.launcher.data.harness

import com.xtreamtv.launcher.data.assistant.AssistantHarness
import com.xtreamtv.launcher.data.assistant.LocalVoiceIntentRouter
import com.xtreamtv.launcher.data.assistant.OpenAiAssistantClient
import com.xtreamtv.launcher.data.assistant.ShowReminderStore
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Calendar
import java.util.TimeZone

class HarnessV2ToolsTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `CronMatcher parses wildcards steps ranges lists and sunday 0 or 7`() {
        assertTrue(CronMatcher.isValid("* * * * *"))
        assertTrue(CronMatcher.isValid("*/15 * * * *"))
        assertTrue(CronMatcher.isValid("0 22 * * 1-5"))
        assertTrue(CronMatcher.isValid("0,30 8-20 * * 0"))
        assertTrue(CronMatcher.isValid("0 9 * * 7"))
        assertFalse(CronMatcher.isValid("0 22 * *"))
        assertFalse(CronMatcher.isValid("60 * * * *"))
        assertFalse(CronMatcher.isValid("*/0 * * * *"))

        val utc = TimeZone.getTimeZone("UTC")
        // Sunday, Nov 1, 2026 22:30 UTC
        val cal = Calendar.getInstance(utc).apply {
            set(2026, Calendar.NOVEMBER, 1, 22, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val tSun = cal.timeInMillis
        assertTrue(CronMatcher.matches("30 22 * * 0", tSun, utc))
        assertTrue(CronMatcher.matches("30 22 * * 7", tSun, utc))
        assertTrue(CronMatcher.matches("*/15 * * * *", tSun, utc))
        assertFalse(CronMatcher.matches("30 22 * * 1-5", tSun, utc))

        // Monday, Nov 2, 2026 22:00 UTC
        cal.set(2026, Calendar.NOVEMBER, 2, 22, 0, 0)
        val tMon = cal.timeInMillis
        assertTrue(CronMatcher.matches("0 22 * * 1-5", tMon, utc))
        assertFalse(CronMatcher.matches("0 22 * * 0", tMon, utc))
    }

    @Test
    fun `WatchAutomationStore and WatchTriggerEvaluator cover close_game game_start heartbeat cron and oneShot`() {
        val tmp = File.createTempFile("watch_auto", ".json").apply { deleteOnExit() }
        val store = WatchAutomationStore(tmp)
        val t0 = 1_793_572_200_000L // fixed UTC timestamp (Sun Nov 1 2026 22:30:00 UTC)

        val closeRule = store.upsert(
            name = "Close Lakers",
            triggerType = "close_game",
            actionType = "tune_game",
            teamOrLeague = "Lakers",
            pointMargin = 5,
            oneShot = true,
            nowMs = t0
        ).getOrThrow()

        val lakersClose = LiveSportsGame(
            league = "NBA", id = "g1", shortName = "LAL @ BOS", name = "Lakers at Celtics",
            state = "in", statusDetail = "Q4 2:10",
            homeTeam = "Celtics", homeScore = "102", awayTeam = "Lakers", awayScore = "99",
            broadcasts = listOf("ESPN")
        )
        val lakersBlowout = lakersClose.copy(id = "g2", awayScore = "80")
        assertNull(WatchTriggerEvaluator.findMatchingCloseGame(closeRule, listOf(lakersBlowout), t0))
        assertEquals("g1", WatchTriggerEvaluator.findMatchingCloseGame(closeRule, listOf(lakersClose), t0)?.id)

        // Newly started game
        val startRule = store.upsert(
            name = "NFL Kickoff",
            triggerType = "game_start",
            actionType = "notify",
            teamOrLeague = "NFL",
            nowMs = t0
        ).getOrThrow()
        val nflGame = LiveSportsGame(
            league = "NFL", id = "n1", shortName = "KC @ BUF", name = "Chiefs at Bills",
            state = "in", statusDetail = "1st 14:55",
            homeTeam = "Bills", homeScore = "0", awayTeam = "Chiefs", awayScore = "0",
            broadcasts = listOf("CBS")
        )
        assertNull(WatchTriggerEvaluator.findNewlyStartedGame(startRule, listOf(nflGame), setOf("n1")))
        assertEquals("n1", WatchTriggerEvaluator.findNewlyStartedGame(startRule, listOf(nflGame), emptySet())?.id)

        // Heartbeat
        val hbRule = store.upsert(
            name = "HB 15m",
            triggerType = "heartbeat",
            actionType = "ask_assistant",
            actionArg = "check close games",
            intervalMinutes = 15,
            nowMs = t0
        ).getOrThrow()
        assertFalse(WatchTriggerEvaluator.isHeartbeatDue(hbRule, t0 + 10 * 60_000L))
        assertTrue(WatchTriggerEvaluator.isHeartbeatDue(hbRule, t0 + 15 * 60_000L))

        // Cron same-minute dedup
        val utc = TimeZone.getTimeZone("UTC")
        val cronRule = store.upsert(
            name = "Nightly",
            triggerType = "cron",
            actionType = "run_routine",
            actionArg = "bedtime",
            cronExpr = "30 22 * * *",
            nowMs = t0
        ).getOrThrow()
        assertTrue(WatchTriggerEvaluator.isCronDue(cronRule, t0, utc))
        val cronAfter = store.recordFired(cronRule.id, t0, "Ran bedtime")!!
        assertFalse(WatchTriggerEvaluator.isCronDue(cronAfter, t0 + 25_000L, utc))

        // oneShot auto-disable
        val firedOneShot = store.recordFired(closeRule.id, t0, "Opened Lakers")!!
        assertFalse(firedOneShot.enabled)
        assertEquals(1, firedOneShot.triggerCount)

        // Persists across reload
        val reloaded = WatchAutomationStore(tmp)
        assertEquals(4, reloaded.listAll().size)
    }

    @Test
    fun `WebhookStore masks secrets templates variables and executes HTTP`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"status":"dimmed"}"""))
            val tmp = File.createTempFile("webhooks", ".json").apply { deleteOnExit() }
            val store = WebhookStore(tmp)
            val saved = store.upsert(
                name = "Movie Lights",
                url = server.url("/api/webhook/lights").toString(),
                method = "POST",
                headers = mapOf("Authorization" to "Bearer secret123", "X-Custom" to "ok"),
                bodyTemplate = """{"event":"{{value}}","channel":"{{channel}}"}"""
            ).getOrThrow()

            val masked = store.listAll(maskSecrets = true).first()
            assertEquals("••••••••", masked.headers["Authorization"])
            assertEquals("ok", masked.headers["X-Custom"])

            val res = store.execute(saved.name, payload = "start", contextVars = mapOf("channel" to "HBO"))
            assertTrue(res.ok)
            assertEquals(200, res.httpCode)
            val recorded = server.takeRequest()
            assertEquals("Bearer secret123", recorded.getHeader("Authorization"))
            assertEquals("""{"event":"start","channel":"HBO"}""", recorded.body.readUtf8())
            assertTrue(store.delete(saved.id))
            assertEquals(0, store.count())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `WebLookupService handles weather and fact fallback to Wikipedia`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("").toString().trimEnd('/')
            val service = WebLookupService(
                geocodingBaseUrl = base,
                weatherBaseUrl = base,
                ddgBaseUrl = base,
                wikiBaseUrl = base
            )
            server.enqueue(MockResponse().setBody("""{"results":[{"name":"Denver","admin1":"Colorado","country_code":"US","latitude":39.74,"longitude":-104.99}]}"""))
            server.enqueue(MockResponse().setBody("""{"current":{"temperature_2m":54.4,"relative_humidity_2m":32,"wind_speed_10m":7.8,"weather_code":2},"daily":{"time":["2026-12-29"],"temperature_2m_max":[58.0],"temperature_2m_min":[31.0],"precipitation_probability_max":[10]}}"""))

            val wx = service.lookup("What's the weather in Denver?", "auto")
            assertTrue(wx.ok)
            assertEquals("weather", wx.kind)
            assertTrue(wx.title.contains("Denver"))
            assertTrue(wx.summary.contains("54°F"))
            assertTrue(wx.summary.contains("partly cloudy"))

            // Fact lookup: DDG empty -> Wikipedia fallback
            server.enqueue(MockResponse().setBody("""{"Heading":"","AbstractText":"","Answer":""}"""))
            server.enqueue(MockResponse().setBody("""["Dune",["Dune (2021 film)"]]"""))
            server.enqueue(MockResponse().setBody("""{"title":"Dune (2021 film)","extract":"Dune is a 2021 American epic science fiction film directed by Denis Villeneuve."}"""))

            val fact = service.lookup("who directed Dune", "fact")
            assertTrue(fact.ok)
            assertEquals("Wikipedia", fact.source)
            assertTrue(fact.summary.contains("Denis Villeneuve"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `BuiltInAppDirectory resolves search and live URIs across apps`() {
        val netflix = BuiltInAppDirectory.resolveAppActionUri("Netflix", "Breaking Bad", "search").getOrThrow()
        assertEquals("https://www.netflix.com/search?q=Breaking+Bad", netflix.first)

        val prime = BuiltInAppDirectory.resolveAppActionUri("Prime", "Severance", "search").getOrThrow()
        assertEquals("https://watch.amazon.com/search?phrase=Severance", prime.first)

        val max = BuiltInAppDirectory.resolveAppActionUri("HBO Max", "Dune", "search").getOrThrow()
        assertEquals("https://play.max.com/search?q=Dune", max.first)

        val disney = BuiltInAppDirectory.resolveAppActionUri("Disney+", "Andor", "search").getOrThrow()
        assertEquals("https://www.disneyplus.com/search?q=Andor", disney.first)

        val paramount = BuiltInAppDirectory.resolveAppActionUri("Paramount+", "UCL", "search").getOrThrow()
        assertEquals("https://www.paramountplus.com/search/?q=UCL", paramount.first)

        val mlb = BuiltInAppDirectory.resolveAppActionUri("MLB", "Yankees", "search").getOrThrow()
        assertEquals("https://www.mlb.com/search?q=Yankees", mlb.first)

        val yt = BuiltInAppDirectory.resolveAppActionUri("YouTube", "NBA highlights", "search").getOrThrow()
        assertEquals("https://www.youtube.com/results?search_query=NBA+highlights", yt.first)

        val chDvr = BuiltInAppDirectory.resolveAppActionUri("Channels DVR", "101", "search").getOrThrow()
        assertEquals("channels://watch/channel/101", chDvr.first)
    }

    @Test
    fun `LocalVoiceIntentRouter matches new v2 fast-paths`() {
        val ch = listOf(LiveChannel("1", "101", "ESPN"))
        assertEquals("playback_control", LocalVoiceIntentRouter.match("skip commercial", ch, emptyList(), emptyList())?.toolName)
        assertTrue(LocalVoiceIntentRouter.match("skip this commercial", ch, emptyList(), emptyList())!!.argumentsJson.contains("skip_commercial"))
        assertTrue(LocalVoiceIntentRouter.match("go live", ch, emptyList(), emptyList())!!.argumentsJson.contains("go_live"))
        val back2m = LocalVoiceIntentRouter.match("go back 2 minutes", ch, emptyList(), emptyList())!!
        assertEquals("playback_control", back2m.toolName)
        assertTrue(back2m.argumentsJson.contains("-120"))
        assertEquals("jump_to_moment", LocalVoiceIntentRouter.match("bookmark this moment", ch, emptyList(), emptyList())?.toolName)
        assertTrue(LocalVoiceIntentRouter.match("night mode audio", ch, emptyList(), emptyList())!!.argumentsJson.contains("night_mode"))
        assertTrue(LocalVoiceIntentRouter.match("smart 2.1 audio", ch, emptyList(), emptyList())!!.argumentsJson.contains("smart_tv_2_1"))
        assertTrue(LocalVoiceIntentRouter.match("turn off smart audio", ch, emptyList(), emptyList())!!.argumentsJson.contains("off"))
    }

    @Test
    fun `AssistantHarness exposes 34 tools and executes all 8 new tools plus expanded playback_control`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/v1").toString().trimEnd('/')
            val log = mutableListOf<String>()
            val harness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = ShowReminderStore(null),
                settingsProvider = { LauncherSettings(assistantBaseUrl = base, assistantChatModel = "gpt-4o-mini", assistantTtsModel = "") },
                channelsProvider = { emptyList() },
                hydrateChannels = { it },
                nowPlayingProvider = { RemoteNowPlaying(isPlaying = true, title = "ESPN") },
                onTuneChannel = {},
                onPlaybackControl = { act, _ -> log.add("pb:$act"); Result.success("pb ok") },
                onSeekRelative = { secs -> log.add("seek:$secs"); Result.success("seek ok") },
                onJumpToMoment = { act, q -> log.add("moment:$act:$q"); Result.success("moment ok") },
                onPlayerSettings = { ap, ncc, sz, col, pos, al, sl ->
                    log.add("ps:$ap:$ncc:$sz:$col:$pos:$al:$sl"); Result.success("ps ok")
                },
                onTvIntelligence = { m, mood, ui ->
                    log.add("intel:$m:$mood:$ui")
                    Result.success(buildJsonObject { put("ok", true); put("mode", m) })
                },
                onDeviceNetwork = { act, arg ->
                    log.add("net:$act:$arg")
                    Result.success(buildJsonObject { put("ok", true); put("action", act) })
                },
                onPlayInApp = { app, q, m ->
                    log.add("inapp:$app:$q:$m")
                    DeepLinkLaunchResult(ok = true, message = "opened $app")
                },
                onWatchAutomation = { act, _, name, trig, cron, _, _, _, at, _, _ ->
                    log.add("auto:$act:$name:$trig:$cron:$at")
                    Result.success(buildJsonObject { put("ok", true) })
                },
                onCallWebhook = { n, p ->
                    log.add("wh:$n:$p")
                    WebhookExecutionResult(ok = true, webhookId = "w1", webhookName = n, httpCode = 200, message = "wh ok")
                },
                onWebLookup = { q, k ->
                    log.add("lookup:$q:$k")
                    WebLookupResult(ok = true, kind = k, title = q, summary = "sunny", source = "Open-Meteo")
                }
            )

            assertEquals(36, harness.toolsSchema().size)

            server.enqueue(MockResponse().setBody("""
                {"choices":[{"message":{"role":"assistant","tool_calls":[
                  {"id":"1","type":"function","function":{"name":"playback_control","arguments":"{\"action\":\"skip_commercial\"}"}},
                  {"id":"2","type":"function","function":{"name":"playback_control","arguments":"{\"action\":\"go_live\"}"}},
                  {"id":"3","type":"function","function":{"name":"playback_control","arguments":"{\"action\":\"seek_relative\",\"seconds\":-90}"}},
                  {"id":"4","type":"function","function":{"name":"jump_to_moment","arguments":"{\"action\":\"search_quote\",\"query\":\"trade\"}"}},
                  {"id":"5","type":"function","function":{"name":"player_settings","arguments":"{\"audio_profile\":\"night_mode\",\"caption_size\":\"large\",\"subtitle_language\":\"es\"}"}},
                  {"id":"6","type":"function","function":{"name":"tv_intelligence","arguments":"{\"mode\":\"xray\",\"open_ui\":true}"}},
                  {"id":"7","type":"function","function":{"name":"device_network","arguments":"{\"action\":\"diagnostics\"}"}},
                  {"id":"8","type":"function","function":{"name":"play_in_app","arguments":"{\"app\":\"YouTube\",\"query\":\"highlights\",\"mode\":\"search\"}"}},
                  {"id":"9","type":"function","function":{"name":"watch_automation","arguments":"{\"action\":\"create\",\"name\":\"Bedtime\",\"trigger_type\":\"cron\",\"cron_expr\":\"0 22 * * *\",\"action_type\":\"run_routine\"}"}},
                  {"id":"10","type":"function","function":{"name":"call_webhook","arguments":"{\"name\":\"Movie Lights\",\"payload\":\"dim\"}"}},
                  {"id":"11","type":"function","function":{"name":"web_lookup","arguments":"{\"query\":\"Denver\",\"kind\":\"weather\"}"}}
                ]}}]}
            """.trimIndent()))
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"role":"assistant","content":"All done."}}]}"""))

            val reply = harness.handleTextTurn("run v2 tools", synthesizeTts = false)
            assertEquals("All done.", reply.reply)
            assertTrue(log.contains("pb:skip_commercial"))
            assertTrue(log.contains("pb:go_live"))
            assertTrue(log.contains("seek:-90"))
            assertTrue(log.contains("moment:search_quote:trade"))
            assertTrue(log.contains("ps:night_mode:null:large:null:null:null:es"))
            assertTrue(log.contains("intel:xray::true"))
            assertTrue(log.contains("net:diagnostics:"))
            assertTrue(log.contains("inapp:YouTube:highlights:search"))
            assertTrue(log.contains("auto:create:Bedtime:cron:0 22 * * *:run_routine"))
            assertTrue(log.contains("wh:Movie Lights:dim"))
            assertTrue(log.contains("lookup:Denver:weather"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `web server exposes v4 manifest webhooks automations and lookup`() {
        val autoStore = WatchAutomationStore(null)
        val whStore = WebhookStore(null)
        val server = LocalWebSettingsServer(
            settingsStore = InMemorySettingsStore(),
            preferredPorts = 0..0,
            onListWebhooks = { m -> whStore.listAll(m) },
            onUpsertWebhook = { n, u, meth, h, bt, d, id -> whStore.upsert(n, u, meth, h, bt, d, id) },
            onDeleteWebhook = { id -> whStore.delete(id) },
            onListAutomations = { autoStore.listAll() },
            onUpsertAutomation = { n, tt, at, aa, ce, im, tl, pm, os, en, id ->
                autoStore.upsert(n, tt, at, aa, ce, im, tl, pm, os, en, id)
            },
            onToggleAutomation = { id, en -> autoStore.setEnabled(id, en) },
            onDeleteAutomation = { id -> autoStore.delete(id) },
            onRunAutomation = { id -> Result.success("fired $id") },
            onWebLookup = { q, k -> WebLookupResult(true, k, "Title $q", "Summary $q", "Test") }
        )
        val port = server.start()
        val http = OkHttpClient()
        val jsonType = "application/json".toMediaType()
        try {
            val base = "http://127.0.0.1:$port"

            val manifest = json.parseToJsonElement(http.newCall(Request.Builder().url("$base/api/harness/manifest").build()).execute().use { it.body!!.string() }).jsonObject
            assertEquals(6, manifest["version"]!!.jsonPrimitive.int)
            assertEquals(36, manifest["toolCount"]!!.jsonPrimitive.int)
            assertEquals(36, manifest["tools"]!!.jsonArray.size)

            // Lookup
            val lookup = json.parseToJsonElement(http.newCall(Request.Builder().url("$base/api/harness/lookup?q=Denver&kind=weather").build()).execute().use { it.body!!.string() }).jsonObject
            assertEquals("Title Denver", lookup["title"]!!.jsonPrimitive.content)

            // Automation CRUD
            val createdAuto = http.newCall(
                Request.Builder().url("$base/api/harness/automations")
                    .post("""{"name":"Night Cron","triggerType":"cron","cronExpr":"0 22 * * *","actionType":"notify","actionArg":"hi"}""".toRequestBody(jsonType))
                    .build()
            ).execute().use { assertEquals(200, it.code); json.parseToJsonElement(it.body!!.string()).jsonObject }
            val autoId = createdAuto["id"]!!.jsonPrimitive.content
            assertNotNull(autoId)
            http.newCall(Request.Builder().url("$base/api/harness/automations/toggle").post("""{"id":"$autoId","enabled":false}""".toRequestBody(jsonType)).build()).execute().use { assertEquals(200, it.code) }
            http.newCall(Request.Builder().url("$base/api/harness/automations/run").post("""{"id":"$autoId"}""".toRequestBody(jsonType)).build()).execute().use { assertEquals(200, it.code) }
            http.newCall(Request.Builder().url("$base/api/harness/automations/delete").post("""{"id":"$autoId"}""".toRequestBody(jsonType)).build()).execute().use { assertEquals(200, it.code) }

            // Webhook CRUD + secret masking
            val createdWh = http.newCall(
                Request.Builder().url("$base/api/harness/webhooks")
                    .post("""{"name":"HA Lights","url":"http://127.0.0.1:8123/hook","headers":{"Authorization":"Bearer topsecret"}}""".toRequestBody(jsonType))
                    .build()
            ).execute().use { assertEquals(200, it.code); json.parseToJsonElement(it.body!!.string()).jsonObject }
            val whId = createdWh["id"]!!.jsonPrimitive.content
            val whList = http.newCall(Request.Builder().url("$base/api/harness/webhooks").build()).execute().use { it.body!!.string() }
            assertFalse(whList.contains("topsecret"))
            assertTrue(whList.contains("••••••••"))
            http.newCall(Request.Builder().url("$base/api/harness/webhooks/delete").post("""{"id":"$whId"}""".toRequestBody(jsonType)).build()).execute().use { assertEquals(200, it.code) }
        } finally {
            server.stop()
        }
    }
}
