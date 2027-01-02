package com.xtreamtv.launcher.data.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class RemoteAudioFramingTest {

    @Test
    fun buildAdtsHeader_48kStereoAacLc_hasValidSyncAndLength() {
        val payloadLen = 250
        val hdr = RemoteAudioFraming.buildAdtsHeader(payloadLen, sampleRateHz = 48_000, channelCount = 2)
        assertEquals(7, hdr.size)
        assertEquals(0xFF.toByte(), hdr[0])
        assertEquals(0xF1.toByte(), hdr[1])
        assertEquals(0x4C.toByte(), hdr[2]) // AAC-LC (1), 48kHz (3), chan high (0)
        val parsedLen = ((hdr[3].toInt() and 0x03) shl 11) or
            ((hdr[4].toInt() and 0xFF) shl 3) or
            ((hdr[5].toInt() and 0xE0) ushr 5)
        assertEquals(payloadLen + 7, parsedLen)
        val parsedCh = ((hdr[2].toInt() and 0x01) shl 2) or ((hdr[3].toInt() and 0xC0) ushr 6)
        assertEquals(2, parsedCh)
        assertEquals(0xFC.toByte(), hdr[6])
    }

    @Test
    fun buildId3TimestampTag_exactApple73BytePrivLayout() {
        val pts = 0x1_2345_6789L
        val tag = RemoteAudioFraming.buildId3TimestampTag(pts)
        assertEquals(73, tag.size)
        assertEquals("ID3", String(tag, 0, 3, Charsets.US_ASCII))
        assertEquals(4, tag[3].toInt())
        assertEquals(0, tag[4].toInt())
        assertEquals(0x3F, tag[9].toInt()) // body size 63
        assertEquals("PRIV", String(tag, 10, 4, Charsets.US_ASCII))
        assertEquals(0x35, tag[17].toInt()) // payload size 53
        val owner = String(tag, 20, 44, Charsets.US_ASCII)
        assertEquals("com.apple.streaming.transportStreamTimestamp", owner)
        assertEquals(0, tag[64].toInt())
        var decodedPts = 0L
        for (i in 0 until 8) {
            decodedPts = (decodedPts shl 8) or (tag[65 + i].toLong() and 0xFFL)
        }
        assertEquals(pts, decodedPts)
    }

    @Test
    fun normalizeToPcm16Stereo48k_stereoPassthroughPreservesBytes() {
        val src = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08)
        val out = RemoteAudioFraming.normalizeToPcm16Stereo48k(src, src.size, 48_000, 2, isFloat = false)
        assertArrayEquals(src, out)
    }

    @Test
    fun normalizeToPcm16Stereo48k_monoToStereoDuplicatesChannel() {
        val inBuf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        inBuf.putShort(1234).putShort(-5678)
        val out = RemoteAudioFraming.normalizeToPcm16Stereo48k(inBuf.array(), 4, 48_000, 1, isFloat = false)
        assertEquals(8, out.size)
        val ob = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(1234.toShort(), ob.getShort(0))
        assertEquals(1234.toShort(), ob.getShort(2))
        assertEquals((-5678).toShort(), ob.getShort(4))
        assertEquals((-5678).toShort(), ob.getShort(6))
    }

    @Test
    fun normalizeToPcm16Stereo48k_floatClampsAndConvertsToInt16() {
        val inBuf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        inBuf.putFloat(1.5f).putFloat(-1.5f)
        val out = RemoteAudioFraming.normalizeToPcm16Stereo48k(inBuf.array(), 8, 48_000, 2, isFloat = true)
        assertEquals(4, out.size)
        val ob = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(32767.toShort(), ob.getShort(0))
        assertEquals((-32767).toShort(), ob.getShort(2))
    }

    @Test
    fun normalizeToPcm16Stereo48k_nonFiniteFloatsProduceZeroWithoutThrowing() {
        val inBuf = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        inBuf.putFloat(Float.NaN).putFloat(Float.POSITIVE_INFINITY)
            .putFloat(Float.NEGATIVE_INFINITY).putFloat(0.5f)
        val out = RemoteAudioFraming.normalizeToPcm16Stereo48k(inBuf.array(), 16, 48_000, 2, isFloat = true)
        assertEquals(8, out.size)
        val ob = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0.toShort(), ob.getShort(0))
        assertEquals(0.toShort(), ob.getShort(2))
        assertEquals(0.toShort(), ob.getShort(4))
        assertTrue(ob.getShort(6) > 16000)
    }

    @Test
    fun normalizeToPcm16Stereo48k_resamples44100To48000() {
        val inFrames = 441
        val src = ByteArray(inFrames * 4)
        val out = RemoteAudioFraming.normalizeToPcm16Stereo48k(src, src.size, 44_100, 2, isFloat = false)
        assertEquals(480 * 4, out.size)
    }

    @Test
    fun buildHlsPlaylist_containsHeadersSequenceAndPinQuery() {
        val segs = listOf(
            HlsAudioSegment(10L, 1.002667, ByteArray(100), 1_000L),
            HlsAudioSegment(11L, 1.002667, ByteArray(100), 2_000L)
        )
        val pl = RemoteAudioFraming.buildHlsPlaylist(segs, "?pin=1234")
        assertTrue(pl.contains("#EXTM3U"))
        assertTrue(pl.contains("#EXT-X-VERSION:3"))
        assertTrue(pl.contains("#EXT-X-TARGETDURATION:2"))
        assertTrue(pl.contains("#EXT-X-MEDIA-SEQUENCE:10"))
        assertTrue(pl.contains("#EXTINF:1.003,"))
        assertTrue(pl.contains("/api/audio/seg/10.aac?pin=1234"))
        assertTrue(pl.contains("/api/audio/seg/11.aac?pin=1234"))
    }

    @Test
    fun settingsHtml_placesRemoteAudioElementBeforeScript() {
        val candidates = listOf(
            java.io.File("src/main/resources/web/settings.html"),
            java.io.File("app/src/main/resources/web/settings.html")
        )
        val html = candidates.first { it.exists() }.readText()
        val audioIdx = html.indexOf("<audio id=\"remoteAudioEl\"")
        val scriptIdx = html.indexOf("<script>")
        assertTrue("Expected <audio id=\"remoteAudioEl\"> in settings.html", audioIdx >= 0)
        assertTrue("Expected <audio id=\"remoteAudioEl\"> before <script> so event listeners bind", audioIdx < scriptIdx)
    }
}
