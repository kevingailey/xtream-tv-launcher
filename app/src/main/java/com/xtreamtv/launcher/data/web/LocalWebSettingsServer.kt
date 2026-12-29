package com.xtreamtv.launcher.data.web

import com.xtreamtv.launcher.data.assistant.AssistantReply
import com.xtreamtv.launcher.data.assistant.AssistantUiState
import com.xtreamtv.launcher.data.assistant.LocalTtsState
import com.xtreamtv.launcher.data.assistant.ShowReminder
import com.xtreamtv.launcher.data.model.ConnectionTestResult
import java.util.Base64
import com.xtreamtv.launcher.data.model.EmbeddedTailscaleState
import com.xtreamtv.launcher.data.model.HomeRowConfig
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.model.MediaCategory
import com.xtreamtv.launcher.data.network.ConnectionDiagnosticsReport
import com.xtreamtv.launcher.data.network.WifiNetworkParser
import com.xtreamtv.launcher.data.network.WifiSecurityType
import com.xtreamtv.launcher.data.network.WifiUiState
import com.xtreamtv.launcher.data.root.RootToolsParsers
import com.xtreamtv.launcher.data.root.SavedWifiCredential
import com.xtreamtv.launcher.data.root.SystemHealthSnapshot
import com.xtreamtv.launcher.data.settings.SettingsSchema
import com.xtreamtv.launcher.data.settings.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class WebSettingsSnapshot(
    val rows: List<HomeRowConfig> = emptyList(),
    val tailscale: EmbeddedTailscaleState = EmbeddedTailscaleState(),
    val connectionLabel: String = "",
    val activeBaseUrl: String = "",
    val favoriteChannelNames: Map<String, String> = emptyMap(),
    val nowPlaying: RemoteNowPlaying = RemoteNowPlaying(),
    val wifiState: WifiUiState = WifiUiState(),
    val diagnostics: ConnectionDiagnosticsReport? = null,
    val liveCategories: List<MediaCategory> = emptyList(),
    val liveChannels: List<WebChannelSummary> = emptyList(),
    val assistantState: AssistantUiState = AssistantUiState(),
    val reminders: List<ShowReminder> = emptyList()
)

class LocalWebSettingsServer(
    private val settingsStore: SettingsStore,
    private val preferredPorts: IntRange = 8765..8775,
    private val snapshotProvider: () -> WebSettingsSnapshot = { WebSettingsSnapshot() },
    private val onTestConnection: suspend (serverUrl: String, username: String, password: String) -> ConnectionTestResult = { url, _, _ ->
        ConnectionTestResult(
            success = false,
            normalizedUrl = url,
            message = "Connection testing unavailable"
        )
    },
    private val onRefreshCatalog: () -> Unit = {},
    private val onTailscaleAction: (action: String, authKey: String?) -> Unit = { _, _ -> },
    private val onRemoteCommand: (RemoteCommand) -> Unit = {},
    private val onChannelAction: (streamId: String, action: String) -> Boolean = { _, _ -> false },
    private val onWifiAction: suspend (
        action: String,
        ssid: String?,
        security: WifiSecurityType?,
        passphrase: String?,
        networkId: Int?
    ) -> Result<String> = { _, _, _, _, _ -> Result.failure(UnsupportedOperationException("Wi-Fi control unavailable")) },
    private val onRunDiagnostics: suspend () -> ConnectionDiagnosticsReport = {
        ConnectionDiagnosticsReport(summary = "Diagnostics unavailable")
    },
    private val onAssistantAsk: suspend (
        text: String?,
        audioBytes: ByteArray?,
        filename: String,
        mimeType: String,
        speakOnTv: Boolean,
        returnAudio: Boolean
    ) -> AssistantReply = { _, _, _, _, _, _ ->
        AssistantReply(transcript = "", reply = "Assistant unavailable", error = "Assistant unavailable")
    },
    private val onAssistantListModels: suspend () -> Result<List<String>> = {
        Result.failure(UnsupportedOperationException("Model listing unavailable"))
    },
    private val onAssistantClear: () -> Unit = {},
    private val onReminderAdd: (
        streamId: String,
        channelName: String,
        showTitle: String,
        startTimeMs: Long,
        leadMinutes: Int
    ) -> ShowReminder = { sid, ch, title, startMs, lead ->
        ShowReminder(id = "mem", streamId = sid, channelName = ch, showTitle = title, startTimeMs = startMs, leadMinutes = lead)
    },
    private val onReminderDelete: (id: String) -> Boolean = { false },
    private val onLocalTtsDownload: suspend () -> Result<Unit> = {
        Result.failure(UnsupportedOperationException("Local TTS unavailable"))
    },
    private val onLocalTtsDelete: suspend () -> Unit = {},
    private val onLocalTtsTest: suspend (engine: String) -> Result<Pair<Int, Long>> = {
        Result.failure(UnsupportedOperationException("TTS test unavailable"))
    },
    private val onRootHealth: suspend () -> SystemHealthSnapshot = { SystemHealthSnapshot() },
    private val onRootScreenshot: suspend () -> Result<ByteArray> = {
        Result.failure(UnsupportedOperationException("Screenshot unavailable"))
    },
    private val onRootCec: suspend (action: String) -> Result<String> = {
        Result.failure(UnsupportedOperationException("HDMI-CEC unavailable"))
    },
    private val onRootMaintenance: suspend (action: String, value: Int?) -> Result<String> = { _, _ ->
        Result.failure(UnsupportedOperationException("Root maintenance unavailable"))
    },
    private val onRootDns: suspend (hostname: String) -> Result<String> = {
        Result.failure(UnsupportedOperationException("Private DNS unavailable"))
    },
    private val onRootWifiCredentials: suspend () -> Result<List<SavedWifiCredential>> = {
        Result.failure(UnsupportedOperationException("Wi-Fi credentials unavailable"))
    },
    private val onRootMac: suspend (action: String, mac: String?) -> Result<String> = { _, _ ->
        Result.failure(UnsupportedOperationException("MAC spoofing unavailable"))
    }
) {
    private val json = Json { ignoreUnknownKeys = true }
    private var scope: CoroutineScope? = null
    private var acceptJob: Job? = null
    private var serverSocket: ServerSocket? = null

    @Volatile
    var port: Int = -1
        private set

    fun start(): Int {
        if (serverSocket != null && serverSocket?.isClosed == false && port > 0) {
            return port
        }
        val socket = bindSocket(preferredPorts)
            ?: throw IOException("Could not bind web settings server on ports $preferredPorts")
        serverSocket = socket
        port = socket.localPort

        val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = serverScope
        acceptJob = serverScope.launch {
            while (isActive && !socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: SocketException) {
                    break
                } catch (e: IOException) {
                    if (socket.isClosed) break else continue
                }
                launch {
                    handleClient(client)
                }
            }
        }
        return port
    }

    fun stop() {
        port = -1
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
        scope?.cancel()
        scope = null
    }

    private fun bindSocket(range: IntRange): ServerSocket? {
        for (candidate in range) {
            val socket = runCatching {
                ServerSocket(candidate).apply { reuseAddress = true }
            }.getOrNull()
            if (socket != null) return socket
        }
        return null
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { client ->
            runCatching { client.soTimeout = 10_000 }
            val input = BufferedInputStream(client.getInputStream())
            val output = client.getOutputStream()

            val request = readHttpRequest(input, output) ?: return
            val path = request.path.substringBefore('?')
            val isHead = request.method == "HEAD"
            val routeMethod = if (isHead) "GET" else request.method

            try {
                when {
                    routeMethod == "OPTIONS" -> {
                        writeResponse(output, 204, "No Content", "text/plain; charset=utf-8", ByteArray(0), headOnly = isHead)
                    }

                    routeMethod == "GET" && (path == "/" || path == "/index.html") -> {
                        val settings = settingsStore.readCurrent()
                        val schemaJson = json.encodeToString(SettingsSchema.descriptors())
                        val stateJson = buildStateJson(settings, snapshotProvider()).toString()
                        val html = WebSettingsHtml.render(schemaJson, stateJson)
                        writeResponse(output, 200, "OK", "text/html; charset=utf-8", html.toByteArray(StandardCharsets.UTF_8), headOnly = isHead)
                    }

                    routeMethod == "GET" && path == "/api/schema" -> {
                        val body = json.encodeToString(SettingsSchema.descriptors())
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    routeMethod == "GET" && path == "/api/settings" -> {
                        val settings = settingsStore.readCurrent()
                        writeJson(output, 200, "OK", buildStateJson(settings, snapshotProvider()).toString(), headOnly = isHead)
                    }

                    (routeMethod == "POST" || routeMethod == "PATCH") && path == "/api/settings" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val patch = try {
                            SettingsSchema.parsePatch(parsedObj)
                        } catch (e: IllegalArgumentException) {
                            writeError(output, 400, "Bad Request", e.message ?: "Invalid settings payload")
                            return
                        }
                        val updated = settingsStore.applyPatch(patch)
                        writeJson(output, 200, "OK", buildStateJson(updated, snapshotProvider()).toString())
                    }

                    request.method == "POST" && path == "/api/test-connection" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val current = settingsStore.readCurrent()
                        val serverUrl = parsedObj.stringOrNull("serverUrl") ?: current.serverUrl
                        val username = parsedObj.stringOrNull("username") ?: current.username
                        val password = parsedObj.stringOrNull("password") ?: current.password
                        val result = onTestConnection(serverUrl, username, password)
                        val body = buildJsonObject {
                            put("success", result.success)
                            put("normalizedUrl", result.normalizedUrl)
                            put("liveChannelCount", result.liveChannelCount)
                            put("vodMovieCount", result.vodMovieCount)
                            put("seriesCount", result.seriesCount)
                            put("message", result.message)
                        }.toString()
                        writeJson(output, 200, "OK", body)
                    }

                    request.method == "POST" && path == "/api/refresh" -> {
                        onRefreshCatalog()
                        writeJson(output, 200, "OK", buildJsonObject { put("ok", true) }.toString())
                    }

                    request.method == "POST" && path == "/api/tailscale" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val action = parsedObj.stringOrNull("action").orEmpty().lowercase()
                        if (action !in setOf("connect", "disconnect", "logout", "auth_key")) {
                            writeError(output, 400, "Bad Request", "Invalid tailscale action '$action'")
                            return
                        }
                        val authKey = parsedObj.stringOrNull("authKey")
                        onTailscaleAction(action, authKey)
                        val body = buildJsonObject {
                            put("ok", true)
                            put("tailscale", tailscaleToJson(snapshotProvider().tailscale))
                        }.toString()
                        writeJson(output, 200, "OK", body)
                    }

                    routeMethod == "GET" && path == "/api/remote/status" -> {
                        val body = buildJsonObject {
                            put("nowPlaying", nowPlayingToJson(snapshotProvider().nowPlaying))
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    request.method == "POST" && path == "/api/remote" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val rawAction = parsedObj.stringOrNull("action").orEmpty()
                        val action = RemoteAction.fromApiName(rawAction)
                        if (action == null) {
                            writeError(output, 400, "Bad Request", "Invalid remote action '$rawAction'")
                            return
                        }
                        val text = parsedObj.stringOrNull("text")
                        if (action == RemoteAction.TYPE_TEXT && text.isNullOrEmpty()) {
                            writeError(output, 400, "Bad Request", "Field 'text' is required for type_text")
                            return
                        }
                        onRemoteCommand(RemoteCommand(action = action, text = text))
                        val body = buildJsonObject {
                            put("ok", true)
                            put("action", action.apiName)
                            put("nowPlaying", nowPlayingToJson(snapshotProvider().nowPlaying))
                        }.toString()
                        writeJson(output, 200, "OK", body)
                    }

                    routeMethod == "GET" && path == "/api/channels" -> {
                        val params = parseQueryParams(request.path)
                        val query = params["q"].orEmpty().trim().lowercase()
                        val categoryFilter = params["category"].orEmpty().trim()
                        val favOnly = params["favorites"] == "1" || params["favorites"].equals("true", ignoreCase = true)
                        val catchUpOnly = params["catchup"] == "1" || params["catchup"].equals("true", ignoreCase = true)
                        val snap = snapshotProvider()
                        val matched = snap.liveChannels.filter { ch ->
                            val matchesCat = categoryFilter.isBlank() || categoryFilter == "all" || ch.categoryId == categoryFilter
                            val matchesFav = !favOnly || ch.isFavorite
                            val matchesCu = !catchUpOnly || ch.hasCatchUp
                            val matchesQ = query.isBlank() ||
                                ch.name.lowercase().contains(query) ||
                                ch.number.lowercase().contains(query) ||
                                ch.currentProgramTitle.lowercase().contains(query)
                            matchesCat && matchesFav && matchesCu && matchesQ
                        }
                        val body = buildJsonObject {
                            put("total", matched.size)
                            put("categories", buildJsonArray {
                                snap.liveCategories.forEach { cat ->
                                    add(buildJsonObject {
                                        put("id", cat.id)
                                        put("name", cat.name)
                                    })
                                }
                            })
                            put("channels", buildJsonArray {
                                matched.take(MAX_CHANNEL_RESULTS).forEach { ch ->
                                    add(buildJsonObject {
                                        put("streamId", ch.streamId)
                                        put("number", ch.number)
                                        put("name", ch.name)
                                        put("categoryId", ch.categoryId)
                                        put("categoryName", ch.categoryName)
                                        put("hasCatchUp", ch.hasCatchUp)
                                        put("isFavorite", ch.isFavorite)
                                        put("currentProgramTitle", ch.currentProgramTitle)
                                        put("remainingMinutes", ch.remainingMinutes ?: -1)
                                    })
                                }
                            })
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    request.method == "POST" && path == "/api/channels/tune" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val streamId = parsedObj.stringOrNull("streamId").orEmpty().trim()
                        val action = parsedObj.stringOrNull("action").orEmpty().trim().lowercase().ifBlank { "live" }
                        if (streamId.isBlank()) {
                            writeError(output, 400, "Bad Request", "Field 'streamId' is required")
                            return
                        }
                        if (action !in setOf("live", "restart", "favorite")) {
                            writeError(output, 400, "Bad Request", "Invalid channel action '$action'")
                            return
                        }
                        val ok = onChannelAction(streamId, action)
                        if (!ok) {
                            writeError(output, 404, "Not Found", "Channel '$streamId' not found")
                            return
                        }
                        val body = buildJsonObject {
                            put("ok", true)
                            put("streamId", streamId)
                            put("action", action)
                            put("nowPlaying", nowPlayingToJson(snapshotProvider().nowPlaying))
                        }.toString()
                        writeJson(output, 200, "OK", body)
                    }

                    routeMethod == "GET" && path == "/api/wifi" -> {
                        val body = wifiToJson(snapshotProvider().wifiState).toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    request.method == "POST" && path == "/api/wifi" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val action = parsedObj.stringOrNull("action").orEmpty().trim().lowercase()
                        if (action !in setOf("scan", "connect", "forget", "open_portal", "open_system", "try_travel_fallback")) {
                            writeError(output, 400, "Bad Request", "Invalid wifi action '$action'")
                            return
                        }
                        val ssid = parsedObj.stringOrNull("ssid")
                        val secRaw = parsedObj.stringOrNull("security").orEmpty().uppercase()
                        val security = WifiSecurityType.entries.firstOrNull { it.name == secRaw } ?: WifiSecurityType.WPA2
                        val passphrase = parsedObj.stringOrNull("passphrase")
                        val networkId = (parsedObj["networkId"] as? JsonPrimitive)?.content?.toIntOrNull()
                        val result = onWifiAction(action, ssid, security, passphrase, networkId)
                        result.onSuccess { msg ->
                            val body = buildJsonObject {
                                put("ok", true)
                                put("message", msg)
                                put("wifi", wifiToJson(snapshotProvider().wifiState))
                            }.toString()
                            writeJson(output, 200, "OK", body)
                        }.onFailure { err ->
                            val code = if (err is IllegalArgumentException) 400 else 500
                            val reason = if (code == 400) "Bad Request" else "Internal Server Error"
                            writeError(output, code, reason, err.message ?: "Wi-Fi action failed")
                        }
                    }

                    routeMethod == "GET" && path == "/api/diagnostics" -> {
                        val report = snapshotProvider().diagnostics
                        val body = if (report != null) {
                            diagnosticsToJson(report).toString()
                        } else {
                            buildJsonObject {
                                put("summary", "Not run yet")
                                put("timestampMs", 0L)
                                put("steps", buildJsonArray {})
                            }.toString()
                        }
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    request.method == "POST" && path == "/api/diagnostics" -> {
                        val report = onRunDiagnostics()
                        writeJson(output, 200, "OK", diagnosticsToJson(report).toString())
                    }

                    routeMethod == "GET" && path == "/api/assistant/status" -> {
                        val snap = snapshotProvider()
                        val body = buildJsonObject {
                            put("assistant", assistantStateToJson(snap.assistantState))
                            put("reminders", remindersToJsonArray(snap.reminders))
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    routeMethod == "GET" && path == "/api/assistant/models" -> {
                        onAssistantListModels().onSuccess { models ->
                            val body = buildJsonObject {
                                put("ok", true)
                                put("models", buildJsonArray { models.forEach { add(JsonPrimitive(it)) } })
                            }.toString()
                            writeJson(output, 200, "OK", body, headOnly = isHead)
                        }.onFailure { err ->
                            writeError(output, 502, "Bad Gateway", err.message ?: "Failed to fetch models")
                        }
                    }

                    request.method == "POST" && path == "/api/assistant/ask" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val text = parsedObj.stringOrNull("text")?.trim().orEmpty()
                        val audioB64 = parsedObj.stringOrNull("audioBase64")?.trim().orEmpty()
                        if (text.isBlank() && audioB64.isBlank()) {
                            writeError(output, 400, "Bad Request", "Provide either 'text' or 'audioBase64'")
                            return
                        }
                        val audioBytes = if (audioB64.isNotBlank()) {
                            try {
                                Base64.getDecoder().decode(audioB64)
                            } catch (_: Exception) {
                                writeError(output, 400, "Bad Request", "Invalid base64 in 'audioBase64'")
                                return
                            }
                        } else null
                        val filename = parsedObj.stringOrNull("filename")?.ifBlank { "voice.wav" } ?: "voice.wav"
                        val mimeType = parsedObj.stringOrNull("mimeType")?.ifBlank { "audio/wav" } ?: "audio/wav"
                        val speakOnTv = (parsedObj["speakOnTv"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: true
                        val returnAudio = (parsedObj["returnAudio"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false
                        val reply = onAssistantAsk(
                            text.ifBlank { null },
                            audioBytes,
                            filename,
                            mimeType,
                            speakOnTv,
                            returnAudio
                        )
                        val body = buildJsonObject {
                            put("ok", reply.error == null)
                            put("transcript", reply.transcript)
                            put("reply", reply.reply)
                            reply.error?.let { put("error", it) }
                            put("actions", buildJsonArray {
                                reply.actions.forEach { a ->
                                    add(buildJsonObject {
                                        put("tool", a.tool)
                                        put("summary", a.summary)
                                    })
                                }
                            })
                            if (returnAudio && reply.audioMp3 != null) {
                                put("audioBase64", Base64.getEncoder().encodeToString(reply.audioMp3))
                                put("audioMimeType", reply.audioMimeType)
                            }
                            put("reminders", remindersToJsonArray(snapshotProvider().reminders))
                        }.toString()
                        writeJson(output, if (reply.error == null) 200 else 502, if (reply.error == null) "OK" else "Bad Gateway", body)
                    }

                    request.method == "POST" && path == "/api/assistant/clear" -> {
                        onAssistantClear()
                        writeJson(output, 200, "OK", buildJsonObject { put("ok", true) }.toString())
                    }

                    request.method == "POST" && path == "/api/assistant/tts/download" -> {
                        onLocalTtsDownload().onSuccess {
                            val body = buildJsonObject {
                                put("ok", true)
                                put("localTts", localTtsStateToJson(snapshotProvider().assistantState.localTtsState))
                            }.toString()
                            writeJson(output, 200, "OK", body)
                        }.onFailure { err ->
                            writeError(output, 500, "Internal Server Error", err.message ?: "Failed to download Piper TTS")
                        }
                    }

                    request.method == "POST" && path == "/api/assistant/tts/delete" -> {
                        onLocalTtsDelete()
                        val body = buildJsonObject {
                            put("ok", true)
                            put("localTts", localTtsStateToJson(snapshotProvider().assistantState.localTtsState))
                        }.toString()
                        writeJson(output, 200, "OK", body)
                    }

                    request.method == "POST" && path == "/api/assistant/tts/test" -> {
                        val parsedObj = runCatching { json.parseToJsonElement(request.body).jsonObject }.getOrNull()
                        val engine = parsedObj?.stringOrNull("engine")?.trim()?.ifBlank { "on-device" } ?: "on-device"
                        onLocalTtsTest(engine).onSuccess { (bytes, durationMs) ->
                            val body = buildJsonObject {
                                put("ok", true)
                                put("engine", engine)
                                put("bytes", bytes)
                                put("durationMs", durationMs)
                            }.toString()
                            writeJson(output, 200, "OK", body)
                        }.onFailure { err ->
                            writeError(output, 500, "Internal Server Error", err.message ?: "TTS synthesis failed")
                        }
                    }

                    routeMethod == "GET" && path == "/api/reminders" -> {
                        val body = buildJsonObject {
                            put("reminders", remindersToJsonArray(snapshotProvider().reminders))
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    request.method == "POST" && path == "/api/reminders" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val showTitle = parsedObj.stringOrNull("showTitle")?.trim().orEmpty()
                        val channelName = parsedObj.stringOrNull("channelName")?.trim().orEmpty()
                        val streamId = parsedObj.stringOrNull("streamId")?.trim().orEmpty()
                        val startTimeMs = (parsedObj["startTimeMs"] as? JsonPrimitive)?.content?.toLongOrNull() ?: 0L
                        val leadMinutes = (parsedObj["leadMinutes"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 2
                        if (showTitle.isBlank() || startTimeMs <= 0L) {
                            writeError(output, 400, "Bad Request", "'showTitle' and positive 'startTimeMs' are required")
                            return
                        }
                        val created = onReminderAdd(streamId, channelName.ifBlank { streamId }, showTitle, startTimeMs, leadMinutes)
                        val body = buildJsonObject {
                            put("ok", true)
                            put("reminder", reminderToJson(created))
                            put("reminders", remindersToJsonArray(snapshotProvider().reminders))
                        }.toString()
                        writeJson(output, 200, "OK", body)
                    }

                    request.method == "POST" && path == "/api/reminders/delete" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val id = parsedObj.stringOrNull("id")?.trim().orEmpty()
                        if (id.isBlank()) {
                            writeError(output, 400, "Bad Request", "Field 'id' is required")
                            return
                        }
                        val removed = onReminderDelete(id)
                        val body = buildJsonObject {
                            put("ok", removed)
                            put("reminders", remindersToJsonArray(snapshotProvider().reminders))
                        }.toString()
                        writeJson(output, if (removed) 200 else 404, if (removed) "OK" else "Not Found", body)
                    }

                    routeMethod == "GET" && path == "/api/root/health" -> {
                        val health = onRootHealth()
                        writeJson(output, 200, "OK", systemHealthToJson(health).toString(), headOnly = isHead)
                    }

                    routeMethod == "GET" && path == "/api/root/screenshot" -> {
                        onRootScreenshot().onSuccess { png ->
                            writeResponse(output, 200, "OK", "image/png", png, headOnly = isHead)
                        }.onFailure { err ->
                            writeError(output, 503, "Service Unavailable", err.message ?: "Screenshot failed")
                        }
                    }

                    request.method == "POST" && path == "/api/root/cec" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val action = parsedObj.stringOrNull("action").orEmpty().trim().lowercase()
                        if (action !in setOf("wake", "sleep", "toggle")) {
                            writeError(output, 400, "Bad Request", "Invalid CEC action '$action'")
                            return
                        }
                        onRootCec(action).onSuccess { msg ->
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("action", action)
                                put("message", msg)
                            }.toString())
                        }.onFailure { err ->
                            writeError(output, 500, "Internal Server Error", err.message ?: "HDMI-CEC failed")
                        }
                    }

                    request.method == "POST" && path == "/api/root/maintenance" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val action = parsedObj.stringOrNull("action").orEmpty().trim().lowercase()
                        if (action !in setOf("kill_background", "apply_swappiness", "resize_zram", "reboot")) {
                            writeError(output, 400, "Bad Request", "Invalid maintenance action '$action'")
                            return
                        }
                        val value = (parsedObj["value"] as? JsonPrimitive)?.content?.toIntOrNull()
                        onRootMaintenance(action, value).onSuccess { msg ->
                            val health = if (action == "reboot") SystemHealthSnapshot(hasRoot = true) else onRootHealth()
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("action", action)
                                put("message", msg)
                                put("health", systemHealthToJson(health))
                            }.toString())
                        }.onFailure { err ->
                            val code = if (err is IllegalArgumentException) 400 else 500
                            val reason = if (code == 400) "Bad Request" else "Internal Server Error"
                            writeError(output, code, reason, err.message ?: "Maintenance failed")
                        }
                    }

                    request.method == "POST" && path == "/api/root/dns" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val rawHost = parsedObj.stringOrNull("hostname").orEmpty()
                        val clean = RootToolsParsers.validatePrivateDnsHost(rawHost)
                        if (clean == null) {
                            writeError(output, 400, "Bad Request", "Invalid Private DNS hostname '$rawHost'")
                            return
                        }
                        onRootDns(clean).onSuccess { msg ->
                            val health = onRootHealth()
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("hostname", clean)
                                put("message", msg)
                                put("health", systemHealthToJson(health))
                            }.toString())
                        }.onFailure { err ->
                            val code = if (err is IllegalArgumentException) 400 else 500
                            val reason = if (code == 400) "Bad Request" else "Internal Server Error"
                            writeError(output, code, reason, err.message ?: "DNS update failed")
                        }
                    }

                    routeMethod == "GET" && path == "/api/root/wifi-credentials" -> {
                        onRootWifiCredentials().onSuccess { creds ->
                            val body = buildJsonObject {
                                put("ok", true)
                                put("count", creds.size)
                                put("credentials", buildJsonArray {
                                    creds.forEach { c ->
                                        add(buildJsonObject {
                                            put("ssid", c.ssid)
                                            put("security", c.security)
                                            put("passphrase", c.passphrase)
                                            put("randomizedMac", c.randomizedMac)
                                        })
                                    }
                                })
                            }.toString()
                            writeJson(output, 200, "OK", body, headOnly = isHead)
                        }.onFailure { err ->
                            writeError(output, 500, "Internal Server Error", err.message ?: "Failed to read Wi-Fi credentials")
                        }
                    }

                    request.method == "POST" && path == "/api/root/mac" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val action = parsedObj.stringOrNull("action").orEmpty().trim().lowercase()
                        if (action !in setOf("spoof", "random", "restore")) {
                            writeError(output, 400, "Bad Request", "Invalid MAC action '$action'")
                            return
                        }
                        val mac = parsedObj.stringOrNull("mac")
                        if (action == "spoof" && RootToolsParsers.normalizeMacAddress(mac.orEmpty()) == null) {
                            writeError(output, 400, "Bad Request", "Invalid unicast MAC address '${mac.orEmpty()}'")
                            return
                        }
                        onRootMac(action, mac).onSuccess { msg ->
                            val health = onRootHealth()
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("action", action)
                                put("message", msg)
                                put("health", systemHealthToJson(health))
                            }.toString())
                        }.onFailure { err ->
                            val code = if (err is IllegalArgumentException) 400 else 500
                            val reason = if (code == 400) "Bad Request" else "Internal Server Error"
                            writeError(output, code, reason, err.message ?: "MAC update failed")
                        }
                    }

                    routeMethod == "GET" && path == "/api/backup" -> {
                        val current = settingsStore.readCurrent()
                        val body = buildJsonObject {
                            put("formatVersion", 1)
                            put("exportedAtMs", System.currentTimeMillis())
                            put("settings", SettingsSchema.toJsonObject(current))
                        }.toString()
                        writeResponse(
                            output = output,
                            code = 200,
                            reason = "OK",
                            contentType = "application/json; charset=utf-8",
                            body = body.toByteArray(StandardCharsets.UTF_8),
                            headOnly = isHead,
                            extraHeaders = mapOf(
                                "Content-Disposition" to "attachment; filename=\"xtream-tv-settings-backup.json\""
                            )
                        )
                    }

                    request.method == "POST" && path == "/api/restore" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Backup file must be a valid JSON object")
                            return
                        }
                        val settingsObj = (parsedObj["settings"] as? JsonObject) ?: parsedObj
                        val patch = try {
                            SettingsSchema.parsePatch(settingsObj)
                        } catch (e: IllegalArgumentException) {
                            writeError(output, 400, "Bad Request", e.message ?: "Invalid backup settings")
                            return
                        }
                        val updated = settingsStore.applyPatch(patch)
                        writeJson(output, 200, "OK", buildStateJson(updated, snapshotProvider()).toString())
                    }

                    else -> {
                        writeError(output, 404, "Not Found", "Unknown endpoint: ${request.method} $path")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                runCatching {
                    writeError(output, 500, "Internal Server Error", e.message ?: "Server error")
                }
            }
        }
    }

    private fun buildStateJson(settings: LauncherSettings, snapshot: WebSettingsSnapshot): JsonObject = buildJsonObject {
        put("settings", SettingsSchema.toJsonObject(settings))
        put("rows", buildJsonArray {
            snapshot.rows.forEach { row ->
                add(buildJsonObject {
                    put("id", row.id)
                    put("title", row.title)
                    put("kind", row.kind.name)
                    put("itemCount", row.itemCount)
                    put("isHidden", row.isHidden)
                })
            }
        })
        put("tailscale", tailscaleToJson(snapshot.tailscale))
        put("connection", buildJsonObject {
            put("label", snapshot.connectionLabel)
            put("activeBaseUrl", snapshot.activeBaseUrl)
        })
        put("favoriteChannelNames", buildJsonObject {
            snapshot.favoriteChannelNames.forEach { (id, name) -> put(id, name) }
        })
        put("nowPlaying", nowPlayingToJson(snapshot.nowPlaying))
        put("wifi", wifiToJson(snapshot.wifiState))
        snapshot.diagnostics?.let { put("diagnostics", diagnosticsToJson(it)) }
    }

    private fun wifiToJson(wifi: WifiUiState): JsonObject = buildJsonObject {
        put("hasRootWifiControl", wifi.hasRootWifiControl)
        put("hasLocationPermission", wifi.hasLocationPermission)
        put("isScanning", wifi.isScanning)
        put("isConnecting", wifi.isConnecting)
        put("status", buildJsonObject {
            put("isWifiEnabled", wifi.status.isWifiEnabled)
            put("isConnected", wifi.status.isConnected)
            put("connectedSsid", wifi.status.connectedSsid)
            put("ipAddress", wifi.status.ipAddress)
            put("rssi", wifi.status.rssi)
            put("signalBars", WifiNetworkParser.signalBars(wifi.status.rssi))
            put("linkSpeedMbps", wifi.status.linkSpeedMbps)
            put("frequencyMhz", wifi.status.frequencyMhz)
            put("captivePortalDetected", wifi.status.captivePortalDetected)
            put("captivePortalUrl", wifi.status.captivePortalUrl)
        })
        put("savedNetworks", buildJsonArray {
            wifi.savedNetworks.forEach { n ->
                add(buildJsonObject {
                    put("networkId", n.networkId)
                    put("ssid", n.ssid)
                    put("security", n.security.name)
                })
            }
        })
        put("scannedNetworks", buildJsonArray {
            wifi.scannedNetworks.forEach { n ->
                add(buildJsonObject {
                    put("ssid", n.ssid)
                    put("rssi", n.rssi)
                    put("signalBars", WifiNetworkParser.signalBars(n.rssi))
                    put("frequencyMhz", n.frequencyMhz)
                    put("security", n.security.name)
                    put("isSaved", n.isSaved)
                    put("isConnected", n.isConnected)
                })
            }
        })
    }

    private fun diagnosticsToJson(report: ConnectionDiagnosticsReport): JsonObject = buildJsonObject {
        put("timestampMs", report.timestampMs)
        put("summary", report.summary)
        put("steps", buildJsonArray {
            report.steps.forEach { step ->
                add(buildJsonObject {
                    put("name", step.name)
                    put("status", step.status.name)
                    put("detail", step.detail)
                    step.latencyMs?.let { put("latencyMs", it) }
                })
            }
        })
    }

    private fun parseQueryParams(rawPath: String): Map<String, String> {
        val qIdx = rawPath.indexOf('?')
        if (qIdx == -1 || qIdx == rawPath.lastIndex) return emptyMap()
        val query = rawPath.substring(qIdx + 1)
        val out = mutableMapOf<String, String>()
        query.split('&').forEach { pair ->
            if (pair.isBlank()) return@forEach
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val k = runCatching { URLDecoder.decode(pair.substring(0, eq), "UTF-8") }.getOrDefault(pair.substring(0, eq))
                val v = runCatching { URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrDefault(pair.substring(eq + 1))
                out[k] = v
            }
        }
        return out
    }

    private fun nowPlayingToJson(np: RemoteNowPlaying): JsonObject = buildJsonObject {
        put("screen", np.screen)
        put("title", np.title)
        put("subtitle", np.subtitle)
        put("isPlaying", np.isPlaying)
        put("isLive", np.isLive)
        put("canRestart", np.canRestart)
        put("aiCcEnabled", np.aiCcEnabled)
        put("nativeCcEnabled", np.nativeCcEnabled)
    }

    private fun tailscaleToJson(ts: EmbeddedTailscaleState): JsonObject = buildJsonObject {
        put("status", ts.status.name)
        put("statusLabel", ts.status.label)
        put("isConnected", ts.isConnected)
        put("selfIp", ts.selfIp)
        put("tailnetName", ts.tailnetName)
        put("authUrl", ts.authUrl)
        put("errorMessage", ts.errorMessage ?: "")
    }

    private fun assistantStateToJson(state: AssistantUiState): JsonObject = buildJsonObject {
        put("phase", state.phase.name)
        put("lastTranscript", state.lastTranscript)
        put("lastReply", state.lastReply)
        put("errorMessage", state.errorMessage ?: "")
        put("isLoadingModels", state.isLoadingModels)
        put("localTts", localTtsStateToJson(state.localTtsState))
        put("availableModels", buildJsonArray { state.availableModels.forEach { add(JsonPrimitive(it)) } })
        put("history", buildJsonArray {
            state.history.forEach { turn ->
                add(buildJsonObject {
                    put("role", turn.role)
                    put("text", turn.text)
                    put("timestampMs", turn.timestampMs)
                    put("actions", buildJsonArray {
                        turn.actions.forEach { a ->
                            add(buildJsonObject {
                                put("tool", a.tool)
                                put("summary", a.summary)
                            })
                        }
                    })
                })
            }
        })
    }

    private fun localTtsStateToJson(state: LocalTtsState): JsonObject = buildJsonObject {
        when (state) {
            LocalTtsState.NotDownloaded -> put("status", "NOT_DOWNLOADED")
            is LocalTtsState.Downloading -> {
                put("status", "DOWNLOADING")
                put("progressPercent", state.progressPercent)
                put("stage", state.stage)
            }
            is LocalTtsState.Ready -> {
                put("status", "READY")
                put("totalBytes", state.totalBytes)
            }
            is LocalTtsState.Error -> {
                put("status", "ERROR")
                put("message", state.message)
            }
        }
    }

    private fun reminderToJson(r: ShowReminder): JsonObject = buildJsonObject {
        put("id", r.id)
        put("streamId", r.streamId)
        put("channelName", r.channelName)
        put("showTitle", r.showTitle)
        put("startTimeMs", r.startTimeMs)
        put("leadMinutes", r.leadMinutes)
        put("triggerTimeMs", r.triggerTimeMs)
        put("fired", r.fired)
    }

    private fun systemHealthToJson(h: SystemHealthSnapshot): JsonObject = buildJsonObject {
        put("hasRoot", h.hasRoot)
        h.socTempC?.let { put("socTempC", it) }
        put("thermalZones", buildJsonArray {
            h.thermalZones.forEach { z ->
                add(buildJsonObject {
                    put("zone", z.zone)
                    put("type", z.type)
                    put("tempC", z.tempC)
                })
            }
        })
        put("memTotalMb", h.memTotalMb)
        put("memAvailableMb", h.memAvailableMb)
        put("memUsedMb", h.memUsedMb)
        put("zramTotalMb", h.zramTotalMb)
        put("zramUsedMb", h.zramUsedMb)
        put("zramCompressedMb", h.zramCompressedMb)
        put("zramAlgorithm", h.zramAlgorithm)
        put("swappiness", h.swappiness)
        put("uptimeSec", h.uptimeSec)
        put("loadAvg", h.loadAvg)
        put("hdmiCecEnabled", h.hdmiCecEnabled)
        put("hdmiAutoOffEnabled", h.hdmiAutoOffEnabled)
        put("privateDnsMode", h.privateDnsMode)
        put("privateDnsSpecifier", h.privateDnsSpecifier)
        put("wifiMacCurrent", h.wifiMacCurrent)
        put("wifiMacFactory", h.wifiMacFactory)
        put("remapperRunning", h.remapperRunning)
        put("remapperDevice", h.remapperDevice)
        put("lastCapturedKey", h.lastCapturedKey)
        put("timestampMs", h.timestampMs)
    }

    private fun remindersToJsonArray(list: List<ShowReminder>) = buildJsonArray {
        list.forEach { add(reminderToJson(it)) }
    }

    private fun readHttpRequest(input: BufferedInputStream, output: OutputStream): HttpRequest? {
        val headerBytes = ByteArrayOutputStream()
        var matched = 0
        while (headerBytes.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b == -1) return null
            headerBytes.write(b)
            matched = when {
                (matched == 0 || matched == 2) && b == '\r'.code -> matched + 1
                (matched == 1 || matched == 3) && b == '\n'.code -> matched + 1
                b == '\r'.code -> 1
                else -> 0
            }
            if (matched == 4) break
        }
        val headerText = headerBytes.toString(StandardCharsets.ISO_8859_1.name())
        val lines = headerText.split("\r\n").filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null

        val requestParts = lines.first().split(' ')
        if (requestParts.size < 2) return null
        val method = requestParts[0].uppercase()
        val path = requestParts[1]

        val headers = mutableMapOf<String, String>()
        for (i in 1 until lines.size) {
            val idx = lines[i].indexOf(':')
            if (idx > 0) {
                val k = lines[i].substring(0, idx).trim().lowercase()
                val v = lines[i].substring(idx + 1).trim()
                headers[k] = v
            }
        }

        if (headers["expect"]?.equals("100-continue", ignoreCase = true) == true) {
            output.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray(StandardCharsets.ISO_8859_1))
            output.flush()
        }

        val contentLength = headers["content-length"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        if (contentLength > MAX_BODY_BYTES) {
            writeError(output, 413, "Payload Too Large", "Request body exceeds maximum size")
            return null
        }

        val bodyBytes = ByteArray(contentLength)
        var readTotal = 0
        while (readTotal < contentLength) {
            val read = input.read(bodyBytes, readTotal, contentLength - readTotal)
            if (read == -1) break
            readTotal += read
        }

        return HttpRequest(
            method = method,
            path = path,
            headers = headers,
            body = String(bodyBytes, 0, readTotal, StandardCharsets.UTF_8)
        )
    }

    private fun writeJson(output: OutputStream, code: Int, reason: String, jsonBody: String, headOnly: Boolean = false) {
        writeResponse(output, code, reason, "application/json; charset=utf-8", jsonBody.toByteArray(StandardCharsets.UTF_8), headOnly = headOnly)
    }

    private fun writeError(output: OutputStream, code: Int, reason: String, message: String) {
        val body = buildJsonObject { put("error", message) }.toString()
        writeJson(output, code, reason, body)
    }

    private fun writeResponse(
        output: OutputStream,
        code: Int,
        reason: String,
        contentType: String,
        body: ByteArray,
        headOnly: Boolean = false,
        extraHeaders: Map<String, String> = emptyMap()
    ) {
        val headers = buildString {
            append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, HEAD, POST, PATCH, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Content-Type\r\n")
            extraHeaders.forEach { (k, v) ->
                append(k).append(": ").append(v).append("\r\n")
            }
            append("Connection: close\r\n")
            append("\r\n")
        }.toByteArray(StandardCharsets.ISO_8859_1)
        output.write(headers)
        if (!headOnly && body.isNotEmpty()) output.write(body)
        output.flush()
    }

    private fun JsonObject.stringOrNull(key: String): String? {
        val prim = this[key] as? JsonPrimitive ?: return null
        return if (prim.isString) prim.content else null
    }

    private data class HttpRequest(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val body: String
    )

    companion object {
        private const val MAX_HEADER_BYTES = 16 * 1024
        private const val MAX_BODY_BYTES = 8 * 1024 * 1024
        private const val MAX_CHANNEL_RESULTS = 250

        fun resolveLocalUrls(port: Int, tailscaleIp: String? = null): List<String> {
            if (port <= 0) return emptyList()
            val urls = linkedSetOf<String>()
            val lanIps = mutableListOf<String>()
            val otherIps = mutableListOf<String>()

            runCatching {
                val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
                while (ifaces.hasMoreElements()) {
                    val iface = ifaces.nextElement()
                    if (!iface.isUp || iface.isLoopback) continue
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                            val ip = addr.hostAddress ?: continue
                            if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                                lanIps.add(ip)
                            } else {
                                otherIps.add(ip)
                            }
                        }
                    }
                }
            }

            lanIps.forEach { urls.add("http://$it:$port") }
            otherIps.forEach { urls.add("http://$it:$port") }
            if (!tailscaleIp.isNullOrBlank()) {
                urls.add("http://${tailscaleIp.trim()}:$port")
            }
            return urls.toList()
        }
    }
}
