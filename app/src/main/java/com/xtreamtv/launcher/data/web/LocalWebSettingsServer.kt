package com.xtreamtv.launcher.data.web

import com.xtreamtv.launcher.data.model.ConnectionTestResult
import com.xtreamtv.launcher.data.model.EmbeddedTailscaleState
import com.xtreamtv.launcher.data.model.HomeRowConfig
import com.xtreamtv.launcher.data.model.LauncherSettings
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
import java.nio.charset.StandardCharsets

data class WebSettingsSnapshot(
    val rows: List<HomeRowConfig> = emptyList(),
    val tailscale: EmbeddedTailscaleState = EmbeddedTailscaleState(),
    val connectionLabel: String = "",
    val activeBaseUrl: String = "",
    val favoriteChannelNames: Map<String, String> = emptyMap(),
    val nowPlaying: RemoteNowPlaying = RemoteNowPlaying()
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
    private val onRemoteCommand: (RemoteCommand) -> Unit = {}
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
    }

    private fun nowPlayingToJson(np: RemoteNowPlaying): JsonObject = buildJsonObject {
        put("screen", np.screen)
        put("title", np.title)
        put("subtitle", np.subtitle)
        put("isPlaying", np.isPlaying)
        put("isLive", np.isLive)
        put("canRestart", np.canRestart)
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
        headOnly: Boolean = false
    ) {
        val headers = buildString {
            append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, HEAD, POST, PATCH, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Content-Type\r\n")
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
        private const val MAX_BODY_BYTES = 256 * 1024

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
