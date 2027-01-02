package com.xtreamtv.launcher.data.player

import com.xtreamtv.launcher.data.network.AppHttpClient
import com.xtreamtv.launcher.data.xtream.XtreamApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

data class TimeshiftSegment(
    val seq: Int,
    val file: File,
    val durationMs: Long,
    val sizeBytes: Long
)

/**
 * Pure Kotlin 188-byte MPEG-TS segmenter with PAT/PMT capture + prepending and bounded disk eviction.
 * Zero Android dependencies so it can be unit tested directly on the JVM.
 */
class TsSegmenter(
    private val sessionDir: File,
    private val maxDiskBytes: Long = DEFAULT_MAX_DISK_BYTES,
    private val firstSegmentTargetMs: Long = 1_200L,
    private val segmentTargetMs: Long = 3_000L,
    private val segmentMaxMs: Long = 5_000L,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val lock = Any()
    private val segments = ArrayDeque<TimeshiftSegment>()
    private var totalDiskBytes = 0L
    private var nextSeq = 0
    private var mediaSequence = 0
    private val minTargetDurationSec: Int = ((segmentMaxMs + 999L) / 1000L).toInt().coerceAtLeast(6)
    private var playlistTargetDurationSec: Int = minTargetDurationSec

    private var patPacket: ByteArray? = null
    private var pmtPid: Int = -1
    private var pmtPacket: ByteArray? = null
    private var videoPid: Int = -1
    private var videoStreamType: Int = 0

    // Streaming file-backed active segment (avoids 10-15 MB heap spikes + unshrinking ByteArrayOutputStream)
    private var activeSeq: Int = -1
    private var activeFile: File? = null
    private var activeOut: BufferedOutputStream? = null
    private var activeBytesWritten: Long = 0L
    private var closed: Boolean = false
    private var currentSegStartMs = 0L
    private var currentSegHasData = false
    private var currentSegHasKeyHeader = false
    private var streamSeenKeyHeader = false
    private var streamFirstPacketMs = 0L
    private var scratchBuf = ByteArray(32 * 1024 + TS_PACKET_SIZE * 2)
    private var residualLen = 0

    init {
        sessionDir.mkdirs()
    }

    fun feed(bytes: ByteArray, length: Int = bytes.size) {
        if (length <= 0) return
        val nowMs = nowMsProvider()
        // Guard scratchBuf + residualLen + file writes under lock so clearAll() never races with feed()
        synchronized(lock) {
            if (closed) return
            val needed = residualLen + length
            if (scratchBuf.size < needed) {
                val grown = ByteArray(needed + TS_PACKET_SIZE * 2)
                if (residualLen > 0) System.arraycopy(scratchBuf, 0, grown, 0, residualLen)
                scratchBuf = grown
            }
            System.arraycopy(bytes, 0, scratchBuf, residualLen, length)
            val totalLen = residualLen + length
            val combined = scratchBuf

            var offset = 0
            while (offset + TS_PACKET_SIZE <= totalLen) {
                if (combined[offset] != TS_SYNC_BYTE) {
                    offset++
                    continue
                }
                if (offset + TS_PACKET_SIZE < totalLen && combined[offset + TS_PACKET_SIZE] != TS_SYNC_BYTE) {
                    offset++
                    continue
                }
                handlePacketLocked(combined, offset, nowMs)
                offset += TS_PACKET_SIZE
            }
            residualLen = totalLen - offset
            if (residualLen > 0 && offset > 0) {
                System.arraycopy(combined, offset, scratchBuf, 0, residualLen)
            }
        }
    }

    fun flushCurrent(force: Boolean = false): TimeshiftSegment? {
        return synchronized(lock) {
            if (closed || !currentSegHasData || activeBytesWritten == 0L) return@synchronized null
            val nowMs = nowMsProvider()
            val durMs = (nowMs - currentSegStartMs).coerceAtLeast(1_000L)
            if (!force && durMs < 500L) return@synchronized null
            commitActiveSegmentLocked(durMs)
        }
    }

    fun segmentCount(): Int = synchronized(lock) { segments.size }

    fun bufferedDurationMs(): Long = synchronized(lock) {
        segments.sumOf { it.durationMs }
    }

    fun totalBytes(): Long = synchronized(lock) { totalDiskBytes }

    fun segmentFile(seq: Int): File? = synchronized(lock) {
        segments.firstOrNull { it.seq == seq }?.file
    }

    fun buildPlaylistM3u8(): String = synchronized(lock) {
        val sb = StringBuilder(256)
        sb.appendLine("#EXTM3U")
        sb.appendLine("#EXT-X-VERSION:3")
        val segMax = segments.maxOfOrNull { ((it.durationMs + 999L) / 1000L).toInt() } ?: 0
        if (segMax > playlistTargetDurationSec) {
            playlistTargetDurationSec = segMax
        }
        sb.appendLine("#EXT-X-TARGETDURATION:$playlistTargetDurationSec")
        sb.appendLine("#EXT-X-MEDIA-SEQUENCE:$mediaSequence")
        segments.forEach { seg ->
            val durSec = String.format(Locale.US, "%.3f", seg.durationMs / 1000.0)
            sb.appendLine("#EXTINF:$durSec,")
            sb.appendLine("seg_${seg.seq}.ts")
        }
        sb.toString()
    }

    fun clearAll() = synchronized(lock) {
        closed = true
        runCatching { activeOut?.close() }
        activeOut = null
        activeFile?.let { runCatching { it.delete() } }
        activeFile = null
        activeSeq = -1
        activeBytesWritten = 0L
        segments.forEach { runCatching { it.file.delete() } }
        segments.clear()
        totalDiskBytes = 0L
        playlistTargetDurationSec = minTargetDurationSec
        videoPid = -1
        videoStreamType = 0
        currentSegHasData = false
        currentSegHasKeyHeader = false
        streamSeenKeyHeader = false
        streamFirstPacketMs = 0L
        residualLen = 0
        runCatching { sessionDir.deleteRecursively() }
    }

    private fun handlePacketLocked(
        data: ByteArray,
        offset: Int,
        nowMs: Long
    ) {
        val b1 = data[offset + 1].toInt() and 0xFF
        val b2 = data[offset + 2].toInt() and 0xFF
        val pid = ((b1 and 0x1F) shl 8) or b2

        if (pid == 0x0000) {
            patPacket = data.copyOfRange(offset, offset + TS_PACKET_SIZE)
            parsePmtPidFromPat(data, offset)?.let { pmtPid = it }
            return
        } else if (pmtPid >= 0 && pid == pmtPid) {
            pmtPacket = data.copyOfRange(offset, offset + TS_PACKET_SIZE)
            parseVideoTrackFromPmt(data, offset)?.let { (vPid, sType) ->
                videoPid = vPid
                videoStreamType = sType
            }
            return
        }

        val hasKeyHeader = packetHasVideoKeyHeader(data, offset, pid)
        if (!streamSeenKeyHeader) {
            if (streamFirstPacketMs == 0L) streamFirstPacketMs = nowMs
            if (hasKeyHeader) {
                streamSeenKeyHeader = true
            } else if (nowMs - streamFirstPacketMs < KEY_HEADER_WAIT_FALLBACK_MS) {
                // Skip pre-keyframe packets so seg_0.ts starts with PAT + PMT + SPS/IDR
                return
            }
        }

        if (!currentSegHasData) {
            openActiveSegmentLocked(nowMs)
        }

        val elapsed = nowMs - currentSegStartMs
        val isFirstSeg = segments.isEmpty()
        val shouldCutFirst = isFirstSeg && (
            (currentSegHasKeyHeader && hasKeyHeader && elapsed >= firstSegmentTargetMs) ||
                (currentSegHasKeyHeader && elapsed >= 3_000L) ||
                elapsed >= segmentMaxMs
            )
        val shouldCutNormal = !isFirstSeg && (
            (hasKeyHeader && elapsed >= segmentTargetMs) ||
                elapsed >= segmentMaxMs
            )

        if (activeBytesWritten > 0L && (shouldCutFirst || shouldCutNormal)) {
            commitActiveSegmentLocked(elapsed.coerceAtLeast(1_000L))
            openActiveSegmentLocked(nowMs)
        }

        writeActiveLocked(data, offset, TS_PACKET_SIZE)
        if (hasKeyHeader) {
            currentSegHasKeyHeader = true
        }
    }

    private fun openActiveSegmentLocked(nowMs: Long) {
        if (!sessionDir.exists()) sessionDir.mkdirs()
        val seq = nextSeq++
        val segFile = File(sessionDir, "seg_$seq.ts")
        activeSeq = seq
        activeFile = segFile
        activeOut = BufferedOutputStream(FileOutputStream(segFile), 64 * 1024)
        activeBytesWritten = 0L
        currentSegStartMs = nowMs
        currentSegHasData = true
        currentSegHasKeyHeader = false
        // Prepend latest PAT/PMT so every segment is independently decodable on seek/rewind
        patPacket?.let { writeActiveLocked(it, 0, it.size) }
        pmtPacket?.let { writeActiveLocked(it, 0, it.size) }
    }

    private fun writeActiveLocked(bytes: ByteArray, offset: Int, length: Int) {
        val out = activeOut ?: return
        out.write(bytes, offset, length)
        activeBytesWritten += length.toLong()
    }

    private fun packetHasVideoKeyHeader(data: ByteArray, offset: Int, pid: Int): Boolean {
        if (videoPid >= 0 && pid != videoPid) return false
        val afc = (data[offset + 3].toInt() ushr 4) and 0x03
        if (afc != 1 && afc != 3) return false
        var pos = offset + 4
        if (afc == 3) {
            val adaptLen = data[pos].toInt() and 0xFF
            pos += 1 + adaptLen
        }
        val pktEnd = offset + TS_PACKET_SIZE
        val end = pktEnd - 4
        while (pos <= end) {
            if (data[pos].toInt() == 0 && data[pos + 1].toInt() == 0 && data[pos + 2].toInt() == 1) {
                val nal = data[pos + 3].toInt() and 0xFF
                // H.264/HEVC forbidden_zero_bit is always 0; rejects PES stream IDs (0xC0..0xFF).
                if ((nal and 0x80) == 0) {
                    when (videoStreamType) {
                        STREAM_TYPE_H264 -> {
                            val h264Type = nal and 0x1F
                            if (h264Type == 7 || h264Type == 5) return true // H.264 SPS or IDR
                        }
                        STREAM_TYPE_HEVC -> {
                            val hevcType = (nal ushr 1) and 0x3F
                            if (hevcType == 32 || hevcType == 33 || hevcType == 19 || hevcType == 20) return true
                        }
                        else -> {
                            val h264Type = nal and 0x1F
                            if (h264Type == 7 || h264Type == 5) return true
                            // Only treat 0x40 (VPS) / 0x42 (SPS) with nuh_temporal_id_plus1=1 (next byte 0x01) as HEVC
                            // so H.264 non-IDR P-frame NAL 0x41 never triggers a false keyframe.
                            if ((nal == 0x40 || nal == 0x42) && pos + 4 < pktEnd && data[pos + 4].toInt() == 0x01) {
                                return true
                            }
                        }
                    }
                }
                pos += 3
            } else {
                pos++
            }
        }
        return false
    }

    private fun parseVideoTrackFromPmt(data: ByteArray, offset: Int): Pair<Int, Int>? {
        val afc = (data[offset + 3].toInt() ushr 4) and 0x03
        if (afc == 0 || afc == 2) return null
        var pos = offset + 4
        if (afc == 3) {
            val adaptLen = data[pos].toInt() and 0xFF
            pos += 1 + adaptLen
        }
        val pktEnd = offset + TS_PACKET_SIZE
        if (pos >= pktEnd) return null
        val pointer = data[pos].toInt() and 0xFF
        pos += 1 + pointer
        if (pos + 12 >= pktEnd) return null
        val tableId = data[pos].toInt() and 0xFF
        if (tableId != 0x02) return null
        val sectionLen = ((data[pos + 1].toInt() and 0x0F) shl 8) or (data[pos + 2].toInt() and 0xFF)
        val programInfoLen = ((data[pos + 10].toInt() and 0x0F) shl 8) or (data[pos + 11].toInt() and 0xFF)
        var esPos = pos + 12 + programInfoLen
        val sectionEnd = minOf(pktEnd - 4, pos + 3 + sectionLen - 4)
        while (esPos + 5 <= sectionEnd) {
            val streamType = data[esPos].toInt() and 0xFF
            val esPid = ((data[esPos + 1].toInt() and 0x1F) shl 8) or (data[esPos + 2].toInt() and 0xFF)
            val esInfoLen = ((data[esPos + 3].toInt() and 0x0F) shl 8) or (data[esPos + 4].toInt() and 0xFF)
            if ((streamType == STREAM_TYPE_H264 || streamType == STREAM_TYPE_HEVC) && esPid in 1..0x1FFE) {
                return esPid to streamType
            }
            esPos += 5 + esInfoLen
        }
        return null
    }

    private fun commitActiveSegmentLocked(durationMs: Long): TimeshiftSegment? {
        val segFile = activeFile ?: return null
        val seq = activeSeq
        val sizeBytes = activeBytesWritten
        runCatching {
            activeOut?.flush()
            activeOut?.close()
        }
        activeOut = null
        activeFile = null
        activeSeq = -1
        activeBytesWritten = 0L
        currentSegHasData = false
        currentSegHasKeyHeader = false

        val seg = TimeshiftSegment(
            seq = seq,
            file = segFile,
            durationMs = durationMs.coerceAtLeast(1_000L),
            sizeBytes = sizeBytes
        )
        segments.addLast(seg)
        totalDiskBytes += seg.sizeBytes

        // Enforce bounded ring buffer disk cap
        while (totalDiskBytes > maxDiskBytes && segments.size > 2) {
            val evicted = segments.removeFirst()
            totalDiskBytes = (totalDiskBytes - evicted.sizeBytes).coerceAtLeast(0L)
            mediaSequence = evicted.seq + 1
            runCatching { evicted.file.delete() }
        }
        return seg
    }

    private fun parsePmtPidFromPat(data: ByteArray, offset: Int): Int? {
        val afc = (data[offset + 3].toInt() ushr 4) and 0x03
        var pos = offset + 4
        if (afc == 2 || afc == 0) return null
        if (afc == 3) {
            val adaptLen = data[pos].toInt() and 0xFF
            pos += 1 + adaptLen
        }
        if (pos >= offset + TS_PACKET_SIZE) return null
        val pointer = data[pos].toInt() and 0xFF
        pos += 1 + pointer
        if (pos + 12 >= offset + TS_PACKET_SIZE) return null
        val tableId = data[pos].toInt() and 0xFF
        if (tableId != 0x00) return null
        val sectionLen = ((data[pos + 1].toInt() and 0x0F) shl 8) or (data[pos + 2].toInt() and 0xFF)
        var entryPos = pos + 8
        val entryEnd = minOf(offset + TS_PACKET_SIZE - 4, pos + 3 + sectionLen - 4)
        while (entryPos + 4 <= entryEnd) {
            val programNum = ((data[entryPos].toInt() and 0xFF) shl 8) or (data[entryPos + 1].toInt() and 0xFF)
            val pid = ((data[entryPos + 2].toInt() and 0x1F) shl 8) or (data[entryPos + 3].toInt() and 0xFF)
            if (programNum != 0 && pid in 1..0x1FFE) {
                return pid
            }
            entryPos += 4
        }
        return null
    }

    companion object {
        const val TS_PACKET_SIZE = 188
        const val TS_SYNC_BYTE: Byte = 0x47
        const val DEFAULT_MAX_DISK_BYTES = 256L * 1024L * 1024L
        const val KEY_HEADER_WAIT_FALLBACK_MS = 5_000L
        const val STREAM_TYPE_H264 = 0x1B
        const val STREAM_TYPE_HEVC = 0x24
    }
}

/**
 * Local loopback HTTP HLS ring-buffer proxy that records live MPEG-TS streams into bounded disk
 * segments so users can pause, rewind, jump back to live, and skip commercials on Live TV.
 */
class LiveTimeshiftServer(
    private val cacheRootDir: File,
    private val maxDiskMb: Int = 256
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var ingestJob: Job? = null
    private var acceptJob: Job? = null
    private var segmenter: TsSegmenter? = null

    @Volatile
    private var activeCall: Call? = null

    private val _bufferedDurationMs = MutableStateFlow(0L)
    val bufferedDurationMs: StateFlow<Long> = _bufferedDurationMs.asStateFlow()

    @Volatile
    private var running = false
    @Volatile
    private var activePlaylistUrl = ""

    val isRunning: Boolean
        get() = running

    fun playlistUrl(): String = activePlaylistUrl

    suspend fun start(
        upstreamTsUrl: String,
        proxyAddr: String? = null,
        startupTimeoutMs: Long = 14_000L
    ): Result<String> = withContext(Dispatchers.IO) {
        stop()
        wipeStaleSessions(cacheRootDir)

        runCatching {
            val sessionDir = File(cacheRootDir, "timeshift/${UUID.randomUUID().toString().take(8)}")
            val seg = TsSegmenter(
                sessionDir = sessionDir,
                maxDiskBytes = maxDiskMb.coerceIn(32, 1024).toLong() * 1024L * 1024L
            )
            segmenter = seg

            val ss = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
            serverSocket = ss
            val port = ss.localPort
            running = true
            val localUrl = "http://127.0.0.1:$port/timeshift.m3u8"
            activePlaylistUrl = localUrl

            acceptJob = scope.launch {
                while (isActive && running) {
                    val client = runCatching { ss.accept() }.getOrNull() ?: break
                    launch { handleClient(client, seg) }
                }
            }

            val okClient = buildHttpClient(proxyAddr, upstreamTsUrl)
            ingestJob = scope.launch {
                val req = Request.Builder()
                    .url(upstreamTsUrl)
                    .header("User-Agent", XtreamApi.USER_AGENT)
                    .get()
                    .build()
                val buf = ByteArray(32 * 1024)
                var attempts = 0
                while (isActive && running && attempts < 3) {
                    attempts++
                    runCatching {
                        val call = okClient.newCall(req)
                        activeCall = call
                        call.execute().use { resp ->
                            if (!resp.isSuccessful) {
                                throw IllegalStateException("Upstream HTTP ${resp.code}")
                            }
                            val body = resp.body ?: throw IllegalStateException("Empty upstream body")
                            body.byteStream().use { input ->
                                while (isActive && running) {
                                    val read = input.read(buf)
                                    if (read == -1) break
                                    seg.feed(buf, read)
                                    val dur = seg.bufferedDurationMs()
                                    if (dur != _bufferedDurationMs.value) {
                                        _bufferedDurationMs.value = dur
                                    }
                                }
                            }
                        }
                    }
                    activeCall = null
                    seg.flushCurrent(force = true)
                    _bufferedDurationMs.value = seg.bufferedDurationMs()
                    if (isActive && running && attempts < 3) {
                        delay(1_000L)
                    }
                }
            }

            val deadline = System.currentTimeMillis() + startupTimeoutMs
            while (System.currentTimeMillis() < deadline) {
                if (seg.segmentCount() >= 1) {
                    _bufferedDurationMs.value = seg.bufferedDurationMs()
                    return@runCatching localUrl
                }
                if (ingestJob?.isCompleted == true) {
                    seg.flushCurrent(force = true)
                    if (seg.segmentCount() >= 1) {
                        return@runCatching localUrl
                    }
                    break
                }
                delay(150L)
            }

            stop()
            throw IllegalStateException("Timed out waiting for live timeshift buffer")
        }.onFailure { err ->
            stop()
            if (err is CancellationException) throw err
        }
    }

    fun stop() {
        running = false
        activePlaylistUrl = ""
        runCatching { activeCall?.cancel() }
        activeCall = null
        ingestJob?.cancel()
        acceptJob?.cancel()
        ingestJob = null
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        segmenter?.clearAll()
        segmenter = null
        _bufferedDurationMs.value = 0L
    }

    fun release() {
        stop()
        scope.cancel()
    }

    private fun handleClient(socket: Socket, seg: TsSegmenter) {
        socket.use { s ->
            runCatching {
                s.soTimeout = 10_000
                val reader = s.getInputStream().bufferedReader(Charsets.US_ASCII)
                val requestLine = reader.readLine() ?: return
                while (true) {
                    val h = reader.readLine() ?: break
                    if (h.isEmpty()) break
                }
                val parts = requestLine.split(' ')
                if (parts.size < 2) return
                val path = parts[1].substringBefore('?')
                val out = BufferedOutputStream(s.getOutputStream(), 16 * 1024)

                when {
                    path == "/timeshift.m3u8" -> {
                        val bytes = seg.buildPlaylistM3u8().toByteArray(Charsets.UTF_8)
                        writeHeaders(out, 200, "OK", "application/vnd.apple.mpegurl", bytes.size.toLong())
                        out.write(bytes)
                        out.flush()
                    }
                    path.startsWith("/seg_") && path.endsWith(".ts") -> {
                        val seq = path.removePrefix("/seg_").removeSuffix(".ts").toIntOrNull()
                        val file = seq?.let { seg.segmentFile(it) }
                        if (file == null || !file.exists()) {
                            writeHeaders(out, 404, "Not Found", "text/plain", 0L)
                            out.flush()
                        } else {
                            writeHeaders(out, 200, "OK", "video/mp2t", file.length())
                            FileInputStream(file).use { fis -> fis.copyTo(out, 16 * 1024) }
                            out.flush()
                        }
                    }
                    else -> {
                        writeHeaders(out, 404, "Not Found", "text/plain", 0L)
                        out.flush()
                    }
                }
            }
        }
    }

    private fun writeHeaders(out: OutputStream, code: Int, reason: String, contentType: String, contentLength: Long) {
        val header = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: $contentLength\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.US_ASCII))
    }

    private fun buildHttpClient(proxyAddr: String?, url: String): OkHttpClient {
        val base = AppHttpClient.shared.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
        val cleanProxy = proxyAddr?.trim().orEmpty()
        if (cleanProxy.isNotBlank() && !url.contains("127.0.0.1") && !url.contains("localhost")) {
            val host = cleanProxy.substringBefore(':').trim()
            val port = cleanProxy.substringAfter(':', "").toIntOrNull()
            if (host.isNotBlank() && port != null && port in 1..65535) {
                base.proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(host, port)))
            }
        }
        return base.build()
    }

    companion object {
        fun wipeStaleSessions(cacheRootDir: File) {
            runCatching {
                val root = File(cacheRootDir, "timeshift")
                if (root.exists()) root.deleteRecursively()
            }
        }
    }
}
