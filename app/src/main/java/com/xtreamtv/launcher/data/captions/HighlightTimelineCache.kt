package com.xtreamtv.launcher.data.captions

import com.xtreamtv.launcher.data.harness.LiveSportsGame
import kotlinx.serialization.Serializable
import kotlin.math.abs

enum class HighlightKind {
    SPORTS_PLAY,
    TOPIC_SHIFT,
    MANUAL_BOOKMARK
}

@Serializable
data class TimelineHighlight(
    val timestampMs: Long,
    val label: String,
    val kind: HighlightKind
)

/**
 * Bounded LRU timeline cache storing segment shifts, big sports plays, and manual bookmarks
 * per stream for scrub-bar tick rendering and instant jumping on Catch-Up / Timeshift / VOD.
 */
object HighlightTimelineCache {
    const val MAX_STREAMS: Int = 6
    const val MAX_HIGHLIGHTS_PER_STREAM: Int = 64
    private const val AUTO_DEDUPE_WINDOW_MS: Long = 20_000L

    private val lock = Any()
    private val streams = object : LinkedHashMap<String, MutableList<TimelineHighlight>>(MAX_STREAMS + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MutableList<TimelineHighlight>>?): Boolean {
            return size > MAX_STREAMS
        }
    }

    fun record(mediaKey: String, timestampMs: Long, label: String, kind: HighlightKind): Boolean {
        val clean = label.trim().take(72)
        if (mediaKey.isBlank() || timestampMs < 0L || clean.isEmpty()) return false
        synchronized(lock) {
            val list = streams.getOrPut(mediaKey) { mutableListOf() }
            if (kind != HighlightKind.MANUAL_BOOKMARK) {
                val dup = list.any { existing ->
                    existing.kind == kind && abs(existing.timestampMs - timestampMs) <= AUTO_DEDUPE_WINDOW_MS
                }
                if (dup) return false
            } else {
                val dup = list.any { existing ->
                    existing.kind == HighlightKind.MANUAL_BOOKMARK && abs(existing.timestampMs - timestampMs) <= 2_000L
                }
                if (dup) return false
            }
            val insertIdx = list.binarySearchBy(timestampMs) { it.timestampMs }.let {
                if (it >= 0) it + 1 else -it - 1
            }
            list.add(insertIdx, TimelineHighlight(timestampMs = timestampMs, label = clean, kind = kind))
            while (list.size > MAX_HIGHLIGHTS_PER_STREAM) {
                val dropIdx = list.indexOfFirst { it.kind != HighlightKind.MANUAL_BOOKMARK }.takeIf { it >= 0 } ?: 0
                list.removeAt(dropIdx)
            }
            return true
        }
    }

    fun highlightsFor(mediaKey: String): List<TimelineHighlight> {
        if (mediaKey.isBlank()) return emptyList()
        return synchronized(lock) {
            streams[mediaKey]?.toList().orEmpty()
        }
    }

    fun nextAfter(mediaKey: String, positionMs: Long): TimelineHighlight? {
        if (mediaKey.isBlank()) return null
        return synchronized(lock) {
            streams[mediaKey]?.firstOrNull { it.timestampMs > positionMs + 2_000L }
        }
    }

    fun prevBefore(mediaKey: String, positionMs: Long): TimelineHighlight? {
        if (mediaKey.isBlank()) return null
        return synchronized(lock) {
            streams[mediaKey]?.lastOrNull { it.timestampMs < positionMs - 3_000L }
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
}

object HighlightDetector {
    private val SPORTS_PLAY_PHRASES = listOf(
        "touchdown",
        "home run",
        "three-pointer",
        "three pointer",
        "slam dunk",
        "goal!",
        "scores!",
        "penalty kick",
        "knockout",
        "interception",
        "fumble",
        "grand slam",
        "overtime",
        "game winner"
    )

    private val TOPIC_SHIFT_PHRASES = listOf(
        "breaking news",
        "coming up",
        "turning now",
        "in other news",
        "meanwhile",
        "welcome back",
        "let's talk about",
        "next up"
    )

    fun detectFromCaption(
        text: String,
        wasInCommercial: Boolean,
        nowInCommercial: Boolean,
        silenceGapMs: Long
    ): Pair<HighlightKind, String>? {
        val clean = text.trim()
        if (clean.isEmpty()) return null
        if (wasInCommercial && !nowInCommercial) {
            return HighlightKind.TOPIC_SHIFT to "Show resumed: ${shortSnippet(clean)}"
        }
        val lower = clean.lowercase()
        val matchedSports = SPORTS_PLAY_PHRASES.firstOrNull { lower.contains(it) }
        if (matchedSports != null) {
            return HighlightKind.SPORTS_PLAY to shortSnippet(clean)
        }
        if (silenceGapMs >= 12_000L) {
            val matchedShift = TOPIC_SHIFT_PHRASES.firstOrNull { lower.contains(it) }
            if (matchedShift != null) {
                return HighlightKind.TOPIC_SHIFT to shortSnippet(clean)
            }
        }
        if (!nowInCommercial && !wasInCommercial && countWords(clean) >= 5) {
            val pred = MultimodalBroadcastClassifier.classify(clean)
            if (pred != null && pred.pHighlight >= 0.85f) {
                return HighlightKind.SPORTS_PLAY to shortSnippet(clean)
            }
        }
        return null
    }

    fun detectScoreChange(prevScoreKey: String, game: LiveSportsGame): String? {
        if (prevScoreKey.isBlank()) return null
        val curKey = "${game.awayScore}-${game.homeScore}"
        if (curKey == prevScoreKey) return null
        if (game.awayScore.isBlank() || game.homeScore.isBlank()) return null
        val away = game.awayAbbrev.ifBlank { game.awayTeam.ifBlank { "AWY" } }
        val home = game.homeAbbrev.ifBlank { game.homeTeam.ifBlank { "HME" } }
        return "$away ${game.awayScore}–${game.homeScore} $home"
    }

    private fun countWords(s: String): Int {
        var count = 0
        var inWord = false
        for (i in s.indices) {
            val isWs = s[i].isWhitespace()
            if (!isWs && !inWord) {
                count++
                inWord = true
            } else if (isWs) {
                inWord = false
            }
        }
        return count
    }

    private fun shortSnippet(text: String): String {
        val normalized = text.replace(Regex("""\s+"""), " ").trim()
        return if (normalized.length <= 54) normalized else normalized.take(51).trimEnd() + "…"
    }
}
