package com.xtreamtv.launcher.data.player

import com.xtreamtv.launcher.data.xtream.XtreamApi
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
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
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
    private val firstSegmentTargetMs: Long = 1_800L,
    private val segmentTargetMs: Long = 3_800L,
    private val segmentMaxMs: Long = 5_500L,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val lock = Any()
    private val segments = ArrayDeque<TimeshiftSegment>()
    private var totalDiskBytes = 0L
    private var nextSeq = 0
    private var mediaSequence = 0

    private var patPacket: ByteArray? = null
    private var pmtPid: Int = -1
    private var pmtPacket: ByteArray? = null

    private val currentBuffer = ByteArrayOutputStream(256 * 1024)
    private var currentSegStartMs = 0L
    private var currentSegHasData = false
    private val residual = ByteArrayOutputStream(TS_PACKET_SIZE * 2)

    init {
        sessionDir.mkdirs()
    }

    fun feed(bytes: ByteArray, length: Int = bytes.size) {
        if (length <= 0) return
        val combined: ByteArray = if (residual.size() > 0) {
            val prev = residual.toByteArray()
            residual.reset()
            ByteArray(prev.size + length).also {
                System.arraycopy(prev, 0, it, 0, prev.size)
                System.arraycopy(bytes, 0, it, prev.size, length)
            }
        } else {
            if (length == bytes.size) bytes else bytes.copyOf(length)
        }

        val nowMs = nowMsProvider()
        var offset = 0
        while (offset + TS_PACKET_SIZE <= combined.size) {
            if (combined[offset] != TS_SYNC_BYTE) {
                offset++
                continue
            }
            if (offset + TS_PACKET_SIZE < combined.size && combined[offset + TS_PACKET_SIZE] != TS_SYNC_BYTE) {
                offset++
                continue
            }
            handlePacket(combined, offset, nowMs)
            offset += TS_PACKET_SIZE
        }
        if (offset < combined.size) {
            residual.write(combined, offset, combined.size - offset)
        }
    }

    fun flushCurrent(force: Boolean = false): TimeshiftSegment? {
        synchronized(lock) {
            if (!currentSegHasData || currentBuffer.size() == 0) return null
            val nowMs = nowMsProvider()
            val durMs = (nowMs - currentSegStartMs).coerceAtLeast(1_000L)
            if (!force && durMs < 500L) return null
            return writeSegmentLocked(durMs)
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
        val targetSec = segments.maxOfOrNull { ((it.durationMs + 999L) / 1000L).toInt() }?.coerceAtLeast(2) ?: 6
        sb.appendLine("#EXT-X-TARGETDURATION:$targetSec")
        sb.appendLine("#EXT-X-MEDIA-SEQUENCE:$mediaSequence")
        segments.forEach { seg ->
            val durSec = String.format(Locale.US, "%.3f", seg.durationMs / 1000.0)
            sb.appendLine("#EXTINF:$durSec,")
            sb.appendLine("seg_${seg.seq}.ts")
        }
        sb.toString()
    }

    fun clearAll() = synchronized(lock) {
        segments.forEach { runCatching { it.file.delete() } }
        segments.clear()
        totalDiskBytes = 0L
        currentBuffer.reset()
        currentSegHasData = false
        residual.reset()
        runCatching { sessionDir.deleteRecursively() }
    }

    private fun handlePacket(data: ByteArray, offset: Int, nowMs: Long) {
        val b1 = data[offset + 1].toInt() and 0xFF
        val b2 = data[offset + 2].toInt() and 0xFF
        val pusi = (b1 and 0x40) != 0
        val pid = ((b1 and 0x1F) shl 8) or b2

        if (pid == 0x0000) {
            patPacket = data.copyOfRange(offset, offset + TS_PACKET_SIZE)
            parsePmtPidFromPat(data, offset)?.let { pmtPid = it }
        } else if (pmtPid >= 0 && pid == pmtPid) {
            pmtPacket = data.copyOfRange(offset, offset + TS_PACKET_SIZE)
        }

        synchronized(lock) {
            if (!currentSegHasData) {
                currentSegStartMs = nowMs
                currentSegHasData = true
                // Prepend latest PAT/PMT so every segment is independently decodable on seek/rewind
                patPacket?.let { currentBuffer.write(it) }
                pmtPacket?.let { currentBuffer.write(it) }
            }

            val elapsed = nowMs - currentSegStartMs
            val isFirstSeg = segments.isEmpty()
            val shouldCutForSize = isFirstSeg && currentBuffer.size() >= FIRST_SEG_MIN_BYTES && elapsed >= 800L
            val shouldCutNormal = !isFirstSeg && ((pusi && elapsed >= segmentTargetMs) || elapsed >= segmentMaxMs)
            val shouldCutFirst = isFirstSeg && ((pusi && elapsed >= firstSegmentTargetMs) || elapsed >= segmentMaxMs)

            if (currentBuffer.size() > 0 && (shouldCutForSize || shouldCutFirst || shouldCutNormal)) {
                writeSegmentLocked(elapsed.coerceAtLeast(1_000L))
                currentSegStartMs = nowMs
                currentSegHasData = true
                patPacket?.let { currentBuffer.write(it) }
                pmtPacket?.let { currentBuffer.write(it) }
            }

            currentBuffer.write(data, offset, TS_PACKET_SIZE)
        }
    }

    private fun writeSegmentLocked(durationMs: Long): TimeshiftSegment {
        val seq = nextSeq++
        val segFile = File(sessionDir, "seg_$seq.ts")
        val bytes = currentBuffer.toByteArray()
        currentBuffer.reset()
        currentSegHasData = false
        FileOutputStream(segFile).use { it.write(bytes) }
        val seg = TimeshiftSegment(
            seq = seq,
            file = segFile,
            durationMs = durationMs.coerceAtLeast(1_000L),
            sizeBytes = bytes.size.toLong()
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
        const val FIRST_SEG_MIN_BYTES = 256 * 1024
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
        startupTimeoutMs: Long = 7_000L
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
                runCatching {
                    okClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            throw IllegalStateException("Upstream HTTP ${resp.code}")
                        }
                        val body = resp.body ?: throw IllegalStateException("Empty upstream body")
                        val buf = ByteArray(32 * 1024)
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
                seg.flushCurrent(force = true)
                _bufferedDurationMs.value = seg.bufferedDurationMs()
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
        }.onFailure {
            stop()
        }
    }

    fun stop() {
        running = false
        activePlaylistUrl = ""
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
        val base = OkHttpClient.Builder()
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
