package com.xtreamtv.launcher.ui

import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.MediaCategory
import com.xtreamtv.launcher.data.model.MediaCategoryKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeRowManagerTest {

    @Test
    fun `applies custom row order hidden flags and moves rows safely`() {
        val cats = listOf(
            MediaCategory("sports", "Sports", MediaCategoryKind.LIVE),
            MediaCategory("news", "News", MediaCategoryKind.LIVE)
        )
        val grouped = mapOf(
            "sports" to listOf(LiveChannel("1", "1", "ESPN")),
            "news" to listOf(LiveChannel("2", "2", "CNN"))
        )

        val ordered = HomeRowManager.buildOrderedRows(
            liveCategories = cats,
            channelsByCategoryId = grouped,
            favoritesCount = 1,
            continueWatchingCount = 1,
            moviesCount = 2,
            seriesCount = 2,
            appsCount = 3,
            savedOrder = listOf(HomeRowManager.liveCategoryRowId("news"), HomeRowManager.ROW_FAVORITES),
            hiddenRowIds = setOf(HomeRowManager.ROW_NEW_SERIES)
        )

        assertEquals(HomeRowManager.liveCategoryRowId("news"), ordered.first().id)
        assertTrue(ordered.first { it.id == HomeRowManager.ROW_NEW_SERIES }.isHidden)

        val moved = HomeRowManager.moveRow(ordered, HomeRowManager.ROW_FAVORITES, delta = -1)
        assertEquals(HomeRowManager.ROW_FAVORITES, moved.first())
    }
}
