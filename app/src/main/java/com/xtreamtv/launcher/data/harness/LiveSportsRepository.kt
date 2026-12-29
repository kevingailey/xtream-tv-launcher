package com.xtreamtv.launcher.data.harness

import androidx.compose.runtime.Immutable
import com.xtreamtv.launcher.data.model.FullscreenPlaybackTarget
import com.xtreamtv.launcher.data.model.LiveChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

@Immutable
data class MatchedPlayingGame(
    val game: LiveSportsGame,
    val matchSource: String
)

@Immutable
data class CrunchTimeAlert(
    val game: LiveSportsGame,
    val reason: String,
    val scoreText: String,
    val channelId: String?,
    val channelName: String?
)

@Immutable
data class LiveSportsChannelEntry(
    val game: LiveSportsGame,
    val scoreText: String,
    val channelId: String,
    val channelName: String,
    val isCrunchTime: Boolean,
    val crunchReason: String = ""
)

@Immutable
data class ChannelSportsBadge(
    val game: LiveSportsGame,
    val scoreText: String,
    val badgeText: String,
    val isLive: Boolean,
    val matchSource: String = "EPG"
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

    private val transcriptNoiseWords = setOf(
        "at", "vs", "new", "los", "san", "las", "st.", "st", "city", "bay",
        "state", "united", "north", "south", "east", "west", "golden",
        "blue", "red", "white", "black", "the", "and"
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
            val epgBadge = ChannelSportsBadge(
                game = game,
                scoreText = scoreText,
                badgeText = badgeText,
                isLive = isLive,
                matchSource = "EPG"
            )
            val broadcastBadge = epgBadge.copy(matchSource = "Broadcast")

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
                    result[ch.streamId] = epgBadge
                    continue
                }

                // 2. Dedicated sports broadcast network match
                val matchesDedicated = dedicatedSportsNetworks.any { net ->
                    gameBroadcastsUpper.any { it.contains(net.uppercase()) } && chNameUpper.contains(net.uppercase())
                }
                if (matchesDedicated && isLive) {
                    result[ch.streamId] = broadcastBadge
                    continue
                }

                // 3. General broadcast network match ONLY when EPG is blank or sports-related
                val matchesGeneral = generalBroadcastNetworks.any { net ->
                    gameBroadcastsUpper.any { it == net.uppercase() || it.contains(net.uppercase()) } &&
                        chNameUpper.contains(net.uppercase())
                }
                val epgLooksSports = progTitle.isBlank() || sportsHintKeywords.any { progTitle.contains(it) }
                if (matchesGeneral && isLive && epgLooksSports) {
                    result[ch.streamId] = broadcastBadge
                }
            }
        }
        return result
    }

    fun resolvePlayingGame(
        target: FullscreenPlaybackTarget,
        games: List<LiveSportsGame>,
        sportsByChannelId: Map<String, ChannelSportsBadge>,
        recentCaptions: String = ""
    ): MatchedPlayingGame? {
        if (target is FullscreenPlaybackTarget.Movie || target is FullscreenPlaybackTarget.Episode) {
            return null
        }

        // Tier 1: Live channel EPG / Broadcast badge, then post-game EPG match
        if (target is FullscreenPlaybackTarget.Live) {
            sportsByChannelId[target.channel.streamId]?.let { badge ->
                return MatchedPlayingGame(badge.game, badge.matchSource)
            }
            val title = target.channel.currentProgram?.title.orEmpty()
            val desc = target.channel.currentProgram?.description.orEmpty()
            matchTextToGame(
                text = "$title $desc",
                games = games.filter { it.state == "post" },
                prioritizeState = false
            )?.let { return MatchedPlayingGame(it, "EPG") }
        }

        // Tier 2: Catch-Up program title/description match, then channel badge fallback
        if (target is FullscreenPlaybackTarget.CatchUp) {
            val text = "${target.program.title} ${target.program.description}"
            matchTextToGame(
                text = text,
                games = games,
                prioritizeState = true
            )?.let { return MatchedPlayingGame(it, "Catch-Up") }

            sportsByChannelId[target.channel.streamId]?.let { badge ->
                return MatchedPlayingGame(badge.game, badge.matchSource)
            }
        }

        // Tier 3: AI CC transcript fallback (high-confidence only)
        if (recentCaptions.isNotBlank() && games.isNotEmpty()) {
            matchCaptionsToGame(recentCaptions, games)?.let { game ->
                return MatchedPlayingGame(game, "AI CC")
            }
        }

        return null
    }

    private fun matchTextToGame(
        text: String,
        games: List<LiveSportsGame>,
        prioritizeState: Boolean
    ): LiveSportsGame? {
        val lower = text.trim().lowercase()
        if (lower.isBlank() || games.isEmpty()) return null
        val ordered = if (prioritizeState) {
            games.sortedBy {
                when (it.state) {
                    "in" -> 0
                    "post" -> 1
                    else -> 2
                }
            }
        } else {
            games
        }
        return ordered.firstOrNull { game ->
            val homeLower = game.homeTeam.trim().lowercase().takeIf { it.length >= 4 }
            val awayLower = game.awayTeam.trim().lowercase().takeIf { it.length >= 4 }
            (homeLower != null && lower.contains(homeLower)) ||
                (awayLower != null && lower.contains(awayLower))
        }
    }

    private fun matchCaptionsToGame(
        recentCaptions: String,
        games: List<LiveSportsGame>
    ): LiveSportsGame? {
        val lower = recentCaptions.lowercase()
        val candidates = games
            .filter { it.state == "in" || it.state == "post" }
            .sortedBy { if (it.state == "in") 0 else 1 }

        var bestGame: LiveSportsGame? = null
        var bestScore = 0

        for (game in candidates) {
            val homeTokens = teamSearchTokens(game.homeTeam, game.name)
            val awayTokens = teamSearchTokens(game.awayTeam, game.name)

            val homeHits = homeTokens.sumOf { countWordOccurrences(lower, it) }
            val awayHits = awayTokens.sumOf { countWordOccurrences(lower, it) }

            val homeMascot = game.homeTeam.trim().lowercase().takeIf { it.length >= 5 }
            val awayMascot = game.awayTeam.trim().lowercase().takeIf { it.length >= 5 }
            val homeMascotCount = homeMascot?.let { countWordOccurrences(lower, it) } ?: 0
            val awayMascotCount = awayMascot?.let { countWordOccurrences(lower, it) } ?: 0

            val bothTeamsHit = homeHits >= 1 && awayHits >= 1
            val strongSingleMascot = homeMascotCount >= 2 || awayMascotCount >= 2

            if (bothTeamsHit || strongSingleMascot) {
                val score = (if (bothTeamsHit) 10 else 0) +
                    homeHits + awayHits +
                    (if (game.state == "in") 2 else 0)
                if (score > bestScore) {
                    bestScore = score
                    bestGame = game
                }
            }
        }
        return bestGame
    }

    private fun teamSearchTokens(shortTeam: String, fullMatchup: String): Set<String> {
        val tokens = LinkedHashSet<String>()
        val cleanShort = shortTeam.trim().lowercase()
        if (cleanShort.length >= 4 && cleanShort !in transcriptNoiseWords) {
            tokens.add(cleanShort)
        }
        val words = fullMatchup
            .lowercase()
            .replace(Regex("[^a-z0-9\\s.]"), " ")
            .split(Regex("\\s+"))
        for (w in words) {
            if (w.length >= 5 && w !in transcriptNoiseWords) {
                // Only add words from the team's own name fragment when clearly matching
                if (cleanShort.contains(w) || w.contains(cleanShort)) {
                    tokens.add(w)
                }
            }
        }
        // Also pull city token immediately associated with each side of "Away at Home"
        val sides = fullMatchup.split(Regex("\\s+(?:at|vs\\.?)\\s+", RegexOption.IGNORE_CASE))
        for (side in sides) {
            if (cleanShort.isNotBlank() && side.lowercase().contains(cleanShort)) {
                side.lowercase()
                    .replace(Regex("[^a-z0-9\\s]"), " ")
                    .split(Regex("\\s+"))
                    .filter { it.length >= 5 && it !in transcriptNoiseWords }
                    .forEach { tokens.add(it) }
            }
        }
        return tokens
    }

    private fun countWordOccurrences(haystack: String, token: String): Int {
        if (token.isBlank()) return 0
        val regex = Regex("\\b${Regex.escape(token)}\\b")
        return regex.findAll(haystack).count()
    }

    fun detectCrunchTimeReason(game: LiveSportsGame): String? {
        if (game.state != "in") return null
        val away = game.awayScore.toIntOrNull() ?: return null
        val home = game.homeScore.toIntOrNull() ?: return null
        val diff = kotlin.math.abs(away - home)
        val detail = game.statusDetail.trim()
        val lower = detail.lowercase()
        val clockSec = Regex("""(\d+):(\d{2})""").find(lower)?.let { m ->
            val mins = m.groupValues[1].toIntOrNull() ?: return@let null
            val secs = m.groupValues[2].toIntOrNull() ?: return@let null
            mins * 60 + secs
        }
        val isOt = Regex("""\b(\d*ot|so|shootout)\b""").containsMatchIn(lower)

        return when (game.league.uppercase()) {
            "NBA" -> {
                val late = isOt || (("4th" in lower || "q4" in lower) && (clockSec == null || clockSec <= 240))
                if (diff <= 6 && late) {
                    val margin = if (diff == 0) "Tied" else "${diff}-pt game"
                    "$margin · $detail"
                } else null
            }
            "NCAAB" -> {
                val late = isOt || ("2nd" in lower && clockSec != null && clockSec <= 240)
                if (diff <= 6 && late) {
                    val margin = if (diff == 0) "Tied" else "${diff}-pt game"
                    "$margin · $detail"
                } else null
            }
            "NFL", "NCAAF" -> {
                val late = isOt || (("4th" in lower || "q4" in lower) && clockSec != null && clockSec <= 300)
                if (diff <= 8 && late) {
                    val margin = if (diff == 0) "Tied" else "${diff}-pt game"
                    "$margin · $detail"
                } else null
            }
            "NHL" -> {
                val late = isOt || ("3rd" in lower && clockSec != null && clockSec <= 300)
                if (diff <= 1 && late) {
                    val margin = if (diff == 0) "Tied" else "1-goal game"
                    "$margin · $detail"
                } else null
            }
            "MLB" -> {
                val inning = Regex("""(\d+)(?:st|nd|rd|th)""").find(lower)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                if (diff <= 2 && inning >= 8) {
                    val margin = if (diff == 0) "Tied" else "$diff-run game"
                    "$margin · $detail"
                } else null
            }
            "MLS", "EPL" -> {
                val minute = Regex("""(\d{2,3})(?:\+\d+)?'""").find(lower)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                if (diff <= 1 && minute >= 80) {
                    val margin = if (diff == 0) "Tied" else "1-goal game"
                    "$margin · $detail"
                } else null
            }
            else -> null
        }
    }

    fun findCrunchTimeAlerts(
        games: List<LiveSportsGame>,
        channels: List<LiveChannel>,
        sportsByChannelId: Map<String, ChannelSportsBadge>,
        excludeGameId: String? = null,
        dismissedEventIds: Set<String> = emptySet()
    ): List<CrunchTimeAlert> {
        if (games.isEmpty()) return emptyList()
        val channelNameById = channels.associate { it.streamId to it.name }
        val alerts = mutableListOf<CrunchTimeAlert>()
        for (game in games) {
            if (game.id == excludeGameId || game.id in dismissedEventIds) continue
            val reason = detectCrunchTimeReason(game) ?: continue
            val badgeEntry = sportsByChannelId.entries.firstOrNull { it.value.game.id == game.id }
            val resolvedPair = if (badgeEntry != null) {
                badgeEntry.key to (channelNameById[badgeEntry.key] ?: "")
            } else {
                LiveSportsClient.matchGameToChannelsAndApps(game, channels).matchedChannels.firstOrNull()
            }
            alerts.add(
                CrunchTimeAlert(
                    game = game,
                    reason = reason,
                    scoreText = formatScoreText(game),
                    channelId = resolvedPair?.first,
                    channelName = resolvedPair?.second?.takeIf { it.isNotBlank() }
                )
            )
        }
        return alerts.sortedWith(
            compareBy<CrunchTimeAlert> { if (it.channelId != null) 0 else 1 }
                .thenBy {
                    val a = it.game.awayScore.toIntOrNull() ?: 99
                    val h = it.game.homeScore.toIntOrNull() ?: 99
                    kotlin.math.abs(a - h)
                }
        )
    }

    fun buildLiveSportsSwitcherEntries(
        games: List<LiveSportsGame>,
        channels: List<LiveChannel>,
        sportsByChannelId: Map<String, ChannelSportsBadge>
    ): List<LiveSportsChannelEntry> {
        if (games.isEmpty() || channels.isEmpty()) return emptyList()
        val channelNameById = channels.associate { it.streamId to it.name }
        val seenIds = mutableSetOf<String>()
        val entries = mutableListOf<LiveSportsChannelEntry>()
        for (game in games) {
            if (game.state != "in") continue
            if (!seenIds.add(game.id)) continue
            val badgeEntry = sportsByChannelId.entries.firstOrNull { it.value.game.id == game.id }
            val resolvedPair = if (badgeEntry != null) {
                badgeEntry.key to (channelNameById[badgeEntry.key] ?: badgeEntry.key)
            } else {
                LiveSportsClient.matchGameToChannelsAndApps(game, channels).matchedChannels.firstOrNull()
            } ?: continue
            val crunchReason = detectCrunchTimeReason(game)
            entries.add(
                LiveSportsChannelEntry(
                    game = game,
                    scoreText = formatScoreText(game),
                    channelId = resolvedPair.first,
                    channelName = resolvedPair.second,
                    isCrunchTime = crunchReason != null,
                    crunchReason = crunchReason.orEmpty()
                )
            )
        }
        return entries.sortedWith(
            compareBy<LiveSportsChannelEntry> { if (it.isCrunchTime) 0 else 1 }
                .thenBy { it.game.league }
                .thenBy { it.game.startTimeIso }
        )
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
    private val summaryCache = ConcurrentHashMap<String, GameStatsSummary>()

    fun hasLiveGames(): Boolean = _snapshot.value.games.any { it.state == "in" }

    fun getCachedGameStats(eventId: String): GameStatsSummary? {
        val hit = summaryCache[eventId] ?: return null
        val age = nowMsProvider() - hit.fetchedAtMs
        return if (age in 0 until SUMMARY_TTL_MS) hit else null
    }

    suspend fun getGameStatsSummary(game: LiveSportsGame, force: Boolean = false): GameStatsSummary? {
        if (force) {
            summaryCache.remove(game.id)
        } else {
            getCachedGameStats(game.id)?.let { return it }
        }
        val fetched = client.fetchGameSummary(
            league = game.league,
            eventId = game.id,
            fallbackGame = game,
            force = force
        )
        if (fetched != null) {
            if (summaryCache.size >= MAX_SUMMARY_ENTRIES) {
                val oldestKey = summaryCache.entries.minByOrNull { it.value.fetchedAtMs }?.key
                if (oldestKey != null) summaryCache.remove(oldestKey)
            }
            summaryCache[game.id] = fetched
        }
        return fetched
    }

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
                game.homeAbbrev.equals(q, ignoreCase = true) ||
                game.awayAbbrev.equals(q, ignoreCase = true) ||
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
        const val SUMMARY_TTL_MS: Long = 25_000L
        const val MAX_SUMMARY_ENTRIES: Int = 16
        const val MAX_PERSIST_AGE_MS: Long = 2 * 60 * 60_000L
    }
}
