package com.xtreamtv.launcher.data.xtream

import com.xtreamtv.launcher.data.model.StreamFormat
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Base64

class XtreamUrlBuilderTest {

    @Test
    fun `normalizes server URL and builds live movie and episode URLs`() {
        assertEquals("http://tv.example.com:8080", XtreamUrlBuilder.normalizeServerUrl("tv.example.com:8080/"))
        assertEquals(
            "http://tv.example.com:8080/live/alice/s3cret/101.m3u8",
            XtreamUrlBuilder.liveUrl("tv.example.com:8080", "alice", "s3cret", "101", StreamFormat.HLS)
        )
        assertEquals(
            "http://tv.example.com:8080/live/alice/s3cret/101.ts",
            XtreamUrlBuilder.liveUrl("http://tv.example.com:8080/", "alice", "s3cret", "101", StreamFormat.MPEG_TS)
        )
        assertEquals(
            "http://tv.example.com:8080/movie/alice/s3cret/555.mkv",
            XtreamUrlBuilder.movieUrl("http://tv.example.com:8080", "alice", "s3cret", "555", "mkv")
        )
        assertEquals(
            "http://tv.example.com:8080/series/alice/s3cret/999.mp4",
            XtreamUrlBuilder.seriesEpisodeUrl("http://tv.example.com:8080", "alice", "s3cret", "999", "")
        )
    }

    @Test
    fun `builds Xtream timeshift catch-up URL preferring server startRaw clock and clamping duration`() {
        val url = XtreamUrlBuilder.catchUpUrl(
            serverUrl = "http://tv.example.com:8080",
            username = "alice",
            password = "pw",
            streamId = "101",
            startRaw = "2026-12-27 14:30:00",
            startTimeMs = 0L,
            durationMinutes = 10,
            serverTimezone = "America/Denver",
            extension = "ts"
        )
        assertEquals("http://tv.example.com:8080/timeshift/alice/pw/15/2026-12-27:14-30/101.ts", url)

        val tzFallback = XtreamUrlBuilder.catchUpUrl(
            serverUrl = "http://tv.example.com:8080",
            username = "alice",
            password = "pw",
            streamId = "101",
            startRaw = null,
            startTimeMs = 1_766_844_000_000L, // 2025-12-27T14:00:00Z
            durationMinutes = 60,
            serverTimezone = "UTC",
            extension = "m3u8"
        )
        assertEquals("http://tv.example.com:8080/timeshift/alice/pw/60/2025-12-27:14-00/101.m3u8", tzFallback)
    }

    @Test
    fun `decodes base64 Xtream EPG text safely and leaves plain text untouched`() {
        val encoded = Base64.getEncoder().encodeToString("Sunday Championship Live".toByteArray(Charsets.UTF_8))
        assertEquals("Sunday Championship Live", XtreamUrlBuilder.decodeXtreamText(encoded))
        assertEquals("Plain Show Title", XtreamUrlBuilder.decodeXtreamText("Plain Show Title"))
        assertEquals("", XtreamUrlBuilder.decodeXtreamText(""))
    }
}
