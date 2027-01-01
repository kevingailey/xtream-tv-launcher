package com.xtreamtv.launcher.data.captions

import kotlin.math.abs

data class TranscriptEntry(
    val timestampMs: Long,
    val text: String,
    val streamId: String = "",
    val channelName: String = "",
    val showTitle: String = "",
    val mediaPosMs: Long = -1L
)

data class CrossChannelQuoteHit(
    val timestampMs: Long,
    val streamId: String,
    val channelName: String,
    val showTitle: String,
    val mediaPosMs: Long,
    val text: String,
    val score: Int
)

/**
 * Lightweight rolling RAM ring buffer holding up to 60 min / 1,500 tagged AI CC entries (~200 KB max)
 * across channel switches so the assistant can answer both "what did they just say?" (current stream)
 * and "what channel was I watching when they said ...?" (cross-channel quote search).
 */
object CaptionTranscriptBuffer {
    const val MAX_WINDOW_MS: Long = 3_600_000L
    const val MAX_ENTRIES: Int = 1_500
    private val splitNonAlnumRegex = Regex("""[^a-z0-9]+""")

    private val lock = Any()
    private val entries = ArrayDeque<TranscriptEntry>()
    private var partialText: String = ""
    private var activeStreamId: String = ""
    private var activeChannelName: String = ""
    private var activeShowTitle: String = ""

    fun setActiveSource(streamId: String, channelName: String, showTitle: String = "") {
        synchronized(lock) {
            activeStreamId = streamId.trim()
            activeChannelName = channelName.trim()
            activeShowTitle = showTitle.trim()
            partialText = ""
        }
    }

    fun clearActiveSource() {
        synchronized(lock) {
            activeStreamId = ""
            activeChannelName = ""
            activeShowTitle = ""
            partialText = ""
        }
    }

    fun recordFinal(
        text: String,
        nowMs: Long = System.currentTimeMillis(),
        mediaPosMs: Long = -1L
    ) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        synchronized(lock) {
            pruneLocked(nowMs)
            val last = entries.lastOrNull()
            val sameAsLast = last != null &&
                last.streamId == activeStreamId &&
                last.text.equals(clean, ignoreCase = true)
            if (!sameAsLast) {
                entries.addLast(
                    TranscriptEntry(
                        timestampMs = nowMs,
                        text = clean,
                        streamId = activeStreamId,
                        channelName = activeChannelName,
                        showTitle = activeShowTitle,
                        mediaPosMs = mediaPosMs
                    )
                )
                while (entries.size > MAX_ENTRIES) {
                    entries.removeFirst()
                }
            }
            partialText = ""
        }
    }

    fun updatePartial(text: String) {
        synchronized(lock) {
            partialText = text.trim()
        }
    }

    fun clearPartial() {
        synchronized(lock) {
            partialText = ""
        }
    }

    fun currentPartial(): String = synchronized(lock) { partialText }

    fun clear() {
        synchronized(lock) {
            entries.clear()
            partialText = ""
            activeStreamId = ""
            activeChannelName = ""
            activeShowTitle = ""
        }
    }

    fun recentEntries(
        windowSec: Int = 60,
        nowMs: Long = System.currentTimeMillis()
    ): List<TranscriptEntry> {
        val cutoff = nowMs - windowSec.coerceIn(10, 3_600) * 1_000L
        return synchronized(lock) {
            pruneLocked(nowMs)
            val inWindow = entries.filter { it.timestampMs >= cutoff }
            if (activeStreamId.isBlank()) {
                inWindow
            } else {
                inWindow.filter { it.streamId == activeStreamId }
            }
        }
    }

    fun recentText(
        windowSec: Int = 60,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val cutoff = nowMs - windowSec.coerceIn(10, 3_600) * 1_000L
        return synchronized(lock) {
            pruneLocked(nowMs)
            val inWindow = entries.filter { it.timestampMs >= cutoff }
            val scoped = if (activeStreamId.isBlank()) inWindow else inWindow.filter { it.streamId == activeStreamId }
            val parts = scoped.map { it.text }.toMutableList()
            if (partialText.isNotBlank()) {
                val tail = parts.lastOrNull()
                if (tail == null || !tail.equals(partialText, ignoreCase = true)) {
                    parts.add(partialText)
                }
            }
            parts.joinToString(" ").trim()
        }
    }

    fun recentTail(
        windowSec: Int = 25,
        maxChars: Int = 240,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val text = recentText(windowSec = windowSec, nowMs = nowMs)
        if (text.length <= maxChars || maxChars <= 0) return text
        val sliced = text.takeLast(maxChars)
        val firstSpace = sliced.indexOf(' ')
        return if (firstSpace in 1 until (sliced.length / 2)) {
            sliced.substring(firstSpace + 1).trim()
        } else {
            sliced.trim()
        }
    }

    fun searchAcrossChannels(
        query: String,
        windowMinutes: Int = 60,
        limit: Int = 8,
        nowMs: Long = System.currentTimeMillis()
    ): List<CrossChannelQuoteHit> {
        val cleanQuery = query.trim().lowercase()
        val cutoff = nowMs - windowMinutes.coerceIn(1, 60) * 60_000L
        val tokens = cleanQuery
            .split(splitNonAlnumRegex)
            .filter { it.length >= 2 }
            .distinct()

        return synchronized(lock) {
            pruneLocked(nowMs)
            val pool = entries.filter { it.timestampMs >= cutoff }
            if (cleanQuery.isBlank()) {
                return@synchronized pool
                    .asReversed()
                    .take(limit.coerceIn(1, 20))
                    .map { e ->
                        CrossChannelQuoteHit(
                            timestampMs = e.timestampMs,
                            streamId = e.streamId,
                            channelName = e.channelName,
                            showTitle = e.showTitle,
                            mediaPosMs = e.mediaPosMs,
                            text = e.text,
                            score = 1
                        )
                    }
            }

            val scored = mutableListOf<CrossChannelQuoteHit>()
            for (e in pool) {
                val lower = e.text.lowercase()
                var score = 0
                if (lower.contains(cleanQuery)) score += 10
                if (tokens.isNotEmpty()) {
                    val matchedTokens = tokens.count { lower.contains(it) }
                    if (matchedTokens == 0 && score == 0) continue
                    score += matchedTokens * 2
                    if (matchedTokens == tokens.size && tokens.size >= 2) score += 3
                } else if (score == 0) {
                    continue
                }
                scored.add(
                    CrossChannelQuoteHit(
                        timestampMs = e.timestampMs,
                        streamId = e.streamId,
                        channelName = e.channelName,
                        showTitle = e.showTitle,
                        mediaPosMs = e.mediaPosMs,
                        text = e.text,
                        score = score
                    )
                )
            }

            scored.sortWith(compareByDescending<CrossChannelQuoteHit> { it.score }.thenByDescending { it.timestampMs })
            val deduped = mutableListOf<CrossChannelQuoteHit>()
            for (hit in scored) {
                val dup = deduped.any { prev ->
                    prev.streamId == hit.streamId &&
                        abs(prev.timestampMs - hit.timestampMs) <= 8_000L &&
                        prev.text.equals(hit.text, ignoreCase = true)
                }
                if (!dup) deduped.add(hit)
                if (deduped.size >= limit.coerceIn(1, 20)) break
            }
            deduped
        }
    }

    private fun pruneLocked(nowMs: Long) {
        val cutoff = nowMs - MAX_WINDOW_MS
        while (entries.isNotEmpty() && entries.first().timestampMs < cutoff) {
            entries.removeFirst()
        }
    }
}
