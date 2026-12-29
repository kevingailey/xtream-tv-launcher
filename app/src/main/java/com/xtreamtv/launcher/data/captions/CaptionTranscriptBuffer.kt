package com.xtreamtv.launcher.data.captions

data class TranscriptEntry(
    val timestampMs: Long,
    val text: String
)

/**
 * Lightweight rolling ring buffer holding the last ~90s of AI CC captions (~2 KB max RAM)
 * so the voice assistant can answer "what did they just say?".
 */
object CaptionTranscriptBuffer {
    const val MAX_WINDOW_MS: Long = 600_000L
    const val MAX_ENTRIES: Int = 180

    private val lock = Any()
    private val entries = ArrayDeque<TranscriptEntry>()
    private var partialText: String = ""

    fun recordFinal(text: String, nowMs: Long = System.currentTimeMillis()) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        synchronized(lock) {
            pruneLocked(nowMs)
            val last = entries.lastOrNull()
            if (last == null || !last.text.equals(clean, ignoreCase = true)) {
                entries.addLast(TranscriptEntry(timestampMs = nowMs, text = clean))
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

    fun clear() {
        synchronized(lock) {
            entries.clear()
            partialText = ""
        }
    }

    fun recentEntries(
        windowSec: Int = 60,
        nowMs: Long = System.currentTimeMillis()
    ): List<TranscriptEntry> {
        val cutoff = nowMs - windowSec.coerceIn(10, 600) * 1_000L
        return synchronized(lock) {
            pruneLocked(nowMs)
            entries.filter { it.timestampMs >= cutoff }
        }
    }

    fun recentText(
        windowSec: Int = 60,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val cutoff = nowMs - windowSec.coerceIn(10, 600) * 1_000L
        return synchronized(lock) {
            pruneLocked(nowMs)
            val parts = entries
                .filter { it.timestampMs >= cutoff }
                .map { it.text }
                .toMutableList()
            if (partialText.isNotBlank()) {
                val tail = parts.lastOrNull()
                if (tail == null || !tail.equals(partialText, ignoreCase = true)) {
                    parts.add(partialText)
                }
            }
            parts.joinToString(" ").trim()
        }
    }

    private fun pruneLocked(nowMs: Long) {
        val cutoff = nowMs - MAX_WINDOW_MS
        while (entries.isNotEmpty() && entries.first().timestampMs < cutoff) {
            entries.removeFirst()
        }
    }
}
