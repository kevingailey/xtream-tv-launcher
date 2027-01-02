package com.xtreamtv.launcher.data.captions

import com.xtreamtv.launcher.data.model.FullscreenPlaybackTarget
import kotlinx.serialization.Serializable
import kotlin.math.abs

@Serializable
data class TimedCaptionCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

@Serializable
data class CaptionSearchHit(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val score: Int,
    val timestampMs: Long = 0L,
    val channelName: String = "",
    val streamId: String = "",
    val seekable: Boolean = true
)

/**
 * Bounded LRU timeline cache storing timestamped AI CC cues and transcribed spans per seekable
 * stream (movies, series episodes, catch-up replays). When the user rewinds into a previously
 * transcribed span, cached captions replay in sync with playback position and live ASR pauses.
 */
object CaptionTimelineCache {
    const val MAX_STREAMS: Int = 8
    const val MAX_CUES_PER_STREAM: Int = 3_600
    const val SPAN_MERGE_GAP_MS: Long = 2_000L
    const val FRONTIER_MARGIN_MS: Long = 500L

    private class StreamTimeline {
        val cues = mutableListOf<TimedCaptionCue>()
        val coveredSpans = mutableListOf<LongRange>()
    }

    private val lock = Any()
    private val streams = object : LinkedHashMap<String, StreamTimeline>(MAX_STREAMS + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, StreamTimeline>?): Boolean {
            return size > MAX_STREAMS
        }
    }

    fun mediaKeyFor(target: FullscreenPlaybackTarget): String = when (target) {
        is FullscreenPlaybackTarget.Movie -> "movie_${target.movie.streamId}"
        is FullscreenPlaybackTarget.Episode -> "episode_${target.episode.id}"
        is FullscreenPlaybackTarget.CatchUp -> "catchup_${target.channel.streamId}_${target.program.id}"
        is FullscreenPlaybackTarget.Live -> "live_${target.channel.streamId}"
        is FullscreenPlaybackTarget.Cast -> "cast_${target.id}"
    }

    fun recordSpeechCue(mediaKey: String, startMs: Long, endMs: Long, text: String) {
        val clean = text.trim()
        if (mediaKey.isBlank() || clean.isEmpty() || startMs < 0L) return
        val safeEnd = maxOf(endMs, startMs + 900L)
        val displayEnd = safeEnd + 350L
        synchronized(lock) {
            val tl = streams.getOrPut(mediaKey) { StreamTimeline() }
            val cues = tl.cues
            val insertIdx = cues.binarySearchBy(startMs) { it.startMs }.let {
                if (it >= 0) it + 1 else -it - 1
            }
            var duplicate = false
            var i = insertIdx - 1
            while (i >= 0 && (startMs - cues[i].startMs) <= 1_500L) {
                if (cues[i].text.equals(clean, ignoreCase = true)) {
                    duplicate = true
                    break
                }
                i--
            }
            if (!duplicate) {
                i = insertIdx
                while (i < cues.size && (cues[i].startMs - startMs) <= 1_500L) {
                    if (cues[i].text.equals(clean, ignoreCase = true)) {
                        duplicate = true
                        break
                    }
                    i++
                }
            }
            if (!duplicate) {
                cues.add(insertIdx, TimedCaptionCue(startMs = startMs, endMs = displayEnd, text = clean))
                while (cues.size > MAX_CUES_PER_STREAM) {
                    cues.removeAt(0)
                }
            }
            mergeSpanLocked(tl.coveredSpans, startMs, safeEnd)
        }
    }

    fun markTranscribedSpan(mediaKey: String, startMs: Long, endMs: Long) {
        if (mediaKey.isBlank() || startMs < 0L || endMs <= startMs) return
        synchronized(lock) {
            val tl = streams.getOrPut(mediaKey) { StreamTimeline() }
            mergeSpanLocked(tl.coveredSpans, startMs, endMs)
        }
    }

    fun isPositionCached(mediaKey: String, positionMs: Long): Boolean {
        if (mediaKey.isBlank() || positionMs < 0L) return false
        return synchronized(lock) {
            val tl = streams[mediaKey] ?: return@synchronized false
            tl.coveredSpans.any { span ->
                positionMs >= span.first && positionMs <= (span.last - FRONTIER_MARGIN_MS)
            }
        }
    }

    fun linesAt(
        mediaKey: String,
        positionMs: Long,
        maxCharsPerLine: Int = 48,
        maxLines: Int = 2
    ): List<String> {
        if (mediaKey.isBlank() || positionMs < 0L) return emptyList()
        val text = synchronized(lock) {
            val tl = streams[mediaKey] ?: return@synchronized ""
            val cues = tl.cues
            if (cues.isEmpty()) return@synchronized ""
            // Binary search rightmost cue with startMs <= positionMs, then walk back briefly
            var lo = 0
            var hi = cues.size - 1
            var candidate = -1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                if (cues[mid].startMs <= positionMs) {
                    candidate = mid
                    lo = mid + 1
                } else {
                    hi = mid - 1
                }
            }
            var found = ""
            var idx = candidate
            while (idx >= 0) {
                val cue = cues[idx]
                if (positionMs in cue.startMs..cue.endMs) {
                    found = cue.text
                    break
                }
                if (positionMs - cue.startMs > 20_000L) break
                idx--
            }
            found
        }
        if (text.isBlank()) return emptyList()
        return wrapLines(text, maxCharsPerLine = maxCharsPerLine, maxLines = maxLines)
    }

    fun cueCount(mediaKey: String): Int = synchronized(lock) {
        streams[mediaKey]?.cues?.size ?: 0
    }

    fun recentCues(mediaKey: String, limit: Int = 25): List<TimedCaptionCue> {
        if (mediaKey.isBlank() || limit <= 0) return emptyList()
        return synchronized(lock) {
            streams[mediaKey]?.cues?.takeLast(limit).orEmpty()
        }
    }

    fun searchCues(mediaKey: String, query: String, limit: Int = 12): List<CaptionSearchHit> {
        if (mediaKey.isBlank() || limit <= 0) return emptyList()
        val cleanQuery = query.trim().lowercase()
        if (cleanQuery.isEmpty()) return emptyList()

        val rawTokens = cleanQuery.split(nonWordRegex).filter { it.isNotBlank() }
        val tokens = if (rawTokens.size > 1) {
            rawTokens.filter { it.length > 1 && it !in stopWords }.ifEmpty { rawTokens }
        } else {
            rawTokens
        }
        if (tokens.isEmpty()) return emptyList()

        val scored = synchronized(lock) {
            val cues = streams[mediaKey]?.cues ?: return@synchronized emptyList()
            val hits = mutableListOf<CaptionSearchHit>()
            for (cue in cues) {
                val lower = cue.text.lowercase()
                var score = 0
                if (lower.contains(cleanQuery)) score += 10
                for (tok in tokens) {
                    if (lower.contains(tok)) score += 3
                }
                if (score > 0) {
                    hits.add(CaptionSearchHit(cue.startMs, cue.endMs, cue.text, score))
                }
            }
            hits
        }

        val sorted = scored.sortedWith(
            compareByDescending<CaptionSearchHit> { it.score }
                .thenByDescending { it.startMs }
        )
        val deduped = mutableListOf<CaptionSearchHit>()
        for (hit in sorted) {
            val tooClose = deduped.any { abs(it.startMs - hit.startMs) <= 4_000L }
            if (!tooClose) {
                deduped.add(hit)
                if (deduped.size >= limit) break
            }
        }
        return deduped
    }

    fun recentTextBefore(
        mediaKey: String,
        positionMs: Long,
        windowMs: Long = 600_000L
    ): String {
        if (mediaKey.isBlank()) return ""
        return synchronized(lock) {
            val tl = streams[mediaKey] ?: return@synchronized ""
            if (tl.cues.isEmpty()) return@synchronized ""
            val selected = if (positionMs < 0L) {
                tl.cues.takeLast(60)
            } else {
                val startBound = maxOf(0L, positionMs - windowMs)
                val endBound = positionMs + 1_000L
                tl.cues.filter { it.startMs in startBound..endBound }
            }
            selected.joinToString(" ") { it.text }.trim()
        }
    }

    fun clearStream(mediaKey: String) {
        synchronized(lock) {
            streams.remove(mediaKey)
        }
    }

    fun clearAll() {
        synchronized(lock) {
            streams.clear()
        }
    }

    private fun mergeSpanLocked(spans: MutableList<LongRange>, startMs: Long, endMs: Long) {
        var newStart = startMs
        var newEnd = endMs
        val it = spans.iterator()
        while (it.hasNext()) {
            val existing = it.next()
            val overlapsOrNear = newStart <= existing.last + SPAN_MERGE_GAP_MS &&
                newEnd >= existing.first - SPAN_MERGE_GAP_MS
            if (overlapsOrNear) {
                newStart = minOf(newStart, existing.first)
                newEnd = maxOf(newEnd, existing.last)
                it.remove()
            }
        }
        val insertIdx = spans.binarySearchBy(newStart) { it.first }.let {
            if (it >= 0) it else -it - 1
        }
        spans.add(insertIdx, newStart..newEnd)
    }

    private val whitespaceRegex = Regex("""\s+""")
    private val nonWordRegex = Regex("""[^a-z0-9']+""")
    private val stopWords = setOf(
        "the", "and", "for", "that", "this", "with", "from", "are", "was", "were",
        "have", "has", "had", "not", "but", "what", "about", "when", "where", "they",
        "them", "there", "then", "into", "over", "just", "like", "you", "your", "our"
    )

    private fun wrapLines(text: String, maxCharsPerLine: Int, maxLines: Int): List<String> {
        val words = text.trim().split(whitespaceRegex).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val lines = mutableListOf<String>()
        val current = StringBuilder()
        for (word in words) {
            if (current.isEmpty()) {
                current.append(word)
            } else if (current.length + 1 + word.length <= maxCharsPerLine) {
                current.append(' ').append(word)
            } else {
                lines.add(current.toString())
                current.setLength(0)
                current.append(word)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return if (lines.size <= maxLines) lines else lines.takeLast(maxLines)
    }
}
