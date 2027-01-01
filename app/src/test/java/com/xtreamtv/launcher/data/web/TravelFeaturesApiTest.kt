package com.xtreamtv.launcher.data.web

import com.xtreamtv.launcher.data.model.AppTintColor
import com.xtreamtv.launcher.data.model.BufferProfile
import com.xtreamtv.launcher.data.model.MediaCategory
import com.xtreamtv.launcher.data.model.MediaCategoryKind
import com.xtreamtv.launcher.data.network.ConnectionDiagnosticsReport
import com.xtreamtv.launcher.data.network.DiagnosticStatus
import com.xtreamtv.launcher.data.network.DiagnosticStep
import com.xtreamtv.launcher.data.network.SavedWifiNetwork
import com.xtreamtv.launcher.data.network.WifiConnectionStatus
import com.xtreamtv.launcher.data.network.WifiSecurityType
import com.xtreamtv.launcher.data.network.WifiUiState
import com.xtreamtv.launcher.data.settings.InMemorySettingsStore
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

class TravelFeaturesApiTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `channels wifi diagnostics backup and restore endpoints work end to end`() = runTest {
        val store = InMemorySettingsStore()
        val channelActions = mutableListOf<Pair<String, String>>()
        val wifiActions = mutableListOf<String>()
        val report = ConnectionDiagnosticsReport(
            timestampMs = 123456L,
            summary = "All systems healthy",
            steps = listOf(
                DiagnosticStep("Wi-Fi", DiagnosticStatus.OK, "HotelWiFi · 192.168.1.20"),
                DiagnosticStep("Internet & Captive Portal", DiagnosticStatus.OK, "Online (22ms)", latencyMs = 22L)
            )
        )
        val server = LocalWebSettingsServer(
            settingsStore = store,
            preferredPorts = 0..0,
            snapshotProvider = {
                WebSettingsSnapshot(
                    liveCategories = listOf(
                        MediaCategory("10", "Sports", MediaCategoryKind.LIVE),
                        MediaCategory("20", "News", MediaCategoryKind.LIVE)
                    ),
                    liveChannels = listOf(
                        WebChannelSummary("101", "101", "ESPN HD", "10", "Sports", hasCatchUp = true, isFavorite = true, currentProgramTitle = "Live Game", remainingMinutes = 45),
                        WebChannelSummary("202", "202", "CNN HD", "20", "News", hasCatchUp = false, isFavorite = false, currentProgramTitle = "Briefing", remainingMinutes = 12)
                    ),
                    wifiState = WifiUiState(
                        status = WifiConnectionStatus(
                            isWifiEnabled = true,
                            isConnected = true,
                            connectedSsid = "TravelRouter",
                            ipAddress = "192.168.8.120",
                            rssi = -42,
                            linkSpeedMbps = 300,
                            frequencyMhz = 5180,
                            captivePortalDetected = true,
                            captivePortalUrl = "http://hotel.wifi/auth"
                        ),
                        savedNetworks = listOf(SavedWifiNetwork(0, "TravelRouter", WifiSecurityType.WPA2)),
                        hasRootWifiControl = true
                    ),
                    diagnostics = report
                )
            },
            onChannelAction = { id, action ->
                if (id == "101" || id == "202") {
                    channelActions.add(id to action)
                    true
                } else false
            },
            onWifiAction = { action, ssid, _, _, _ ->
                wifiActions.add("$action:${ssid.orEmpty()}")
                Result.success("OK:$action")
            },
            onRunDiagnostics = { report }
        )

        val port = server.start()
        try {
            val base = "http://127.0.0.1:$port"

            // Channels filter & tune
            val chResp = httpGet("$base/api/channels?q=espn&favorites=1&catchup=1")
            assertEquals(200, chResp.code)
            val chJson = json.parseToJsonElement(chResp.body).jsonObject
            assertEquals(1, chJson.getValue("channels").jsonArray.size)
            assertEquals("ESPN HD", chJson.getValue("channels").jsonArray[0].jsonObject.getValue("name").jsonPrimitive.content)

            assertEquals(200, httpPostJson("$base/api/channels/tune", """{"streamId":"101","action":"restart"}""").code)
            assertEquals(listOf("101" to "restart"), channelActions)
            assertEquals(400, httpPostJson("$base/api/channels/tune", """{"streamId":"101","action":"bad"}""").code)
            assertEquals(404, httpPostJson("$base/api/channels/tune", """{"streamId":"999","action":"live"}""").code)

            // Wi-Fi GET & POST
            val wifiResp = httpGet("$base/api/wifi")
            assertEquals(200, wifiResp.code)
            val wifiJson = json.parseToJsonElement(wifiResp.body).jsonObject
            assertTrue(wifiJson.getValue("hasRootWifiControl").jsonPrimitive.boolean)
            assertTrue(wifiJson.getValue("status").jsonObject.getValue("captivePortalDetected").jsonPrimitive.boolean)

            assertEquals(200, httpPostJson("$base/api/wifi", """{"action":"scan"}""").code)
            assertEquals(200, httpPostJson("$base/api/wifi", """{"action":"connect","ssid":"Hotel","security":"OPEN"}""").code)
            assertEquals(400, httpPostJson("$base/api/wifi", """{"action":"bogus"}""").code)
            assertEquals(listOf("scan:", "connect:Hotel"), wifiActions)

            // Diagnostics
            val diagResp = httpPostJson("$base/api/diagnostics", "{}")
            assertEquals(200, diagResp.code)
            assertEquals("All systems healthy", json.parseToJsonElement(diagResp.body).jsonObject.getValue("summary").jsonPrimitive.content)

            // Backup & Restore (wrapped + raw + invalid 400 without mutation)
            val backupResp = httpGet("$base/api/backup")
            assertEquals(200, backupResp.code)
            val backupJson = json.parseToJsonElement(backupResp.body).jsonObject
            assertEquals(1, backupJson.getValue("formatVersion").jsonPrimitive.content.toInt())

            val wrappedRestore = """{"formatVersion":1,"settings":{"tintColor":"EMERALD","bufferProfile":"TRAVEL_HIGH","bootToLastChannel":true,"travelWifiPriority":["GL-MT3000"]}}"""
            assertEquals(200, httpPostJson("$base/api/restore", wrappedRestore).code)
            assertEquals(AppTintColor.EMERALD, store.readCurrent().tintColor)
            assertEquals(BufferProfile.TRAVEL_HIGH, store.readCurrent().bufferProfile)
            assertTrue(store.readCurrent().bootToLastChannel)
            assertEquals(listOf("GL-MT3000"), store.readCurrent().travelWifiPriority)

            // Raw restore
            assertEquals(200, httpPostJson("$base/api/restore", """{"tintColor":"CORAL"}""").code)
            assertEquals(AppTintColor.CORAL, store.readCurrent().tintColor)

            // Invalid restore rejected without mutation
            assertEquals(400, httpPostJson("$base/api/restore", """{"bufferProfile":"NOPE"}""").code)
            assertEquals(AppTintColor.CORAL, store.readCurrent().tintColor)
            assertEquals(BufferProfile.TRAVEL_HIGH, store.readCurrent().bufferProfile)

            // Webpage contains Watch, Settings Wi-Fi sub-screen, and backup download
            val html = httpGet("$base/").body
            assertTrue(html.contains("id=\"tabBtnWatch\""))
            assertTrue(html.contains("id=\"settings-sub-wifi\""))
            assertTrue(html.contains("href=\"/api/backup\""))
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
