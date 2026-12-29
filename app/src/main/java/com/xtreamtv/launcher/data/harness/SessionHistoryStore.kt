package com.xtreamtv.launcher.data.harness

data class ChannelVisit(
    val streamId: String,
    val channelName: String,
    val channelNumber: String = "",
    val showTitle: String = "",
    val startedAtMs: Long,
    val endedAtMs: Long = 0L
) {
    fun dwellMs(nowMs: Long): Long {
        val end = if (endedAtMs > 0L) endedAtMs else nowMs
        return (end - startedAtMs).coerceAtLeast(0L)
    }
}

data class InteractionEvent(
    val timestampMs: Long,
    val kind: String,
    val title: String,
    val detail: String = ""
)

/**
 * Strictly RAM-only bounded session history (zero eMMC wear) tracking channel visits (with dwell
 * times) and user/assistant interactions so the harness can answer recall questions and inject a
 * tiny dwell-filtered recent-channels breadcrumb into the Layer-2 ambient context footer.
 */
class SessionHistoryStore(
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val lock = Any()
    private val channelVisits = ArrayDeque<ChannelVisit>()
    private val interactions = ArrayDeque<InteractionEvent>()

    fun recordChannelTune(
        streamId: String,
        channelName: String,
        channelNumber: String = "",
        showTitle: String = ""
    ) {
        val cleanId = streamId.trim()
        val cleanName = channelName.trim()
        if (cleanId.isBlank() || cleanName.isBlank()) return
        val nowMs = nowMsProvider()
        synchronized(lock) {
            val last = channelVisits.lastOrNull()
            if (last != null && last.streamId == cleanId && (nowMs - last.startedAtMs) < 5_000L && last.endedAtMs == 0L) {
                return
            }
            if (last != null && last.endedAtMs == 0L) {
                channelVisits.removeLast()
                channelVisits.addLast(last.copy(endedAtMs = nowMs))
            }
            channelVisits.addLast(
                ChannelVisit(
                    streamId = cleanId,
                    channelName = cleanName,
                    channelNumber = channelNumber.trim(),
                    showTitle = showTitle.trim(),
                    startedAtMs = nowMs
                )
            )
            while (channelVisits.size > MAX_CHANNEL_VISITS) {
                channelVisits.removeFirst()
            }
            recordInteractionLocked(
                nowMs = nowMs,
                kind = "CHANNEL_TUNE",
                title = cleanName,
                detail = showTitle.trim()
            )
        }
    }

    fun closeActiveChannelVisit() {
        val nowMs = nowMsProvider()
        synchronized(lock) {
            val last = channelVisits.lastOrNull() ?: return
            if (last.endedAtMs == 0L) {
                channelVisits.removeLast()
                channelVisits.addLast(last.copy(endedAtMs = nowMs))
            }
        }
    }

    fun recordInteraction(kind: String, title: String, detail: String = "") {
        val cleanKind = kind.trim().uppercase()
        val cleanTitle = title.trim()
        if (cleanKind.isBlank() || cleanTitle.isBlank()) return
        val nowMs = nowMsProvider()
        synchronized(lock) {
            recordInteractionLocked(nowMs, cleanKind, cleanTitle, detail.trim())
        }
    }

    fun recentChannelsBreadcrumb(
        maxItems: Int = 4,
        minDwellMs: Long = 15_000L
    ): String {
        val nowMs = nowMsProvider()
        val raw = synchronized(lock) { channelVisits.toList() }
        if (raw.isEmpty()) return ""

        // Keep currently active visit plus prior visits meeting dwell threshold
        val kept = mutableListOf<ChannelVisit>()
        for (idx in raw.indices) {
            val v = raw[idx]
            val isActive = (idx == raw.lastIndex && v.endedAtMs == 0L)
            if (isActive || v.dwellMs(nowMs) >= minDwellMs) {
                if (kept.lastOrNull()?.streamId != v.streamId) {
                    kept.add(v)
                }
            }
        }
        val tail = kept.takeLast(maxItems.coerceIn(1, 6))
        if (tail.size <= 1) return ""
        return tail.joinToString(" → ") { v ->
            val label = if (v.endedAtMs == 0L) {
                "${v.channelName} (now)"
            } else {
                val minsAgo = ((nowMs - v.endedAtMs) / 60_000L).coerceAtLeast(1L)
                "${v.channelName} (${minsAgo}m ago)"
            }
            label
        }
    }

    fun recentChannelVisits(windowMinutes: Int = 180, limit: Int = 12): List<ChannelVisit> {
        val nowMs = nowMsProvider()
        val cutoff = nowMs - windowMinutes.coerceIn(1, 720) * 60_000L
        return synchronized(lock) {
            channelVisits
                .asReversed()
                .filter { (if (it.endedAtMs > 0L) it.endedAtMs else nowMs) >= cutoff }
                .take(limit.coerceIn(1, MAX_CHANNEL_VISITS))
        }
    }

    fun recentInteractions(
        windowMinutes: Int = 180,
        query: String = "",
        limit: Int = 15
    ): List<InteractionEvent> {
        val nowMs = nowMsProvider()
        val cutoff = nowMs - windowMinutes.coerceIn(1, 720) * 60_000L
        val q = query.trim().lowercase()
        return synchronized(lock) {
            interactions
                .asReversed()
                .filter { ev ->
                    ev.timestampMs >= cutoff && (
                        q.isBlank() ||
                            ev.kind.lowercase().contains(q) ||
                            ev.title.lowercase().contains(q) ||
                            ev.detail.lowercase().contains(q)
                        )
                }
                .take(limit.coerceIn(1, 50))
        }
    }

    fun clear() {
        synchronized(lock) {
            channelVisits.clear()
            interactions.clear()
        }
    }

    private fun recordInteractionLocked(nowMs: Long, kind: String, title: String, detail: String) {
        interactions.addLast(
            InteractionEvent(
                timestampMs = nowMs,
                kind = kind,
                title = title.take(120),
                detail = detail.take(120)
            )
        )
        while (interactions.size > MAX_INTERACTIONS) {
            interactions.removeFirst()
        }
    }

    companion object {
        const val MAX_CHANNEL_VISITS = 60
        const val MAX_INTERACTIONS = 200
    }
}
