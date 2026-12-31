package com.xtreamtv.launcher.ui

import androidx.compose.runtime.Immutable
import com.xtreamtv.launcher.data.model.ChannelEpgData
import com.xtreamtv.launcher.data.model.EpgProgram
import com.xtreamtv.launcher.data.model.LiveChannel
import java.time.Instant
import java.time.ZoneId

enum class GuideCellStatus {
    PAST_CATCHUP,
    PAST_UNAVAILABLE,
    LIVE,
    UPCOMING,
    PLACEHOLDER
}

@Immutable
data class GuideProgramCell(
    val key: String,
    val program: EpgProgram?,
    val title: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val visibleStartMs: Long,
    val visibleEndMs: Long,
    val weightFraction: Float,
    val status: GuideCellStatus,
    val isClippedStart: Boolean,
    val isClippedEnd: Boolean
)

object LiveGuideEngine {

    const val SLOT_DURATION_MS: Long = 30 * 60_000L
    const val DEFAULT_SLOT_COUNT: Int = 4
    const val WINDOW_STEP_MS: Long = 60 * 60_000L
    private const val MIN_GAP_MS: Long = 5 * 60_000L
    private const val MIN_MULTI_CELL_WEIGHT: Float = 0.10f

    fun floorToHalfHour(
        epochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val zdt = Instant.ofEpochMilli(epochMs).atZone(zoneId)
        val flooredMinute = if (zdt.minute >= 30) 30 else 0
        return zdt
            .withMinute(flooredMinute)
            .withSecond(0)
            .withNano(0)
            .toInstant()
            .toEpochMilli()
    }

    fun buildTimeSlots(
        windowStartMs: Long,
        slotCount: Int = DEFAULT_SLOT_COUNT,
        slotDurationMs: Long = SLOT_DURATION_MS
    ): List<Long> = List(slotCount.coerceAtLeast(1)) { index ->
        windowStartMs + index * slotDurationMs
    }

    fun nowIndicatorFraction(
        nowMs: Long,
        windowStartMs: Long,
        windowEndMs: Long
    ): Float? {
        if (windowEndMs <= windowStartMs) return null
        if (nowMs < windowStartMs || nowMs > windowEndMs) return null
        return ((nowMs - windowStartMs).toFloat() / (windowEndMs - windowStartMs).toFloat())
            .coerceIn(0f, 1f)
    }

    fun collectChannelPrograms(
        channel: LiveChannel,
        epg: ChannelEpgData? = null
    ): List<EpgProgram> {
        val byId = LinkedHashMap<String, EpgProgram>()
        val byStart = HashSet<Long>()

        fun addIfUnique(program: EpgProgram?) {
            if (program == null) return
            if (program.endTimeMs <= program.startTimeMs) return
            if (byId.containsKey(program.id)) return
            if (!byStart.add(program.startTimeMs)) return
            byId[program.id] = program
        }

        epg?.allPrograms?.forEach(::addIfUnique)
        epg?.catchUpPrograms?.forEach(::addIfUnique)
        addIfUnique(epg?.currentProgram)
        addIfUnique(epg?.nextProgram)
        channel.guidePrograms.forEach(::addIfUnique)
        channel.catchUpPrograms.forEach(::addIfUnique)
        addIfUnique(channel.currentProgram)
        addIfUnique(channel.nextProgram)

        return byId.values.sortedBy { it.startTimeMs }
    }

    fun buildRowCells(
        channel: LiveChannel,
        windowStartMs: Long,
        windowEndMs: Long,
        nowMs: Long,
        epg: ChannelEpgData? = null
    ): List<GuideProgramCell> {
        val windowDuration = (windowEndMs - windowStartMs).coerceAtLeast(1L)
        val overlapping = collectChannelPrograms(channel, epg)
            .filter { it.endTimeMs > windowStartMs && it.startTimeMs < windowEndMs }
            .sortedBy { it.startTimeMs }

        if (overlapping.isEmpty()) {
            val overlapsNow = nowMs in windowStartMs until windowEndMs
            val title = if (overlapsNow) "Live Broadcast · ${channel.name}" else "No guide info"
            return listOf(
                GuideProgramCell(
                    key = "${channel.streamId}_empty_${windowStartMs}",
                    program = null,
                    title = title,
                    startTimeMs = windowStartMs,
                    endTimeMs = windowEndMs,
                    visibleStartMs = windowStartMs,
                    visibleEndMs = windowEndMs,
                    weightFraction = 1f,
                    status = GuideCellStatus.PLACEHOLDER,
                    isClippedStart = false,
                    isClippedEnd = false
                )
            )
        }

        data class RawCell(
            val key: String,
            val program: EpgProgram?,
            val title: String,
            val startTimeMs: Long,
            val endTimeMs: Long,
            val visibleStartMs: Long,
            val visibleEndMs: Long,
            val status: GuideCellStatus,
            val isClippedStart: Boolean,
            val isClippedEnd: Boolean
        )

        val rawCells = mutableListOf<RawCell>()
        var cursorMs = windowStartMs

        overlapping.forEach { program ->
            val clippedStart = maxOf(program.startTimeMs, windowStartMs)
            val clippedEnd = minOf(program.endTimeMs, windowEndMs)
            if (clippedEnd <= cursorMs) return@forEach

            val gapStart = maxOf(cursorMs, windowStartMs)
            if (clippedStart - gapStart >= MIN_GAP_MS) {
                val gapOverlapsNow = nowMs in gapStart until clippedStart
                rawCells.add(
                    RawCell(
                        key = "${channel.streamId}_gap_${gapStart}_$clippedStart",
                        program = null,
                        title = if (gapOverlapsNow) "Live Broadcast · ${channel.name}" else "No guide info",
                        startTimeMs = gapStart,
                        endTimeMs = clippedStart,
                        visibleStartMs = gapStart,
                        visibleEndMs = clippedStart,
                        status = GuideCellStatus.PLACEHOLDER,
                        isClippedStart = false,
                        isClippedEnd = false
                    )
                )
            }

            val effectiveStart = maxOf(clippedStart, cursorMs)
            val status = when {
                program.isLiveAt(nowMs) -> GuideCellStatus.LIVE
                program.endTimeMs <= nowMs && (program.hasArchive || channel.hasCatchUp) -> GuideCellStatus.PAST_CATCHUP
                program.endTimeMs <= nowMs -> GuideCellStatus.PAST_UNAVAILABLE
                else -> GuideCellStatus.UPCOMING
            }
            rawCells.add(
                RawCell(
                    key = "${channel.streamId}_${program.id}_$effectiveStart",
                    program = program,
                    title = program.title,
                    startTimeMs = program.startTimeMs,
                    endTimeMs = program.endTimeMs,
                    visibleStartMs = effectiveStart,
                    visibleEndMs = clippedEnd,
                    status = status,
                    isClippedStart = program.startTimeMs < windowStartMs,
                    isClippedEnd = program.endTimeMs > windowEndMs
                )
            )
            cursorMs = maxOf(cursorMs, clippedEnd)
        }

        if (windowEndMs - cursorMs >= MIN_GAP_MS) {
            val gapOverlapsNow = nowMs in cursorMs until windowEndMs
            rawCells.add(
                RawCell(
                    key = "${channel.streamId}_tail_${cursorMs}_$windowEndMs",
                    program = null,
                    title = if (gapOverlapsNow) "Live Broadcast · ${channel.name}" else "No guide info",
                    startTimeMs = cursorMs,
                    endTimeMs = windowEndMs,
                    visibleStartMs = cursorMs,
                    visibleEndMs = windowEndMs,
                    status = GuideCellStatus.PLACEHOLDER,
                    isClippedStart = false,
                    isClippedEnd = false
                )
            )
        }

        if (rawCells.isEmpty()) {
            val overlapsNow = nowMs in windowStartMs until windowEndMs
            return listOf(
                GuideProgramCell(
                    key = "${channel.streamId}_fallback_$windowStartMs",
                    program = null,
                    title = if (overlapsNow) "Live Broadcast · ${channel.name}" else "No guide info",
                    startTimeMs = windowStartMs,
                    endTimeMs = windowEndMs,
                    visibleStartMs = windowStartMs,
                    visibleEndMs = windowEndMs,
                    weightFraction = 1f,
                    status = GuideCellStatus.PLACEHOLDER,
                    isClippedStart = false,
                    isClippedEnd = false
                )
            )
        }

        val rawWeights = rawCells.map { cell ->
            val duration = (cell.visibleEndMs - cell.visibleStartMs).coerceAtLeast(1L)
            duration.toFloat() / windowDuration.toFloat()
        }
        val adjustedWeights = if (rawCells.size > 1) {
            rawWeights.map { maxOf(it, MIN_MULTI_CELL_WEIGHT) }
        } else {
            rawWeights
        }
        val weightSum = adjustedWeights.sum().coerceAtLeast(0.0001f)

        return rawCells.mapIndexed { idx, cell ->
            GuideProgramCell(
                key = cell.key,
                program = cell.program,
                title = cell.title,
                startTimeMs = cell.startTimeMs,
                endTimeMs = cell.endTimeMs,
                visibleStartMs = cell.visibleStartMs,
                visibleEndMs = cell.visibleEndMs,
                weightFraction = adjustedWeights[idx] / weightSum,
                status = cell.status,
                isClippedStart = cell.isClippedStart,
                isClippedEnd = cell.isClippedEnd
            )
        }
    }
}
