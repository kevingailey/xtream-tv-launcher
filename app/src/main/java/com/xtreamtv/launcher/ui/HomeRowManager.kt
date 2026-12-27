package com.xtreamtv.launcher.ui

import com.xtreamtv.launcher.data.model.HomeRowConfig
import com.xtreamtv.launcher.data.model.HomeRowKind
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.MediaCategory

object HomeRowManager {
    const val ROW_CONTINUE_WATCHING = "continue_watching"
    const val ROW_FAVORITES = "favorites"
    const val ROW_NEW_MOVIES = "new_movies"
    const val ROW_NEW_SERIES = "new_series"
    const val ROW_APPS = "apps"

    fun liveCategoryRowId(categoryId: String): String = "live_cat_$categoryId"

    fun buildOrderedRows(
        liveCategories: List<MediaCategory>,
        channelsByCategoryId: Map<String, List<LiveChannel>>,
        favoritesCount: Int,
        continueWatchingCount: Int,
        moviesCount: Int,
        seriesCount: Int,
        appsCount: Int,
        savedOrder: List<String>,
        hiddenRowIds: Set<String>
    ): List<HomeRowConfig> {
        val defaults = mutableListOf<HomeRowConfig>()

        defaults.add(
            HomeRowConfig(
                id = ROW_CONTINUE_WATCHING,
                title = "Continue Watching",
                kind = HomeRowKind.CONTINUE_WATCHING,
                itemCount = continueWatchingCount
            )
        )
        defaults.add(
            HomeRowConfig(
                id = ROW_FAVORITES,
                title = "Favorites",
                kind = HomeRowKind.FAVORITES,
                itemCount = favoritesCount
            )
        )

        // Show up to 10 populated live categories on the Home screen so scrolling stays snappy.
        liveCategories
            .filter { !channelsByCategoryId[it.id].isNullOrEmpty() }
            .take(10)
            .forEach { cat ->
                defaults.add(
                    HomeRowConfig(
                        id = liveCategoryRowId(cat.id),
                        title = cat.name,
                        kind = HomeRowKind.LIVE_CATEGORY,
                        categoryId = cat.id,
                        itemCount = channelsByCategoryId[cat.id]?.size ?: 0
                    )
                )
            }

        defaults.add(
            HomeRowConfig(
                id = ROW_NEW_MOVIES,
                title = "Newly Added Movies",
                kind = HomeRowKind.NEWLY_ADDED_MOVIES,
                itemCount = moviesCount
            )
        )
        defaults.add(
            HomeRowConfig(
                id = ROW_NEW_SERIES,
                title = "Newly Added Series",
                kind = HomeRowKind.NEWLY_ADDED_SERIES,
                itemCount = seriesCount
            )
        )
        defaults.add(
            HomeRowConfig(
                id = ROW_APPS,
                title = "Apps",
                kind = HomeRowKind.APPS,
                itemCount = appsCount
            )
        )

        val byId = defaults.associateBy { it.id }
        val ordered = mutableListOf<HomeRowConfig>()
        val seen = mutableSetOf<String>()

        for (id in savedOrder) {
            val row = byId[id] ?: continue
            if (seen.add(id)) {
                ordered.add(row.copy(isHidden = id in hiddenRowIds))
            }
        }
        for (row in defaults) {
            if (seen.add(row.id)) {
                ordered.add(row.copy(isHidden = row.id in hiddenRowIds))
            }
        }
        return ordered
    }

    fun moveRow(rows: List<HomeRowConfig>, rowId: String, delta: Int): List<String> {
        val ids = rows.map { it.id }.toMutableList()
        val index = ids.indexOf(rowId)
        if (index == -1) return ids
        val target = (index + delta).coerceIn(0, ids.lastIndex)
        if (target == index) return ids
        val item = ids.removeAt(index)
        ids.add(target, item)
        return ids
    }
}
