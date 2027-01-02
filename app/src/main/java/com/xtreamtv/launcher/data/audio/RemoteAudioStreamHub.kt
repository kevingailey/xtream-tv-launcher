package com.xtreamtv.launcher.data.audio

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Process
import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min
import kotlin.math.roundToInt

data class HlsAudioSegment(
    val sequence: Long,
    val durationSec: Double,
    val bytes: ByteArray,
    val createdAtMs: Long
)

/**
 * Pure-Kotlin PCM normalization, ADTS header framing, Apple HLS ID3v2.4 timestamp tagging,
 * and playlist generation helpers (JVM unit-testable).
 */
object RemoteAudioFraming {
    const val SAMPLE_RATE_HZ = 48_000
    const val CHANNEL_COUNT = 2
    const val AAC_SAMPLES_PER_FRAME = 1024
    const val PCM_FRAME_BYTES = AAC_SAMPLES_PER_FRAME * CHANNEL_COUNT * 2
    const val FRAMES_PER_SEGMENT = 30 // 30 * 1024 / 48000 = 0.640s (fast 3-segment cold start for iOS/iPadOS)
    const val SEGMENT_DURATION_SEC = (FRAMES_PER_SEGMENT * AAC_SAMPLES_PER_FRAME).toDouble() / SAMPLE_RATE_HZ.toDouble()
    const val PTS_TICKS_PER_FRAME = 1920L // 1024 * 90000 / 48000 (exact integer)

    private const val ID3_OWNER = "com.apple.streaming.transportStreamTimestamp"

    fun normalizeToPcm16Stereo48k(
        src: ByteArray,
        length: Int,
        sampleRate: Int,
        channelCount: Int,
        isFloat: Boolean
    ): ByteArray {
        val safeLen = length.coerceIn(0, src.size)
        if (safeLen == 0 || sampleRate <= 0 || channelCount <= 0) return ByteArray(0)
        if (!isFloat && sampleRate == SAMPLE_RATE_HZ && channelCount == CHANNEL_COUNT) {
            val evenLen = safeLen - (safeLen % 4)
            return if (evenLen == safeLen && safeLen == src.size) src.copyOf() else src.copyOfRange(0, evenLen)
        }

        val bytesPerSample = if (isFloat) 4 else 2
        val bytesPerFrame = bytesPerSample * channelCount
        val inFrames = safeLen / bytesPerFrame
        if (inFrames <= 0) return ByteArray(0)

        val inBuf = ByteBuffer.wrap(src, 0, inFrames * bytesPerFrame).order(ByteOrder.LITTLE_ENDIAN)
        val left = FloatArray(inFrames)
        val right = FloatArray(inFrames)

        for (i in 0 until inFrames) {
            val base = i * bytesPerFrame
            fun readSample(ch: Int): Float {
                val off = base + ch * bytesPerSample
                return if (isFloat) {
                    val v = inBuf.getFloat(off)
                    if (!v.isFinite()) 0f else v.coerceIn(-1f, 1f)
                } else {
                    (inBuf.getShort(off) / 32768f).coerceIn(-1f, 1f)
                }
            }
            when {
                channelCount == 1 -> {
                    val m = readSample(0)
                    left[i] = m
                    right[i] = m
                }
                channelCount >= 6 -> {
                    // Standard 5.1 layout: FL, FR, FC, LFE, SL, SR
                    val fl = readSample(0)
                    val fr = readSample(1)
                    val fc = readSample(2) * 0.707f
                    val sl = readSample(4) * 0.5f
                    val sr = readSample(5) * 0.5f
                    left[i] = (fl + fc + sl).coerceIn(-1f, 1f)
                    right[i] = (fr + fc + sr).coerceIn(-1f, 1f)
                }
                else -> {
                    left[i] = readSample(0)
                    right[i] = readSample(1)
                }
            }
        }

        val outFrames = if (sampleRate == SAMPLE_RATE_HZ) {
            inFrames
        } else {
            ((inFrames.toLong() * SAMPLE_RATE_HZ) / sampleRate).toInt().coerceAtLeast(1)
        }

        val out = ByteArray(outFrames * 4)
        val outBuf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        if (sampleRate == SAMPLE_RATE_HZ) {
            for (i in 0 until outFrames) {
                outBuf.putShort(floatToPcm16(left[i]))
                outBuf.putShort(floatToPcm16(right[i]))
            }
        } else {
            val ratio = sampleRate.toDouble() / SAMPLE_RATE_HZ.toDouble()
            val lastIdx = inFrames - 1
            for (i in 0 until outFrames) {
                val srcPos = i * ratio
                val idx0 = srcPos.toInt().coerceIn(0, lastIdx)
                val idx1 = min(idx0 + 1, lastIdx)
                val frac = (srcPos - idx0).toFloat()
                val l = left[idx0] + (left[idx1] - left[idx0]) * frac
                val r = right[idx0] + (right[idx1] - right[idx0]) * frac
                outBuf.putShort(floatToPcm16(l))
                outBuf.putShort(floatToPcm16(r))
            }
        }
        return out
    }

    private fun floatToPcm16(sample: Float): Short {
        if (!sample.isFinite()) return 0
        val clamped = sample.coerceIn(-1f, 1f)
        return (clamped * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
    }

    fun buildAdtsHeader(
        aacPayloadLength: Int,
        sampleRateHz: Int = SAMPLE_RATE_HZ,
        channelCount: Int = CHANNEL_COUNT
    ): ByteArray {
        val profileMinus1 = 1 // AAC-LC (profile 2)
        val freqIdx = when (sampleRateHz) {
            96_000 -> 0
            88_200 -> 1
            64_000 -> 2
            48_000 -> 3
            44_100 -> 4
            32_000 -> 5
            24_000 -> 6
            22_050 -> 7
            16_000 -> 8
            12_000 -> 9
            11_025 -> 10
            8_000 -> 11
            7_350 -> 12
            else -> 3
        }
        val chanCfg = channelCount.coerceIn(1, 7)
        val frameLen = (aacPayloadLength + 7).coerceIn(7, 0x1FFF)
        return byteArrayOf(
            0xFF.toByte(),
            0xF1.toByte(), // MPEG-4, layer 0, protection_absent = 1
            ((profileMinus1 shl 6) or (freqIdx shl 2) or (chanCfg shr 2)).toByte(),
            (((chanCfg and 3) shl 6) or (frameLen shr 11)).toByte(),
            ((frameLen shr 3) and 0xFF).toByte(),
            (((frameLen and 7) shl 5) or 0x1F).toByte(),
            0xFC.toByte()
        )
    }

    /**
     * Builds the exact 73-byte ID3v2.4 PRIV tag required by Apple HLS for seamless `.aac`
     * segment stitching across playlists.
     */
    fun buildId3TimestampTag(pts90k: Long): ByteArray {
        val ownerBytes = ID3_OWNER.toByteArray(Charsets.US_ASCII) // 44 bytes
        val privPayloadLen = ownerBytes.size + 1 + 8 // 53 bytes (0x35)
        val id3BodyLen = 10 + privPayloadLen // 63 bytes (0x3F)
        val out = ByteArray(10 + id3BodyLen) // 73 bytes
        val maskedPts = pts90k and 0x1FFFFFFFFL

        // ID3v2.4 header (10 bytes)
        out[0] = 'I'.code.toByte()
        out[1] = 'D'.code.toByte()
        out[2] = '3'.code.toByte()
        out[3] = 0x04
        out[4] = 0x00
        out[5] = 0x00
        writeSyncsafeInt(out, 6, id3BodyLen)

        // PRIV frame header (10 bytes)
        out[10] = 'P'.code.toByte()
        out[11] = 'R'.code.toByte()
        out[12] = 'I'.code.toByte()
        out[13] = 'V'.code.toByte()
        writeSyncsafeInt(out, 14, privPayloadLen)
        out[18] = 0x00
        out[19] = 0x00

        // Owner identifier + NUL terminator (45 bytes)
        System.arraycopy(ownerBytes, 0, out, 20, ownerBytes.size)
        val tsOffset = 20 + ownerBytes.size + 1
        out[tsOffset - 1] = 0x00

        // 8-byte big-endian 33-bit timestamp
        for (i in 0 until 8) {
            out[tsOffset + i] = ((maskedPts ushr ((7 - i) * 8)) and 0xFFL).toByte()
        }
        return out
    }

    private fun writeSyncsafeInt(dst: ByteArray, offset: Int, value: Int) {
        dst[offset] = ((value ushr 21) and 0x7F).toByte()
        dst[offset + 1] = ((value ushr 14) and 0x7F).toByte()
        dst[offset + 2] = ((value ushr 7) and 0x7F).toByte()
        dst[offset + 3] = (value and 0x7F).toByte()
    }

    fun buildHlsPlaylist(segments: List<HlsAudioSegment>, querySuffix: String = ""): String {
        val firstSeq = segments.firstOrNull()?.sequence ?: 0L
        val sb = StringBuilder(256)
        sb.appendLine("#EXTM3U")
        sb.appendLine("#EXT-X-VERSION:3")
        sb.appendLine("#EXT-X-TARGETDURATION:2")
        sb.appendLine("#EXT-X-MEDIA-SEQUENCE:$firstSeq")
        for (seg in segments) {
            sb.appendLine(String.format(Locale.US, "#EXTINF:%.3f,", seg.durationSec))
            sb.appendLine("/api/audio/seg/${seg.sequence}.aac$querySuffix")
        }
        return sb.toString()
    }
}

/**
 * Lazy, RAM-only audio-only live encoder hub that taps ExoPlayer's existing decoded PCM stream
 * (zero extra IPTV connections, 0% CPU / 0 KB RAM when nobody is listening).
 *
 * Serves:
 * - iPhone Safari / AirPods Lock Screen: RAM-only HLS (`/api/audio/live.m3u8` + 1s `.aac` segments)
 * - Chrome / Android / Desktop fallback: raw ADTS AAC stream (`/api/audio/live.aac`)
 */
object RemoteAudioStreamHub {
    private const val TAG = "XtreamRemoteAudio"
    const val BITRATE_BPS = 96_000
    const val MAX_RING_SEGMENTS = 20
    const val PLAYLIST_WINDOW_SEGMENTS = 6
    const val IDLE_TIMEOUT_MS = 20_000L
    private const val PCM_QUEUE_CAPACITY = 24
    private const val SUBSCRIBER_QUEUE_CAPACITY = 64
    private const val FRAME_DURATION_US = 21_333L

    private class RawChunk(
        val bytes: ByteArray,
        val sampleRate: Int,
        val channelCount: Int,
        val isFloat: Boolean
    )

    private val lifecycleLock = Any()
    private val segmentLock = Any()
    private val pcmQueue = ArrayBlockingQueue<RawChunk>(PCM_QUEUE_CAPACITY)
    private val segments = ArrayDeque<HlsAudioSegment>(MAX_RING_SEGMENTS + 1)
    private val rawSubscribers = CopyOnWriteArrayList<ArrayBlockingQueue<ByteArray>>()
    private val nextSequence = AtomicLong(1L)

    @Volatile
    private var active = false

    @Volatile
    private var encoderThread: Thread? = null

    @Volatile
    private var lastAccessMs = 0L

    @Volatile
    private var lastHlsAccessMs = 0L

    @Volatile
    var onAutoIdleStop: (() -> Unit)? = null

    private val _isListeningFlow = MutableStateFlow(false)
    val isListeningFlow: StateFlow<Boolean> = _isListeningFlow.asStateFlow()

    val isActive: Boolean
        get() = active

    fun listenerCount(): Int {
        val now = System.currentTimeMillis()
        val hlsActive = if (active && (now - lastHlsAccessMs) <= IDLE_TIMEOUT_MS) 1 else 0
        return rawSubscribers.size + hlsActive
    }

    fun touch() {
        lastAccessMs = System.currentTimeMillis()
        if (!active) {
            ensureStarted()
        }
    }

    fun ensureStarted() {
        synchronized(lifecycleLock) {
            lastAccessMs = System.currentTimeMillis()
            if (active && encoderThread?.isAlive == true) return
            active = true
            _isListeningFlow.value = true
            val t = Thread({ runEncoderLoop() }, "XtreamRemoteAudio").apply {
                isDaemon = true
            }
            encoderThread = t
            t.start()
            Log.i(TAG, "Started remote audio encoder hub")
        }
    }

    fun stopNow() {
        val threadToWake: Thread?
        synchronized(lifecycleLock) {
            active = false
            _isListeningFlow.value = false
            threadToWake = encoderThread
            encoderThread = null
            pcmQueue.clear()
            rawSubscribers.forEach { it.clear() }
            rawSubscribers.clear()
            synchronized(segmentLock) { segments.clear() }
            lastHlsAccessMs = 0L
        }
        threadToWake?.interrupt()
        Log.i(TAG, "Stopped remote audio encoder hub")
    }

    fun submitPcmChunk(
        pcmBytes: ByteArray,
        length: Int,
        sampleRate: Int,
        channelCount: Int,
        isFloat: Boolean
    ) {
        if (!active || length <= 0) return
        val safeLen = length.coerceAtMost(pcmBytes.size)
        val chunk = RawChunk(
            bytes = pcmBytes.copyOfRange(0, safeLen),
            sampleRate = sampleRate,
            channelCount = channelCount,
            isFloat = isFloat
        )
        if (!pcmQueue.offer(chunk)) {
            pcmQueue.poll()
            pcmQueue.offer(chunk)
        }
    }

    suspend fun awaitPlaylist(querySuffix: String = "", waitUpToMs: Long = 4_500L): String? {
        val now = System.currentTimeMillis()
        lastHlsAccessMs = now
        lastAccessMs = now
        ensureStarted()

        val deadline = System.currentTimeMillis() + waitUpToMs.coerceIn(200L, 6_000L)
        while (active) {
            val snapshot = synchronized(segmentLock) {
                if (segments.size >= 3) segments.takeLast(PLAYLIST_WINDOW_SEGMENTS) else null
            }
            if (snapshot != null) {
                return RemoteAudioFraming.buildHlsPlaylist(snapshot, querySuffix)
            }
            if (System.currentTimeMillis() >= deadline) break
            delay(80L)
        }

        val fallback = synchronized(segmentLock) {
            if (segments.isNotEmpty()) segments.takeLast(PLAYLIST_WINDOW_SEGMENTS) else null
        } ?: return null
        return RemoteAudioFraming.buildHlsPlaylist(fallback, querySuffix)
    }

    fun getSegment(seq: Long): ByteArray? {
        val now = System.currentTimeMillis()
        lastAccessMs = now
        lastHlsAccessMs = now
        return synchronized(segmentLock) {
            segments.firstOrNull { it.sequence == seq }?.bytes
        }
    }

    fun subscribeRawAdts(): ArrayBlockingQueue<ByteArray> {
        val now = System.currentTimeMillis()
        lastAccessMs = now
        val q = ArrayBlockingQueue<ByteArray>(SUBSCRIBER_QUEUE_CAPACITY)
        rawSubscribers.add(q)
        ensureStarted()
        return q
    }

    fun unsubscribeRawAdts(q: ArrayBlockingQueue<ByteArray>) {
        rawSubscribers.remove(q)
        q.clear()
        lastAccessMs = System.currentTimeMillis()
    }

    fun isRawSubscribed(q: ArrayBlockingQueue<ByteArray>): Boolean = rawSubscribers.contains(q)

    private fun runEncoderLoop() {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
        var codec: MediaCodec? = null
        var autoStoppedByIdle = false
        try {
            val format = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                RemoteAudioFraming.SAMPLE_RATE_HZ,
                RemoteAudioFraming.CHANNEL_COUNT
            ).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, BITRATE_BPS)
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
            }
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            val frameBytes = RemoteAudioFraming.PCM_FRAME_BYTES
            val silenceFrame = ByteArray(frameBytes)
            val pending = ByteArray(32_768)
            var pendingLen = 0

            val bufferInfo = MediaCodec.BufferInfo()
            var presentationTimeUs = 0L
            var segmentStartPts90k = 0L
            var currentPts90k = 0L
            var framesInSegment = 0
            val segmentOut = ByteArrayOutputStream(16_384)

            while (active) {
                if (rawSubscribers.isEmpty() && (System.currentTimeMillis() - lastAccessMs) > IDLE_TIMEOUT_MS) {
                    val shouldStop = synchronized(lifecycleLock) {
                        if (rawSubscribers.isEmpty() && (System.currentTimeMillis() - lastAccessMs) > IDLE_TIMEOUT_MS) {
                            active = false
                            _isListeningFlow.value = false
                            if (encoderThread === Thread.currentThread()) {
                                encoderThread = null
                            }
                            true
                        } else {
                            false
                        }
                    }
                    if (shouldStop) {
                        Log.i(TAG, "Remote audio idle timeout reached; stopping encoder")
                        autoStoppedByIdle = true
                        break
                    }
                }

                val rawChunk = try {
                    pcmQueue.poll(120L, TimeUnit.MILLISECONDS)
                } catch (_: InterruptedException) {
                    if (!active) break else null
                }

                if (rawChunk != null) {
                    val normalized = RemoteAudioFraming.normalizeToPcm16Stereo48k(
                        src = rawChunk.bytes,
                        length = rawChunk.bytes.size,
                        sampleRate = rawChunk.sampleRate,
                        channelCount = rawChunk.channelCount,
                        isFloat = rawChunk.isFloat
                    )
                    if (normalized.isNotEmpty()) {
                        val copyLen = normalized.size.coerceAtMost(pending.size - pendingLen)
                        if (copyLen > 0) {
                            System.arraycopy(normalized, 0, pending, pendingLen, copyLen)
                            pendingLen += copyLen
                        } else if (normalized.size >= pending.size) {
                            System.arraycopy(normalized, normalized.size - pending.size, pending, 0, pending.size)
                            pendingLen = pending.size
                        }
                    }
                } else if (active && pendingLen < frameBytes) {
                    // Pace silence frames (~107 ms = 5 frames) to match the 120 ms poll timeout
                    // so HLS live edge stays at ~1x real-time across pauses or channel zaps.
                    repeat(5) {
                        val copyLen = silenceFrame.size.coerceAtMost(pending.size - pendingLen)
                        if (copyLen > 0) {
                            System.arraycopy(silenceFrame, 0, pending, pendingLen, copyLen)
                            pendingLen += copyLen
                        }
                    }
                }

                var offset = 0
                while (active && pendingLen - offset >= frameBytes) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx < 0) break
                    val inBuf = codec.getInputBuffer(inIdx) ?: break
                    inBuf.clear()
                    inBuf.put(pending, offset, frameBytes)
                    codec.queueInputBuffer(inIdx, 0, frameBytes, presentationTimeUs, 0)
                    presentationTimeUs += FRAME_DURATION_US
                    offset += frameBytes
                    drainOutput(
                        codec = codec,
                        info = bufferInfo,
                        segmentOut = segmentOut,
                        onFrame = {
                            if (framesInSegment == 0) segmentStartPts90k = currentPts90k
                            currentPts90k += RemoteAudioFraming.PTS_TICKS_PER_FRAME
                            framesInSegment++
                            if (framesInSegment >= RemoteAudioFraming.FRAMES_PER_SEGMENT) {
                                commitSegment(segmentStartPts90k, segmentOut)
                                framesInSegment = 0
                                segmentOut.reset()
                            }
                        }
                    )
                }

                if (offset > 0) {
                    val remaining = pendingLen - offset
                    if (remaining > 0) {
                        System.arraycopy(pending, offset, pending, 0, remaining)
                    }
                    pendingLen = remaining
                }

                // Always drain any trailing encoded frames
                drainOutput(
                    codec = codec,
                    info = bufferInfo,
                    segmentOut = segmentOut,
                    onFrame = {
                        if (framesInSegment == 0) segmentStartPts90k = currentPts90k
                        currentPts90k += RemoteAudioFraming.PTS_TICKS_PER_FRAME
                        framesInSegment++
                        if (framesInSegment >= RemoteAudioFraming.FRAMES_PER_SEGMENT) {
                            commitSegment(segmentStartPts90k, segmentOut)
                            framesInSegment = 0
                            segmentOut.reset()
                        }
                    }
                )
            }
        } catch (err: Throwable) {
            if (active) {
                Log.w(TAG, "Remote audio encoder error: ${err.message}", err)
            }
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            val shouldNotifyIdle: Boolean
            synchronized(lifecycleLock) {
                shouldNotifyIdle = autoStoppedByIdle
                val isCurrentOwner = encoderThread == null || encoderThread === Thread.currentThread()
                if (encoderThread === Thread.currentThread()) {
                    encoderThread = null
                }
                if (isCurrentOwner && (autoStoppedByIdle || !active)) {
                    active = false
                    _isListeningFlow.value = false
                    pcmQueue.clear()
                    synchronized(segmentLock) { segments.clear() }
                    lastHlsAccessMs = 0L
                }
            }
            if (shouldNotifyIdle) {
                runCatching { onAutoIdleStop?.invoke() }
            }
        }
    }

    private fun drainOutput(
        codec: MediaCodec,
        info: MediaCodec.BufferInfo,
        segmentOut: ByteArrayOutputStream,
        onFrame: () -> Unit
    ) {
        while (true) {
            val outIdx = codec.dequeueOutputBuffer(info, 0L)
            if (outIdx < 0) break
            try {
                if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        val adtsHeader = RemoteAudioFraming.buildAdtsHeader(info.size)
                        val packet = ByteArray(adtsHeader.size + info.size)
                        System.arraycopy(adtsHeader, 0, packet, 0, adtsHeader.size)
                        outBuf.get(packet, adtsHeader.size, info.size)

                        if (rawSubscribers.isNotEmpty()) {
                            for (q in rawSubscribers) {
                                if (!q.offer(packet)) {
                                    q.poll()
                                    q.offer(packet)
                                }
                            }
                        }
                        segmentOut.write(packet)
                        onFrame()
                    }
                }
            } finally {
                codec.releaseOutputBuffer(outIdx, false)
            }
        }
    }

    private fun commitSegment(startPts90k: Long, segmentOut: ByteArrayOutputStream) {
        val id3 = RemoteAudioFraming.buildId3TimestampTag(startPts90k)
        val aacBody = segmentOut.toByteArray()
        val combined = ByteArray(id3.size + aacBody.size)
        System.arraycopy(id3, 0, combined, 0, id3.size)
        System.arraycopy(aacBody, 0, combined, id3.size, aacBody.size)
        val seq = nextSequence.getAndIncrement()
        val seg = HlsAudioSegment(
            sequence = seq,
            durationSec = RemoteAudioFraming.SEGMENT_DURATION_SEC,
            bytes = combined,
            createdAtMs = System.currentTimeMillis()
        )
        synchronized(segmentLock) {
            segments.addLast(seg)
            while (segments.size > MAX_RING_SEGMENTS) {
                segments.removeFirst()
            }
        }
    }
}
