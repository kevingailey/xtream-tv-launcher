package com.xtreamtv.launcher.data.harness

import androidx.compose.runtime.Immutable
import com.xtreamtv.launcher.data.model.LiveChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

@Immutable
@Serializable
data class SportsStatLeader(
    val teamAbbrev: String,
    val category: String,
    val playerName: String,
    val displayValue: String
)

@Immutable
@Serializable
data class TeamStatComparison(
    val label: String,
    val awayValue: String,
    val homeValue: String
)

@Immutable
@Serializable
data class PlayerStatLine(
    val teamAbbrev: String,
    val playerName: String,
    val summaryLine: String
)

@Immutable
@Serializable
data class PlayByPlayItem(
    val clock: String,
    val period: String,
    val text: String
)

@Immutable
@Serializable
data class GameStatsSummary(
    val eventId: String,
    val league: String,
    val statusDetail: String = "",
    val state: String = "",
    val awayTeam: String = "",
    val awayAbbrev: String = "",
    val awayScore: String = "",
    val homeTeam: String = "",
    val homeAbbrev: String = "",
    val homeScore: String = "",
    val awayLinescores: List<String> = emptyList(),
    val homeLinescores: List<String> = emptyList(),
    val situationText: String = "",
    val awayWinPct: Int? = null,
    val homeWinPct: Int? = null,
    val teamStats: List<TeamStatComparison> = emptyList(),
    val leaders: List<SportsStatLeader> = emptyList(),
    val topPlayers: List<PlayerStatLine> = emptyList(),
    val recentPlays: List<PlayByPlayItem> = emptyList(),
    val fetchedAtMs: Long = 0L
)

@Immutable
@Serializable
data class LiveSportsGame(
    val league: String,
    val id: String,
    val shortName: String,
    val name: String,
    val state: String,
    val statusDetail: String,
    val homeTeam: String,
    val homeScore: String,
    val awayTeam: String,
    val awayScore: String,
    val broadcasts: List<String>,
    val startTimeIso: String = "",
    val homeAbbrev: String = "",
    val awayAbbrev: String = "",
    val homeLinescores: List<String> = emptyList(),
    val awayLinescores: List<String> = emptyList(),
    val leaders: List<SportsStatLeader> = emptyList(),
    val situationText: String = ""
)

data class SportsMatchSuggestion(
    val game: LiveSportsGame,
    val matchedChannels: List<Pair<String, String>>,
    val suggestedApps: List<String>
)

class LiveSportsClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build(),
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val cache = ConcurrentHashMap<String, Pair<Long, List<LiveSportsGame>>>()
    private val summaryCache = ConcurrentHashMap<String, GameStatsSummary>()

    suspend fun fetchGames(
        league: String = "all",
        teamQuery: String = "",
        liveOnly: Boolean = false
    ): List<LiveSportsGame> = withContext(Dispatchers.IO) {
        val cleanLeague = league.trim().lowercase().ifBlank { "all" }
        val leagues = if (cleanLeague == "all") {
            DEFAULT_LEAGUES
        } else {
            val mapped = if (LEAGUE_PATHS.containsKey(cleanLeague)) cleanLeague else "all"
            if (mapped == "all") DEFAULT_LEAGUES else listOf(mapped)
        }

        val allGames = leagues.map { lg ->
            async { fetchLeagueCached(lg) }
        }.awaitAll().flatten()

        val q = teamQuery.trim().lowercase()
        allGames.filter { game ->
            val matchesLive = !liveOnly || game.state == "in"
            val matchesTeam = q.isBlank() ||
                game.name.lowercase().contains(q) ||
                game.shortName.lowercase().contains(q) ||
                game.homeTeam.lowercase().contains(q) ||
                game.awayTeam.lowercase().contains(q) ||
                game.homeAbbrev.equals(q, ignoreCase = true) ||
                game.awayAbbrev.equals(q, ignoreCase = true) ||
                game.league.equals(q, ignoreCase = true)
            matchesLive && matchesTeam
        }.sortedWith(
            compareBy<LiveSportsGame> { stateRank(it.state) }
                .thenBy { it.startTimeIso }
        )
    }

    suspend fun fetchGameSummary(
        league: String,
        eventId: String,
        fallbackGame: LiveSportsGame? = null,
        force: Boolean = false
    ): GameStatsSummary? = withContext(Dispatchers.IO) {
        val cleanId = eventId.trim()
        val cleanLeague = league.trim().lowercase()
        val path = LEAGUE_PATHS[cleanLeague] ?: return@withContext null
        if (cleanId.isBlank()) return@withContext null

        val now = nowMsProvider()
        val cacheKey = "$cleanLeague:$cleanId"
        if (!force) {
            val hit = summaryCache[cacheKey]
            if (hit != null && (now - hit.fetchedAtMs) < SUMMARY_CACHE_TTL_MS) {
                return@withContext hit
            }
        }

        val url = "${baseUrl.trimEnd('/')}/$path/summary?event=$cleanId"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "XtreamTVLauncher/1.0")
            .get()
            .build()

        val fetched = runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@use null
                parseGameSummaryJson(
                    league = cleanLeague,
                    eventId = cleanId,
                    body = body,
                    fallbackGame = fallbackGame,
                    fetchedAtMs = now
                )
            }
        }.getOrNull()

        if (fetched != null) {
            if (summaryCache.size >= MAX_SUMMARY_CACHE_ENTRIES) {
                val oldestKey = summaryCache.entries.minByOrNull { it.value.fetchedAtMs }?.key
                if (oldestKey != null) summaryCache.remove(oldestKey)
            }
            summaryCache[cacheKey] = fetched
        }
        fetched
    }

    private fun fetchLeagueCached(league: String): List<LiveSportsGame> {
        val path = LEAGUE_PATHS[league] ?: return emptyList()
        val now = nowMsProvider()
        val hit = cache[league]
        if (hit != null && (now - hit.first) < CACHE_TTL_MS) {
            return hit.second
        }
        val url = "${baseUrl.trimEnd('/')}/$path/scoreboard"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "XtreamTVLauncher/1.0")
            .get()
            .build()
        val fetched = runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string().orEmpty()
                parseScoreboardJson(league, body)
            }
        }.getOrDefault(emptyList())
        if (fetched.isNotEmpty()) {
            cache[league] = now to fetched
        }
        return fetched
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://site.api.espn.com/apis/site/v2/sports"
        private const val CACHE_TTL_MS = 20_000L
        const val SUMMARY_CACHE_TTL_MS = 25_000L
        private const val MAX_SUMMARY_CACHE_ENTRIES = 16
        private val json = Json { ignoreUnknownKeys = true }

        val DEFAULT_LEAGUES: List<String> = listOf("nfl", "nba", "mlb", "nhl", "ncaaf")

        val LEAGUE_PATHS: Map<String, String> = mapOf(
            "nfl" to "football/nfl",
            "nba" to "basketball/nba",
            "mlb" to "baseball/mlb",
            "nhl" to "hockey/nhl",
            "ncaaf" to "football/college-football",
            "ncaab" to "basketball/mens-college-basketball",
            "mls" to "soccer/usa.1",
            "epl" to "soccer/eng.1"
        )

        private val knownChannelKeywords = listOf(
            "ESPN2", "ESPNU", "ESPN", "FS1", "FS2", "TBS", "TNT", "ABC", "FOX", "CBS", "NBC",
            "USA", "NFL Network", "NFL", "MLB Network", "NBA TV", "NHL Network", "SEC Network",
            "BTN", "Big Ten", "Peacock", "CBSSN", "TruTV", "NBATV", "MLBN"
        )

        private val preferredTeamStatsByLeague: Map<String, List<Pair<String, String>>> = mapOf(
            "NBA" to listOf(
                "fieldGoalsMade-fieldGoalsAttempted" to "FG",
                "fieldGoalPct" to "FG%",
                "threePointFieldGoalsMade-threePointFieldGoalsAttempted" to "3PT",
                "threePointFieldGoalPct" to "3P%",
                "totalRebounds" to "REB",
                "assists" to "AST",
                "turnovers" to "TO"
            ),
            "NCAAB" to listOf(
                "fieldGoalsMade-fieldGoalsAttempted" to "FG",
                "fieldGoalPct" to "FG%",
                "threePointFieldGoalsMade-threePointFieldGoalsAttempted" to "3PT",
                "threePointFieldGoalPct" to "3P%",
                "totalRebounds" to "REB",
                "assists" to "AST",
                "turnovers" to "TO"
            ),
            "NFL" to listOf(
                "totalYards" to "Total Yds",
                "netPassingYards" to "Pass Yds",
                "rushingYards" to "Rush Yds",
                "firstDowns" to "1st Downs",
                "thirdDownEff" to "3rd Down",
                "turnovers" to "Turnovers",
                "possessionTime" to "TOP"
            ),
            "NCAAF" to listOf(
                "totalYards" to "Total Yds",
                "netPassingYards" to "Pass Yds",
                "rushingYards" to "Rush Yds",
                "firstDowns" to "1st Downs",
                "thirdDownEff" to "3rd Down",
                "turnovers" to "Turnovers",
                "possessionTime" to "TOP"
            ),
            "NHL" to listOf(
                "shotsTotal" to "Shots",
                "hits" to "Hits",
                "blockedShots" to "Blocks",
                "powerPlayGoals" to "PP Goals",
                "faceoffPercent" to "FO%",
                "takeaways" to "Takeaways"
            ),
            "MLB" to listOf(
                "runs" to "Runs",
                "hits" to "Hits",
                "errors" to "Errors",
                "homeRuns" to "HR",
                "leftOnBase" to "LOB",
                "strikeouts" to "K"
            ),
            "MLS" to listOf(
                "possessionPct" to "Possession",
                "totalShots" to "Shots",
                "shotsOnTarget" to "On Target",
                "wonCorners" to "Corners",
                "foulsCommitted" to "Fouls"
            ),
            "EPL" to listOf(
                "possessionPct" to "Possession",
                "totalShots" to "Shots",
                "shotsOnTarget" to "On Target",
                "wonCorners" to "Corners",
                "foulsCommitted" to "Fouls"
            )
        )

        private fun stateRank(state: String): Int = when (state) {
            "in" -> 0
            "pre" -> 1
            else -> 2
        }

        private fun formatNumericLinescore(raw: String): String {
            val trimmed = raw.trim()
            return if (trimmed.endsWith(".0")) trimmed.dropLast(2) else trimmed
        }

        private fun parseLinescores(compObj: JsonObject): List<String> {
            val arr = compObj["linescores"]?.asJsonArrayOrNull() ?: return emptyList()
            return arr.mapNotNull { elem ->
                val obj = elem.asJsonObjectOrNull() ?: return@mapNotNull null
                val dv = obj["displayValue"]?.asStringOrNull()?.trim()
                if (!dv.isNullOrBlank()) {
                    formatNumericLinescore(dv)
                } else {
                    obj["value"]?.asStringOrNull()?.let { formatNumericLinescore(it) }?.takeIf { it.isNotBlank() }
                }
            }
        }

        private fun parseLeadersArray(teamAbbrev: String, arr: JsonArray?): List<SportsStatLeader> {
            if (arr == null) return emptyList()
            val out = mutableListOf<SportsStatLeader>()
            for (item in arr.take(3)) {
                val obj = item.asJsonObjectOrNull() ?: continue
                val cat = obj["shortDisplayName"]?.asStringOrNull()
                    ?: obj["displayName"]?.asStringOrNull()
                    ?: obj["name"]?.asStringOrNull()
                    .orEmpty()
                val first = obj["leaders"]?.asJsonArrayOrNull()?.firstOrNull()?.asJsonObjectOrNull() ?: continue
                val athlete = first["athlete"]?.asJsonObjectOrNull()
                val playerName = athlete?.get("shortName")?.asStringOrNull()
                    ?: athlete?.get("displayName")?.asStringOrNull()
                    .orEmpty()
                val displayValue = first["displayValue"]?.asStringOrNull().orEmpty()
                if (cat.isNotBlank() && playerName.isNotBlank() && displayValue.isNotBlank()) {
                    out.add(
                        SportsStatLeader(
                            teamAbbrev = teamAbbrev,
                            category = cat,
                            playerName = playerName,
                            displayValue = displayValue
                        )
                    )
                }
            }
            return out
        }

        private fun parseSituationText(leagueUpper: String, sitObj: JsonObject?): String {
            if (sitObj == null) return ""
            if (leagueUpper == "MLB") {
                val parts = mutableListOf<String>()
                val balls = sitObj["balls"]?.asIntOrNull()
                val strikes = sitObj["strikes"]?.asIntOrNull()
                if (balls != null && strikes != null) parts.add("$balls-$strikes")
                val outs = sitObj["outs"]?.asIntOrNull()
                if (outs != null) parts.add(if (outs == 1) "1 Out" else "$outs Outs")
                val bases = buildList {
                    if (sitObj["onFirst"]?.asBooleanOrNull() == true) add("1st")
                    if (sitObj["onSecond"]?.asBooleanOrNull() == true) add("2nd")
                    if (sitObj["onThird"]?.asBooleanOrNull() == true) add("3rd")
                }
                if (bases.isNotEmpty()) parts.add("On ${bases.joinToString("/")}")
                val batter = sitObj["batter"]?.asJsonObjectOrNull()
                    ?.get("athlete")?.asJsonObjectOrNull()
                    ?.let { it["shortName"]?.asStringOrNull() ?: it["displayName"]?.asStringOrNull() }
                val pitcher = sitObj["pitcher"]?.asJsonObjectOrNull()
                    ?.get("athlete")?.asJsonObjectOrNull()
                    ?.let { it["shortName"]?.asStringOrNull() ?: it["displayName"]?.asStringOrNull() }
                if (!batter.isNullOrBlank() && !pitcher.isNullOrBlank()) {
                    parts.add("$batter vs $pitcher")
                } else if (!batter.isNullOrBlank()) {
                    parts.add("AB: $batter")
                }
                if (parts.isNotEmpty()) return parts.joinToString(" · ")
            }

            val downDist = sitObj["shortDownDistanceText"]?.asStringOrNull()?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: sitObj["downDistanceText"]?.asStringOrNull()?.trim()?.takeIf { it.isNotBlank() }
            if (downDist != null) {
                val isRedZone = sitObj["isRedZone"]?.asBooleanOrNull() == true
                return if (isRedZone) "$downDist · RED ZONE" else downDist
            }

            val lastPlay = sitObj["lastPlay"]?.asJsonObjectOrNull()?.get("text")?.asStringOrNull()?.trim()
            return lastPlay.orEmpty().take(90)
        }

        fun parseScoreboardJson(league: String, body: String): List<LiveSportsGame> {
            if (body.isBlank()) return emptyList()
            val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
            val events = root["events"]?.asJsonArrayOrNull() ?: return emptyList()
            val leagueUpper = league.uppercase()

            val games = mutableListOf<LiveSportsGame>()
            for (evElem in events) {
                val ev = evElem.asJsonObjectOrNull() ?: continue
                val id = ev["id"]?.asStringOrNull().orEmpty()
                val shortName = ev["shortName"]?.asStringOrNull().orEmpty()
                val name = ev["name"]?.asStringOrNull().orEmpty().ifBlank { shortName }
                val startTimeIso = ev["date"]?.asStringOrNull().orEmpty()
                val comp = ev["competitions"]?.asJsonArrayOrNull()?.firstOrNull()?.asJsonObjectOrNull()

                val statusType = comp?.get("status")?.asJsonObjectOrNull()?.get("type")?.asJsonObjectOrNull()
                    ?: ev["status"]?.asJsonObjectOrNull()?.get("type")?.asJsonObjectOrNull()
                val state = statusType?.get("state")?.asStringOrNull().orEmpty().ifBlank { "pre" }
                val detail = statusType?.get("shortDetail")?.asStringOrNull().orEmpty()
                    .ifBlank { statusType?.get("detail")?.asStringOrNull().orEmpty() }

                var homeTeam = ""
                var homeAbbrev = ""
                var homeScore = ""
                var homeLinescores: List<String> = emptyList()
                var awayTeam = ""
                var awayAbbrev = ""
                var awayScore = ""
                var awayLinescores: List<String> = emptyList()
                val awayLeaders = mutableListOf<SportsStatLeader>()
                val homeLeaders = mutableListOf<SportsStatLeader>()

                val competitors = comp?.get("competitors")?.asJsonArrayOrNull().orEmpty()
                for (cElem in competitors) {
                    val cObj = cElem.asJsonObjectOrNull() ?: continue
                    val homeAway = cObj["homeAway"]?.asStringOrNull().orEmpty()
                    val teamObj = cObj["team"]?.asJsonObjectOrNull()
                    val abbrev = teamObj?.get("abbreviation")?.asStringOrNull().orEmpty()
                    val teamName = teamObj?.get("shortDisplayName")?.asStringOrNull()
                        ?: teamObj?.get("displayName")?.asStringOrNull()
                        ?: abbrev
                    val score = cObj["score"]?.asStringOrNull().orEmpty()
                    val ls = parseLinescores(cObj)
                    val ldrs = parseLeadersArray(abbrev.ifBlank { teamName.take(3).uppercase() }, cObj["leaders"]?.asJsonArrayOrNull())

                    if (homeAway == "home") {
                        homeTeam = teamName
                        homeAbbrev = abbrev
                        homeScore = score
                        homeLinescores = ls
                        homeLeaders.addAll(ldrs)
                    } else if (homeAway == "away") {
                        awayTeam = teamName
                        awayAbbrev = abbrev
                        awayScore = score
                        awayLinescores = ls
                        awayLeaders.addAll(ldrs)
                    }
                }

                val situationText = parseSituationText(leagueUpper, comp?.get("situation")?.asJsonObjectOrNull())

                val broadcasts = linkedSetOf<String>()
                comp?.get("broadcasts")?.asJsonArrayOrNull()?.forEach { bElem ->
                    val bObj = bElem.asJsonObjectOrNull() ?: return@forEach
                    bObj["names"]?.asJsonArrayOrNull()?.forEach { n ->
                        n.asStringOrNull()?.trim()?.takeIf { it.isNotBlank() }?.let { broadcasts.add(it) }
                    }
                }
                comp?.get("geoBroadcasts")?.asJsonArrayOrNull()?.forEach { gElem ->
                    val media = gElem.asJsonObjectOrNull()?.get("media")?.asJsonObjectOrNull()
                    media?.get("shortName")?.asStringOrNull()?.trim()?.takeIf { it.isNotBlank() }
                        ?.let { broadcasts.add(it) }
                }

                games.add(
                    LiveSportsGame(
                        league = leagueUpper,
                        id = id,
                        shortName = shortName,
                        name = name,
                        state = state,
                        statusDetail = detail,
                        homeTeam = homeTeam,
                        homeScore = homeScore,
                        awayTeam = awayTeam,
                        awayScore = awayScore,
                        broadcasts = broadcasts.toList(),
                        startTimeIso = startTimeIso,
                        homeAbbrev = homeAbbrev,
                        awayAbbrev = awayAbbrev,
                        homeLinescores = homeLinescores,
                        awayLinescores = awayLinescores,
                        leaders = awayLeaders + homeLeaders,
                        situationText = situationText
                    )
                )
            }
            return games
        }

        fun parseGameSummaryJson(
            league: String,
            eventId: String,
            body: String,
            fallbackGame: LiveSportsGame? = null,
            fetchedAtMs: Long = System.currentTimeMillis()
        ): GameStatsSummary {
            val leagueUpper = league.uppercase()
            val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                ?: return fallbackSummary(leagueUpper, eventId, fallbackGame, fetchedAtMs)

            val headerComp = root["header"]?.asJsonObjectOrNull()
                ?.get("competitions")?.asJsonArrayOrNull()
                ?.firstOrNull()?.asJsonObjectOrNull()

            val statusType = headerComp?.get("status")?.asJsonObjectOrNull()?.get("type")?.asJsonObjectOrNull()
            val state = statusType?.get("state")?.asStringOrNull().orEmpty().ifBlank { fallbackGame?.state.orEmpty() }
            val statusDetail = statusType?.get("shortDetail")?.asStringOrNull().orEmpty()
                .ifBlank { statusType?.get("detail")?.asStringOrNull().orEmpty() }
                .ifBlank { fallbackGame?.statusDetail.orEmpty() }

            var awayTeam = fallbackGame?.awayTeam.orEmpty()
            var awayAbbrev = fallbackGame?.awayAbbrev.orEmpty()
            var awayScore = fallbackGame?.awayScore.orEmpty()
            var awayLinescores = fallbackGame?.awayLinescores.orEmpty()
            var homeTeam = fallbackGame?.homeTeam.orEmpty()
            var homeAbbrev = fallbackGame?.homeAbbrev.orEmpty()
            var homeScore = fallbackGame?.homeScore.orEmpty()
            var homeLinescores = fallbackGame?.homeLinescores.orEmpty()

            headerComp?.get("competitors")?.asJsonArrayOrNull()?.forEach { cElem ->
                val cObj = cElem.asJsonObjectOrNull() ?: return@forEach
                val ha = cObj["homeAway"]?.asStringOrNull().orEmpty()
                val tObj = cObj["team"]?.asJsonObjectOrNull()
                val abbrev = tObj?.get("abbreviation")?.asStringOrNull().orEmpty()
                val tName = tObj?.get("shortDisplayName")?.asStringOrNull()
                    ?: tObj?.get("displayName")?.asStringOrNull()
                    ?: abbrev
                val score = cObj["score"]?.asStringOrNull().orEmpty()
                val ls = parseLinescores(cObj)
                if (ha == "home") {
                    if (tName.isNotBlank()) homeTeam = tName
                    if (abbrev.isNotBlank()) homeAbbrev = abbrev
                    if (score.isNotBlank()) homeScore = score
                    if (ls.isNotEmpty()) homeLinescores = ls
                } else if (ha == "away") {
                    if (tName.isNotBlank()) awayTeam = tName
                    if (abbrev.isNotBlank()) awayAbbrev = abbrev
                    if (score.isNotBlank()) awayScore = score
                    if (ls.isNotEmpty()) awayLinescores = ls
                }
            }

            val situationText = parseSituationText(
                leagueUpper,
                headerComp?.get("situation")?.asJsonObjectOrNull()
                    ?: root["situation"]?.asJsonObjectOrNull()
            ).ifBlank { fallbackGame?.situationText.orEmpty() }

            // Win probability
            var homeWinPct: Int? = null
            var awayWinPct: Int? = null
            val lastWp = root["winprobability"]?.asJsonArrayOrNull()?.lastOrNull()?.asJsonObjectOrNull()
            val rawHomeWp = lastWp?.get("homeWinPercentage")?.asDoubleOrNull()
            if (rawHomeWp != null) {
                val h = (rawHomeWp * 100.0).roundToInt().coerceIn(0, 100)
                homeWinPct = h
                awayWinPct = (100 - h).coerceIn(0, 100)
            }

            // Boxscore team stats comparison
            val boxscore = root["boxscore"]?.asJsonObjectOrNull()
            val teamStats = parseTeamStats(
                leagueUpper = leagueUpper,
                teamsArr = boxscore?.get("teams")?.asJsonArrayOrNull(),
                awayAbbrev = awayAbbrev,
                homeAbbrev = homeAbbrev
            )

            // Leaders (summary.leaders -> fallback to game.leaders)
            val parsedLeaders = mutableListOf<SportsStatLeader>()
            root["leaders"]?.asJsonArrayOrNull()?.forEach { teamBlock ->
                val tbObj = teamBlock.asJsonObjectOrNull() ?: return@forEach
                val abbrev = tbObj["team"]?.asJsonObjectOrNull()?.get("abbreviation")?.asStringOrNull().orEmpty()
                parsedLeaders.addAll(parseLeadersArray(abbrev, tbObj["leaders"]?.asJsonArrayOrNull()))
            }
            val leaders = if (parsedLeaders.isNotEmpty()) parsedLeaders else fallbackGame?.leaders.orEmpty()

            // Top player stat lines
            val topPlayers = parseTopPlayers(boxscore?.get("players")?.asJsonArrayOrNull())

            // Recent plays
            val recentPlays = parseRecentPlays(root)

            return GameStatsSummary(
                eventId = eventId,
                league = leagueUpper,
                statusDetail = statusDetail,
                state = state,
                awayTeam = awayTeam,
                awayAbbrev = awayAbbrev,
                awayScore = awayScore,
                homeTeam = homeTeam,
                homeAbbrev = homeAbbrev,
                homeScore = homeScore,
                awayLinescores = awayLinescores,
                homeLinescores = homeLinescores,
                situationText = situationText,
                awayWinPct = awayWinPct,
                homeWinPct = homeWinPct,
                teamStats = teamStats,
                leaders = leaders,
                topPlayers = topPlayers,
                recentPlays = recentPlays,
                fetchedAtMs = fetchedAtMs
            )
        }

        private fun fallbackSummary(
            leagueUpper: String,
            eventId: String,
            fallbackGame: LiveSportsGame?,
            fetchedAtMs: Long
        ): GameStatsSummary = GameStatsSummary(
            eventId = eventId,
            league = leagueUpper,
            statusDetail = fallbackGame?.statusDetail.orEmpty(),
            state = fallbackGame?.state.orEmpty(),
            awayTeam = fallbackGame?.awayTeam.orEmpty(),
            awayAbbrev = fallbackGame?.awayAbbrev.orEmpty(),
            awayScore = fallbackGame?.awayScore.orEmpty(),
            homeTeam = fallbackGame?.homeTeam.orEmpty(),
            homeAbbrev = fallbackGame?.homeAbbrev.orEmpty(),
            homeScore = fallbackGame?.homeScore.orEmpty(),
            awayLinescores = fallbackGame?.awayLinescores.orEmpty(),
            homeLinescores = fallbackGame?.homeLinescores.orEmpty(),
            situationText = fallbackGame?.situationText.orEmpty(),
            leaders = fallbackGame?.leaders.orEmpty(),
            fetchedAtMs = fetchedAtMs
        )

        private fun parseTeamStats(
            leagueUpper: String,
            teamsArr: JsonArray?,
            awayAbbrev: String,
            homeAbbrev: String
        ): List<TeamStatComparison> {
            if (teamsArr == null || teamsArr.size < 2) return emptyList()
            val teamObjs = teamsArr.mapNotNull { it.asJsonObjectOrNull() }
            if (teamObjs.size < 2) return emptyList()

            fun extractMap(obj: JsonObject): Map<String, Pair<String, String>> {
                val map = LinkedHashMap<String, Pair<String, String>>()
                obj["statistics"]?.asJsonArrayOrNull()?.forEach { sElem ->
                    val s = sElem.asJsonObjectOrNull() ?: return@forEach
                    val name = s["name"]?.asStringOrNull()?.trim().orEmpty()
                    val value = s["displayValue"]?.asStringOrNull()?.trim().orEmpty()
                    val label = s["abbreviation"]?.asStringOrNull()?.trim()
                        ?.takeIf { it.isNotBlank() }
                        ?: s["label"]?.asStringOrNull()?.trim()
                        ?.takeIf { it.isNotBlank() }
                        ?: name
                    if (name.isNotBlank() && value.isNotBlank()) {
                        map[name] = label to value
                    }
                }
                return map
            }

            var awayObj: JsonObject? = null
            var homeObj: JsonObject? = null
            for (t in teamObjs) {
                val ha = t["homeAway"]?.asStringOrNull()?.lowercase()
                val ab = t["team"]?.asJsonObjectOrNull()?.get("abbreviation")?.asStringOrNull().orEmpty()
                when {
                    ha == "away" -> awayObj = t
                    ha == "home" -> homeObj = t
                    awayAbbrev.isNotBlank() && ab.equals(awayAbbrev, true) -> awayObj = t
                    homeAbbrev.isNotBlank() && ab.equals(homeAbbrev, true) -> homeObj = t
                }
            }
            if (awayObj == null || homeObj == null) {
                awayObj = teamObjs[0]
                homeObj = teamObjs[1]
            }

            val awayMap = extractMap(awayObj)
            val homeMap = extractMap(homeObj)
            if (awayMap.isEmpty() && homeMap.isEmpty()) return emptyList()

            val preferred = preferredTeamStatsByLeague[leagueUpper].orEmpty()
            val out = mutableListOf<TeamStatComparison>()
            for ((key, label) in preferred) {
                val aVal = awayMap[key]?.second
                val hVal = homeMap[key]?.second
                if (!aVal.isNullOrBlank() && !hVal.isNullOrBlank()) {
                    out.add(TeamStatComparison(label = label, awayValue = aVal, homeValue = hVal))
                }
                if (out.size >= 6) break
            }

            if (out.size < 3) {
                for ((key, pair) in awayMap) {
                    if (out.any { it.label.equals(pair.first, true) }) continue
                    val hVal = homeMap[key]?.second ?: continue
                    out.add(TeamStatComparison(label = pair.first, awayValue = pair.second, homeValue = hVal))
                    if (out.size >= 6) break
                }
            }
            return out
        }

        private fun parseTopPlayers(playersArr: JsonArray?): List<PlayerStatLine> {
            if (playersArr == null) return emptyList()
            val out = mutableListOf<PlayerStatLine>()
            for (teamBlock in playersArr.take(2)) {
                val tbObj = teamBlock.asJsonObjectOrNull() ?: continue
                val abbrev = tbObj["team"]?.asJsonObjectOrNull()?.get("abbreviation")?.asStringOrNull().orEmpty()
                val statGroup = tbObj["statistics"]?.asJsonArrayOrNull()?.firstOrNull()?.asJsonObjectOrNull() ?: continue
                val labels = statGroup["labels"]?.asJsonArrayOrNull()
                    ?.map { it.asStringOrNull().orEmpty() }
                    .orEmpty()
                val athletes = statGroup["athletes"]?.asJsonArrayOrNull().orEmpty()
                var addedForTeam = 0
                for (athElem in athletes) {
                    if (addedForTeam >= 3) break
                    val athObj = athElem.asJsonObjectOrNull() ?: continue
                    val athName = athObj["athlete"]?.asJsonObjectOrNull()?.let {
                        it["shortName"]?.asStringOrNull() ?: it["displayName"]?.asStringOrNull()
                    }.orEmpty().trim()
                    val stats = athObj["stats"]?.asJsonArrayOrNull()
                        ?.map { it.asStringOrNull().orEmpty().trim() }
                        .orEmpty()
                    if (athName.isBlank() || stats.isEmpty() || stats.all { it.isBlank() }) continue

                    val summary = buildPlayerSummary(labels, stats)
                    if (summary.isBlank()) continue
                    out.add(PlayerStatLine(teamAbbrev = abbrev, playerName = athName, summaryLine = summary))
                    addedForTeam++
                }
            }
            return out
        }

        private fun buildPlayerSummary(labels: List<String>, stats: List<String>): String {
            val priorityLabels = listOf("PTS", "REB", "AST", "C/ATT", "YDS", "TD", "INT", "G", "A", "H-AB", "RBI", "HR", "SOG", "BS", "HT", "TOI")
            val pairs = mutableListOf<String>()
            for (wanted in priorityLabels) {
                val idx = labels.indexOfFirst { it.equals(wanted, ignoreCase = true) }
                if (idx >= 0 && idx < stats.size && stats[idx].isNotBlank() && stats[idx] != "--") {
                    val v = stats[idx]
                    pairs.add(if (wanted == "C/ATT") v else "$v ${labels[idx]}")
                    if (pairs.size >= 3) return pairs.joinToString(" · ")
                }
            }
            if (pairs.isEmpty()) {
                for (i in stats.indices) {
                    val v = stats[i]
                    val lbl = labels.getOrNull(i).orEmpty()
                    if (v.isBlank() || v == "--" || lbl.equals("MIN", true)) continue
                    pairs.add(if (lbl.isNotBlank()) "$v $lbl" else v)
                    if (pairs.size >= 3) break
                }
            }
            return pairs.joinToString(" · ")
        }

        private fun parseRecentPlays(root: JsonObject): List<PlayByPlayItem> {
            val collected = mutableListOf<PlayByPlayItem>()
            fun appendPlays(arr: JsonArray?) {
                arr?.forEach { pElem ->
                    val p = pElem.asJsonObjectOrNull() ?: return@forEach
                    val text = p["text"]?.asStringOrNull()?.trim().orEmpty()
                    if (text.isBlank()) return@forEach
                    val clock = p["clock"]?.asJsonObjectOrNull()?.get("displayValue")?.asStringOrNull().orEmpty()
                    val period = p["period"]?.asJsonObjectOrNull()?.let {
                        it["displayValue"]?.asStringOrNull() ?: it["number"]?.asStringOrNull()
                    }.orEmpty()
                    collected.add(PlayByPlayItem(clock = clock, period = period, text = text))
                }
            }

            appendPlays(root["plays"]?.asJsonArrayOrNull())
            if (collected.isEmpty()) {
                val drives = root["drives"]?.asJsonObjectOrNull()
                val prev = drives?.get("previous")?.asJsonArrayOrNull()?.lastOrNull()?.asJsonObjectOrNull()
                appendPlays(prev?.get("plays")?.asJsonArrayOrNull())
                val cur = drives?.get("current")?.asJsonObjectOrNull()
                appendPlays(cur?.get("plays")?.asJsonArrayOrNull())
            }
            return collected.takeLast(4).reversed()
        }

        fun matchGameToChannelsAndApps(
            game: LiveSportsGame,
            channels: List<LiveChannel>
        ): SportsMatchSuggestion {
            val matchedChannels = linkedMapOf<String, String>()
            val suggestedApps = linkedSetOf<String>()

            for (raw in game.broadcasts) {
                val lower = raw.lowercase()
                when {
                    lower.contains("mlb.tv") || lower.contains("mlb") -> suggestedApps.add("MLB")
                    lower.contains("espn") -> suggestedApps.add("ESPN")
                    lower.contains("paramount") || lower == "cbs" -> suggestedApps.add("Paramount+")
                    lower.contains("prime") || lower.contains("amazon") -> suggestedApps.add("Prime Video")
                    lower.contains("max") || lower.contains("tnt") || lower.contains("tbs") || lower.contains("trutv") -> suggestedApps.add("HBO Max")
                    lower.contains("disney") -> suggestedApps.add("Disney+")
                    lower.contains("hulu") -> suggestedApps.add("Hulu")
                    lower.contains("netflix") -> suggestedApps.add("Netflix")
                }

                val parts = raw.split('/', ',', '|', ';').map { it.trim() }.filter { it.isNotBlank() }
                for (part in parts) {
                    val partUpper = part.uppercase()
                    if (SportsEpgEnricher.isStreamingOnlyBroadcast(partUpper)) continue
                    val matchedNet = knownChannelKeywords.firstOrNull { kw ->
                        partUpper == kw.uppercase()
                    } ?: continue
                    val netUpper = matchedNet.uppercase()
                    channels.asSequence()
                        .filter { ch -> SportsEpgEnricher.channelMatchesLinearNetwork(ch.name.uppercase(), netUpper) }
                        .take(2)
                        .forEach { ch -> matchedChannels.putIfAbsent(ch.streamId, ch.name) }
                }
            }

            if (game.league == "MLB" && suggestedApps.isEmpty()) suggestedApps.add("MLB")

            return SportsMatchSuggestion(
                game = game,
                matchedChannels = matchedChannels.entries.take(4).map { it.key to it.value },
                suggestedApps = suggestedApps.toList()
            )
        }
    }
}

private fun kotlinx.serialization.json.JsonElement.asJsonObjectOrNull(): JsonObject? =
    runCatching { this.jsonObject }.getOrNull()

private fun kotlinx.serialization.json.JsonElement.asJsonArrayOrNull(): JsonArray? =
    runCatching { this.jsonArray }.getOrNull()

private fun kotlinx.serialization.json.JsonElement.asStringOrNull(): String? =
    runCatching { this.jsonPrimitive.contentOrNull }.getOrNull()

private fun kotlinx.serialization.json.JsonElement.asIntOrNull(): Int? =
    runCatching { this.jsonPrimitive.intOrNull }.getOrNull()

private fun kotlinx.serialization.json.JsonElement.asDoubleOrNull(): Double? =
    runCatching { this.jsonPrimitive.doubleOrNull }.getOrNull()

private fun kotlinx.serialization.json.JsonElement.asBooleanOrNull(): Boolean? =
    runCatching { this.jsonPrimitive.booleanOrNull }.getOrNull()
