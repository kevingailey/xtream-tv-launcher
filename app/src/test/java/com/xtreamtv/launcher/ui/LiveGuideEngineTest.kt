package com.xtreamtv.launcher.ui

import com.xtreamtv.launcher.data.model.EpgProgram
import com.xtreamtv.launcher.data.model.LiveChannel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class LiveGuideEngineTest {

    private val utc = ZoneId.of("UTC")

    private fun utcMs(hour: Int, minute: Int): Long =
        ZonedDateTime.of(2026, 12, 28, hour, minute, 0, 0, utc).toInstant().toEpochMilli()

    @Test
    fun `floorToHalfHour rounds down to nearest 00 or 30 minute boundary`() {
        assertEquals(utcMs(12, 0), LiveGuideEngine.floorToHalfHour(utcMs(12, 0), utc))
        assertEquals(utcMs(12, 0), LiveGuideEngine.floorToHalfHour(utcMs(12, 29), utc))
        assertEquals(utcMs(12, 30), LiveGuideEngine.floorToHalfHour(utcMs(12, 30), utc))
        assertEquals(utcMs(12, 30), LiveGuideEngine.floorToHalfHour(utcMs(12, 59), utc))
    }

    @Test
    fun `buildTimeSlots produces four consecutive half-hour slots`() {
        val start = utcMs(12, 0)
        val slots = LiveGuideEngine.buildTimeSlots(start)
        assertEquals(
            listOf(utcMs(12, 0), utcMs(12, 30), utcMs(13, 0), utcMs(13, 30)),
            slots
        )
    }

    @Test
    fun `nowIndicatorFraction computes midpoint and null outside window`() {
        val start = utcMs(12, 0)
        val end = utcMs(14, 0)
        assertEquals(0.5f, LiveGuideEngine.nowIndicatorFraction(utcMs(13, 0), start, end)!!, 0.0001f)
        assertEquals(0f, LiveGuideEngine.nowIndicatorFraction(start, start, end)!!, 0.0001f)
        assertEquals(1f, LiveGuideEngine.nowIndicatorFraction(end, start, end)!!, 0.0001f)
        assertNull(LiveGuideEngine.nowIndicatorFraction(utcMs(11, 59), start, end))
        assertNull(LiveGuideEngine.nowIndicatorFraction(utcMs(14, 1), start, end))
    }

    @Test
    fun `buildRowCells clips boundaries classifies statuses fills gaps and normalizes weights`() {
        val windowStart = utcMs(12, 0)
        val windowEnd = utcMs(14, 0)
        val now = utcMs(12, 45)

        val channel = LiveChannel(
            streamId = "10",
            number = "10",
            name = "Test HD",
            hasCatchUp = false,
            guidePrograms = listOf(
                // Starts before window, ended before now, hasArchive = true -> PAST_CATCHUP + clipped start
                EpgProgram("p1", "Morning Show", "", utcMs(11, 30), utcMs(12, 30), hasArchive = true),
                // Live now -> LIVE
                EpgProgram("p2", "Live Game", "", utcMs(12, 30), utcMs(13, 15), hasArchive = false),
                // Gap from 13:15 to 13:30 (15 min) -> PLACEHOLDER
                // Upcoming extending past window -> UPCOMING + clipped end
                EpgProgram("p3", "Postgame", "", utcMs(13, 30), utcMs(14, 30), hasArchive = false)
            )
        )

        val cells = LiveGuideEngine.buildRowCells(channel, windowStart, windowEnd, now)
        assertEquals(4, cells.size)

        assertEquals(GuideCellStatus.PAST_CATCHUP, cells[0].status)
        assertTrue(cells[0].isClippedStart)
        assertFalse(cells[0].isClippedEnd)
        assertEquals(windowStart, cells[0].visibleStartMs)

        assertEquals(GuideCellStatus.LIVE, cells[1].status)
        assertEquals("Live Game", cells[1].title)

        assertEquals(GuideCellStatus.PLACEHOLDER, cells[2].status)
        assertEquals("No guide info", cells[2].title)

        assertEquals(GuideCellStatus.UPCOMING, cells[3].status)
        assertFalse(cells[3].isClippedStart)
        assertTrue(cells[3].isClippedEnd)
        assertEquals(windowEnd, cells[3].visibleEndMs)

        val sum = cells.sumOf { it.weightFraction.toDouble() }
        assertEquals(1.0, sum, 0.001)
    }

    @Test
    fun `buildRowCells classifies past program without catch-up as PAST_UNAVAILABLE`() {
        val windowStart = utcMs(12, 0)
        val windowEnd = utcMs(14, 0)
        val now = utcMs(13, 0)

        val channel = LiveChannel(
            streamId = "11",
            number = "11",
            name = "No Archive TV",
            hasCatchUp = false,
            guidePrograms = listOf(
                EpgProgram("p1", "Old News", "", utcMs(12, 0), utcMs(12, 45), hasArchive = false)
            )
        )

        val cells = LiveGuideEngine.buildRowCells(channel, windowStart, windowEnd, now)
        assertEquals(2, cells.size)
        assertEquals(GuideCellStatus.PAST_UNAVAILABLE, cells[0].status)
        assertEquals(GuideCellStatus.PLACEHOLDER, cells[1].status)
        assertTrue(cells[1].title.contains("Live Broadcast"))
    }

    @Test
    fun `buildRowCells returns full placeholder row when no programs overlap`() {
        val channel = LiveChannel(streamId = "12", number = "12", name = "Empty CH")
        val cells = LiveGuideEngine.buildRowCells(channel, utcMs(12, 0), utcMs(14, 0), utcMs(12, 30))
        assertEquals(1, cells.size)
        assertEquals(GuideCellStatus.PLACEHOLDER, cells[0].status)
        assertEquals(1f, cells[0].weightFraction, 0.0001f)
        assertEquals("Live Broadcast · Empty CH", cells[0].title)
    }
}
