package com.xtreamtv.launcher.data.harness

import com.xtreamtv.launcher.data.model.LiveChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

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
    val startTimeIso: String = ""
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
                game.league.equals(q, ignoreCase = true)
            matchesLive && matchesTeam
        }.sortedWith(
            compareBy<LiveSportsGame> { stateRank(it.state) }
                .thenBy { it.startTimeIso }
        )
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
        private val json = Json { ignoreUnknownKeys = true }

        val DEFAULT_LEAGUES: List<String> = listOf("nfl", "nba", "mlb", "nhl")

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

        private fun stateRank(state: String): Int = when (state) {
            "in" -> 0
            "pre" -> 1
            else -> 2
        }

        fun parseScoreboardJson(league: String, body: String): List<LiveSportsGame> {
            if (body.isBlank()) return emptyList()
            val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
            val events = root["events"]?.let { runCatching { it.jsonArray }.getOrNull() } ?: return emptyList()

            val games = mutableListOf<LiveSportsGame>()
            for (evElem in events) {
                val ev = runCatching { evElem.jsonObject }.getOrNull() ?: continue
                val id = ev["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val shortName = ev["shortName"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val name = ev["name"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { shortName }
                val startTimeIso = ev["date"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val comps = ev["competitions"]?.let { runCatching { it.jsonArray }.getOrNull() }
                val comp = comps?.firstOrNull()?.let { runCatching { it.jsonObject }.getOrNull() }

                val statusType = comp?.get("status")?.let { runCatching { it.jsonObject["type"]?.jsonObject }.getOrNull() }
                    ?: ev["status"]?.let { runCatching { it.jsonObject["type"]?.jsonObject }.getOrNull() }
                val state = statusType?.get("state")?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "pre" }
                val detail = statusType?.get("shortDetail")?.jsonPrimitive?.contentOrNull.orEmpty()
                    .ifBlank { statusType?.get("detail")?.jsonPrimitive?.contentOrNull.orEmpty() }

                var homeTeam = ""
                var homeScore = ""
                var awayTeam = ""
                var awayScore = ""
                val competitors = comp?.get("competitors")?.let { runCatching { it.jsonArray }.getOrNull() }.orEmpty()
                for (cElem in competitors) {
                    val cObj = runCatching { cElem.jsonObject }.getOrNull() ?: continue
                    val homeAway = cObj["homeAway"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val teamObj = cObj["team"]?.let { runCatching { it.jsonObject }.getOrNull() }
                    val teamName = teamObj?.get("shortDisplayName")?.jsonPrimitive?.contentOrNull
                        ?: teamObj?.get("displayName")?.jsonPrimitive?.contentOrNull
                        ?: teamObj?.get("abbreviation")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val score = cObj["score"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (homeAway == "home") {
                        homeTeam = teamName
                        homeScore = score
                    } else if (homeAway == "away") {
                        awayTeam = teamName
                        awayScore = score
                    }
                }

                val broadcasts = linkedSetOf<String>()
                comp?.get("broadcasts")?.let { runCatching { it.jsonArray }.getOrNull() }?.forEach { bElem ->
                    val bObj = runCatching { bElem.jsonObject }.getOrNull() ?: return@forEach
                    bObj["names"]?.let { runCatching { it.jsonArray }.getOrNull() }?.forEach { n ->
                        n.jsonPrimitive.contentOrNull?.trim()?.takeIf { it.isNotBlank() }?.let { broadcasts.add(it) }
                    }
                }
                comp?.get("geoBroadcasts")?.let { runCatching { it.jsonArray }.getOrNull() }?.forEach { gElem ->
                    val media = runCatching { gElem.jsonObject["media"]?.jsonObject }.getOrNull()
                    media?.get("shortName")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
                        ?.let { broadcasts.add(it) }
                }

                games.add(
                    LiveSportsGame(
                        league = league.uppercase(),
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
                        startTimeIso = startTimeIso
                    )
                )
            }
            return games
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

                val tokens = knownChannelKeywords.filter { lower.contains(it.lowercase()) }
                val searchTerms = if (tokens.isNotEmpty()) tokens else listOf(raw.trim())
                for (term in searchTerms) {
                    if (term.length < 2) continue
                    val termLower = term.lowercase()
                    channels.asSequence()
                        .filter { ch ->
                            val cname = ch.name.lowercase()
                            cname == termLower || cname.contains(termLower)
                        }
                        .take(2)
                        .forEach { ch ->
                            matchedChannels.putIfAbsent(ch.streamId, ch.name)
                        }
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
