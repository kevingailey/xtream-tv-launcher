package com.xtreamtv.launcher.data.harness

import com.xtreamtv.launcher.data.model.LiveChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

data class ChannelSportsBadge(
    val game: LiveSportsGame,
    val scoreText: String,
    val badgeText: String,
    val isLive: Boolean
)

data class SportsBoardSnapshot(
    val games: List<LiveSportsGame> = emptyList(),
    val updatedAtMs: Long = 0L,
    val isRefreshing: Boolean = false
)

@Serializable
private data class PersistedSportsCache(
    val updatedAtMs: Long = 0L,
    val games: List<LiveSportsGame> = emptyList()
)

object SportsEpgEnricher {

    private val dedicatedSportsNetworks = listOf(
        "ESPN2", "ESPNU", "ESPN", "FS1", "FS2", "NFL Network", "MLB Network",
        "NBA TV", "NBATV", "NHL Network", "MLBN", "SEC Network", "BTN",
        "Big Ten", "CBSSN", "TNT", "TBS", "TruTV"
    )

    private val generalBroadcastNetworks = listOf("ABC", "CBS", "NBC", "FOX", "USA", "Peacock")

    private val sportsHintKeywords = listOf(
        "nba", "nfl", "mlb", "nhl", "football", "basketball", "baseball",
        "hockey", "soccer", "game", "vs", "at ", "live:"
    )

    fun formatScoreText(game: LiveSportsGame): String {
        val hasScores = (game.state == "in" || game.state == "post") &&
            game.awayScore.isNotBlank() && game.homeScore.isNotBlank()
        return if (hasScores) {
            val parts = game.shortName.split(" @ ", " VS ", ignoreCase = true)
            if (parts.size == 2) {
                "${parts[0].trim()} ${game.awayScore}-${game.homeScore} ${parts[1].trim()}"
            } else {
                "${game.awayTeam} ${game.awayScore}-${game.homeScore} ${game.homeTeam}"
            }
        } else {
            game.shortName.ifBlank { "${game.awayTeam} @ ${game.homeTeam}" }
        }
    }

    fun formatTickerPill(game: LiveSportsGame): String {
        val score = formatScoreText(game)
        val status = game.statusDetail.trim()
        return buildString {
            append(game.league)
            append(" · ")
            append(score)
            if (status.isNotBlank()) {
                append(" · ")
                append(status)
            }
        }
    }

    fun buildChannelSportsMap(
        games: List<LiveSportsGame>,
        channels: List<LiveChannel>
    ): Map<String, ChannelSportsBadge> {
        if (games.isEmpty() || channels.isEmpty()) return emptyMap()
        val activeGames = games
            .filter { it.state == "in" || it.state == "pre" }
            .sortedBy { if (it.state == "in") 0 else 1 }
        if (activeGames.isEmpty()) return emptyMap()

        val result = LinkedHashMap<String, ChannelSportsBadge>()

        for (game in activeGames) {
            val isLive = game.state == "in"
            val scoreText = formatScoreText(game)
            val badgeText = buildString {
                append(scoreText)
                if (game.statusDetail.isNotBlank()) {
                    append(" · ")
                    append(game.statusDetail)
                }
            }
            val badge = ChannelSportsBadge(
                game = game,
                scoreText = scoreText,
                badgeText = badgeText,
                isLive = isLive
            )

            val homeLower = game.homeTeam.trim().lowercase().takeIf { it.length >= 4 }
            val awayLower = game.awayTeam.trim().lowercase().takeIf { it.length >= 4 }
            val gameBroadcastsUpper = game.broadcasts.map { it.uppercase() }

            for (ch in channels) {
                val existing = result[ch.streamId]
                if (existing != null && existing.isLive) continue
                if (existing != null && !isLive) continue

                val progTitle = ch.currentProgram?.title.orEmpty().lowercase()
                val progDesc = ch.currentProgram?.description.orEmpty().lowercase()
                val chNameUpper = ch.name.uppercase()

                // 1. High-confidence EPG team match
                val epgHasTeam = (homeLower != null && (progTitle.contains(homeLower) || progDesc.contains(homeLower))) ||
                    (awayLower != null && (progTitle.contains(awayLower) || progDesc.contains(awayLower)))
                if (epgHasTeam) {
                    result[ch.streamId] = badge
                    continue
                }

                // 2. Dedicated sports broadcast network match
                val matchesDedicated = dedicatedSportsNetworks.any { net ->
                    gameBroadcastsUpper.any { it.contains(net.uppercase()) } && chNameUpper.contains(net.uppercase())
                }
                if (matchesDedicated && isLive) {
                    result[ch.streamId] = badge
                    continue
                }

                // 3. General broadcast network match ONLY when EPG is blank or sports-related
                val matchesGeneral = generalBroadcastNetworks.any { net ->
                    gameBroadcastsUpper.any { it == net.uppercase() || it.contains(net.uppercase()) } &&
                        chNameUpper.contains(net.uppercase())
                }
                val epgLooksSports = progTitle.isBlank() || sportsHintKeywords.any { progTitle.contains(it) }
                if (matchesGeneral && isLive && epgLooksSports) {
                    result[ch.streamId] = badge
                }
            }
        }
        return result
    }
}

class LiveSportsRepository(
    private val client: LiveSportsClient = LiveSportsClient(),
    private val cacheFile: File? = null,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val _snapshot = MutableStateFlow(loadPersistedSnapshot())
    val snapshot: StateFlow<SportsBoardSnapshot> = _snapshot.asStateFlow()

    fun hasLiveGames(): Boolean = _snapshot.value.games.any { it.state == "in" }

    suspend fun refreshDefaultLeagues(force: Boolean = false): SportsBoardSnapshot {
        val current = _snapshot.value
        val now = nowMsProvider()
        if (!force && current.games.isNotEmpty() && (now - current.updatedAtMs) < FRESH_TTL_MS) {
            return current
        }
        _snapshot.update { it.copy(isRefreshing = true) }
        val fetched = client.fetchGames(league = "all", teamQuery = "", liveOnly = false)
        val next = if (fetched.isNotEmpty() || current.games.isEmpty()) {
            SportsBoardSnapshot(games = fetched, updatedAtMs = now, isRefreshing = false)
        } else {
            current.copy(isRefreshing = false)
        }
        _snapshot.value = next
        if (fetched.isNotEmpty()) {
            persistSnapshot(next)
        }
        return next
    }

    suspend fun getGamesFast(
        league: String = "all",
        teamQuery: String = "",
        liveOnly: Boolean = false
    ): List<LiveSportsGame> {
        val cleanLeague = league.trim().lowercase().ifBlank { "all" }
        val isDefault = cleanLeague == "all" || cleanLeague in LiveSportsClient.DEFAULT_LEAGUES
        val pool = if (isDefault) {
            val current = _snapshot.value
            val age = nowMsProvider() - current.updatedAtMs
            if (current.games.isNotEmpty() && age < FRESH_TTL_MS) {
                current.games
            } else {
                refreshDefaultLeagues(force = false).games
            }
        } else {
            client.fetchGames(league = cleanLeague, teamQuery = "", liveOnly = false)
        }

        val q = teamQuery.trim().lowercase()
        return pool.filter { game ->
            val matchesLeague = cleanLeague == "all" || game.league.equals(cleanLeague, ignoreCase = true)
            val matchesLive = !liveOnly || game.state == "in"
            val matchesTeam = q.isBlank() ||
                game.name.lowercase().contains(q) ||
                game.shortName.lowercase().contains(q) ||
                game.homeTeam.lowercase().contains(q) ||
                game.awayTeam.lowercase().contains(q) ||
                game.league.equals(q, ignoreCase = true)
            matchesLeague && matchesLive && matchesTeam
        }
    }

    private fun loadPersistedSnapshot(): SportsBoardSnapshot {
        val file = cacheFile ?: return SportsBoardSnapshot()
        if (!file.exists()) return SportsBoardSnapshot()
        return runCatching {
            val persisted = json.decodeFromString<PersistedSportsCache>(file.readText())
            val age = nowMsProvider() - persisted.updatedAtMs
            if (age in 0..MAX_PERSIST_AGE_MS && persisted.games.isNotEmpty()) {
                SportsBoardSnapshot(games = persisted.games, updatedAtMs = persisted.updatedAtMs)
            } else {
                SportsBoardSnapshot()
            }
        }.getOrDefault(SportsBoardSnapshot())
    }

    private fun persistSnapshot(snap: SportsBoardSnapshot) {
        val file = cacheFile ?: return
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(PersistedSportsCache(updatedAtMs = snap.updatedAtMs, games = snap.games)))
            tmp.renameTo(file)
        }
    }

    companion object {
        const val FRESH_TTL_MS: Long = 45_000L
        const val MAX_PERSIST_AGE_MS: Long = 2 * 60 * 60_000L
    }
}
