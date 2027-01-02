package com.xtreamtv.launcher.data.captions

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

enum class CommercialSource {
    AI_CC_AUDIO,
    SCTE35_HLS,
    MANUAL
}

@Immutable
data class CommercialSpan(
    val startMs: Long,
    val endMs: Long,
    val source: CommercialSource = CommercialSource.AI_CC_AUDIO,
    val confidence: Float = 0.8f,
    val reason: String = ""
)

@Immutable
data class CommercialDetectionState(
    val inCommercial: Boolean = false,
    val activeSpanStartMs: Long = -1L,
    val confidence: Float = 0f,
    val reason: String = "",
    val source: CommercialSource = CommercialSource.AI_CC_AUDIO,
    val spans: List<CommercialSpan> = emptyList()
)

/**
 * Bounded LRU cache storing detected or skipped commercial spans per seekable stream so
 * scrubbing / rewinding shows amber ad markers and allows instant exact commercial skipping.
 */
object CommercialTimelineCache {
    const val MAX_STREAMS: Int = 6
    const val MAX_SPANS_PER_STREAM: Int = 64
    const val MERGE_GAP_MS: Long = 10_000L
    const val MIN_SPAN_MS: Long = 12_000L

    private val lock = Any()
    private val streams = object : LinkedHashMap<String, MutableList<CommercialSpan>>(MAX_STREAMS + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MutableList<CommercialSpan>>?): Boolean {
            return size > MAX_STREAMS
        }
    }

    fun recordSpan(mediaKey: String, span: CommercialSpan) {
        if (mediaKey.isBlank() || span.startMs < 0L || span.endMs <= span.startMs) return
        val duration = span.endMs - span.startMs
        if (span.source == CommercialSource.AI_CC_AUDIO && duration < MIN_SPAN_MS) return
        synchronized(lock) {
            val list = streams.getOrPut(mediaKey) { mutableListOf() }
            var mergedStart = span.startMs
            var mergedEnd = span.endMs
            var mergedSource = span.source
            var mergedConfidence = span.confidence
            var mergedReason = span.reason
            val it = list.iterator()
            while (it.hasNext()) {
                val existing = it.next()
                val near = mergedStart <= existing.endMs + MERGE_GAP_MS &&
                    mergedEnd >= existing.startMs - MERGE_GAP_MS
                if (near) {
                    mergedStart = minOf(mergedStart, existing.startMs)
                    mergedEnd = maxOf(mergedEnd, existing.endMs)
                    if (existing.source == CommercialSource.SCTE35_HLS) {
                        mergedSource = CommercialSource.SCTE35_HLS
                    } else if (mergedSource == CommercialSource.AI_CC_AUDIO && existing.source == CommercialSource.MANUAL) {
                        mergedSource = CommercialSource.MANUAL
                    }
                    mergedConfidence = maxOf(mergedConfidence, existing.confidence)
                    if (mergedReason.isBlank()) mergedReason = existing.reason
                    it.remove()
                }
            }
            val merged = CommercialSpan(
                startMs = mergedStart,
                endMs = mergedEnd,
                source = mergedSource,
                confidence = mergedConfidence.coerceIn(0f, 1f),
                reason = mergedReason
            )
            val insertIdx = list.binarySearchBy(mergedStart) { it.startMs }.let { idx ->
                if (idx >= 0) idx else -idx - 1
            }
            list.add(insertIdx, merged)
            while (list.size > MAX_SPANS_PER_STREAM) {
                list.removeAt(0)
            }
        }
    }

    fun spansFor(mediaKey: String): List<CommercialSpan> {
        if (mediaKey.isBlank()) return emptyList()
        return synchronized(lock) {
            streams[mediaKey]?.toList().orEmpty()
        }
    }

    fun spanContaining(mediaKey: String, positionMs: Long): CommercialSpan? {
        if (mediaKey.isBlank() || positionMs < 0L) return null
        return synchronized(lock) {
            streams[mediaKey]?.firstOrNull { positionMs in it.startMs..it.endMs }
        }
    }

    fun nextSkipTargetMs(mediaKey: String, positionMs: Long): Long? {
        val span = spanContaining(mediaKey, positionMs) ?: return null
        return if (span.endMs > positionMs + 2_000L) span.endMs else null
    }

    fun clearStream(mediaKey: String) {
        synchronized(lock) { streams.remove(mediaKey) }
    }

    fun clearAll() {
        synchronized(lock) { streams.clear() }
    }
}

/**
 * Lightweight hybrid commercial detector combining:
 * 1. Streaming AI CC text heuristics (break-entry, ad-copy fingerprints, return-to-show, show keywords)
 * 2. Free PCM audio telemetry (micro-silence splice dips + sustained loudness jumps)
 * 3. SCTE-35 / HLS ad cue markers when present in the stream
 */
class CommercialDetector(
    private val mediaKey: String,
    private val isSeekable: Boolean,
    showKeywords: Set<String> = emptySet()
) {
    private val lock = Any()
    private val normalizedShowKeywords: Set<String> = showKeywords
        .map { it.trim().lowercase() }
        .filter { it.length >= 4 && it !in STOP_WORDS }
        .toSet()

    private val _state = MutableStateFlow(
        CommercialDetectionState(spans = CommercialTimelineCache.spansFor(mediaKey))
    )
    val state: StateFlow<CommercialDetectionState> = _state.asStateFlow()

    private var inCommercial = false
    private var activeSource = CommercialSource.AI_CC_AUDIO
    private var activeReason = ""
    private var activeConfidence = 0f
    private var activeStartPosMs = -1L
    private var activeStartWallMs = 0L

    private var adScore = 0f
    private var lastScoreUpdateWallMs = 0L
    private var lastAdSignalWallMs = 0L
    private var nonAdConsecutive = 0

    private var baselineRms = 0f
    private var inSilenceDip = false
    private var silenceDipStartWallMs = 0L
    private var lastSilenceBoundaryWallMs = 0L
    private var loudnessHighStartWallMs = 0L
    private var lastLoudnessBoostWallMs = 0L

    fun onCaptionText(text: String, positionMs: Long, wallNowMs: Long = System.currentTimeMillis()) {
        val clean = text.trim().lowercase()
        if (clean.isEmpty()) return

        var snapshotToEmit: CommercialDetectionState? = null
        synchronized(lock) {
            decayScoreLocked(wallNowMs)

            // Safety timeout guarantees auto-mute / ad flag never sticks past 5 minutes
            if (checkSafetyTimeoutLocked(positionMs, wallNowMs)) {
                snapshotToEmit = buildStateLocked()
            }

            val breakHit = BREAK_ENTRY_PHRASES.firstOrNull { clean.contains(it) }
            val adHits = AD_COPY_PHRASES.filter { clean.contains(it) }.distinct()
            val returnHit = RETURN_TO_SHOW_PHRASES.firstOrNull { clean.contains(it) }
            val showKeywordHit = normalizedShowKeywords.isNotEmpty() &&
                breakHit == null &&
                adHits.isEmpty() &&
                normalizedShowKeywords.any { clean.contains(it) }

            val recentSilenceDip = lastSilenceBoundaryWallMs > 0L &&
                abs(wallNowMs - lastSilenceBoundaryWallMs) <= SILENCE_CORRELATION_WINDOW_MS

            if (breakHit != null) {
                adScore = (adScore + 0.85f).coerceAtMost(1.5f)
                lastAdSignalWallMs = wallNowMs
                nonAdConsecutive = 0
                activeReason = "Break phrase: \"$breakHit\""
            } else if (adHits.isNotEmpty()) {
                val boost = (adHits.size * 0.45f).coerceAtMost(0.90f) + (if (recentSilenceDip) 0.25f else 0f)
                adScore = (adScore + boost).coerceAtMost(1.5f)
                lastAdSignalWallMs = wallNowMs
                nonAdConsecutive = 0
                activeReason = "Ad cue: \"${adHits.first()}\""
            } else if (returnHit != null) {
                nonAdConsecutive = 0
                adScore = 0f
                if (inCommercial) {
                    val elapsed = wallNowMs - activeStartWallMs
                    if (elapsed >= MIN_BREAK_EXIT_MS) {
                        exitCommercialLocked(endPosMs = positionMs)
                        snapshotToEmit = buildStateLocked()
                    }
                }
                return@synchronized
            } else {
                val wordCount = countWords(clean)
                val mlPred = if (!showKeywordHit && wordCount >= 4) {
                    MultimodalBroadcastClassifier.classify(clean)
                } else {
                    null
                }
                if (mlPred != null && mlPred.pCommercial >= ML_COMMERCIAL_THRESHOLD) {
                    val boost = 0.42f + (if (recentSilenceDip) 0.25f else 0f)
                    adScore = (adScore + boost).coerceAtMost(1.5f)
                    lastAdSignalWallMs = wallNowMs
                    nonAdConsecutive = 0
                    activeReason = "ML ad classifier (${(mlPred.pCommercial * 100f).toInt()}%)"
                } else if (mlPred != null && mlPred.pStudioBanter >= ML_BANTER_THRESHOLD && recentSilenceDip) {
                    adScore = (adScore + 0.25f).coerceAtMost(1.5f)
                    lastAdSignalWallMs = wallNowMs
                    nonAdConsecutive = 0
                    activeReason = "ML break banter"
                } else {
                    val mlConfirmsProgram = mlPred != null &&
                        mlPred.pProgram >= ML_PROGRAM_CONFIRM_THRESHOLD &&
                        mlPred.pCommercial < 0.15f
                    nonAdConsecutive += if (showKeywordHit || mlConfirmsProgram) 2 else 1
                }
            }

            if (!inCommercial && adScore >= ENTRY_SCORE_THRESHOLD) {
                enterCommercialLocked(
                    source = CommercialSource.AI_CC_AUDIO,
                    startPosMs = positionMs,
                    wallNowMs = wallNowMs,
                    confidence = adScore.coerceIn(0.65f, 0.98f),
                    reason = activeReason.ifBlank { "Detected commercial break" }
                )
                snapshotToEmit = buildStateLocked()
            } else if (inCommercial && activeSource == CommercialSource.AI_CC_AUDIO) {
                val elapsed = wallNowMs - activeStartWallMs
                val quietSinceAd = lastAdSignalWallMs == 0L || (wallNowMs - lastAdSignalWallMs) >= QUIET_AFTER_AD_MS
                val neededNonAd = if (showKeywordHit) 1 else 2
                if (elapsed >= MIN_NON_RETURN_EXIT_MS && quietSinceAd && nonAdConsecutive >= neededNonAd) {
                    exitCommercialLocked(endPosMs = positionMs)
                    snapshotToEmit = buildStateLocked()
                }
            }
        }
        snapshotToEmit?.let { _state.value = it }
    }

    fun onAudioFrameRms(
        rms: Float,
        frameDurationMs: Long,
        positionMs: Long,
        wallNowMs: Long = System.currentTimeMillis()
    ) {
        if (!rms.isFinite() || rms < 0f || frameDurationMs <= 0L) return
        var snapshotToEmit: CommercialDetectionState? = null
        synchronized(lock) {
            if (checkSafetyTimeoutLocked(positionMs, wallNowMs)) {
                snapshotToEmit = buildStateLocked()
            }

            if (rms < SILENCE_RMS_THRESHOLD) {
                if (!inSilenceDip) {
                    inSilenceDip = true
                    silenceDipStartWallMs = wallNowMs
                }
                loudnessHighStartWallMs = 0L
                return@synchronized
            }

            if (inSilenceDip) {
                val dipMs = wallNowMs - silenceDipStartWallMs
                inSilenceDip = false
                if (dipMs in SILENCE_DIP_MIN_MS..SILENCE_DIP_MAX_MS) {
                    lastSilenceBoundaryWallMs = wallNowMs
                    if (!inCommercial && adScore >= 0.30f) {
                        decayScoreLocked(wallNowMs)
                        adScore = (adScore + 0.35f).coerceAtMost(1.5f)
                        lastAdSignalWallMs = wallNowMs
                        if (adScore >= ENTRY_SCORE_THRESHOLD) {
                            enterCommercialLocked(
                                source = CommercialSource.AI_CC_AUDIO,
                                startPosMs = positionMs,
                                wallNowMs = wallNowMs,
                                confidence = adScore.coerceIn(0.60f, 0.92f),
                                reason = activeReason.ifBlank { "Ad phrase + splice dip" }
                            )
                            snapshotToEmit = buildStateLocked()
                        }
                    }
                }
            }

            if (baselineRms <= 0f) {
                baselineRms = rms
            } else {
                val isHigh = baselineRms > MIN_BASELINE_RMS && rms > baselineRms * LOUDNESS_JUMP_RATIO
                if (isHigh) {
                    if (loudnessHighStartWallMs == 0L) {
                        loudnessHighStartWallMs = wallNowMs
                    } else if (
                        wallNowMs - loudnessHighStartWallMs >= LOUDNESS_SUSTAIN_MS &&
                        wallNowMs - lastLoudnessBoostWallMs >= LOUDNESS_COOLDOWN_MS
                    ) {
                        lastLoudnessBoostWallMs = wallNowMs
                        if (!inCommercial && adScore > 0.25f) {
                            decayScoreLocked(wallNowMs)
                            adScore = (adScore + 0.15f).coerceAtMost(1.5f)
                            lastAdSignalWallMs = wallNowMs
                            if (adScore >= ENTRY_SCORE_THRESHOLD) {
                                enterCommercialLocked(
                                    source = CommercialSource.AI_CC_AUDIO,
                                    startPosMs = positionMs,
                                    wallNowMs = wallNowMs,
                                    confidence = adScore.coerceIn(0.60f, 0.90f),
                                    reason = activeReason.ifBlank { "Ad phrase + loudness jump" }
                                )
                                snapshotToEmit = buildStateLocked()
                            }
                        }
                    }
                } else {
                    loudnessHighStartWallMs = 0L
                    baselineRms = baselineRms * 0.992f + rms * 0.008f
                }
            }
        }
        snapshotToEmit?.let { _state.value = it }
    }

    fun onScte35CueOut(
        positionMs: Long,
        durationMs: Long?,
        wallNowMs: Long = System.currentTimeMillis()
    ) {
        val snapshot = synchronized(lock) {
            if (isSeekable && positionMs >= 0L && durationMs != null && durationMs >= 10_000L) {
                CommercialTimelineCache.recordSpan(
                    mediaKey,
                    CommercialSpan(
                        startMs = positionMs,
                        endMs = positionMs + durationMs,
                        source = CommercialSource.SCTE35_HLS,
                        confidence = 1.0f,
                        reason = "SCTE-35 ad cue"
                    )
                )
            }
            enterCommercialLocked(
                source = CommercialSource.SCTE35_HLS,
                startPosMs = positionMs,
                wallNowMs = wallNowMs,
                confidence = 1.0f,
                reason = "SCTE-35 ad cue"
            )
            buildStateLocked()
        }
        _state.value = snapshot
    }

    fun onScte35CueIn(positionMs: Long) {
        val snapshot = synchronized(lock) {
            if (inCommercial) {
                exitCommercialLocked(endPosMs = positionMs)
            }
            buildStateLocked()
        }
        _state.value = snapshot
    }

    fun recordManualOrSkippedSpan(
        startMs: Long,
        endMs: Long,
        reason: String = "Skipped commercial"
    ) {
        val snapshot = synchronized(lock) {
            if (isSeekable && startMs >= 0L && endMs > startMs) {
                CommercialTimelineCache.recordSpan(
                    mediaKey,
                    CommercialSpan(
                        startMs = startMs,
                        endMs = endMs,
                        source = CommercialSource.MANUAL,
                        confidence = 0.9f,
                        reason = reason
                    )
                )
            }
            resetTransientLocked()
            buildStateLocked()
        }
        _state.value = snapshot
    }

    fun onSeek(newPositionMs: Long) {
        val snapshot = synchronized(lock) {
            resetTransientLocked()
            if (isSeekable && newPositionMs >= 0L) {
                val existing = CommercialTimelineCache.spanContaining(mediaKey, newPositionMs)
                if (existing != null) {
                    inCommercial = true
                    activeSource = existing.source
                    activeReason = existing.reason.ifBlank { "Marked commercial" }
                    activeConfidence = existing.confidence
                    activeStartPosMs = existing.startMs
                    activeStartWallMs = System.currentTimeMillis()
                }
            }
            buildStateLocked()
        }
        _state.value = snapshot
    }

    fun reset() {
        val snapshot = synchronized(lock) {
            resetTransientLocked()
            buildStateLocked()
        }
        _state.value = snapshot
    }

    private fun enterCommercialLocked(
        source: CommercialSource,
        startPosMs: Long,
        wallNowMs: Long,
        confidence: Float,
        reason: String
    ) {
        inCommercial = true
        activeSource = source
        activeReason = reason
        activeConfidence = confidence
        activeStartPosMs = if (isSeekable && startPosMs >= 0L) startPosMs else -1L
        activeStartWallMs = wallNowMs
        nonAdConsecutive = 0
    }

    private fun exitCommercialLocked(endPosMs: Long) {
        if (isSeekable && activeStartPosMs >= 0L && endPosMs > activeStartPosMs) {
            CommercialTimelineCache.recordSpan(
                mediaKey,
                CommercialSpan(
                    startMs = activeStartPosMs,
                    endMs = endPosMs,
                    source = activeSource,
                    confidence = activeConfidence,
                    reason = activeReason
                )
            )
        }
        resetTransientLocked()
    }

    private fun checkSafetyTimeoutLocked(positionMs: Long, wallNowMs: Long): Boolean {
        if (inCommercial && activeStartWallMs > 0L && (wallNowMs - activeStartWallMs) >= MAX_BREAK_SAFETY_MS) {
            exitCommercialLocked(endPosMs = positionMs)
            return true
        }
        return false
    }

    private fun decayScoreLocked(wallNowMs: Long) {
        if (lastScoreUpdateWallMs > 0L && wallNowMs > lastScoreUpdateWallMs) {
            val dtMs = wallNowMs - lastScoreUpdateWallMs
            val decay = (dtMs / 15_000f) * SCORE_DECAY_PER_15S
            adScore = (adScore - decay).coerceAtLeast(0f)
        }
        lastScoreUpdateWallMs = wallNowMs
    }

    private fun resetTransientLocked() {
        inCommercial = false
        activeSource = CommercialSource.AI_CC_AUDIO
        activeReason = ""
        activeConfidence = 0f
        activeStartPosMs = -1L
        activeStartWallMs = 0L
        adScore = 0f
        lastScoreUpdateWallMs = 0L
        lastAdSignalWallMs = 0L
        nonAdConsecutive = 0
        inSilenceDip = false
        loudnessHighStartWallMs = 0L
    }

    private fun buildStateLocked(): CommercialDetectionState = CommercialDetectionState(
        inCommercial = inCommercial,
        activeSpanStartMs = activeStartPosMs,
        confidence = if (inCommercial) activeConfidence else 0f,
        reason = if (inCommercial) activeReason else "",
        source = activeSource,
        spans = CommercialTimelineCache.spansFor(mediaKey)
    )

    companion object {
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
        const val ENTRY_SCORE_THRESHOLD = 0.75f
        const val ML_COMMERCIAL_THRESHOLD = 0.78f
        const val ML_BANTER_THRESHOLD = 0.85f
        const val ML_PROGRAM_CONFIRM_THRESHOLD = 0.80f
        const val SCORE_DECAY_PER_15S = 0.18f
        const val MIN_BREAK_EXIT_MS = 12_000L
        const val MIN_NON_RETURN_EXIT_MS = 15_000L
        const val QUIET_AFTER_AD_MS = 18_000L
        const val MAX_BREAK_SAFETY_MS = 300_000L // 5 min safety cap

        const val SILENCE_RMS_THRESHOLD = 0.008f
        const val SILENCE_DIP_MIN_MS = 280L
        const val SILENCE_DIP_MAX_MS = 1_400L
        const val SILENCE_CORRELATION_WINDOW_MS = 12_000L
        const val MIN_BASELINE_RMS = 0.015f
        const val LOUDNESS_JUMP_RATIO = 1.38f
        const val LOUDNESS_SUSTAIN_MS = 2_000L
        const val LOUDNESS_COOLDOWN_MS = 20_000L

        private val STOP_WORDS = setOf(
            "with", "from", "that", "this", "what", "when", "where", "your", "have",
            "live", "news", "show", "game", "part", "hour", "special", "episode"
        )

        private val BREAK_ENTRY_PHRASES = listOf(
            "we'll be right back",
            "we will be right back",
            "right back after",
            "after this break",
            "after these messages",
            "after a quick break",
            "after a short break",
            "stay tuned",
            "don't go away",
            "back in a moment",
            "commercial break",
            "more coming up next",
            "stick around",
            "we'll be back"
        )

        private val AD_COPY_PHRASES = listOf(
            "ask your doctor",
            "talk to your doctor",
            "side effects",
            "1-800",
            "dot com",
            "terms apply",
            "limited time",
            "offer ends",
            "zero percent",
            "0% apr",
            "save up to",
            "promo code",
            "use code",
            "sponsored by",
            "brought to you by",
            "eligible patients",
            "prescription",
            "participating locations",
            "batteries not included",
            "see store for details",
            "free trial",
            "download the app",
            "switch and save",
            "bundle and save",
            "act now",
            "visit our website",
            "premieres",
            "starting at"
        )

        private val RETURN_TO_SHOW_PHRASES = listOf(
            "welcome back",
            "back live",
            "back to the action",
            "back to the game",
            "now back to",
            "let's get back",
            "thanks for staying with us",
            "before the break",
            "we're back",
            "joining us now"
        )

        fun extractKeywords(vararg rawLabels: String?): Set<String> {
            return rawLabels
                .filterNotNull()
                .flatMap { it.lowercase().split(Regex("""[^a-z0-9]+""")) }
                .filter { it.length >= 4 && it !in STOP_WORDS }
                .toSet()
        }
    }
}
