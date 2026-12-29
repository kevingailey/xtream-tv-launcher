package com.xtreamtv.launcher.data.player

import kotlin.math.abs

data class BufferedVideoFrame(
    val timestampMs: Long,
    val mediaKey: String,
    val channelOrTitle: String,
    val mediaPosMs: Long,
    val width: Int,
    val height: Int,
    val jpegBytes: ByteArray
)

data class FrameRingStats(
    val frameCount: Int,
    val totalBytes: Int,
    val maxBytes: Int,
    val oldestAgeSec: Long,
    val newestAgeSec: Long,
    val activeMediaKey: String
)

/**
 * Strictly RAM-only bounded ring buffer of compressed JPEG keyframes grabbed via PixelCopy.
 * Never touches eMMC/disk and caps memory strictly under 1 MB (960 KB).
 */
object VideoFrameRingBuffer {
    const val MAX_FRAMES = 24
    const val MAX_TOTAL_BYTES = 960 * 1024
    const val MAX_AGE_MS = 15 * 60_000L

    private val lock = Any()
    private val frames = ArrayDeque<BufferedVideoFrame>()
    private var totalBytes = 0

    fun record(frame: BufferedVideoFrame, nowMs: Long = System.currentTimeMillis()): Boolean {
        val size = frame.jpegBytes.size
        if (size <= 0 || size > MAX_TOTAL_BYTES / 2) return false
        synchronized(lock) {
            evictExpiredLocked(nowMs)
            while (frames.isNotEmpty() && (frames.size >= MAX_FRAMES || totalBytes + size > MAX_TOTAL_BYTES)) {
                val dropped = frames.removeFirst()
                totalBytes = (totalBytes - dropped.jpegBytes.size).coerceAtLeast(0)
            }
            frames.addLast(frame)
            totalBytes += size
            return true
        }
    }

    fun latest(
        mediaKey: String? = null,
        maxAgeMs: Long = 45_000L,
        nowMs: Long = System.currentTimeMillis()
    ): BufferedVideoFrame? = synchronized(lock) {
        evictExpiredLocked(nowMs)
        val filterKey = mediaKey?.takeIf { it.isNotBlank() }
        for (i in frames.size - 1 downTo 0) {
            val f = frames[i]
            if (filterKey != null && f.mediaKey != filterKey) continue
            return if (nowMs - f.timestampMs <= maxAgeMs) f else null
        }
        null
    }

    fun recent(
        count: Int = 3,
        mediaKey: String? = null,
        maxAgeMs: Long = MAX_AGE_MS,
        nowMs: Long = System.currentTimeMillis()
    ): List<BufferedVideoFrame> = synchronized(lock) {
        if (count <= 0) return emptyList()
        evictExpiredLocked(nowMs)
        val filterKey = mediaKey?.takeIf { it.isNotBlank() }
        val matching = frames.filter { f ->
            (filterKey == null || f.mediaKey == filterKey) &&
                (nowMs - f.timestampMs) <= maxAgeMs
        }
        if (matching.size <= count) return matching
        if (count == 1) return listOf(matching.last())
        val selected = mutableListOf<BufferedVideoFrame>()
        val lastIdx = matching.size - 1
        for (i in 0 until count) {
            val idx = ((i.toLong() * lastIdx) / (count - 1)).toInt().coerceIn(0, lastIdx)
            selected.add(matching[idx])
        }
        selected
    }

    fun frameNear(
        mediaKey: String,
        targetTimestampMs: Long,
        maxDeltaMs: Long = 45_000L,
        nowMs: Long = System.currentTimeMillis()
    ): BufferedVideoFrame? = synchronized(lock) {
        evictExpiredLocked(nowMs)
        var best: BufferedVideoFrame? = null
        var bestDelta = Long.MAX_VALUE
        for (f in frames) {
            if (f.mediaKey != mediaKey) continue
            val delta = abs(f.timestampMs - targetTimestampMs)
            if (delta <= maxDeltaMs && delta < bestDelta) {
                best = f
                bestDelta = delta
            }
        }
        best
    }

    fun snapshotFrames(nowMs: Long = System.currentTimeMillis()): List<BufferedVideoFrame> = synchronized(lock) {
        evictExpiredLocked(nowMs)
        frames.toList()
    }

    fun stats(nowMs: Long = System.currentTimeMillis()): FrameRingStats = synchronized(lock) {
        evictExpiredLocked(nowMs)
        if (frames.isEmpty()) {
            return FrameRingStats(
                frameCount = 0,
                totalBytes = 0,
                maxBytes = MAX_TOTAL_BYTES,
                oldestAgeSec = 0L,
                newestAgeSec = 0L,
                activeMediaKey = ""
            )
        }
        val oldest = frames.first()
        val newest = frames.last()
        FrameRingStats(
            frameCount = frames.size,
            totalBytes = totalBytes,
            maxBytes = MAX_TOTAL_BYTES,
            oldestAgeSec = ((nowMs - oldest.timestampMs).coerceAtLeast(0L) / 1_000L),
            newestAgeSec = ((nowMs - newest.timestampMs).coerceAtLeast(0L) / 1_000L),
            activeMediaKey = newest.mediaKey
        )
    }

    fun clear() = synchronized(lock) {
        frames.clear()
        totalBytes = 0
    }

    private fun evictExpiredLocked(nowMs: Long) {
        while (frames.isNotEmpty() && (nowMs - frames.first().timestampMs) > MAX_AGE_MS) {
            val dropped = frames.removeFirst()
            totalBytes = (totalBytes - dropped.jpegBytes.size).coerceAtLeast(0)
        }
    }
}
