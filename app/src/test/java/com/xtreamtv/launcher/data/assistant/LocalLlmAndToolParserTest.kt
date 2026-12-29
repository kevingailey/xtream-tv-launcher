package com.xtreamtv.launcher.data.assistant

import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.settings.InMemorySettingsStore
import com.xtreamtv.launcher.data.web.LocalWebSettingsServer
import com.xtreamtv.launcher.data.web.RemoteNowPlaying
import com.xtreamtv.launcher.data.web.WebSettingsSnapshot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class LocalLlmAndToolParserTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `LocalToolCallParser parses single and multiple LFM2 Pythonic calls`() {
        val raw = """<|tool_call_start|>[change_channel(query="ESPN, HD"), toggle_ai_cc(enabled=true), playback_control(action='volume_up', steps=3)]<|tool_call_end|>"""
        val parsed = LocalToolCallParser.parse(raw)
        assertEquals(3, parsed.calls.size)
        assertEquals("", parsed.cleanedContent)

        assertEquals("change_channel", parsed.calls[0].name)
        assertEquals("ESPN, HD", json.parseToJsonElement(parsed.calls[0].argumentsJson).jsonObject["query"]?.jsonPrimitive?.content)

        assertEquals("toggle_ai_cc", parsed.calls[1].name)
        assertEquals("true", json.parseToJsonElement(parsed.calls[1].argumentsJson).jsonObject["enabled"]?.jsonPrimitive?.content)

        assertEquals("playback_control", parsed.calls[2].name)
        val pArgs = json.parseToJsonElement(parsed.calls[2].argumentsJson).jsonObject
        assertEquals("volume_up", pArgs["action"]?.jsonPrimitive?.content)
        assertEquals("3", pArgs["steps"]?.jsonPrimitive?.content)
    }

    @Test
    fun `LocalToolCallParser parses JSON tool_call tags and escapes quotes`() {
        val raw = """Let me do that.<tool_call>{"name":"set_reminder","arguments":{"show_title":"Bob's Burgers","lead_minutes":5}}</tool_call>"""
        val parsed = LocalToolCallParser.parse(raw)
        assertEquals(1, parsed.calls.size)
        assertEquals("Let me do that.", parsed.cleanedContent)
        assertEquals("set_reminder", parsed.calls[0].name)
        val args = json.parseToJsonElement(parsed.calls[0].argumentsJson).jsonObject
        assertEquals("Bob's Burgers", args["show_title"]?.jsonPrimitive?.content)
        assertEquals("5", args["lead_minutes"]?.jsonPrimitive?.content)
    }

    @Test
    fun `LocalToolCallParser passes plain text untouched`() {
        val raw = "The Yankees lead 4 to 2 in the bottom of the seventh."
        val parsed = LocalToolCallParser.parse(raw)
        assertTrue(parsed.calls.isEmpty())
        assertEquals(raw, parsed.cleanedContent)
    }

    @Test
    fun `OpenAiAssistantClient detects loopback and falls back to content tool call parsing`() = runTest {
        assertTrue(OpenAiAssistantClient.isLoopbackHostUrl("http://127.0.0.1:18080/v1/chat/completions"))
        assertTrue(OpenAiAssistantClient.isLoopbackHostUrl("http://localhost:8080/v1"))
        assertTrue(OpenAiAssistantClient.isLoopbackHostUrl("http://[::1]:8080/v1"))
        assertFalse(OpenAiAssistantClient.isLoopbackHostUrl("http://100.64.0.12:11434/v1"))

        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "choices": [{
                        "message": {
                          "role": "assistant",
                          "content": "<|tool_call_start|>[change_channel(query=\"TNT\")]<|tool_call_end|>"
                        }
                      }]
                    }
                    """.trimIndent()
                )
        )
        server.start()
        try {
            // Configure a deliberately broken Tailnet proxy — loopback MUST bypass it!
            val client = OpenAiAssistantClient(
                tailnetProxyProvider = { "127.0.0.1:1" },
                useProxyForAllProvider = { true }
            )
            val res = client.chatCompletion(
                baseUrl = server.url("/v1").toString(),
                apiKey = "",
                model = "lfm2",
                messages = JsonArray(emptyList()),
                tools = JsonArray(emptyList()),
                temperature = 0.1,
                maxTokens = 128
            )
            assertTrue("Expected loopback request to bypass proxy: ${res.exceptionOrNull()}", res.isSuccess)
            val choice = res.getOrThrow()
            assertNull(choice.content)
            assertEquals(1, choice.toolCalls.size)
            assertEquals("change_channel", choice.toolCalls[0].name)
            val reqBody = json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
            assertEquals("128", reqBody["max_tokens"]?.jsonPrimitive?.content)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `AssistantHarness routes on-device chatModel to local completion handler`() = runTest {
        var tuned: LiveChannel? = null
        var localCalls = 0
        val espn = LiveChannel(
            streamId = "101",
            number = "101",
            name = "ESPN HD",
            categoryId = "sports"
        )
        val harness = AssistantHarness(
            client = OpenAiAssistantClient(),
            reminderStore = ShowReminderStore(File.createTempFile("rem_test", ".json").apply { deleteOnExit() }),
            settingsProvider = {
                LauncherSettings(
                    assistantBaseUrl = "http://unreachable.invalid/v1",
                    assistantChatModel = LocalLlmManager.LOCAL_MODEL_ID
                )
            },
            channelsProvider = { listOf(espn) },
            hydrateChannels = { it },
            nowPlayingProvider = { RemoteNowPlaying(isPlaying = false, screen = "HOME", title = "", subtitle = "") },
            onTuneChannel = { tuned = it },
            enableLocalFastPath = false,
            onLocalChatCompletion = { _, _ ->
                localCalls++
                Result.success(
                    ChatCompletionChoice(
                        content = null,
                        toolCalls = listOf(ChatToolCall("l0", "change_channel", """{"query":"ESPN"}""")),
                        rawMessage = buildJsonObject { put("role", "assistant") }
                    )
                )
            }
        )

        val reply = harness.handleTextTurn("feel like watching espn", synthesizeTts = false)
        assertNull(reply.error)
        assertEquals(1, localCalls)
        assertEquals("101", tuned?.streamId)
        assertEquals("Switched to ESPN HD.", reply.reply)
    }

    @Test
    fun `web server exposes localLlm status and llm endpoints`() = runTest {
        var downloadedUrl: String? = null
        var deleted = false
        var stopped = false
        val store = InMemorySettingsStore()
        val server = LocalWebSettingsServer(
            settingsStore = store,
            preferredPorts = 0..0,
            snapshotProvider = {
                WebSettingsSnapshot(
                    assistantState = AssistantUiState(
                        localLlmState = LocalLlmState.Ready(
                            totalBytes = 240L * 1024L * 1024L,
                            fileName = "lfm2-350m-xtream-q4_k_m.gguf",
                            serverRunning = true
                        )
                    )
                )
            },
            onLocalLlmDownload = { url ->
                downloadedUrl = url
                Result.success(Unit)
            },
            onLocalLlmDelete = { deleted = true },
            onLocalLlmStop = { stopped = true },
            onLocalLlmTest = {
                Result.success(
                    LocalLlmTestResult(
                        reply = "",
                        toolCalls = listOf("""change_channel({"query":"ESPN"})"""),
                        durationMs = 842L
                    )
                )
            }
        )
        val port = server.start()
        try {
            val base = "http://127.0.0.1:$port"

            val statusResp = httpGet("$base/api/assistant/status")
            assertEquals(200, statusResp.code)
            val llmJson = json.parseToJsonElement(statusResp.body).jsonObject
                .getValue("assistant").jsonObject.getValue("localLlm").jsonObject
            assertEquals("READY", llmJson["status"]?.jsonPrimitive?.content)
            assertEquals("lfm2-350m-xtream-q4_k_m.gguf", llmJson["fileName"]?.jsonPrimitive?.content)
            assertEquals("true", llmJson["serverRunning"]?.jsonPrimitive?.content)

            val dlResp = httpPostJson("$base/api/assistant/llm/download", """{"url":"http://100.64.0.1/model.gguf"}""")
            assertEquals(200, dlResp.code)
            assertEquals("http://100.64.0.1/model.gguf", downloadedUrl)

            val testResp = httpPostJson("$base/api/assistant/llm/test", "{}")
            assertEquals(200, testResp.code)
            val testObj = json.parseToJsonElement(testResp.body).jsonObject
            assertEquals("842", testObj["durationMs"]?.jsonPrimitive?.content)
            assertEquals(1, testObj["toolCalls"]?.jsonArray?.size)

            val stopResp = httpPostJson("$base/api/assistant/llm/stop", "{}")
            assertEquals(200, stopResp.code)
            assertTrue(stopped)

            val delResp = httpPostJson("$base/api/assistant/llm/delete", "{}")
            assertEquals(200, delResp.code)
            assertTrue(deleted)
        } finally {
            server.stop()
        }
    }

    private data class Resp(val code: Int, val body: String)

    private fun httpGet(url: String): Resp {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5_000
            readTimeout = 5_000
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        return Resp(code, stream?.bufferedReader()?.use { it.readText() }.orEmpty())
    }

    private fun httpPostJson(url: String, body: String): Resp {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 5_000
            readTimeout = 5_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        return Resp(code, stream?.bufferedReader()?.use { it.readText() }.orEmpty())
    }
}
