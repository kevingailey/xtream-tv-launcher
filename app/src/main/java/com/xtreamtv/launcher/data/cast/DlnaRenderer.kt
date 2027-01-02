package com.xtreamtv.launcher.data.cast

import android.net.wifi.WifiManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketException
import java.nio.charset.StandardCharsets
import java.util.Locale

data class DlnaPlaybackState(
    val transportState: String = "STOPPED",
    val currentUri: String = "",
    val currentTitle: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volumePercent: Int = 50,
    val muted: Boolean = false
)

class DlnaSoapHandler(
    private val friendlyNameProvider: () -> String,
    val udn: String,
    private val stateProvider: () -> DlnaPlaybackState,
    private val onSetUri: (uri: String, title: String) -> Unit = { _, _ -> },
    private val onPlay: (uri: String, title: String) -> Unit,
    private val onPause: () -> Unit,
    private val onStop: () -> Unit,
    private val onSeekMs: (Long) -> Unit,
    private val onSetVolumePercent: (Int) -> Unit,
    private val onSetMute: (Boolean) -> Unit
) {
    @Volatile
    private var pendingUri: String = ""

    @Volatile
    private var pendingTitle: String = ""

    fun deviceDescriptionXml(): String {
        val name = xmlEscape(friendlyNameProvider().trim().ifBlank { "Xtream TV" })
        return """<?xml version="1.0" encoding="UTF-8"?>
<root xmlns="urn:schemas-upnp-org:device-1-0">
  <specVersion><major>1</major><minor>0</minor></specVersion>
  <device>
    <deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType>
    <friendlyName>$name</friendlyName>
    <manufacturer>Xtream TV</manufacturer>
    <modelName>Xtream TV Launcher</modelName>
    <modelNumber>1.0</modelNumber>
    <UDN>uuid:$udn</UDN>
    <serviceList>
      <service>
        <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
        <serviceId>urn:upnp-org:serviceId:AVTransport</serviceId>
        <SCPDURL>/dlna/avtransport.xml</SCPDURL>
        <controlURL>/dlna/avtransport/control</controlURL>
        <eventSubURL>/dlna/avtransport/event</eventSubURL>
      </service>
      <service>
        <serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType>
        <serviceId>urn:upnp-org:serviceId:RenderingControl</serviceId>
        <SCPDURL>/dlna/rendering.xml</SCPDURL>
        <controlURL>/dlna/rendering/control</controlURL>
        <eventSubURL>/dlna/rendering/event</eventSubURL>
      </service>
      <service>
        <serviceType>urn:schemas-upnp-org:service:ConnectionManager:1</serviceType>
        <serviceId>urn:upnp-org:serviceId:ConnectionManager</serviceId>
        <SCPDURL>/dlna/connection.xml</SCPDURL>
        <controlURL>/dlna/connection/control</controlURL>
        <eventSubURL>/dlna/connection/event</eventSubURL>
      </service>
    </serviceList>
  </device>
</root>"""
    }

    fun avTransportScpdXml(): String = AVTRANSPORT_SCPD_XML
    fun renderingControlScpdXml(): String = RENDERING_CONTROL_SCPD_XML
    fun connectionManagerScpdXml(): String = CONNECTION_MANAGER_SCPD_XML

    fun handleAvTransportAction(soapActionHeader: String, bodyXml: String): Pair<Int, String> {
        val action = extractActionName(soapActionHeader, bodyXml)
        val st = stateProvider()
        return when (action) {
            "SetAVTransportURI" -> {
                val rawUri = extractTagValue(bodyXml, "CurrentURI").orEmpty()
                val uri = xmlUnescape(rawUri).trim()
                val metaRaw = extractTagValue(bodyXml, "CurrentURIMetaData").orEmpty()
                val metaXml = xmlUnescape(metaRaw)
                val title = extractTagValue(metaXml, "dc:title")
                    ?.let { xmlUnescape(it).trim() }
                    .orEmpty()
                pendingUri = uri
                pendingTitle = title
                onSetUri(uri, title)
                200 to soapOk("urn:schemas-upnp-org:service:AVTransport:1", action, "")
            }

            "Play" -> {
                val uriToPlay = pendingUri.ifBlank { st.currentUri }
                val titleToPlay = pendingTitle.ifBlank { st.currentTitle }
                onPlay(uriToPlay, titleToPlay)
                200 to soapOk("urn:schemas-upnp-org:service:AVTransport:1", action, "")
            }

            "Pause" -> {
                onPause()
                200 to soapOk("urn:schemas-upnp-org:service:AVTransport:1", action, "")
            }

            "Stop" -> {
                pendingUri = ""
                pendingTitle = ""
                onStop()
                200 to soapOk("urn:schemas-upnp-org:service:AVTransport:1", action, "")
            }

            "Seek" -> {
                val target = extractTagValue(bodyXml, "Target").orEmpty().trim()
                val ms = parseUpnpTimeMs(target)
                if (ms != null) {
                    onSeekMs(ms)
                }
                200 to soapOk("urn:schemas-upnp-org:service:AVTransport:1", action, "")
            }

            "GetTransportInfo" -> {
                val inner = """<CurrentTransportState>${xmlEscape(st.transportState)}</CurrentTransportState><CurrentTransportStatus>OK</CurrentTransportStatus><CurrentSpeed>1</CurrentSpeed>"""
                200 to soapOk("urn:schemas-upnp-org:service:AVTransport:1", action, inner)
            }

            "GetPositionInfo" -> {
                val dur = formatUpnpTime(st.durationMs)
                val pos = formatUpnpTime(st.positionMs)
                val uri = xmlEscape(st.currentUri.ifBlank { pendingUri })
                val inner = """<Track>1</Track><TrackDuration>$dur</TrackDuration><TrackMetaData></TrackMetaData><TrackURI>$uri</TrackURI><RelTime>$pos</RelTime><AbsTime>$pos</AbsTime><RelCount>2147483647</RelCount><AbsCount>2147483647</AbsCount>"""
                200 to soapOk("urn:schemas-upnp-org:service:AVTransport:1", action, inner)
            }

            "GetMediaInfo" -> {
                val dur = formatUpnpTime(st.durationMs)
                val uri = xmlEscape(st.currentUri.ifBlank { pendingUri })
                val inner = """<NrTracks>1</NrTracks><MediaDuration>$dur</MediaDuration><CurrentURI>$uri</CurrentURI><CurrentURIMetaData></CurrentURIMetaData><NextURI></NextURI><NextURIMetaData></NextURIMetaData><PlayMedium>NETWORK</PlayMedium><RecordMedium>NOT_IMPLEMENTED</RecordMedium><WriteStatus>NOT_IMPLEMENTED</WriteStatus>"""
                200 to soapOk("urn:schemas-upnp-org:service:AVTransport:1", action, inner)
            }

            "GetTransportSettings" -> {
                val inner = """<PlayMode>NORMAL</PlayMode><RecQualityMode>NOT_IMPLEMENTED</RecQualityMode>"""
                200 to soapOk("urn:schemas-upnp-org:service:AVTransport:1", action, inner)
            }

            else -> 200 to soapOk("urn:schemas-upnp-org:service:AVTransport:1", action.ifBlank { "Unknown" }, "")
        }
    }

    fun handleRenderingControlAction(soapActionHeader: String, bodyXml: String): Pair<Int, String> {
        val action = extractActionName(soapActionHeader, bodyXml)
        val st = stateProvider()
        return when (action) {
            "GetVolume" -> {
                val vol = st.volumePercent.coerceIn(0, 100)
                200 to soapOk("urn:schemas-upnp-org:service:RenderingControl:1", action, "<CurrentVolume>$vol</CurrentVolume>")
            }

            "SetVolume" -> {
                val raw = extractTagValue(bodyXml, "DesiredVolume")?.trim()?.toIntOrNull()
                if (raw != null) onSetVolumePercent(raw.coerceIn(0, 100))
                200 to soapOk("urn:schemas-upnp-org:service:RenderingControl:1", action, "")
            }

            "GetMute" -> {
                val m = if (st.muted) "1" else "0"
                200 to soapOk("urn:schemas-upnp-org:service:RenderingControl:1", action, "<CurrentMute>$m</CurrentMute>")
            }

            "SetMute" -> {
                val raw = extractTagValue(bodyXml, "DesiredMute")?.trim().orEmpty()
                val muted = raw == "1" || raw.equals("true", ignoreCase = true)
                onSetMute(muted)
                200 to soapOk("urn:schemas-upnp-org:service:RenderingControl:1", action, "")
            }

            else -> 200 to soapOk("urn:schemas-upnp-org:service:RenderingControl:1", action.ifBlank { "Unknown" }, "")
        }
    }

    fun handleConnectionManagerAction(soapActionHeader: String, bodyXml: String): Pair<Int, String> {
        val action = extractActionName(soapActionHeader, bodyXml)
        return when (action) {
            "GetProtocolInfo" -> {
                val inner = "<Source></Source><Sink>${xmlEscape(SINK_PROTOCOLS)}</Sink>"
                200 to soapOk("urn:schemas-upnp-org:service:ConnectionManager:1", action, inner)
            }

            "GetCurrentConnectionIDs" -> {
                200 to soapOk("urn:schemas-upnp-org:service:ConnectionManager:1", action, "<ConnectionIDs>0</ConnectionIDs>")
            }

            "GetCurrentConnectionInfo" -> {
                val inner = "<RcsID>0</RcsID><AVTransportID>0</AVTransportID><ProtocolInfo></ProtocolInfo><PeerConnectionManager></PeerConnectionManager><PeerConnectionID>-1</PeerConnectionID><Direction>Input</Direction><Status>OK</Status>"
                200 to soapOk("urn:schemas-upnp-org:service:ConnectionManager:1", action, inner)
            }

            else -> 200 to soapOk("urn:schemas-upnp-org:service:ConnectionManager:1", action.ifBlank { "Unknown" }, "")
        }
    }

    companion object {
        const val SINK_PROTOCOLS =
            "http-get:*:video/mp4:*,http-get:*:video/x-matroska:*,http-get:*:video/webm:*," +
                "http-get:*:video/quicktime:*,http-get:*:video/MP2T:*," +
                "http-get:*:application/vnd.apple.mpegurl:*,http-get:*:application/x-mpegURL:*," +
                "http-get:*:audio/mpeg:*,http-get:*:audio/aac:*,http-get:*:*:*"

        fun formatUpnpTime(ms: Long): String {
            val totalSec = (ms.coerceAtLeast(0L) / 1000L)
            val h = totalSec / 3600L
            val m = (totalSec % 3600L) / 60L
            val s = totalSec % 60L
            return String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        }

        fun parseUpnpTimeMs(raw: String): Long? {
            val clean = raw.trim().substringBefore('.')
            val parts = clean.split(':')
            if (parts.size != 3) return null
            val h = parts[0].toLongOrNull() ?: return null
            val m = parts[1].toLongOrNull() ?: return null
            val s = parts[2].toLongOrNull() ?: return null
            if (h < 0 || m !in 0..59 || s !in 0..59) return null
            return (h * 3600L + m * 60L + s) * 1000L
        }

        private fun extractActionName(soapActionHeader: String, bodyXml: String): String {
            val cleanHeader = soapActionHeader.trim().trim('"')
            if (cleanHeader.contains('#')) {
                val after = cleanHeader.substringAfterLast('#').trim()
                if (after.isNotBlank()) return after
            }
            val match = Regex("""<(?:[a-zA-Z0-9_]+:)?([A-Za-z0-9_]+)\s+xmlns(?::[a-zA-Z0-9_]+)?="urn:schemas-upnp-org:service:""").find(bodyXml)
            return match?.groupValues?.getOrNull(1).orEmpty()
        }

        private fun extractTagValue(xml: String, tagName: String): String? {
            val escapedTag = Regex.escape(tagName)
            val regex = Regex(
                """<(?:[a-zA-Z0-9_]+:)?$escapedTag(?:\s[^>]*)?>(.*?)</(?:[a-zA-Z0-9_]+:)?$escapedTag>""",
                setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
            )
            return regex.find(xml)?.groupValues?.getOrNull(1)
        }

        private fun soapOk(serviceType: String, action: String, innerXml: String): String =
            """<?xml version="1.0" encoding="utf-8"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><u:${action}Response xmlns:u="$serviceType">$innerXml</u:${action}Response></s:Body></s:Envelope>"""

        private fun xmlEscape(raw: String): String = raw
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")

        private fun xmlUnescape(raw: String): String {
            var s = raw.trim()
            if (s.startsWith("<![CDATA[") && s.endsWith("]]>")) {
                return s.substring(9, s.length - 3)
            }
            s = NUMERIC_ENTITY_REGEX.replace(s) { m ->
                val isHex = m.groupValues[1].isNotEmpty()
                val code = if (isHex) m.groupValues[1].toIntOrNull(16) else m.groupValues[2].toIntOrNull(10)
                if (code != null && code in 1..0xFFFF) code.toChar().toString() else m.value
            }
            return s
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&amp;", "&")
        }

        private val NUMERIC_ENTITY_REGEX = Regex("""&#(?:x([0-9a-fA-F]+)|([0-9]+));""")

        private val AVTRANSPORT_SCPD_XML = """<?xml version="1.0" encoding="UTF-8"?>
<scpd xmlns="urn:schemas-upnp-org:service-1-0">
  <specVersion><major>1</major><minor>0</minor></specVersion>
  <actionList>
    <action><name>SetAVTransportURI</name></action>
    <action><name>Play</name></action>
    <action><name>Pause</name></action>
    <action><name>Stop</name></action>
    <action><name>Seek</name></action>
    <action><name>GetTransportInfo</name></action>
    <action><name>GetPositionInfo</name></action>
    <action><name>GetMediaInfo</name></action>
    <action><name>GetTransportSettings</name></action>
  </actionList>
  <serviceStateTable>
    <stateVariable sendEvents="no"><name>TransportState</name><dataType>string</dataType></stateVariable>
    <stateVariable sendEvents="no"><name>TransportStatus</name><dataType>string</dataType></stateVariable>
  </serviceStateTable>
</scpd>"""

        private val RENDERING_CONTROL_SCPD_XML = """<?xml version="1.0" encoding="UTF-8"?>
<scpd xmlns="urn:schemas-upnp-org:service-1-0">
  <specVersion><major>1</major><minor>0</minor></specVersion>
  <actionList>
    <action><name>GetVolume</name></action>
    <action><name>SetVolume</name></action>
    <action><name>GetMute</name></action>
    <action><name>SetMute</name></action>
  </actionList>
  <serviceStateTable>
    <stateVariable sendEvents="no"><name>Volume</name><dataType>ui2</dataType></stateVariable>
    <stateVariable sendEvents="no"><name>Mute</name><dataType>boolean</dataType></stateVariable>
  </serviceStateTable>
</scpd>"""

        private val CONNECTION_MANAGER_SCPD_XML = """<?xml version="1.0" encoding="UTF-8"?>
<scpd xmlns="urn:schemas-upnp-org:service-1-0">
  <specVersion><major>1</major><minor>0</minor></specVersion>
  <actionList>
    <action><name>GetProtocolInfo</name></action>
    <action><name>GetCurrentConnectionIDs</name></action>
    <action><name>GetCurrentConnectionInfo</name></action>
  </actionList>
  <serviceStateTable>
    <stateVariable sendEvents="no"><name>SinkProtocolInfo</name><dataType>string</dataType></stateVariable>
    <stateVariable sendEvents="no"><name>SourceProtocolInfo</name><dataType>string</dataType></stateVariable>
  </serviceStateTable>
</scpd>"""
    }
}

class DlnaSsdpResponder(
    private val udn: String,
    private val httpPortProvider: () -> Int,
    private val wifiManager: WifiManager? = null
) {
    private var scope: CoroutineScope? = null
    private var listenJob: Job? = null
    private var notifyJob: Job? = null
    private var socket: MulticastSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    @Volatile
    var isRunning: Boolean = false
        private set

    fun start() {
        if (isRunning) return
        isRunning = true
        val srvScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = srvScope
        // Run ALL socket/multicast setup on Dispatchers.IO so calling start() from Main never throws NetworkOnMainThreadException.
        listenJob = srvScope.launch {
            val mLock = runCatching {
                wifiManager?.createMulticastLock("XtreamDlnaSsdp")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }.getOrNull()
            multicastLock = mLock

            val group = runCatching { InetAddress.getByName(SSDP_ADDR) }.getOrNull() ?: run {
                isRunning = false
                releaseLock()
                return@launch
            }
            val lanIface = resolveLanNetworkInterface()
            val sock = runCatching {
                MulticastSocket(null).apply {
                    reuseAddress = true
                    soTimeout = 0
                    bind(InetSocketAddress(SSDP_PORT))
                    if (lanIface != null) {
                        runCatching { joinGroup(InetSocketAddress(group, SSDP_PORT), lanIface) }
                            .onFailure { joinGroup(group) }
                    } else {
                        joinGroup(group)
                    }
                }
            }.getOrNull() ?: run {
                isRunning = false
                releaseLock()
                return@launch
            }
            if (!isActive || !isRunning) {
                runCatching { sock.close() }
                releaseLock()
                return@launch
            }
            socket = sock

            notifyJob = srvScope.launch {
                while (isActive && !sock.isClosed) {
                    sendNotify(sock, group, alive = true)
                    delay(NOTIFY_INTERVAL_MS)
                }
            }

            val buf = ByteArray(2048)
            while (isActive && !sock.isClosed) {
                val pkt = DatagramPacket(buf, buf.size)
                try {
                    sock.receive(pkt)
                } catch (_: SocketException) {
                    break
                } catch (_: Exception) {
                    if (sock.isClosed) break else continue
                }
                val text = String(pkt.data, pkt.offset, pkt.length, StandardCharsets.UTF_8)
                if (!text.startsWith("M-SEARCH", ignoreCase = true)) continue
                val st = extractHeader(text, "st")?.lowercase(Locale.US).orEmpty()
                val matchTarget = when (st) {
                    "ssdp:all" -> "urn:schemas-upnp-org:device:MediaRenderer:1"
                    "upnp:rootdevice" -> "upnp:rootdevice"
                    "urn:schemas-upnp-org:device:mediarenderer:1" -> "urn:schemas-upnp-org:device:MediaRenderer:1"
                    "urn:schemas-upnp-org:service:avtransport:1" -> "urn:schemas-upnp-org:service:AVTransport:1"
                    "urn:schemas-upnp-org:service:renderingcontrol:1" -> "urn:schemas-upnp-org:service:RenderingControl:1"
                    "uuid:${udn.lowercase(Locale.US)}" -> "uuid:$udn"
                    else -> null
                } ?: continue
                val webPort = httpPortProvider()
                val lanIp = resolveLanIpv4() ?: continue
                if (webPort <= 0) continue
                val location = "http://$lanIp:$webPort/dlna/description.xml"
                val usn = if (matchTarget == "uuid:$udn") "uuid:$udn" else "uuid:$udn::$matchTarget"
                val reply = (
                    "HTTP/1.1 200 OK\r\n" +
                        "CACHE-CONTROL: max-age=1800\r\n" +
                        "EXT:\r\n" +
                        "LOCATION: $location\r\n" +
                        "SERVER: Android/UPnP/1.0 XtreamTV/1.0\r\n" +
                        "ST: $matchTarget\r\n" +
                        "USN: $usn\r\n" +
                        "\r\n"
                    ).toByteArray(StandardCharsets.UTF_8)
                runCatching {
                    sock.send(DatagramPacket(reply, reply.size, pkt.address, pkt.port))
                }
            }
        }
    }

    fun stop() {
        isRunning = false
        val sock = socket
        socket = null
        val prevNotify = notifyJob
        val prevListen = listenJob
        val prevScope = scope
        notifyJob = null
        listenJob = null
        scope = null
        prevNotify?.cancel()
        prevListen?.cancel()
        prevScope?.cancel()
        if (sock != null && !sock.isClosed) {
            Thread({
                runCatching {
                    val group = InetAddress.getByName(SSDP_ADDR)
                    sendNotify(sock, group, alive = false)
                }
                runCatching { sock.close() }
                releaseLock()
            }, "XtreamDlnaStop").apply {
                isDaemon = true
                start()
            }
        } else {
            releaseLock()
        }
    }

    private fun sendNotify(sock: MulticastSocket, group: InetAddress, alive: Boolean) {
        val webPort = httpPortProvider()
        val lanIp = resolveLanIpv4() ?: return
        if (webPort <= 0) return
        val location = "http://$lanIp:$webPort/dlna/description.xml"
        val nts = if (alive) "ssdp:alive" else "ssdp:byebye"
        val targets = listOf(
            "upnp:rootdevice",
            "uuid:$udn",
            "urn:schemas-upnp-org:device:MediaRenderer:1",
            "urn:schemas-upnp-org:service:AVTransport:1",
            "urn:schemas-upnp-org:service:RenderingControl:1"
        )
        for (nt in targets) {
            val usn = if (nt == "uuid:$udn") "uuid:$udn" else "uuid:$udn::$nt"
            val msg = buildString {
                append("NOTIFY * HTTP/1.1\r\n")
                append("HOST: $SSDP_ADDR:$SSDP_PORT\r\n")
                if (alive) {
                    append("CACHE-CONTROL: max-age=1800\r\n")
                    append("LOCATION: $location\r\n")
                    append("SERVER: Android/UPnP/1.0 XtreamTV/1.0\r\n")
                }
                append("NT: $nt\r\n")
                append("NTS: $nts\r\n")
                append("USN: $usn\r\n")
                append("\r\n")
            }.toByteArray(StandardCharsets.UTF_8)
            runCatching {
                sock.send(DatagramPacket(msg, msg.size, group, SSDP_PORT))
            }
        }
    }

    private fun releaseLock() {
        val lock = multicastLock ?: return
        multicastLock = null
        runCatching {
            if (lock.isHeld) lock.release()
        }
    }

    private fun extractHeader(raw: String, name: String): String? {
        for (line in raw.lineSequence()) {
            val idx = line.indexOf(':')
            if (idx > 0 && line.substring(0, idx).trim().equals(name, ignoreCase = true)) {
                return line.substring(idx + 1).trim()
            }
        }
        return null
    }

    private fun resolveLanNetworkInterface(): NetworkInterface? {
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                val name = iface.name.orEmpty().lowercase(Locale.US)
                if (!iface.isUp || iface.isLoopback || name.startsWith("tun") || name.startsWith("tailscale")) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        return iface
                    }
                }
            }
        }
        return null
    }

    private fun resolveLanIpv4(): String? {
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
            var fallback: String? = null
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                            return ip
                        }
                        if (fallback == null) fallback = ip
                    }
                }
            }
            return fallback
        }
        return null
    }

    companion object {
        const val SSDP_ADDR = "239.255.255.250"
        const val SSDP_PORT = 1900
        private const val NOTIFY_INTERVAL_MS = 60_000L
    }
}
