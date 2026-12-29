package com.xtreamtv.launcher.data.vpn

import com.xtreamtv.launcher.data.assistant.AssistantHarness
import com.xtreamtv.launcher.data.assistant.OpenAiAssistantClient
import com.xtreamtv.launcher.data.assistant.ShowReminderStore
import com.xtreamtv.launcher.data.model.EmbeddedTailscaleState
import com.xtreamtv.launcher.data.model.EmbeddedTailscaleStatus
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.model.TaildropWaitingFile
import com.xtreamtv.launcher.data.model.TailscaleExitNode
import com.xtreamtv.launcher.data.model.TailscaleServicePeer
import com.xtreamtv.launcher.data.model.TailscaleTvPeer
import com.xtreamtv.launcher.data.settings.InMemorySettingsStore
import com.xtreamtv.launcher.data.web.LocalWebSettingsServer
import com.xtreamtv.launcher.data.web.RemoteNowPlaying
import com.xtreamtv.launcher.data.web.WebSettingsSnapshot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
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

class TailscalePowerFeaturesTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `EmbeddedTailscaleManager parses exit nodes services tv peers and taildrop files`() {
        val exits = EmbeddedTailscaleManager.parseExitNodesJson(
            """[{"id":"n1","hostName":"home-pi","dnsName":"home-pi.ts.net","ip":"100.64.0.10","os":"linux","online":true,"active":true}]"""
        )
        assertEquals(1, exits.size)
        assertTrue(exits[0].active)
        assertEquals("home-pi", exits[0].hostName)

        val services = EmbeddedTailscaleManager.parseServicePeersJson(
            """[{"kind":"ollama","name":"Ollama LLM","url":"http://100.64.0.5:11434/v1","hostName":"mac-studio","dnsName":"mac-studio.ts.net","version":"5 models"}]"""
        )
        assertEquals(1, services.size)
        assertEquals("ollama", services[0].kind)

        val tvs = EmbeddedTailscaleManager.parseTvPeersJson(
            """[{"id":"tv1","hostName":"xtream-bedroom","dnsName":"xtream-bedroom.ts.net","ip":"100.64.0.22","online":true,"webUrl":"http://xtream-bedroom.ts.net"}]"""
        )
        assertEquals(1, tvs.size)
        assertEquals("xtream-bedroom", tvs[0].hostName)

        val drops = EmbeddedTailscaleManager.parseTaildropFilesJson(
            """[{"name":"backup.json","size":2048}]"""
        )
        assertEquals(1, drops.size)
        assertEquals("backup.json", drops[0].name)
        assertEquals(2048L, drops[0].sizeBytes)
    }

    @Test
    fun `OpenAiAssistantClient detects tailnet URLs`() {
        assertTrue(OpenAiAssistantClient.isTailnetHostUrl("http://100.64.0.12:11434/v1/models"))
        assertTrue(OpenAiAssistantClient.isTailnetHostUrl("https://llm.my-tailnet.ts.net/v1/chat/completions"))
        assertFalse(OpenAiAssistantClient.isTailnetHostUrl("https://api.openai.com/v1/models"))
        assertFalse(OpenAiAssistantClient.isTailnetHostUrl("http://192.168.0.10:8000/v1/models"))
    }

    @Test
    fun `AssistantHarness executes control_other_tv tool`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/v1").toString().trimEnd('/')
            var lastPeerCall: Triple<String, String, String>? = null
            val harness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = ShowReminderStore(null),
                settingsProvider = { LauncherSettings(assistantBaseUrl = base, assistantChatModel = "gpt-4o-mini", assistantTtsModel = "") },
                channelsProvider = { emptyList() },
                hydrateChannels = { it },
                nowPlayingProvider = { RemoteNowPlaying() },
                onTuneChannel = {},
                onListTvPeers = {
                    listOf(TailscaleTvPeer("tv1", "xtream-bedroom", "xtream-bedroom.ts.net", "100.64.0.22", online = true))
                },
                onControlTvPeer = { tv, action, arg ->
                    lastPeerCall = Triple(tv, action, arg)
                    Result.success("Sent '$action' to $tv")
                }
            )
            server.enqueue(MockResponse().setBody("""
                {"choices":[{"message":{"role":"assistant","tool_calls":[{"id":"p1","type":"function","function":{"name":"control_other_tv","arguments":"{\"tv\":\"xtream-bedroom\",\"action\":\"sleep\"}"}}]}}]}
            """.trimIndent()))
            server.enqueue(MockResponse().setBody("""
                {"choices":[{"message":{"role":"assistant","content":"Turned off the bedroom TV."}}]}
            """.trimIndent()))

            val reply = harness.handleTextTurn("Turn off the bedroom TV", synthesizeTts = false)
            assertEquals("Turned off the bedroom TV.", reply.reply)
            assertEquals(Triple("xtream-bedroom", "sleep", ""), lastPeerCall)
            assertTrue(server.takeRequest().body.readUtf8().contains("xtream-bedroom"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `web server exposes tailscale power endpoints`() {
        val state = EmbeddedTailscaleState(
            status = EmbeddedTailscaleStatus.RUNNING,
            selfIp = "100.64.0.50",
            selfDnsName = "xtream-living.ts.net",
            tailnetWebUrl = "https://xtream-living.ts.net",
            forwardProxyAddr = "127.0.0.1:41234",
            exitNodes = listOf(TailscaleExitNode("n1", "home-pi", online = true, active = false)),
            tvPeers = listOf(TailscaleTvPeer("tv1", "xtream-bedroom", online = true, ip = "100.64.0.22")),
            waitingTaildropFiles = listOf(TaildropWaitingFile("settings.json", 1024L))
        )
        var lastExit = ""
        var lastAdb = false
        var lastPeer = ""
        val server = LocalWebSettingsServer(
            settingsStore = InMemorySettingsStore(),
            preferredPorts = 0..0,
            snapshotProvider = { WebSettingsSnapshot(tailscale = state) },
            onTailscaleExitNode = { node -> lastExit = node; Result.success("Exit set $node") },
            onTailscaleDiscover = {
                listOf(TailscaleServicePeer("ollama", "Ollama LLM", "http://100.64.0.5:11434/v1", "mac-studio"))
            },
            onTailscaleRemoteAdb = { en -> lastAdb = en; Result.success("ADB $en") },
            onTailscalePeerControl = { peer, act, _ -> lastPeer = "$peer:$act"; Result.success("ok") },
            onTaildropList = { state.waitingTaildropFiles },
            onTaildropReceive = { name, _, _ -> Result.success("Saved $name") },
            onTaildropDelete = { Result.success(Unit) }
        )

        val port = server.start()
        try {
            val base = "http://127.0.0.1:$port"

            val st = httpGet("$base/api/tailscale/status")
            assertEquals(200, st.code)
            val tsObj = json.parseToJsonElement(st.body).jsonObject.getValue("tailscale").jsonObject
            assertEquals("https://xtream-living.ts.net", tsObj.getValue("tailnetWebUrl").jsonPrimitive.content)
            assertEquals("127.0.0.1:41234", tsObj.getValue("forwardProxyAddr").jsonPrimitive.content)

            assertEquals(200, httpPostJson("$base/api/tailscale/exit-node", """{"exitNode":"n1"}""").code)
            assertEquals("n1", lastExit)

            val disc = httpPostJson("$base/api/tailscale/discover", "{}")
            assertEquals(200, disc.code)
            assertEquals(1, json.parseToJsonElement(disc.body).jsonObject.getValue("services").jsonArray.size)

            assertEquals(200, httpPostJson("$base/api/tailscale/remote-adb", """{"enabled":true}""").code)
            assertEquals(400, httpPostJson("$base/api/tailscale/remote-adb", """{}""").code)
            assertTrue(lastAdb)

            assertEquals(200, httpPostJson("$base/api/tailscale/peers/control", """{"peer":"xtream-bedroom","action":"pause"}""").code)
            assertEquals("xtream-bedroom:pause", lastPeer)

            val td = httpGet("$base/api/tailscale/taildrop")
            assertEquals(200, td.code)
            assertEquals(1, json.parseToJsonElement(td.body).jsonObject.getValue("files").jsonArray.size)
            assertEquals(200, httpPostJson("$base/api/tailscale/taildrop/receive", """{"name":"settings.json","autoApply":true}""").code)
            assertEquals(200, httpPostJson("$base/api/tailscale/taildrop/delete", """{"name":"settings.json"}""").code)
            assertTrue(json.parseToJsonElement(httpPostJson("$base/api/tailscale/taildrop/receive", """{"name":"a.json"}""").body).jsonObject.getValue("ok").jsonPrimitive.boolean)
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
