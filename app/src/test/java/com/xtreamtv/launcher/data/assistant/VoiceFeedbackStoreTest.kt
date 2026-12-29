package com.xtreamtv.launcher.data.assistant

import com.xtreamtv.launcher.data.settings.InMemorySettingsStore
import com.xtreamtv.launcher.data.update.OtaUpdateState
import com.xtreamtv.launcher.data.web.LocalWebSettingsServer
import com.xtreamtv.launcher.data.web.WebSettingsSnapshot
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class VoiceFeedbackStoreTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `records, rates, corrects, and exports valid JSONL training rows`() {
        val file = File.createTempFile("feedback_test", ".json").apply { deleteOnExit() }
        val store = VoiceFeedbackStore(file)

        val e1 = store.recordTurn(
            userText = "put on the yankees",
            assistantReply = "Switched to YES Network.",
            toolCalls = listOf(RecordedToolCall("change_channel", """{"query":"YES Network"}""")),
            source = "remote_api",
            contextLine = "Local time: Sat 7:00 PM"
        )
        val e2 = store.recordTurn(
            userText = "turn on bedtime",
            assistantReply = "Opened Bedtime.",
            toolCalls = listOf(RecordedToolCall("launch_app", """{"app":"bedtime"}""")),
            source = "on_device_lfm2"
        )
        // Unrated should NOT appear in exported JSONL
        store.recordTurn("hello", "Hey!", emptyList(), source = "remote_api")

        assertTrue(store.rateEntry(e1.id, "good").isSuccess)
        assertTrue(
            store.rateEntry(
                id = e2.id,
                rating = "corrected",
                correctedTool = "run_routine",
                correctedArgsJson = """{"routine":"bedtime"}"""
            ).isSuccess
        )
        assertTrue(store.rateEntry(e2.id, "corrected", correctedTool = "run_routine", correctedArgsJson = "not-json").isFailure)

        val counts = store.counts()
        assertEquals(3, counts.total)
        assertEquals(1, counts.good)
        assertEquals(1, counts.corrected)

        val jsonl = store.exportTrainingJsonl(buildJsonArray {})
        val lines = jsonl.lines().filter { it.isNotBlank() }
        assertEquals(2, lines.size)

        val correctedObj = json.parseToJsonElement(lines[1]).jsonObject
        val assistantMsg = correctedObj.getValue("messages").jsonArray[2].jsonObject
        val tc = assistantMsg.getValue("tool_calls").jsonArray[0].jsonObject.getValue("function").jsonObject
        assertEquals("run_routine", tc["name"]?.jsonPrimitive?.content)
        assertEquals("""{"routine":"bedtime"}""", tc["arguments"]?.jsonPrimitive?.content)

        // Reload from disk confirms persistence
        val reloaded = VoiceFeedbackStore(file)
        assertEquals(3, reloaded.counts().total)
    }

    @Test
    fun `web server exposes ota status and feedback endpoints`() {
        val store = VoiceFeedbackStore(null)
        val e = store.recordTurn(
            "switch to espn",
            "Switched to ESPN.",
            listOf(RecordedToolCall("change_channel", """{"query":"ESPN"}""")),
            "local_fast"
        )
        val server = LocalWebSettingsServer(
            settingsStore = InMemorySettingsStore(),
            preferredPorts = 0..0,
            snapshotProvider = {
                WebSettingsSnapshot(
                    otaUpdateState = OtaUpdateState.UpToDate("1.0.2", "v1.0.2"),
                    feedbackCounts = store.counts()
                )
            },
            onListFeedback = { store.listEntries() },
            onRateFeedback = { id, rating, tool, args, reply -> store.rateEntry(id, rating, tool, args, reply) },
            onExportFeedbackJsonl = { store.exportTrainingJsonl(buildJsonArray {}) },
            onClearFeedback = { store.clear() }
        )
        val port = server.start()
        try {
            val base = "http://127.0.0.1:$port"

            val otaResp = httpGet("$base/api/ota/status")
            assertEquals(200, otaResp.code)
            val otaObj = json.parseToJsonElement(otaResp.body).jsonObject
            assertEquals("UP_TO_DATE", otaObj["status"]?.jsonPrimitive?.content)
            assertEquals("v1.0.2", otaObj["latestTag"]?.jsonPrimitive?.content)

            val rateResp = httpPostJson("$base/api/assistant/feedback/rate", """{"id":"${e.id}","rating":"good"}""")
            assertEquals(200, rateResp.code)

            val exportResp = httpGet("$base/api/assistant/feedback/export.jsonl")
            assertEquals(200, exportResp.code)
            assertTrue(exportResp.body.contains("switch to espn"))

            val listResp = httpGet("$base/api/assistant/feedback")
            assertEquals(200, listResp.code)
            assertEquals("1", json.parseToJsonElement(listResp.body).jsonObject["good"]?.jsonPrimitive?.content)

            val clearResp = httpPostJson("$base/api/assistant/feedback/clear", "{}")
            assertEquals(200, clearResp.code)
            assertEquals(0, store.counts().total)
        } finally {
            server.stop()
        }
    }

    @Test
    fun `web server enforces optional PIN and omits wildcard CORS`() {
        val store = InMemorySettingsStore(com.xtreamtv.launcher.data.model.LauncherSettings(webSettingsPin = "9876"))
        val server = LocalWebSettingsServer(
            settingsStore = store,
            preferredPorts = 0..0,
            nowPlayingProvider = { com.xtreamtv.launcher.data.web.RemoteNowPlaying(screen = "Home", title = "Home") }
        )
        val port = server.start()
        val client = OkHttpClient()
        try {
            val base = "http://127.0.0.1:$port"

            client.newCall(
                Request.Builder()
                    .url("$base/api/settings")
                    .header("Origin", "http://evil.example")
                    .build()
            ).execute().use { resp ->
                assertEquals(401, resp.code)
                assertEquals(null, resp.header("Access-Control-Allow-Origin"))
            }

            val authStatus = httpGet("$base/api/auth/status")
            assertEquals(200, authStatus.code)
            assertTrue(authStatus.body.contains("\"pinRequired\":true"))

            client.newCall(
                Request.Builder()
                    .url("$base/api/remote/status")
                    .header("X-Xtream-Pin", "9876")
                    .header("Origin", "http://127.0.0.1:$port")
                    .build()
            ).execute().use { resp ->
                assertEquals(200, resp.code)
                assertEquals("http://127.0.0.1:$port", resp.header("Access-Control-Allow-Origin"))
            }
        } finally {
            server.stop()
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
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
