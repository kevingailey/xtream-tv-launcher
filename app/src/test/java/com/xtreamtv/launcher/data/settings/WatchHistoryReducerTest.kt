package com.xtreamtv.launcher.data.settings

import com.xtreamtv.launcher.data.model.WatchHistoryItem
import com.xtreamtv.launcher.data.model.WatchHistoryKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchHistoryReducerTest {

    @Test
    fun `upserts progress marks watched above threshold and filters continue watching`() {
        val base = WatchHistoryItem(
            key = "movie_1",
            kind = WatchHistoryKind.MOVIE,
            mediaId = "1",
            title = "Signal Beyond",
            streamUrl = "http://srv/movie/u/p/1.mp4",
            positionMs = 120_000L,
            durationMs = 600_000L,
            updatedAtMs = 100L
        )
        val updated = WatchHistoryReducer.upsert(emptyList(), base)
        assertEquals(1, WatchHistoryReducer.activeContinueWatching(updated).size)

        val finished = base.copy(positionMs = 580_000L, updatedAtMs = 200L)
        val afterFinish = WatchHistoryReducer.upsert(updated, finished)
        assertTrue(afterFinish.first().watched)
        assertTrue(WatchHistoryReducer.activeContinueWatching(afterFinish).isEmpty())
    }
}
