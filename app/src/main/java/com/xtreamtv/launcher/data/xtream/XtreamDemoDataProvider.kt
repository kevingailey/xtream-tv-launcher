package com.xtreamtv.launcher.data.xtream

import com.xtreamtv.launcher.data.model.EpgProgram
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.MediaCategory
import com.xtreamtv.launcher.data.model.MediaCategoryKind
import com.xtreamtv.launcher.data.model.SeriesDetails
import com.xtreamtv.launcher.data.model.SeriesEpisode
import com.xtreamtv.launcher.data.model.VodMovie
import com.xtreamtv.launcher.data.model.VodSeries
import com.xtreamtv.launcher.data.model.XtreamAccountInfo
import com.xtreamtv.launcher.data.model.XtreamCatalogPayload

object XtreamDemoDataProvider {

    fun buildDemoCatalog(nowMs: Long = System.currentTimeMillis()): XtreamCatalogPayload {
        val liveCategories = listOf(
            MediaCategory("sports", "Sports", MediaCategoryKind.LIVE),
            MediaCategory("news", "News", MediaCategoryKind.LIVE),
            MediaCategory("entertainment", "Entertainment", MediaCategoryKind.LIVE)
        )

        val liveChannels = listOf(
            demoChannel(
                id = "101",
                num = "101",
                name = "ESPN HD",
                categoryId = "sports",
                nowTitle = "Sunday Championship Live",
                nowDesc = "Full studio pre-game breakdown followed by live fourth-quarter coverage and post-game reactions.",
                startedMinAgo = 48,
                durationMin = 150,
                nextTitle = "SportsCenter Tonight",
                nowMs = nowMs
            ),
            demoChannel(
                id = "102",
                num = "102",
                name = "TNT HD",
                categoryId = "sports",
                nowTitle = "Courtside Doubleheader",
                nowDesc = "Two back-to-back playoff matchups with halftime analysis from the studio desk.",
                startedMinAgo = 32,
                durationMin = 120,
                nextTitle = "Inside the Arena",
                nowMs = nowMs
            ),
            demoChannel(
                id = "201",
                num = "201",
                name = "NBC News Now",
                categoryId = "news",
                nowTitle = "World Report Live",
                nowDesc = "Breaking headlines, weather updates, and live field dispatches across the country.",
                startedMinAgo = 18,
                durationMin = 60,
                nextTitle = "Evening Business Desk",
                nowMs = nowMs
            ),
            demoChannel(
                id = "202",
                num = "202",
                name = "CNN HD",
                categoryId = "news",
                nowTitle = "The Briefing Hour",
                nowDesc = "In-depth political and global analysis with correspondents reporting live.",
                startedMinAgo = 25,
                durationMin = 60,
                nextTitle = "Prime Focus",
                nowMs = nowMs
            ),
            demoChannel(
                id = "301",
                num = "301",
                name = "FX HD",
                categoryId = "entertainment",
                nowTitle = "Late Night Cinema Feature",
                nowDesc = "Critically acclaimed thriller starring an ensemble cast on a high-stakes mission.",
                startedMinAgo = 55,
                durationMin = 120,
                nextTitle = "The Aftershow",
                nowMs = nowMs
            ),
            demoChannel(
                id = "302",
                num = "302",
                name = "TBS HD",
                categoryId = "entertainment",
                nowTitle = "Prime Comedy Block",
                nowDesc = "Back-to-back classic episodes from fan-favorite ensemble comedy hits.",
                startedMinAgo = 14,
                durationMin = 30,
                nextTitle = "Prime Comedy Block (Next)",
                nowMs = nowMs
            )
        )

        val vodCategories = listOf(
            MediaCategory("action", "Action & Sci-Fi", MediaCategoryKind.VOD),
            MediaCategory("drama", "Drama", MediaCategoryKind.VOD)
        )

        val vodMovies = listOf(
            VodMovie(
                streamId = "m1",
                name = "Signal Beyond",
                categoryId = "action",
                rating = "8.4",
                addedEpochSec = nowMs / 1000L - 3600,
                plot = "A deep-space relay engineer intercepts a transmission from twenty years in the future.",
                genre = "Sci-Fi, Thriller",
                director = "Elena Ward",
                duration = "2h 08m",
                releaseDate = "2026"
            ),
            VodMovie(
                streamId = "m2",
                name = "Pacific Line",
                categoryId = "action",
                rating = "7.9",
                addedEpochSec = nowMs / 1000L - 7200,
                plot = "Coastal rescue crews race against a historic storm to save a drifting freighter.",
                genre = "Action, Drama",
                director = "Marcus Reed",
                duration = "1h 54m",
                releaseDate = "2026"
            ),
            VodMovie(
                streamId = "m3",
                name = "Harbor Lights",
                categoryId = "drama",
                rating = "8.1",
                addedEpochSec = nowMs / 1000L - 10800,
                plot = "Three estranged siblings reunite to restore their family's historic lighthouse.",
                genre = "Drama",
                director = "Claire Lin",
                duration = "1h 46m",
                releaseDate = "2025"
            ),
            VodMovie(
                streamId = "m4",
                name = "Night Express",
                categoryId = "action",
                rating = "7.6",
                addedEpochSec = nowMs / 1000L - 14400,
                plot = "An overnight courier uncovers a city-wide conspiracy aboard the final train south.",
                genre = "Thriller, Mystery",
                director = "Devon Patel",
                duration = "1h 58m",
                releaseDate = "2025"
            )
        )

        val seriesCategories = listOf(
            MediaCategory("originals", "Featured Series", MediaCategoryKind.SERIES),
            MediaCategory("comedy", "Comedy", MediaCategoryKind.SERIES)
        )

        val vodSeries = listOf(
            VodSeries(
                seriesId = "s1",
                name = "Northern Watch",
                categoryId = "originals",
                rating = "8.7",
                lastModifiedEpochSec = nowMs / 1000L - 1800,
                plot = "Inspectors stationed above the Arctic Circle solve baffling maritime disappearances.",
                genre = "Mystery, Drama",
                releaseDate = "2025"
            ),
            VodSeries(
                seriesId = "s2",
                name = "Studio Four",
                categoryId = "comedy",
                rating = "8.2",
                lastModifiedEpochSec = nowMs / 1000L - 5400,
                plot = "Behind-the-scenes chaos at an ambitious local morning TV station.",
                genre = "Comedy",
                releaseDate = "2026"
            ),
            VodSeries(
                seriesId = "s3",
                name = "Gridline",
                categoryId = "originals",
                rating = "8.5",
                lastModifiedEpochSec = nowMs / 1000L - 9000,
                plot = "A rookie race strategist reshapes an underdog endurance racing team.",
                genre = "Sports, Drama",
                releaseDate = "2026"
            )
        )

        return XtreamCatalogPayload(
            accountInfo = XtreamAccountInfo(
                username = "demo",
                status = "Demo Mode",
                maxConnections = 2,
                serverTimezone = "UTC"
            ),
            liveCategories = liveCategories,
            liveChannels = liveChannels,
            vodCategories = vodCategories,
            vodMovies = vodMovies,
            seriesCategories = seriesCategories,
            vodSeries = vodSeries
        )
    }

    fun buildDemoSeriesDetails(series: VodSeries): SeriesDetails {
        val season1 = listOf(
            SeriesEpisode("${series.seriesId}_s1e1", 1, 1, "Pilot", "An unexpected call sets the season in motion.", durationSec = 2820),
            SeriesEpisode("${series.seriesId}_s1e2", 1, 2, "Second Signal", "New clues point back to an abandoned station.", durationSec = 2760),
            SeriesEpisode("${series.seriesId}_s1e3", 1, 3, "Crosswind", "Tensions flare as a winter squall closes in.", durationSec = 2940)
        )
        val season2 = listOf(
            SeriesEpisode("${series.seriesId}_s2e1", 2, 1, "Back on Air", "A fresh roster returns with bigger stakes.", durationSec = 2880),
            SeriesEpisode("${series.seriesId}_s2e2", 2, 2, "Cold Start", "An unverified source disrupts the plan.", durationSec = 2700)
        )
        return SeriesDetails(
            series = series,
            seasons = sortedMapOf(1 to season1, 2 to season2)
        )
    }

    private fun demoChannel(
        id: String,
        num: String,
        name: String,
        categoryId: String,
        nowTitle: String,
        nowDesc: String,
        startedMinAgo: Long,
        durationMin: Long,
        nextTitle: String,
        nowMs: Long
    ): LiveChannel {
        val startMs = nowMs - startedMinAgo * 60_000L
        val endMs = startMs + durationMin * 60_000L
        val current = EpgProgram(
            id = "${id}_now",
            title = nowTitle,
            description = nowDesc,
            startTimeMs = startMs,
            endTimeMs = endMs,
            hasArchive = true
        )
        val next = EpgProgram(
            id = "${id}_next",
            title = nextTitle,
            description = "Coming up next on $name.",
            startTimeMs = endMs,
            endTimeMs = endMs + 60 * 60_000L,
            hasArchive = false
        )
        val upcoming2 = EpgProgram(
            id = "${id}_up2",
            title = "Prime Showcase: $name",
            description = "Featured evening programming live on $name.",
            startTimeMs = next.endTimeMs,
            endTimeMs = next.endTimeMs + 90 * 60_000L,
            hasArchive = false
        )
        val upcoming3 = EpgProgram(
            id = "${id}_up3",
            title = "Late Edition",
            description = "Overnight coverage and encore highlights on $name.",
            startTimeMs = upcoming2.endTimeMs,
            endTimeMs = upcoming2.endTimeMs + 60 * 60_000L,
            hasArchive = false
        )
        val past1 = EpgProgram(
            id = "${id}_past1",
            title = "Earlier Broadcast",
            description = "Full replay available via Catch-Up.",
            startTimeMs = startMs - 60 * 60_000L,
            endTimeMs = startMs,
            hasArchive = true
        )
        val past2 = EpgProgram(
            id = "${id}_past2",
            title = "Morning Replay",
            description = "Archived earlier today on $name.",
            startTimeMs = startMs - 120 * 60_000L,
            endTimeMs = startMs - 60 * 60_000L,
            hasArchive = true
        )
        return LiveChannel(
            streamId = id,
            number = num,
            name = name,
            categoryId = categoryId,
            hasCatchUp = true,
            catchUpDays = 3,
            currentProgram = current,
            nextProgram = next,
            catchUpPrograms = listOf(current, past1, past2),
            guidePrograms = listOf(past2, past1, current, next, upcoming2, upcoming3)
        )
    }
}
