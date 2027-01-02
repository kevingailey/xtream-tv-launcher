package com.xtreamtv.launcher.data.cast

import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class AirPlayPlaybackState(
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
    val positionSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val readyToPlay: Boolean = false
)

class AirPlayReceiver(
    private val deviceNameProvider: () -> String,
    private val deviceId: String,
    private val preferredPort: Int = DEFAULT_PORT,
    private val nsdManager: NsdManager? = null,
    private val playbackStateProvider: () -> AirPlayPlaybackState,
    private val onPlay: (url: String, startPositionFraction: Double) -> Unit,
    private val onSeekSec: (Double) -> Unit,
    private val onSetRate: (Double) -> Unit,
    private val onStop: () -> Unit
) {
    private var scope: CoroutineScope? = null
    private var acceptJob: Job? = null
    private var serverSocket: ServerSocket? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private val activeSockets = ConcurrentHashMap.newKeySet<Socket>()
    private val reverseSocketsLock = Any()
    private val reverseSockets = ArrayDeque<Socket>()

    @Volatile
    var port: Int = -1
        private set

    @Volatile
    var isRunning: Boolean = false
        private set

    fun start(): Int {
        if (serverSocket != null && serverSocket?.isClosed == false && port > 0) {
            return port
        }
        val socket = bindPort(preferredPort)
            ?: throw IOException("Unable to bind AirPlay video server port")
        serverSocket = socket
        port = socket.localPort
        isRunning = true

        val srvScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val clientGate = Semaphore(6)
        scope = srvScope
        acceptJob = srvScope.launch {
            while (isActive && !socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: SocketException) {
                    break
                } catch (_: IOException) {
                    if (socket.isClosed) break else continue
                }
                if (!clientGate.tryAcquire()) {
                    runCatching { client.close() }
                    continue
                }
                launch {
                    activeSockets.add(client)
                    try {
                        handleConnection(client, clientGate)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Client reset or closed connection
                    } finally {
                        activeSockets.remove(client)
                        runCatching { client.close() }
                    }
                }
            }
        }
        registerMdns(port)
        return port
    }

    fun stop() {
        isRunning = false
        port = -1
        unregisterMdns()
        runCatching { serverSocket?.close() }
        serverSocket = null
        activeSockets.forEach { runCatching { it.close() } }
        activeSockets.clear()
        synchronized(reverseSocketsLock) {
            reverseSockets.forEach { runCatching { it.close() } }
            reverseSockets.clear()
        }
        acceptJob?.cancel()
        acceptJob = null
        scope?.cancel()
        scope = null
    }

    private fun bindPort(target: Int): ServerSocket? {
        runCatching {
            return ServerSocket(target).apply { reuseAddress = true }
        }
        return runCatching {
            ServerSocket(0).apply { reuseAddress = true }
        }.getOrNull()
    }

    private fun registerMdns(listenPort: Int) {
        val mgr = nsdManager ?: return
        val name = deviceNameProvider().trim().ifBlank { "Xtream TV" }.take(32)
        val info = NsdServiceInfo().apply {
            serviceName = name
            serviceType = SERVICE_TYPE
            port = listenPort
            setAttribute("deviceid", deviceId)
            setAttribute("features", "0x3B")
            setAttribute("model", "AppleTV3,2")
            setAttribute("srcvers", "220.68")
            setAttribute("flags", "0x4")
            setAttribute("vv", "2")
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) = Unit
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo?) {
                if (!isRunning) {
                    runCatching { mgr.unregisterService(this) }
                }
            }
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo?) = Unit
        }
        registrationListener = listener
        runCatching {
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private fun unregisterMdns() {
        val listener = registrationListener ?: return
        registrationListener = null
        runCatching { nsdManager?.unregisterService(listener) }
    }

    private fun handleConnection(socket: Socket, clientGate: Semaphore) {
        var holdingGate = true
        try {
        socket.use { client ->
            runCatching { client.soTimeout = 30_000 }
            val input = BufferedInputStream(client.getInputStream())
            val output = client.getOutputStream()

            while (true) {
                val req = readRequest(input, output) ?: return
                val path = req.target.substringBefore('?')
                val query = parseQuery(req.target)

                when {
                    req.method == "POST" && path == "/reverse" -> {
                        // Release clientGate immediately so idle event sockets never starve AirPlay playback requests.
                        if (holdingGate) {
                            holdingGate = false
                            clientGate.release()
                        }
                        synchronized(reverseSocketsLock) {
                            while (reverseSockets.size >= MAX_REVERSE_SOCKETS) {
                                runCatching { reverseSockets.removeFirst().close() }
                            }
                            reverseSockets.addLast(client)
                        }
                        try {
                            val resp = (
                                "HTTP/1.1 101 Switching Protocols\r\n" +
                                    "Upgrade: PTTH/1.0\r\n" +
                                    "Connection: Upgrade\r\n" +
                                    "\r\n"
                                ).toByteArray(StandardCharsets.ISO_8859_1)
                            output.write(resp)
                            output.flush()
                            runCatching {
                                client.keepAlive = true
                                client.soTimeout = REVERSE_TIMEOUT_MS
                            }
                            val discard = ByteArray(256)
                            while (isRunning && input.read(discard) != -1) {
                                // Keep event socket open until sender disconnects or timeout
                            }
                        } finally {
                            synchronized(reverseSocketsLock) { reverseSockets.remove(client) }
                        }
                        return
                    }

                    req.method == "GET" && path == "/server-info" -> {
                        val xml = buildServerInfoXml(deviceId)
                        writeResponse(output, 200, "OK", "text/x-apple-plist+xml", xml.toByteArray(StandardCharsets.UTF_8))
                    }

                    req.method == "POST" && path == "/play" -> {
                        val (url, startFraction) = parsePlayBody(req.body, req.headers["content-type"].orEmpty())
                        if (url.isNullOrBlank()) {
                            writeResponse(output, 400, "Bad Request", "text/plain", ByteArray(0))
                        } else {
                            onPlay(url, startFraction)
                            writeResponse(output, 200, "OK", "text/plain", ByteArray(0))
                        }
                    }

                    req.method == "GET" && path == "/scrub" -> {
                        val st = playbackStateProvider()
                        val txt = String.format(
                            Locale.US,
                            "duration: %.6f\nposition: %.6f\n",
                            st.durationSec.coerceAtLeast(0.0),
                            st.positionSec.coerceAtLeast(0.0)
                        )
                        writeResponse(output, 200, "OK", "text/parameters", txt.toByteArray(StandardCharsets.UTF_8))
                    }

                    req.method == "POST" && path == "/scrub" -> {
                        val pos = query["position"]?.toDoubleOrNull()
                        if (pos != null && pos.isFinite()) {
                            onSeekSec(pos.coerceAtLeast(0.0))
                        }
                        writeResponse(output, 200, "OK", "text/plain", ByteArray(0))
                    }

                    req.method == "POST" && path == "/rate" -> {
                        val rate = query["value"]?.toDoubleOrNull() ?: 1.0
                        if (rate.isFinite()) {
                            onSetRate(rate)
                        }
                        writeResponse(output, 200, "OK", "text/plain", ByteArray(0))
                    }

                    req.method == "POST" && path == "/stop" -> {
                        onStop()
                        writeResponse(output, 200, "OK", "text/plain", ByteArray(0))
                    }

                    req.method == "GET" && path == "/playback-info" -> {
                        val xml = buildPlaybackInfoXml(playbackStateProvider())
                        writeResponse(output, 200, "OK", "text/x-apple-plist+xml", xml.toByteArray(StandardCharsets.UTF_8))
                    }

                    (req.method == "PUT" && path == "/setProperty") ||
                        (req.method == "POST" && path == "/getProperty") ||
                        (req.method == "POST" && path == "/photo") -> {
                        val emptyPlist = EMPTY_PLIST_XML.toByteArray(StandardCharsets.UTF_8)
                        writeResponse(output, 200, "OK", "text/x-apple-plist+xml", emptyPlist)
                    }

                    else -> {
                        writeResponse(output, 200, "OK", "text/plain", ByteArray(0))
                    }
                }

                if (req.headers["connection"]?.equals("close", ignoreCase = true) == true) {
                    return
                }
            }
        }
        } finally {
            if (holdingGate) {
                clientGate.release()
            }
        }
    }

    private fun readRequest(input: BufferedInputStream, output: OutputStream): RawHttpRequest? {
        val headerOut = ByteArrayOutputStream()
        var matched = 0
        while (headerOut.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b == -1) return null
            headerOut.write(b)
            matched = when {
                (matched == 0 || matched == 2) && b == '\r'.code -> matched + 1
                (matched == 1 || matched == 3) && b == '\n'.code -> matched + 1
                b == '\r'.code -> 1
                else -> 0
            }
            if (matched == 4) break
        }
        if (matched != 4) return null
        val text = headerOut.toString(StandardCharsets.ISO_8859_1.name())
        val lines = text.split("\r\n").filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null
        val firstParts = lines.first().split(' ')
        if (firstParts.size < 2) return null
        val method = firstParts[0].uppercase(Locale.US)
        val target = firstParts[1]
        val headers = HashMap<String, String>()
        for (i in 1 until lines.size) {
            val idx = lines[i].indexOf(':')
            if (idx > 0) {
                headers[lines[i].substring(0, idx).trim().lowercase(Locale.US)] =
                    lines[i].substring(idx + 1).trim()
            }
        }
        val rawLen = headers["content-length"]?.toLongOrNull() ?: 0L
        if (rawLen < 0L || rawLen > MAX_BODY_BYTES.toLong()) {
            runCatching { writeResponse(output, 413, "Payload Too Large", "text/plain", ByteArray(0)) }
            return null
        }
        val contentLength = rawLen.toInt()
        val body = ByteArray(contentLength)
        var readTotal = 0
        while (readTotal < contentLength) {
            val n = input.read(body, readTotal, contentLength - readTotal)
            if (n == -1) break
            readTotal += n
        }
        if (readTotal < contentLength) return null
        return RawHttpRequest(method, target, headers, body)
    }

    private fun writeResponse(
        output: OutputStream,
        code: Int,
        reason: String,
        contentType: String,
        body: ByteArray
    ) {
        val header = buildString {
            append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            append("\r\n")
        }.toByteArray(StandardCharsets.ISO_8859_1)
        output.write(header)
        if (body.isNotEmpty()) output.write(body)
        output.flush()
    }

    private data class RawHttpRequest(
        val method: String,
        val target: String,
        val headers: Map<String, String>,
        val body: ByteArray
    )

    companion object {
        const val DEFAULT_PORT = 7000
        const val SERVICE_TYPE = "_airplay._tcp."
        private const val MAX_HEADER_BYTES = 16 * 1024
        private const val MAX_BODY_BYTES = 1024 * 1024
        private const val MAX_REVERSE_SOCKETS = 2
        private const val REVERSE_TIMEOUT_MS = 120_000
        private const val EMPTY_PLIST_XML =
            """<?xml version="1.0" encoding="UTF-8"?><!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd"><plist version="1.0"><dict/></plist>"""

        fun parsePlayBody(body: ByteArray, contentType: String): Pair<String?, Double> {
            if (body.isEmpty()) return null to 0.0
            if (BinaryPlistParser.isBinaryPlist(body) || contentType.contains("binary-plist", ignoreCase = true)) {
                val dict = BinaryPlistParser.parseDict(body) ?: return null to 0.0
                val url = dict["Content-Location"]?.toString()?.trim()
                val startPos = when (val raw = dict["Start-Position"]) {
                    is Number -> raw.toDouble()
                    is String -> raw.toDoubleOrNull() ?: 0.0
                    else -> 0.0
                }.coerceIn(0.0, 1.0)
                return url to startPos
            }
            val text = String(body, StandardCharsets.UTF_8)
            var url: String? = null
            var startPos = 0.0
            for (line in text.lineSequence()) {
                val idx = line.indexOf(':')
                if (idx <= 0) continue
                val key = line.substring(0, idx).trim().lowercase(Locale.US)
                val value = line.substring(idx + 1).trim()
                when (key) {
                    "content-location" -> url = value
                    "start-position" -> startPos = value.toDoubleOrNull()?.coerceIn(0.0, 1.0) ?: 0.0
                }
            }
            return url to startPos
        }

        fun buildServerInfoXml(deviceId: String): String = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            <plist version="1.0">
            <dict>
              <key>deviceid</key>
              <string>$deviceId</string>
              <key>features</key>
              <integer>59</integer>
              <key>model</key>
              <string>AppleTV3,2</string>
              <key>protovers</key>
              <string>1.0</string>
              <key>srcvers</key>
              <string>220.68</string>
            </dict>
            </plist>
        """.trimIndent()

        fun buildPlaybackInfoXml(state: AirPlayPlaybackState): String {
            val rate = if (state.isPlaying && !state.isPaused) 1.0 else 0.0
            val dur = state.durationSec.coerceAtLeast(0.0)
            val pos = state.positionSec.coerceAtLeast(0.0)
            val ready = if (state.readyToPlay) "<true/>" else "<false/>"
            val bufEmpty = if (state.readyToPlay) "<false/>" else "<true/>"
            val ranges = if (dur > 0.0) {
                String.format(
                    Locale.US,
                    """<array><dict><key>duration</key><real>%.3f</real><key>start</key><real>0.0</real></dict></array>""",
                    dur
                )
            } else {
                "<array/>"
            }
            return String.format(
                Locale.US,
                """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>duration</key><real>%.3f</real>
  <key>position</key><real>%.3f</real>
  <key>rate</key><real>%.1f</real>
  <key>readyToPlay</key>%s
  <key>playbackBufferEmpty</key>%s
  <key>playbackLikelyToKeepUp</key>%s
  <key>loadedTimeRanges</key>%s
  <key>seekableTimeRanges</key>%s
</dict>
</plist>""",
                dur, pos, rate, ready, bufEmpty, ready, ranges, ranges
            )
        }

        private fun parseQuery(target: String): Map<String, String> {
            val q = target.substringAfter('?', "")
            if (q.isBlank()) return emptyMap()
            val out = HashMap<String, String>()
            for (part in q.split('&')) {
                val eq = part.indexOf('=')
                if (eq > 0) {
                    val k = runCatching { URLDecoder.decode(part.substring(0, eq), "UTF-8") }.getOrDefault(part.substring(0, eq))
                    val v = runCatching { URLDecoder.decode(part.substring(eq + 1), "UTF-8") }.getOrDefault(part.substring(eq + 1))
                    out[k.lowercase(Locale.US)] = v
                }
            }
            return out
        }
    }
}
