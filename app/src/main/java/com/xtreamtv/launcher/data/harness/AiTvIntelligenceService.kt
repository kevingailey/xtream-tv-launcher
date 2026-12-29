package com.xtreamtv.launcher.data.harness

import com.xtreamtv.launcher.data.assistant.ChatCompletionChoice
import com.xtreamtv.launcher.data.assistant.LocalLlmManager
import com.xtreamtv.launcher.data.assistant.OpenAiAssistantClient
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.VodMovie
import com.xtreamtv.launcher.data.model.VodSeries
import com.xtreamtv.launcher.data.model.WatchHistoryItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.URI
import kotlin.math.abs

@Serializable
data class XRayEntity(
    val name: String,
    val detail: String
)

@Serializable
data class XRayContextResult(
    val title: String,
    val subtitle: String,
    val summary: String,
    val entities: List<XRayEntity> = emptyList(),
    val source: String,
    val usedLlm: Boolean = false,
    val generatedAtMs: Long = 0L,
    val hasFrame: Boolean = false,
    val thumbnailDataUrl: String? = null
)

@Serializable
data class CuratorPick(
    val title: String,
    val subtitle: String,
    val reason: String,
    val kind: String, // "LIVE", "MOVIE", "SERIES"
    val targetId: String,
    val badge: String = ""
)

@Serializable
data class CuratorResult(
    val headline: String,
    val mood: String = "",
    val picks: List<CuratorPick> = emptyList(),
    val source: String,
    val usedLlm: Boolean = false,
    val generatedAtMs: Long = 0L
)

private data class CuratorCandidate(
    val index: Int,
    val pick: CuratorPick,
    val contextLine: String
)

/**
 * On-demand AI context engine for Live X-Ray (#1) and Tonight Curator (#5).
 * Consumes zero idle CPU/RAM and falls back deterministically when no LLM is configured.
 */
class AiTvIntelligenceService(
    private val llmClient: OpenAiAssistantClient,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() }
) {
    private fun canUseRemoteLlm(settings: LauncherSettings): Boolean {
        if (settings.assistantChatModel.isBlank()) return false
        if (settings.assistantChatModel.equals(LocalLlmManager.LOCAL_MODEL_ID, ignoreCase = true)) return false
        if (settings.assistantApiKey.isNotBlank()) return true
        val rawUrl = settings.assistantBaseUrl.trim()
        if (rawUrl.isBlank()) return false
        val host = runCatching { URI(rawUrl).host.orEmpty() }.getOrDefault("").lowercase()
        return host == "localhost" ||
            host.startsWith("127.") ||
            host.startsWith("192.168.") ||
            host.startsWith("10.") ||
            host.startsWith("100.") ||
            host.endsWith(".ts.net") ||
            host.endsWith(".local")
    }

    private suspend fun completePrompt(
        systemPrompt: String,
        userPrompt: String,
        settings: LauncherSettings,
        temperature: Double,
        maxTokens: Int,
        imageDataUrl: String? = null,
        localLlmRunner: (suspend (JsonArray, JsonArray) -> Result<ChatCompletionChoice>)?
    ): Triple<String, String, Boolean>? {
        val visionModel = settings.assistantVisionModel.trim().ifBlank { settings.assistantChatModel }
        val useVisionRemote = !imageDataUrl.isNullOrBlank() &&
            !visionModel.equals(LocalLlmManager.LOCAL_MODEL_ID, ignoreCase = true) &&
            canUseRemoteLlm(settings.copy(assistantChatModel = visionModel))

        if (useVisionRemote) {
            val multimodalMessages = JsonArray(
                listOf(
                    buildJsonObject {
                        put("role", "system")
                        put("content", systemPrompt)
                    },
                    OpenAiAssistantClient.buildUserMessage(userPrompt, imageDataUrl, detail = "low")
                )
            )
            val visionResult = llmClient.chatCompletion(
                baseUrl = settings.assistantBaseUrl,
                apiKey = settings.assistantApiKey,
                model = visionModel,
                messages = multimodalMessages,
                tools = JsonArray(emptyList()),
                temperature = temperature,
                maxTokens = maxTokens
            )
            val visionText = visionResult.getOrNull()?.content?.trim()
            if (!visionText.isNullOrBlank()) {
                return Triple(visionText, "AI", true)
            }
            if (!OpenAiAssistantClient.isUnsupportedVisionError(visionResult.exceptionOrNull())) {
                return null
            }
        }

        val textMessages = JsonArray(
            listOf(
                buildJsonObject {
                    put("role", "system")
                    put("content", systemPrompt)
                },
                OpenAiAssistantClient.buildUserMessage(userPrompt)
            )
        )
        if (settings.assistantChatModel.equals(LocalLlmManager.LOCAL_MODEL_ID, ignoreCase = true) && localLlmRunner != null) {
            val content = localLlmRunner(textMessages, JsonArray(emptyList())).getOrNull()?.content?.trim()
            if (!content.isNullOrBlank()) return Triple(content, "On-Device LFM2", false)
        } else if (canUseRemoteLlm(settings)) {
            val content = llmClient.chatCompletion(
                baseUrl = settings.assistantBaseUrl,
                apiKey = settings.assistantApiKey,
                model = settings.assistantChatModel,
                messages = textMessages,
                tools = JsonArray(emptyList()),
                temperature = temperature,
                maxTokens = maxTokens
            ).getOrNull()?.content?.trim()
            if (!content.isNullOrBlank()) return Triple(content, "AI", false)
        }
        return null
    }

    suspend fun buildLiveXRay(
        title: String,
        subtitle: String,
        description: String,
        cast: String = "",
        director: String = "",
        recentCaptions: String = "",
        sportsLine: String = "",
        frameDataUrl: String? = null,
        settings: LauncherSettings,
        localLlmRunner: (suspend (JsonArray, JsonArray) -> Result<ChatCompletionChoice>)? = null
    ): XRayContextResult {
        val nowMs = nowMsProvider()
        val safeTitle = title.ifBlank { "Now Playing" }
        val cleanCaptions = recentCaptions.trim().takeLast(2_000)
        val cleanDesc = description.trim().take(600)

        val prompt = buildString {
            appendLine("Title: $safeTitle")
            if (subtitle.isNotBlank()) appendLine("Channel/Context: $subtitle")
            if (cleanDesc.isNotBlank()) appendLine("Guide Info: $cleanDesc")
            if (director.isNotBlank()) appendLine("Director: $director")
            if (cast.isNotBlank()) appendLine("Cast: $cast")
            if (sportsLine.isNotBlank()) appendLine("Live Game Context: $sportsLine")
            if (cleanCaptions.isNotBlank()) appendLine("Recent Captions (last ~45-90s): $cleanCaptions")
            if (!frameDataUrl.isNullOrBlank()) {
                appendLine("A live video frame is attached. Read any visible lower-thirds, chyrons, scorebugs, jerseys, logos, or faces.")
            }
            appendLine()
            appendLine("Respond ONLY in this exact plain-text format (no markdown):")
            appendLine("SUMMARY: <2 crisp sentences explaining what is happening right now>")
            appendLine("ENTITY: <Name or Topic> | <1 concise line of context>")
            appendLine("Include up to 4 ENTITY lines for key people, teams, places, or topics visible or mentioned.")
        }

        val llmOut = completePrompt(
            systemPrompt = "You are a concise TV X-Ray assistant. Give viewers instant context on who and what is on screen without fluff or markdown.",
            userPrompt = prompt,
            settings = settings,
            temperature = 0.2,
            maxTokens = 260,
            imageDataUrl = frameDataUrl,
            localLlmRunner = localLlmRunner
        )

        if (llmOut != null) {
            val (raw, label, usedFrame) = llmOut
            val lines = raw.lines().map { it.trim() }.filter { it.isNotBlank() }
            val summary = lines.firstOrNull { it.startsWith("SUMMARY:", ignoreCase = true) }
                ?.substringAfter(':')?.trim()
                ?: lines.firstOrNull { !it.startsWith("ENTITY:", ignoreCase = true) }.orEmpty()
            val entities = lines.filter { it.startsWith("ENTITY:", ignoreCase = true) }
                .mapNotNull { line ->
                    val body = line.substringAfter(':').trim()
                    val name = body.substringBefore('|').trim()
                    val detail = body.substringAfter('|', "").trim()
                    if (name.isBlank()) null else XRayEntity(name, detail)
                }
                .take(4)

            if (summary.isNotBlank()) {
                val sourceLabel = when {
                    usedFrame && cleanCaptions.isNotBlank() -> "Screen + AI CC + $label"
                    usedFrame -> "Screen + $label"
                    cleanCaptions.isNotBlank() -> "AI CC + $label"
                    else -> "Guide + $label"
                }
                return XRayContextResult(
                    title = safeTitle,
                    subtitle = subtitle,
                    summary = summary,
                    entities = entities,
                    source = sourceLabel,
                    usedLlm = true,
                    generatedAtMs = nowMs,
                    hasFrame = usedFrame,
                    thumbnailDataUrl = if (usedFrame) frameDataUrl else null
                )
            }
        }

        // Deterministic offline fallback
        val entities = mutableListOf<XRayEntity>()
        if (director.isNotBlank()) {
            entities.add(XRayEntity(director.trim(), "Director"))
        }
        if (cast.isNotBlank()) {
            cast.split(",").map { it.trim() }.filter { it.isNotBlank() }.take(3).forEach { actor ->
                entities.add(XRayEntity(actor, "Cast"))
            }
        }
        if (entities.size < 4 && cleanCaptions.isNotBlank()) {
            extractMentionedEntities(cleanCaptions, safeTitle)
                .filterNot { name -> entities.any { it.name.equals(name, ignoreCase = true) } }
                .take(4 - entities.size)
                .forEach { name ->
                    entities.add(XRayEntity(name, "Mentioned in captions"))
                }
        }

        val summary = buildString {
            if (sportsLine.isNotBlank()) {
                append(sportsLine)
                if (!sportsLine.endsWith(".")) append(".")
                append(" ")
            }
            if (cleanDesc.isNotBlank()) {
                append(cleanDesc)
            } else if (cleanCaptions.isNotBlank()) {
                append("Recent dialogue: \"${cleanCaptions.takeLast(220)}\"")
            } else {
                append("Watching $safeTitle. Turn on AI CC or configure an LLM API in Settings for richer live context.")
            }
        }.trim()

        return XRayContextResult(
            title = safeTitle,
            subtitle = subtitle,
            summary = summary,
            entities = entities.take(4),
            source = if (cleanCaptions.isNotBlank()) "Captions + Guide" else "Guide Info",
            usedLlm = false,
            generatedAtMs = nowMs
        )
    }

    suspend fun curateTonight(
        channels: List<LiveChannel>,
        favoriteIds: Set<String>,
        sportsGames: List<LiveSportsGame>,
        sportsByChannelId: Map<String, ChannelSportsBadge>,
        watchHistory: List<WatchHistoryItem>,
        movies: List<VodMovie>,
        series: List<VodSeries>,
        moodPrompt: String = "",
        settings: LauncherSettings,
        localLlmRunner: (suspend (JsonArray, JsonArray) -> Result<ChatCompletionChoice>)? = null
    ): CuratorResult {
        val nowMs = nowMsProvider()
        val mood = moodPrompt.trim()
        val moodLower = mood.lowercase()
        val watchedIds = watchHistory.map { it.mediaId }.toSet()

        val candidates = buildCuratorCandidates(
            channels = channels,
            favoriteIds = favoriteIds,
            sportsGames = sportsGames,
            sportsByChannelId = sportsByChannelId,
            watchedIds = watchedIds,
            movies = movies,
            series = series,
            moodLower = moodLower
        )

        if (candidates.isEmpty()) {
            return CuratorResult(
                headline = "Tonight's Picks",
                mood = mood,
                picks = emptyList(),
                source = "Empty Catalog",
                usedLlm = false,
                generatedAtMs = nowMs
            )
        }

        val prompt = buildString {
            appendLine("Viewer mood/request: ${mood.ifBlank { "Best things to watch right now" }}")
            appendLine("Candidates (choose up to 5 by index number ONLY):")
            candidates.forEach { c ->
                appendLine("[${c.index}] ${c.contextLine}")
            }
            appendLine()
            appendLine("Respond ONLY with up to 5 lines in this exact format (no markdown):")
            appendLine("PICK: <index> | <short punchy 1-line pitch>")
        }

        val llmOut = completePrompt(
            systemPrompt = "You are a sharp TV curator recommending what to watch right now. Only pick from the provided index numbers. Keep each pitch under 12 words.",
            userPrompt = prompt,
            settings = settings,
            temperature = 0.3,
            maxTokens = 320,
            localLlmRunner = localLlmRunner
        )

        val candidateMap = candidates.associateBy { it.index }
        if (llmOut != null) {
            val (raw, label, _) = llmOut
            val picks = raw.lines()
                .map { it.trim() }
                .filter { it.startsWith("PICK:", ignoreCase = true) }
                .mapNotNull { line ->
                    val body = line.substringAfter(':').trim()
                    val idxStr = body.substringBefore('|').trim().filter { it.isDigit() }
                    val idx = idxStr.toIntOrNull() ?: return@mapNotNull null
                    val reason = body.substringAfter('|', "").trim()
                    val cand = candidateMap[idx] ?: return@mapNotNull null
                    cand.pick.copy(reason = reason.ifBlank { cand.pick.reason })
                }
                .distinctBy { "${it.kind}_${it.targetId}" }
                .take(5)

            if (picks.isNotEmpty()) {
                return CuratorResult(
                    headline = if (mood.isBlank()) "What to Watch Right Now" else "Picks · $mood",
                    mood = mood,
                    picks = picks,
                    source = "Curated by $label",
                    usedLlm = true,
                    generatedAtMs = nowMs
                )
            }
        }

        return CuratorResult(
            headline = if (mood.isBlank()) "What to Watch Right Now" else "Picks · $mood",
            mood = mood,
            picks = candidates.take(5).map { it.pick },
            source = "Smart Local Picks",
            usedLlm = false,
            generatedAtMs = nowMs
        )
    }

    private fun buildCuratorCandidates(
        channels: List<LiveChannel>,
        favoriteIds: Set<String>,
        sportsGames: List<LiveSportsGame>,
        sportsByChannelId: Map<String, ChannelSportsBadge>,
        watchedIds: Set<String>,
        movies: List<VodMovie>,
        series: List<VodSeries>,
        moodLower: String
    ): List<CuratorCandidate> {
        val out = mutableListOf<CuratorCandidate>()
        var nextIdx = 1
        val prefersSports = moodLower.contains("sport") || moodLower.contains("game")
        val prefersRelaxing = moodLower.contains("relax") || moodLower.contains("chill") || moodLower.contains("comedy")
        val prefersAction = moodLower.contains("action") || moodLower.contains("thriller")
        val prefersQuick = moodLower.contains("quick") || moodLower.contains("short")

        val liveRanked = channels.sortedByDescending { ch ->
            var score = 0
            val badge = sportsByChannelId[ch.streamId]
            if (badge != null) {
                score += if (badge.isLive) 80 else 35
                if (prefersSports) score += 60
                if (badge.isLive && isCloseGame(badge.scoreText)) score += 30
            }
            if (ch.streamId in favoriteIds) score += 45
            val curTitle = ch.currentProgram?.title.orEmpty()
            if (curTitle.isNotBlank()) score += 20
            if (moodLower.isNotBlank() && (ch.name.lowercase().contains(moodLower) || curTitle.lowercase().contains(moodLower))) {
                score += 40
            }
            if (prefersQuick && ch.currentProgram != null) {
                val rem = ch.currentProgram.remainingMinutes()
                if (rem in 5..35) score += 25
            }
            score
        }.take(8)

        for (ch in liveRanked) {
            val badge = sportsByChannelId[ch.streamId]
            val progTitle = ch.currentProgram?.title?.takeIf { it.isNotBlank() }
            val defaultReason = when {
                badge?.isLive == true -> "${badge.scoreText} · ${badge.game.statusDetail.ifBlank { "Live now" }}"
                ch.streamId in favoriteIds && progTitle != null -> "Favorite channel · ${ch.currentProgram.remainingMinutes()}m left"
                progTitle != null -> "Live now · ${ch.currentProgram.remainingMinutes()}m left"
                else -> "Live broadcast on ${ch.name}"
            }
            val pick = CuratorPick(
                title = progTitle ?: ch.name,
                subtitle = ch.name,
                reason = defaultReason,
                kind = "LIVE",
                targetId = ch.streamId,
                badge = if (badge?.isLive == true) "LIVE GAME" else "LIVE"
            )
            val ctx = "LIVE | ${pick.title} on ${ch.name}" +
                (badge?.let { " | Game: ${it.scoreText} (${it.game.statusDetail})" }.orEmpty()) +
                (if (ch.streamId in favoriteIds) " | Favorite" else "")
            out.add(CuratorCandidate(nextIdx++, pick, ctx))
        }

        // Also surface top live game if unmatched by channel list
        if (prefersSports && out.none { it.pick.badge == "LIVE GAME" }) {
            sportsGames.firstOrNull { it.state == "in" }?.let { game ->
                val matchCh = channels.firstOrNull { ch ->
                    val b = game.broadcasts.firstOrNull()?.lowercase().orEmpty()
                    b.isNotBlank() && ch.name.lowercase().contains(b)
                }
                if (matchCh != null && out.none { it.pick.targetId == matchCh.streamId }) {
                    val pick = CuratorPick(
                        title = "${game.awayAbbrev} vs ${game.homeAbbrev}",
                        subtitle = matchCh.name,
                        reason = "${game.league} · ${SportsEpgEnricher.formatScoreText(game)} (${game.statusDetail})",
                        kind = "LIVE",
                        targetId = matchCh.streamId,
                        badge = "LIVE GAME"
                    )
                    out.add(0, CuratorCandidate(nextIdx++, pick, "LIVE GAME | ${pick.title} | ${pick.reason}"))
                }
            }
        }

        val movieRanked = movies
            .filter { it.streamId !in watchedIds }
            .sortedByDescending { m ->
                var score = parseRating(m.rating) * 10
                val genre = m.genre.orEmpty().lowercase()
                if (prefersAction && (genre.contains("action") || genre.contains("thriller") || genre.contains("sci"))) score += 35
                if (prefersRelaxing && (genre.contains("comedy") || genre.contains("family") || genre.contains("anim"))) score += 35
                if (moodLower.isNotBlank() && (genre.contains(moodLower) || m.name.lowercase().contains(moodLower))) score += 45
                score
            }
            .take(4)

        for (m in movieRanked) {
            val sub = listOfNotNull(m.genre?.substringBefore(','), m.rating?.takeIf { it.isNotBlank() }?.let { "★ $it" })
                .joinToString(" · ")
                .ifBlank { "On Demand Movie" }
            val pick = CuratorPick(
                title = m.name,
                subtitle = sub,
                reason = m.plot?.take(72)?.trim().orEmpty().ifBlank { "Top-rated movie ready to stream" },
                kind = "MOVIE",
                targetId = m.streamId,
                badge = "MOVIE"
            )
            out.add(CuratorCandidate(nextIdx++, pick, "MOVIE | ${m.name} | $sub"))
        }

        val seriesRanked = series
            .filter { it.seriesId !in watchedIds }
            .sortedByDescending { s ->
                var score = parseRating(s.rating) * 10
                val genre = s.genre.orEmpty().lowercase()
                if (prefersQuick && genre.contains("comedy")) score += 30
                if (prefersRelaxing && (genre.contains("comedy") || genre.contains("doc"))) score += 35
                if (prefersAction && (genre.contains("action") || genre.contains("crime") || genre.contains("drama"))) score += 30
                if (moodLower.isNotBlank() && (genre.contains(moodLower) || s.name.lowercase().contains(moodLower))) score += 45
                score
            }
            .take(4)

        for (s in seriesRanked) {
            val sub = listOfNotNull(s.genre?.substringBefore(','), s.rating?.takeIf { it.isNotBlank() }?.let { "★ $it" })
                .joinToString(" · ")
                .ifBlank { "On Demand Series" }
            val pick = CuratorPick(
                title = s.name,
                subtitle = sub,
                reason = s.plot?.take(72)?.trim().orEmpty().ifBlank { "Popular series ready to binge" },
                kind = "SERIES",
                targetId = s.seriesId,
                badge = "SERIES"
            )
            out.add(CuratorCandidate(nextIdx++, pick, "SERIES | ${s.name} | $sub"))
        }

        return out
    }

    private fun isCloseGame(scoreText: String): Boolean {
        val nums = Regex("""\b(\d{1,3})\b""").findAll(scoreText).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
        return nums.size >= 2 && abs(nums[0] - nums[1]) <= 7
    }

    private fun parseRating(raw: String?): Int {
        val v = raw?.trim()?.toDoubleOrNull() ?: return 0
        return (v * 10.0).toInt().coerceIn(0, 100)
    }

    private fun extractMentionedEntities(text: String, excludeTitle: String): List<String> {
        val pattern = Regex("""\b([A-Z][a-z]{2,}(?:\s+[A-Z][a-z]{2,}){1,2})\b""")
        val skip = setOf("Right Now", "Thank You", "Good Morning", "Good Evening", "Coming Up", "Welcome Back")
        val counts = linkedMapOf<String, Int>()
        for (match in pattern.findAll(text)) {
            val candidate = match.groupValues[1].trim()
            if (candidate in skip || candidate.equals(excludeTitle, ignoreCase = true)) continue
            counts[candidate] = (counts[candidate] ?: 0) + 1
        }
        return counts.entries.sortedByDescending { it.value }.map { it.key }.take(4)
    }
}
