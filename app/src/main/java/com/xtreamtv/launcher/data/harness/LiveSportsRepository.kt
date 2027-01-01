package com.xtreamtv.launcher.data.harness

import androidx.compose.runtime.Immutable
import com.xtreamtv.launcher.data.model.ChannelEpgData
import com.xtreamtv.launcher.data.model.FullscreenPlaybackTarget
import com.xtreamtv.launcher.data.model.LiveChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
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

    private val dedicatedSportsNetworksUpper = dedicatedSportsNetworks.map { it.uppercase() }
    private val generalBroadcastNetworksUpper = generalBroadcastNetworks.map { it.uppercase() }
    private val broadcastSplitRegex = Regex("""[/,|;]+""")
    private val streamingOnlyMarkers = listOf(
        "+", "PLUS", " APP", "LEAGUE PASS", ".TV", "PEACOCK", "PRIME",
        "PARAMOUNT", "MAX", "DISNEY", "HULU", "NETFLIX", "APPLE TV",
        "DEPORTES", "NEWS"
    )
    private val espnSubNetworkExclusions = listOf(
        "ESPN2", "ESPN 2", "ESPNU", "ESPN U", "ESPN3", "ESPN 3", "ESPN+",
        "ESPN PLUS", "ESPN NEWS", "ESPNEWS", "ESPN DEPORTES", "ESPN CLASSIC", "ESPN GOAL"
    )
    private val networkTokenRegexCache = ConcurrentHashMap<String, Regex>()

    private fun networkBoundaryRegex(netUpper: String): Regex {
        networkTokenRegexCache[netUpper]?.let { return it }
        val compiled = Regex("""(?<![A-Z0-9])${Regex.escape(netUpper)}(?![A-Z0-9])""")
        if (networkTokenRegexCache.size < 128) {
            networkTokenRegexCache[netUpper] = compiled
        }
        return compiled
    }

    internal fun isStreamingOnlyBroadcast(partUpper: String): Boolean {
        val trimmed = partUpper.trim()
        if (trimmed.isEmpty()) return true
        return streamingOnlyMarkers.any { trimmed.contains(it) } || trimmed == "APP" || trimmed == "ESPN3"
    }

    internal fun broadcastMatchesLinearNetwork(rawBroadcast: String, netUpper: String): Boolean {
        val parts = rawBroadcast.split(broadcastSplitRegex)
        for (rawPart in parts) {
            val partUpper = rawPart.trim().uppercase()
            if (isStreamingOnlyBroadcast(partUpper)) continue
            if (partUpper == netUpper) return true
        }
        return false
    }

    internal fun channelMatchesLinearNetwork(chNameUpper: String, netUpper: String): Boolean {
        if (!networkBoundaryRegex(netUpper).containsMatchIn(chNameUpper)) return false
        if (netUpper == "ESPN") {
            if (espnSubNetworkExclusions.any { chNameUpper.contains(it) }) return false
        }
        if (netUpper in generalBroadcastNetworksUpper) {
            if (chNameUpper.contains("$netUpper NEWS") || chNameUpper.contains("$netUpper SPORTS") || chNameUpper.contains("${netUpper}N")) {
                return false
            }
        }
        return true
    }

    private val sportCaptionCues: Map<String, Set<String>> = mapOf(
        "FOOTBALL" to setOf(
            "touchdown", "quarterback", "yard line", "first down", "second down", "third down",
            "fourth down", "interception", "fumble", "completion", "incomplete pass", "field goal",
            "punt", "kickoff", "sack", "line of scrimmage", "bowl game", "end zone", "keeps the drive",
            "arm talent", "rush", "rushing", "passing"
        ),
        "HOCKEY" to setOf(
            "power play", "hat trick", "puck", "icing", "faceoff", "face-off", "goalie",
            "slap shot", "wrist shot", "blue line", "crease", "penalty box", "short-handed",
            "shorthanded", "empty net", "cross-check", "breakaway", "period", "skater"
        ),
        "BASKETBALL" to setOf(
            "three-pointer", "three pointer", "3-pointer", "free throw", "rebound", "dunk",
            "layup", "jump shot", "travelling", "traveling", "shot clock", "paint", "pick and roll",
            "fast break", "double-double", "triple-double", "foul trouble", "tip-off"
        ),
        "BASEBALL" to setOf(
            "home run", "strikeout", "double play", "inning", "pitcher", "batter", "base hit",
            "walk-off", "grand slam", "bullpen", "fastball", "slider", "curveball", "ground out",
            "fly ball", "bunt", "stolen base", "loaded bases", "umpire"
        ),
        "SOCCER" to setOf(
            "offside", "corner kick", "penalty kick", "yellow card", "red card", "keeper",
            "goalkeeper", "striker", "midfielder", "crossbar", "free kick", "header", "stoppage time",
            "nil-nil", "clean sheet"
        )
    )

    private fun leagueSportFamily(league: String): String? = when (league.trim().uppercase()) {
        "NFL", "NCAAF" -> "FOOTBALL"
        "NHL" -> "HOCKEY"
        "NBA", "NCAAB" -> "BASKETBALL"
        "MLB" -> "BASEBALL"
        "MLS", "EPL" -> "SOCCER"
        else -> null
    }

    internal fun captionsContradictLeague(recentCaptions: String, league: String): Boolean {
        val clean = recentCaptions.trim().lowercase()
        if (clean.length < 24) return false
        val targetFamily = leagueSportFamily(league) ?: return false
        val targetHits = sportCaptionCues[targetFamily].orEmpty().count { clean.contains(it) }
        if (targetHits > 0) return false
        for ((family, cues) in sportCaptionCues) {
            if (family == targetFamily) continue
            val hits = cues.count { clean.contains(it) }
            if (hits >= 2) return true
        }
        return false
    }

    private class ChannelSearchMeta(
        val channel: LiveChannel,
        val nameUpper: String,
        val progTitleLower: String,
        val progDescLower: String,
        val epgLooksSports: Boolean
    )

    fun buildChannelSportsMap(
        games: List<LiveSportsGame>,
        channels: List<LiveChannel>,
        epgByStreamId: Map<String, ChannelEpgData> = emptyMap()
    ): Map<String, ChannelSportsBadge> {
        if (games.isEmpty() || channels.isEmpty()) return emptyMap()
        val activeGames = games
            .filter { it.state == "in" || it.state == "pre" }
            .sortedBy { if (it.state == "in") 0 else 1 }
        if (activeGames.isEmpty()) return emptyMap()

        // Precompute normalized channel metadata once per call (avoids O(games * channels) String allocations)
        val metas = ArrayList<ChannelSearchMeta>(channels.size)
        val dedicatedNetToChannels = HashMap<String, MutableList<ChannelSearchMeta>>(dedicatedSportsNetworksUpper.size)
        val generalNetToChannels = HashMap<String, MutableList<ChannelSearchMeta>>(generalBroadcastNetworksUpper.size)
        val epgMetaList = ArrayList<ChannelSearchMeta>()

        for (ch in channels) {
            val curProg = ch.resolvedCurrentProgram(epgByStreamId)
            val titleLower = curProg?.title.orEmpty().lowercase()
            val descLower = curProg?.description.orEmpty().lowercase()
            val nameUpper = ch.name.uppercase()
            val epgLooksSports = titleLower.isBlank() || sportsHintKeywords.any { titleLower.contains(it) }
            val meta = ChannelSearchMeta(ch, nameUpper, titleLower, descLower, epgLooksSports)
            metas.add(meta)
            if (titleLower.isNotBlank() || descLower.isNotBlank()) {
                epgMetaList.add(meta)
            }
            for (net in dedicatedSportsNetworksUpper) {
                if (channelMatchesLinearNetwork(nameUpper, net)) {
                    dedicatedNetToChannels.getOrPut(net) { ArrayList() }.add(meta)
                }
            }
            if (epgLooksSports) {
                for (net in generalBroadcastNetworksUpper) {
                    if (channelMatchesLinearNetwork(nameUpper, net)) {
                        generalNetToChannels.getOrPut(net) { ArrayList() }.add(meta)
                    }
                }
            }
        }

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

            // 1. High-confidence EPG team match (only scans channels that actually have EPG text)
            if (homeLower != null || awayLower != null) {
                for (meta in epgMetaList) {
                    val existing = result[meta.channel.streamId]
                    if (existing != null && existing.isLive) continue
                    if (existing != null && !isLive) continue
                    val hitHome = homeLower != null && (meta.progTitleLower.contains(homeLower) || meta.progDescLower.contains(homeLower))
                    val hitAway = awayLower != null && (meta.progTitleLower.contains(awayLower) || meta.progDescLower.contains(awayLower))
                    if (hitHome || hitAway) {
                        result[meta.channel.streamId] = epgBadge
                    }
                }
            }

            if (isLive && game.broadcasts.isNotEmpty()) {
                // 2. Dedicated sports broadcast network match (strict linear token, ignores ESPN+/Apps)
                for (net in dedicatedSportsNetworksUpper) {
                    val candidates = dedicatedNetToChannels[net] ?: continue
                    if (game.broadcasts.any { broadcastMatchesLinearNetwork(it, net) }) {
                        for (meta in candidates) {
                            val existing = result[meta.channel.streamId]
                            if (existing != null && existing.isLive) continue
                            result[meta.channel.streamId] = broadcastBadge
                        }
                    }
                }
                // 3. General broadcast network match ONLY when EPG is blank or sports-related
                for (net in generalBroadcastNetworksUpper) {
                    val candidates = generalNetToChannels[net] ?: continue
                    if (game.broadcasts.any { broadcastMatchesLinearNetwork(it, net) }) {
                        for (meta in candidates) {
                            val existing = result[meta.channel.streamId]
                            if (existing != null && existing.isLive) continue
                            result[meta.channel.streamId] = broadcastBadge
                        }
                    }
                }
            }
        }
        return result
    }

    fun resolvePlayingGame(
        target: FullscreenPlaybackTarget,
        games: List<LiveSportsGame>,
        sportsByChannelId: Map<String, ChannelSportsBadge>,
        recentCaptions: String = "",
        epgByStreamId: Map<String, ChannelEpgData> = emptyMap()
    ): MatchedPlayingGame? {
        if (target is FullscreenPlaybackTarget.Movie || target is FullscreenPlaybackTarget.Episode) {
            return null
        }

        // Tier 1: Live channel EPG / Broadcast badge, then post-game EPG match
        if (target is FullscreenPlaybackTarget.Live) {
            sportsByChannelId[target.channel.streamId]?.let { badge ->
                if (badge.matchSource == "EPG") {
                    return MatchedPlayingGame(badge.game, badge.matchSource)
                }
                // Heuristic "Broadcast" badge: prefer strong caption team match or reject if sport contradicts captions
                if (recentCaptions.isNotBlank()) {
                    matchCaptionsToGame(recentCaptions, games)?.let { ccGame ->
                        return MatchedPlayingGame(ccGame, "AI CC")
                    }
                    if (captionsContradictLeague(recentCaptions, badge.game.league)) {
                        return null
                    }
                }
                return MatchedPlayingGame(badge.game, badge.matchSource)
            }
            val curProg = target.channel.resolvedCurrentProgram(epgByStreamId)
            val title = curProg?.title.orEmpty()
            val desc = curProg?.description.orEmpty()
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
    private val _snapshot = MutableStateFlow(SportsBoardSnapshot())
    val snapshot: StateFlow<SportsBoardSnapshot> = _snapshot.asStateFlow()
    private val summaryCache = ConcurrentHashMap<String, GameStatsSummary>()
    @Volatile
    private var lastPersistAtMs: Long = 0L

    suspend fun loadPersistedAsync() = withContext(Dispatchers.IO) {
        if (_snapshot.value.games.isNotEmpty()) return@withContext
        val loaded = loadPersistedSnapshot()
        if (loaded.games.isNotEmpty()) {
            lastPersistAtMs = loaded.updatedAtMs
            _snapshot.value = loaded
        }
    }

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
            persistSnapshot(next, force = false)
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

    private suspend fun persistSnapshot(snap: SportsBoardSnapshot, force: Boolean = false) {
        val file = cacheFile ?: return
        val now = nowMsProvider()
        if (!force && lastPersistAtMs > 0L && (now - lastPersistAtMs) < MIN_PERSIST_INTERVAL_MS) {
            return
        }
        withContext(Dispatchers.IO) {
            runCatching {
                file.parentFile?.mkdirs()
                val tmp = File(file.parentFile, "${file.name}.tmp")
                tmp.writeText(json.encodeToString(PersistedSportsCache(updatedAtMs = snap.updatedAtMs, games = snap.games)))
                tmp.renameTo(file)
                lastPersistAtMs = now
            }
        }
    }

    companion object {
        const val FRESH_TTL_MS: Long = 45_000L
        const val SUMMARY_TTL_MS: Long = 25_000L
        const val MAX_SUMMARY_ENTRIES: Int = 16
        const val MAX_PERSIST_AGE_MS: Long = 2 * 60 * 60_000L
        const val MIN_PERSIST_INTERVAL_MS: Long = 5 * 60_000L
    }
}
