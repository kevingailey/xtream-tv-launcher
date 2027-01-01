package com.xtreamtv.launcher.data.cast

import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.settings.InMemorySettingsStore
import com.xtreamtv.launcher.data.web.CastActionResult
import com.xtreamtv.launcher.data.web.CastReceiversStatus
import com.xtreamtv.launcher.data.web.LocalWebSettingsServer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.nio.file.Files

class CastReceiverTest {

    @Test
    fun `CastUrlRouter routes streaming apps to handoff and direct videos to player`() {
        val yt = CastUrlRouter.route("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        assertTrue(yt is CastRouteDecision.HandoffToApp)
        assertEquals("YouTube", (yt as CastRouteDecision.HandoffToApp).appName)

        val ytShort = CastUrlRouter.route("https://youtu.be/dQw4w9WgXcQ")
        assertEquals("YouTube", (ytShort as CastRouteDecision.HandoffToApp).appName)

        val nf = CastUrlRouter.route("https://www.netflix.com/watch/80057281")
        assertEquals("Netflix", (nf as CastRouteDecision.HandoffToApp).appName)

        val pv = CastUrlRouter.route("https://www.primevideo.com/detail/0ABC")
        assertEquals("Prime Video", (pv as CastRouteDecision.HandoffToApp).appName)

        val amz = CastUrlRouter.route("https://www.amazon.com/gp/video/detail/B00")
        assertEquals("Prime Video", (amz as CastRouteDecision.HandoffToApp).appName)

        val dp = CastUrlRouter.route("https://www.disneyplus.com/video/123")
        assertEquals("Disney+", (dp as CastRouteDecision.HandoffToApp).appName)

        val max = CastUrlRouter.route("https://play.max.com/video/watch/456")
        assertEquals("HBO Max", (max as CastRouteDecision.HandoffToApp).appName)

        val hulu = CastUrlRouter.route("https://www.hulu.com/watch/789")
        assertEquals("Hulu", (hulu as CastRouteDecision.HandoffToApp).appName)

        val pm = CastUrlRouter.route("https://www.paramountplus.com/live-tv/")
        assertEquals("Paramount+", (pm as CastRouteDecision.HandoffToApp).appName)

        val espn = CastUrlRouter.route("https://www.espn.com/watch/player/_/id/999")
        assertEquals("ESPN", (espn as CastRouteDecision.HandoffToApp).appName)

        val atv = CastUrlRouter.route("https://tv.apple.com/us/movie/test")
        assertEquals("Apple TV", (atv as CastRouteDecision.HandoffToApp).appName)

        // Direct HLS and MP4
        val hls = CastUrlRouter.route("https://cdn.example.com/live/my_stream.m3u8?token=abc")
        assertTrue(hls is CastRouteDecision.PlayInPlayer)
        assertEquals("application/x-mpegURL", (hls as CastRouteDecision.PlayInPlayer).mimeType)
        assertEquals("my stream", hls.title)

        val mp4 = CastUrlRouter.route("http://192.168.1.5/videos/demo-clip.mp4", titleOverride = "Demo")
        assertTrue(mp4 is CastRouteDecision.PlayInPlayer)
        assertEquals("video/mp4", (mp4 as CastRouteDecision.PlayInPlayer).mimeType)
        assertEquals("Demo", mp4.title)

        // forcePlayer bypasses app handoff
        val forced = CastUrlRouter.route("https://www.youtube.com/watch?v=123", forcePlayer = true)
        assertTrue(forced is CastRouteDecision.PlayInPlayer)

        // Invalid / unsafe URLs rejected
        assertTrue(CastUrlRouter.route("javascript:alert(1)") is CastRouteDecision.Rejected)
        assertTrue(CastUrlRouter.route("https://example.com/a;rm -rf /") is CastRouteDecision.Rejected)
        assertTrue(CastUrlRouter.route("   ") is CastRouteDecision.Rejected)
    }

    @Test
    fun `BinaryPlistParser decodes bplist00 dict with Content-Location and Start-Position`() {
        val url = "http://10.0.0.5/vid.mp4"
        val bplist = buildMinimalPlayBplist(url, 0.25)
        assertTrue(BinaryPlistParser.isBinaryPlist(bplist))
        val dict = BinaryPlistParser.parseDict(bplist)
        assertNotNull(dict)
        assertEquals(url, dict!!["Content-Location"])
        assertEquals(0.25, (dict["Start-Position"] as Number).toDouble(), 0.0001)

        val (parsedUrl, parsedPos) = AirPlayReceiver.parsePlayBody(bplist, "application/x-apple-binary-plist")
        assertEquals(url, parsedUrl)
        assertEquals(0.25, parsedPos, 0.0001)
    }

    @Test
    fun `AirPlayReceiver serves server-info, play (text and bplist), scrub, rate, playback-info, and stop`() {
        var lastUrl = ""
        var lastStart = -1.0
        var lastSeek = -1.0
        var lastRate = -1.0
        var stopped = false
        val receiver = AirPlayReceiver(
            deviceNameProvider = { "Test TV" },
            deviceId = "AA:BB:CC:DD:EE:01",
            preferredPort = 0,
            nsdManager = null,
            playbackStateProvider = {
                AirPlayPlaybackState(
                    isPlaying = true,
                    isPaused = false,
                    positionSec = 12.5,
                    durationSec = 120.0,
                    readyToPlay = true
                )
            },
            onPlay = { url, start -> lastUrl = url; lastStart = start },
            onSeekSec = { lastSeek = it },
            onSetRate = { lastRate = it },
            onStop = { stopped = true }
        )
        val port = receiver.start()
        val client = OkHttpClient()
        try {
            val base = "http://127.0.0.1:$port"

            client.newCall(Request.Builder().url("$base/server-info").get().build()).execute().use { r ->
                assertEquals(200, r.code)
                val body = r.body!!.string()
                assertTrue(body.contains("<integer>59</integer>"))
                assertTrue(body.contains("AA:BB:CC:DD:EE:01"))
            }

            // text/parameters /play
            val txtBody = "Content-Location: http://example.com/a.m3u8\nStart-Position: 0.5\n"
                .toRequestBody("text/parameters".toMediaType())
            client.newCall(Request.Builder().url("$base/play").post(txtBody).build()).execute().use {
                assertEquals(200, it.code)
            }
            assertEquals("http://example.com/a.m3u8", lastUrl)
            assertEquals(0.5, lastStart, 0.0001)

            // binary plist /play
            val bpBody = buildMinimalPlayBplist("http://example.com/b.mp4", 0.1)
                .toRequestBody("application/x-apple-binary-plist".toMediaType())
            client.newCall(Request.Builder().url("$base/play").post(bpBody).build()).execute().use {
                assertEquals(200, it.code)
            }
            assertEquals("http://example.com/b.mp4", lastUrl)
            assertEquals(0.1, lastStart, 0.0001)

            // scrub GET & POST
            client.newCall(Request.Builder().url("$base/scrub").get().build()).execute().use { r ->
                val b = r.body!!.string()
                assertTrue(b.contains("duration: 120.000000"))
                assertTrue(b.contains("position: 12.500000"))
            }
            client.newCall(Request.Builder().url("$base/scrub?position=45.5").post(ByteArray(0).toRequestBody(null)).build())
                .execute().use { assertEquals(200, it.code) }
            assertEquals(45.5, lastSeek, 0.0001)

            // rate POST
            client.newCall(Request.Builder().url("$base/rate?value=0.0").post(ByteArray(0).toRequestBody(null)).build())
                .execute().use { assertEquals(200, it.code) }
            assertEquals(0.0, lastRate, 0.0001)

            // playback-info
            client.newCall(Request.Builder().url("$base/playback-info").get().build()).execute().use { r ->
                val b = r.body!!.string()
                assertTrue(b.contains("<key>readyToPlay</key><true/>"))
                assertTrue(b.contains("120.000"))
            }

            // stop
            client.newCall(Request.Builder().url("$base/stop").post(ByteArray(0).toRequestBody(null)).build())
                .execute().use { assertEquals(200, it.code) }
            assertTrue(stopped)
        } finally {
            receiver.stop()
        }
    }

    @Test
    fun `DlnaSoapHandler handles description, SetAVTransportURI, Play, Pause, Seek, Position, Volume, and ProtocolInfo`() {
        var playedUri = ""
        var playedTitle = ""
        var paused = false
        var stopped = false
        var seekMs = -1L
        var setVol = -1
        var setMute: Boolean? = null

        val handler = DlnaSoapHandler(
            friendlyNameProvider = { "Living Room TV" },
            udn = "1234-5678",
            stateProvider = {
                DlnaPlaybackState(
                    transportState = "PLAYING",
                    currentUri = playedUri,
                    currentTitle = playedTitle,
                    positionMs = 65_000L,
                    durationMs = 300_000L,
                    volumePercent = 40,
                    muted = false
                )
            },
            onPlay = { u, t -> playedUri = u; playedTitle = t },
            onPause = { paused = true },
            onStop = { stopped = true },
            onSeekMs = { seekMs = it },
            onSetVolumePercent = { setVol = it },
            onSetMute = { setMute = it }
        )

        val desc = handler.deviceDescriptionXml()
        assertTrue(desc.contains("<friendlyName>Living Room TV</friendlyName>"))
        assertTrue(desc.contains("urn:schemas-upnp-org:device:MediaRenderer:1"))

        val setUriXml = """<s:Envelope><s:Body><u:SetAVTransportURI><CurrentURI>http://192.168.1.2/clip.mp4?a=1&amp;b=2</CurrentURI><CurrentURIMetaData>&lt;DIDL-Lite&gt;&lt;item&gt;&lt;dc:title&gt;My &amp;quot;Trip&amp;quot;&lt;/dc:title&gt;&lt;/item&gt;&lt;/DIDL-Lite&gt;</CurrentURIMetaData></u:SetAVTransportURI></s:Body></s:Envelope>"""
        val (c1, _) = handler.handleAvTransportAction("\"urn:schemas-upnp-org:service:AVTransport:1#SetAVTransportURI\"", setUriXml)
        assertEquals(200, c1)

        handler.handleAvTransportAction("urn:schemas-upnp-org:service:AVTransport:1#Play", "")
        assertEquals("http://192.168.1.2/clip.mp4?a=1&b=2", playedUri)
        assertTrue(playedTitle.contains("Trip"))

        handler.handleAvTransportAction("urn:schemas-upnp-org:service:AVTransport:1#Pause", "")
        assertTrue(paused)

        handler.handleAvTransportAction("urn:schemas-upnp-org:service:AVTransport:1#Seek", "<Target>0:02:15</Target>")
        assertEquals(135_000L, seekMs)

        val (_, posXml) = handler.handleAvTransportAction("urn:schemas-upnp-org:service:AVTransport:1#GetPositionInfo", "")
        assertTrue(posXml.contains("<RelTime>0:01:05</RelTime>"))
        assertTrue(posXml.contains("<TrackDuration>0:05:00</TrackDuration>"))

        val (_, infoXml) = handler.handleAvTransportAction("urn:schemas-upnp-org:service:AVTransport:1#GetTransportInfo", "")
        assertTrue(infoXml.contains("<CurrentTransportState>PLAYING</CurrentTransportState>"))

        handler.handleRenderingControlAction("urn:schemas-upnp-org:service:RenderingControl:1#SetVolume", "<DesiredVolume>72</DesiredVolume>")
        assertEquals(72, setVol)

        handler.handleRenderingControlAction("urn:schemas-upnp-org:service:RenderingControl:1#SetMute", "<DesiredMute>1</DesiredMute>")
        assertEquals(true, setMute)

        val (_, protoXml) = handler.handleConnectionManagerAction("urn:schemas-upnp-org:service:ConnectionManager:1#GetProtocolInfo", "")
        assertTrue(protoXml.contains("video/mp4"))
        assertTrue(protoXml.contains("application/x-mpegURL"))

        handler.handleAvTransportAction("urn:schemas-upnp-org:service:AVTransport:1#Stop", "")
        assertTrue(stopped)
    }

    @Test
    fun `LocalWebSettingsServer serves cast APIs, streaming upload with Range 206, DLNA XML, and PIN gating`() {
        val tempDir = Files.createTempDirectory("cast_web_test").toFile()
        val cache = CastMediaCache(tempDir)
        var lastToken = ""
        val store = InMemorySettingsStore(LauncherSettings(webSettingsPin = "4321"))
        val dlna = DlnaSoapHandler(
            friendlyNameProvider = { "Test TV" },
            udn = "test-udn",
            stateProvider = { DlnaPlaybackState() },
            onPlay = { _, _ -> },
            onPause = {},
            onStop = {},
            onSeekMs = {},
            onSetVolumePercent = {},
            onSetMute = {}
        )
        val server = LocalWebSettingsServer(
            settingsStore = store,
            preferredPorts = 0..0,
            onCastStatus = {
                CastReceiversStatus(
                    airplayEnabled = true,
                    airplayRunning = true,
                    airplayPort = 7000,
                    dlnaEnabled = true,
                    dlnaRunning = true,
                    deviceName = "Test TV"
                )
            },
            onCastUrl = { url, title, _, _ ->
                CastActionResult(ok = true, mode = "player", title = title.ifBlank { url }, message = "OK")
            },
            onCastUploadStream = { input, len, name, ct ->
                val saved = cache.saveFromStream(input, len, name, ct).getOrThrow()
                lastToken = saved.token
                CastActionResult(ok = true, mode = "player", title = saved.fileName, message = "Uploaded")
            },
            onServeCastMedia = { tok -> cache.getByToken(tok) },
            dlnaHandlerProvider = { dlna }
        )
        val port = server.start()
        val client = OkHttpClient()
        try {
            val base = "http://127.0.0.1:$port"

            // PIN required for /api/cast
            client.newCall(
                Request.Builder().url("$base/api/cast")
                    .post("""{"url":"https://example.com/v.mp4"}""".toRequestBody("application/json".toMediaType()))
                    .build()
            ).execute().use { assertEquals(401, it.code) }

            // DLNA description works without PIN
            client.newCall(Request.Builder().url("$base/dlna/description.xml").get().build()).execute().use { r ->
                assertEquals(200, r.code)
                assertTrue(r.body!!.string().contains("MediaRenderer:1"))
            }

            // Authenticated /api/cast/status
            client.newCall(
                Request.Builder().url("$base/api/cast/status").header("X-Xtream-Pin", "4321").get().build()
            ).execute().use { r ->
                assertEquals(200, r.code)
                val txt = r.body!!.string()
                assertTrue(txt.contains("\"airplayRunning\":true"))
                assertTrue(txt.contains("\"dlnaRunning\":true"))
            }

            // Streaming upload + Range 206 playback
            val payload = ByteArray(1000) { (it % 251).toByte() }
            client.newCall(
                Request.Builder().url("$base/api/cast/upload")
                    .header("X-Xtream-Pin", "4321")
                    .header("X-Cast-Filename", "clip.mp4")
                    .post(payload.toRequestBody("video/mp4".toMediaType()))
                    .build()
            ).execute().use { assertEquals(200, it.code) }
            assertFalse(lastToken.isBlank())

            client.newCall(
                Request.Builder().url("$base/cast-media/$lastToken")
                    .header("Range", "bytes=10-19")
                    .get().build()
            ).execute().use { r ->
                assertEquals(206, r.code)
                assertEquals("bytes 10-19/1000", r.header("Content-Range"))
                val slice = r.body!!.bytes()
                assertEquals(10, slice.size)
                assertEquals(10.toByte(), slice[0])
                assertEquals(19.toByte(), slice[9])
            }
        } finally {
            server.stop()
            cache.clear()
            tempDir.deleteRecursively()
        }
    }

    private fun buildMinimalPlayBplist(contentLocation: String, startPosition: Double): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("bplist00".toByteArray(StandardCharsets.US_ASCII))
        val offsets = mutableListOf<Int>()

        // Obj 0: dict with 2 entries: keys [1, 2], vals [3, 4]
        offsets.add(out.size())
        out.write(0xD2)
        out.write(byteArrayOf(1, 2, 3, 4))

        fun writeAscii(s: String) {
            offsets.add(out.size())
            val bytes = s.toByteArray(StandardCharsets.US_ASCII)
            if (bytes.size < 15) {
                out.write(0x50 or bytes.size)
            } else {
                out.write(0x5F)
                out.write(0x10)
                out.write(bytes.size)
            }
            out.write(bytes)
        }

        // Obj 1: "Content-Location"
        writeAscii("Content-Location")
        // Obj 2: "Start-Position"
        writeAscii("Start-Position")
        // Obj 3: url value
        writeAscii(contentLocation)
        // Obj 4: double value (0x23 + 8-byte IEEE-754 BE)
        offsets.add(out.size())
        out.write(0x23)
        val dbl = ByteBuffer.allocate(8).putDouble(startPosition).array()
        out.write(dbl)

        // Offset table (1-byte offsets)
        val offsetTableOffset = out.size()
        for (o in offsets) out.write(o)

        // 32-byte trailer
        val trailer = ByteBuffer.allocate(32)
        trailer.put(ByteArray(6)) // unused
        trailer.put(1.toByte()) // offsetIntSize
        trailer.put(1.toByte()) // objectRefSize
        trailer.putLong(offsets.size.toLong()) // numObjects
        trailer.putLong(0L) // topObject
        trailer.putLong(offsetTableOffset.toLong())
        out.write(trailer.array())
        return out.toByteArray()
    }
}
