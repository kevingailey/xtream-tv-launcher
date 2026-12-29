package com.xtreamtv.launcher.data.web

import com.xtreamtv.launcher.data.settings.InMemorySettingsStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

class WebRemoteControlTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `webpage includes Remote tab and every RemoteAction control`() {
        val server = LocalWebSettingsServer(
            settingsStore = InMemorySettingsStore(),
            preferredPorts = 0..0
        )
        val port = server.start()
        try {
            val resp = httpGet("http://127.0.0.1:$port/")
            assertEquals(200, resp.code)
            assertTrue(resp.body.contains("id=\"tabBtnRemote\""))
            assertTrue(resp.body.contains("id=\"panel-remote\""))
            RemoteAction.entries.forEach { action ->
                assertTrue(
                    "HTML missing data-remote-action=\"${action.apiName}\"",
                    resp.body.contains("data-remote-action=\"${action.apiName}\"")
                )
            }
        } finally {
            server.stop()
        }
    }

    @Test
    fun `POST api remote accepts every action and returns nowPlaying`() {
        val received = mutableListOf<RemoteCommand>()
        val status = RemoteNowPlaying(
            screen = "Live TV Player",
            title = "ESPN HD",
            subtitle = "SportsCenter",
            isPlaying = true,
            isLive = true,
            canRestart = true,
            aiCcEnabled = true,
            nativeCcEnabled = false
        )
        val server = LocalWebSettingsServer(
            settingsStore = InMemorySettingsStore(),
            preferredPorts = 0..0,
            snapshotProvider = { WebSettingsSnapshot(nowPlaying = status) },
            onRemoteCommand = { received.add(it) }
        )
        val port = server.start()
        try {
            val base = "http://127.0.0.1:$port"

            // GET /api/remote/status
            val statusResp = httpGet("$base/api/remote/status")
            assertEquals(200, statusResp.code)
            val statusNp = json.parseToJsonElement(statusResp.body).jsonObject.getValue("nowPlaying").jsonObject
            assertEquals("Live TV Player", statusNp.getValue("screen").jsonPrimitive.content)
            assertEquals("ESPN HD", statusNp.getValue("title").jsonPrimitive.content)
            assertTrue(statusNp.getValue("isPlaying").jsonPrimitive.boolean)
            assertTrue(statusNp.getValue("aiCcEnabled").jsonPrimitive.boolean)
            assertEquals(false, statusNp.getValue("nativeCcEnabled").jsonPrimitive.boolean)

            // Every valid RemoteAction
            RemoteAction.entries.forEach { action ->
                val text = when (action) {
                    RemoteAction.SEARCH_TEXT -> "lakers"
                    RemoteAction.TYPE_TEXT -> "hello"
                    else -> null
                }
                val body = buildJsonObject {
                    put("action", action.apiName)
                    if (text != null) put("text", text)
                }.toString()
                val resp = httpPostJson("$base/api/remote", body)
                assertEquals("Failed for action ${action.apiName}", 200, resp.code)
                val obj = json.parseToJsonElement(resp.body).jsonObject
                assertTrue(obj.getValue("ok").jsonPrimitive.boolean)
                assertEquals(action.apiName, obj.getValue("action").jsonPrimitive.content)
                assertEquals(
                    "ESPN HD",
                    obj.getValue("nowPlaying").jsonObject.getValue("title").jsonPrimitive.content
                )
            }

            assertEquals(RemoteAction.entries.size, received.size)
            assertEquals(
                RemoteCommand(RemoteAction.SEARCH_TEXT, "lakers"),
                received.first { it.action == RemoteAction.SEARCH_TEXT }
            )
            assertEquals(
                RemoteCommand(RemoteAction.TYPE_TEXT, "hello"),
                received.first { it.action == RemoteAction.TYPE_TEXT }
            )

            // Invalid payloads return 400 without invoking callback
            val countBefore = received.size
            assertEquals(400, httpPostJson("$base/api/remote", "not-json").code)
            assertEquals(400, httpPostJson("$base/api/remote", """{"action":"bogus"}""").code)
            assertEquals(400, httpPostJson("$base/api/remote", """{"action":"type_text","text":""}""").code)
            assertEquals(countBefore, received.size)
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
