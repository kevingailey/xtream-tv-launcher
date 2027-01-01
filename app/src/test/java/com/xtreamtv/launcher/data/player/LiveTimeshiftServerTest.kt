package com.xtreamtv.launcher.data.player

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files

class LiveTimeshiftServerTest {

    @Test
    fun `TsSegmenter syncs 188B packets, prepends PAT and PMT, cuts segments, and enforces disk cap`() {
        val dir = Files.createTempDirectory("ts_seg_test").toFile()
        try {
            var fakeNow = 0L
            val seg = TsSegmenter(
                sessionDir = dir,
                maxDiskBytes = 10_000L,
                firstSegmentTargetMs = 1_000L,
                segmentTargetMs = 1_000L,
                segmentMaxMs = 2_000L,
                nowMsProvider = { fakeNow }
            )

            // Garbage prefix bytes to verify sync recovery
            seg.feed(byteArrayOf(0x01, 0x02, 0x03))

            val pat = makePatPacket(programNum = 1, pmtPid = 0x100)
            val pmt = makePmtPacket(pmtPid = 0x100)
            val video = makeH264KeyPacket(pid = 0x101)

            seg.feed(pat)
            seg.feed(pmt)
            fakeNow = 100L
            repeat(15) { seg.feed(video) }
            fakeNow = 1_500L
            repeat(15) { seg.feed(video) }
            fakeNow = 3_000L
            repeat(15) { seg.feed(video) }
            fakeNow = 4_500L
            repeat(15) { seg.feed(video) }
            fakeNow = 6_000L
            repeat(15) { seg.feed(video) }
            seg.flushCurrent(force = true)

            assertTrue("Expected at least 2 segments", seg.segmentCount() >= 2)
            assertTrue("Expected disk cap enforced, got ${seg.totalBytes()}", seg.totalBytes() <= 10_000L)
            val playlist = seg.buildPlaylistM3u8()
            assertTrue(playlist.contains("#EXTM3U"))
            assertTrue(playlist.contains("#EXT-X-MEDIA-SEQUENCE:"))
            assertTrue(playlist.contains(".ts"))

            // Verify every retained segment starts with a PAT packet (0x47 0x40 0x00)
            val lastSegName = playlist.lines().last { it.endsWith(".ts") }
            val seq = lastSegName.removePrefix("seg_").removeSuffix(".ts").toInt()
            val file = seg.segmentFile(seq)
            assertNotNull(file)
            val raw = file!!.readBytes()
            assertEquals(0x47.toByte(), raw[0])
            assertEquals(0x40.toByte(), raw[1])
            assertEquals(0x00.toByte(), raw[2])
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `TsSegmenter waits for H264 SPS before cutting seg_0 even after audio RAI and 256KB`() {
        val dir = Files.createTempDirectory("ts_sps_test").toFile()
        try {
            var fakeNow = 0L
            val seg = TsSegmenter(
                sessionDir = dir,
                maxDiskBytes = 10_000_000L,
                firstSegmentTargetMs = 1_000L,
                segmentTargetMs = 1_500L,
                segmentMaxMs = 8_000L,
                nowMsProvider = { fakeNow }
            )
            val pat = makePatPacket(1, 0x100)
            val pmt = makePmtPacket(0x100)
            val audioRai = makeAudioRaiPacket(pid = 0x102)
            val nonSpsVideo = makeDataPacket(pid = 0x101, pusi = false)
            val spsKey = makeH264KeyPacket(pid = 0x101)

            seg.feed(pat)
            seg.feed(pmt)
            fakeNow = 500L
            repeat(800) { seg.feed(audioRai) }
            repeat(800) { seg.feed(nonSpsVideo) } // >300 KB pre-keyframe
            fakeNow = 2_000L
            repeat(200) { seg.feed(audioRai) }
            assertEquals("Must not cut seg_0 before first SPS/IDR keyframe", 0, seg.segmentCount())

            // Now deliver real H.264 SPS + IDR at t=2100ms, then second GOP SPS at t=3500ms
            fakeNow = 2_100L
            seg.feed(spsKey)
            repeat(20) { seg.feed(nonSpsVideo) }
            fakeNow = 3_500L
            seg.feed(spsKey)
            assertEquals(1, seg.segmentCount())

            val seg0 = seg.segmentFile(0)!!.readBytes()
            // Starts with PAT (0x47 0x40 0x00), then PMT, then H.264 SPS (00 00 01 67)
            assertEquals(0x47.toByte(), seg0[0])
            assertEquals(0x40.toByte(), seg0[1])
            assertEquals(0x00.toByte(), seg0[2])
            var foundSps = false
            for (i in 0 until seg0.size - 4) {
                if (seg0[i].toInt() == 0 && seg0[i + 1].toInt() == 0 && seg0[i + 2].toInt() == 1 && (seg0[i + 3].toInt() and 0x1F) == 7) {
                    foundSps = true
                    break
                }
            }
            assertTrue("seg_0.ts must contain H.264 SPS header", foundSps)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `LiveTimeshiftServer serves loopback playlist and TS segment from upstream stream`() = runTest {
        val dir = Files.createTempDirectory("ts_srv_test").toFile()
        val upstream = MockWebServer()
        val buf = Buffer()
        val pat = makePatPacket(1, 0x100)
        val pmt = makePmtPacket(0x100)
        val video = makeH264KeyPacket(0x101)
        buf.write(pat)
        buf.write(pmt)
        repeat(20) { buf.write(video) }

        upstream.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "video/mp2t")
                .setBody(buf)
        )
        upstream.start()
        val server = LiveTimeshiftServer(cacheRootDir = dir, maxDiskMb = 32)
        try {
            val res = server.start(upstream.url("/live/101.ts").toString(), startupTimeoutMs = 5_000L)
            assertTrue("Expected timeshift start ok: ${res.exceptionOrNull()}", res.isSuccess)
            val playlistUrl = res.getOrThrow()
            val conn = (URL(playlistUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 3_000
                readTimeout = 3_000
            }
            assertEquals(200, conn.responseCode)
            val m3u8 = conn.inputStream.bufferedReader().use { it.readText() }
            assertTrue(m3u8.contains("#EXTM3U"))
            assertTrue("Expected monotonic target duration >= 6s, got:\n$m3u8", m3u8.contains("#EXT-X-TARGETDURATION:6"))
            val segName = m3u8.lines().first { it.endsWith(".ts") }
            val segUrl = playlistUrl.substringBeforeLast('/') + "/" + segName
            val segConn = (URL(segUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 3_000
                readTimeout = 3_000
            }
            assertEquals(200, segConn.responseCode)
            val segBytes = segConn.inputStream.readBytes()
            assertTrue(segBytes.isNotEmpty())
            assertEquals(0x47.toByte(), segBytes[0])
        } finally {
            server.release()
            upstream.shutdown()
            dir.deleteRecursively()
        }
    }

    private fun makePatPacket(programNum: Int, pmtPid: Int): ByteArray {
        val p = ByteArray(188) { 0xFF.toByte() }
        p[0] = 0x47
        p[1] = 0x40 // PUSI=1, PID=0
        p[2] = 0x00
        p[3] = 0x10 // payload only
        p[4] = 0x00 // pointer field
        p[5] = 0x00 // table_id PAT
        p[6] = 0xB0.toByte()
        p[7] = 0x0D // section length 13
        p[8] = 0x00; p[9] = 0x01 // transport_stream_id
        p[10] = 0xC1.toByte()
        p[11] = 0x00; p[12] = 0x00
        p[13] = ((programNum shr 8) and 0xFF).toByte()
        p[14] = (programNum and 0xFF).toByte()
        p[15] = (0xE0 or ((pmtPid shr 8) and 0x1F)).toByte()
        p[16] = (pmtPid and 0xFF).toByte()
        return p
    }

    private fun makePmtPacket(pmtPid: Int): ByteArray {
        val p = ByteArray(188) { 0xFF.toByte() }
        p[0] = 0x47
        p[1] = (0x40 or ((pmtPid shr 8) and 0x1F)).toByte()
        p[2] = (pmtPid and 0xFF).toByte()
        p[3] = 0x10
        p[4] = 0x00
        p[5] = 0x02 // PMT
        return p
    }

    private fun makeDataPacket(pid: Int, pusi: Boolean): ByteArray {
        val p = ByteArray(188) { 0x01 }
        p[0] = 0x47
        p[1] = ((if (pusi) 0x40 else 0x00) or ((pid shr 8) and 0x1F)).toByte()
        p[2] = (pid and 0xFF).toByte()
        p[3] = 0x10
        return p
    }

    private fun makeAudioRaiPacket(pid: Int): ByteArray {
        val p = ByteArray(188) { 0x22 }
        p[0] = 0x47
        p[1] = (0x40 or ((pid shr 8) and 0x1F)).toByte()
        p[2] = (pid and 0xFF).toByte()
        p[3] = 0x30 // adaptation + payload
        p[4] = 0x01 // adapt len 1
        p[5] = 0x40 // RAI=1
        return p
    }

    private fun makeH264KeyPacket(pid: Int): ByteArray {
        val p = ByteArray(188) { 0x01 }
        p[0] = 0x47
        p[1] = (0x40 or ((pid shr 8) and 0x1F)).toByte()
        p[2] = (pid and 0xFF).toByte()
        p[3] = 0x10 // payload only
        // Annex-B start code + H.264 SPS NAL (0x67)
        p[10] = 0x00
        p[11] = 0x00
        p[12] = 0x01
        p[13] = 0x67
        return p
    }
}
