package com.xtreamtv.launcher.data.harness

import com.xtreamtv.launcher.data.assistant.ChatCompletionChoice
import com.xtreamtv.launcher.data.assistant.LocalLlmManager
import com.xtreamtv.launcher.data.assistant.OpenAiAssistantClient
import com.xtreamtv.launcher.data.model.ChannelEpgData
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

internal enum class BroadcastKind {
    LIVE_SPORTS,
    LIVE_EVENT,
    INTERESTING_REPLAY,
    SPORTS_RERUN,
    STANDARD
}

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
        localVisionReady: Boolean = false,
        preferLocalOnly: Boolean = false,
        forceCloud: Boolean = false,
        localLlmRunner: (suspend (JsonArray, JsonArray) -> Result<ChatCompletionChoice>)?
    ): Triple<String, String, Boolean>? {
        val textMessages = JsonArray(
            listOf(
                buildJsonObject {
                    put("role", "system")
                    put("content", systemPrompt)
                },
                OpenAiAssistantClient.buildUserMessage(userPrompt)
            )
        )
        if (preferLocalOnly) {
            if (localLlmRunner == null) return null
            val content = localLlmRunner(textMessages, JsonArray(emptyList())).getOrNull()?.content?.trim()
            if (!content.isNullOrBlank()) {
                return Triple(content, "On-Device AI", false)
            }
            return null
        }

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

        if (!forceCloud && settings.assistantChatModel.equals(LocalLlmManager.LOCAL_MODEL_ID, ignoreCase = true) && localLlmRunner != null) {
            val useLocalFrame = !imageDataUrl.isNullOrBlank() && localVisionReady
            val localMsgs = if (useLocalFrame) {
                JsonArray(
                    listOf(
                        buildJsonObject {
                            put("role", "system")
                            put("content", systemPrompt)
                        },
                        OpenAiAssistantClient.buildUserMessage(userPrompt, imageDataUrl, detail = "low")
                    )
                )
            } else {
                textMessages
            }
            val content = localLlmRunner(localMsgs, JsonArray(emptyList())).getOrNull()?.content?.trim()
            if (!content.isNullOrBlank()) {
                return Triple(content, if (useLocalFrame) "On-Device LFM2.5-VL" else "On-Device LFM2", useLocalFrame)
            }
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
            if (forceCloud && localLlmRunner != null) {
                val fallback = localLlmRunner(textMessages, JsonArray(emptyList())).getOrNull()?.content?.trim()
                if (!fallback.isNullOrBlank()) return Triple(fallback, "On-Device AI", false)
            }
        } else if (forceCloud && localLlmRunner != null) {
            val fallback = localLlmRunner(textMessages, JsonArray(emptyList())).getOrNull()?.content?.trim()
            if (!fallback.isNullOrBlank()) return Triple(fallback, "On-Device AI", false)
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
        soulProfile: SoulProfile? = null,
        localVisionReady: Boolean = false,
        preferLocalOnly: Boolean = false,
        forceCloud: Boolean = false,
        localLlmRunner: (suspend (JsonArray, JsonArray) -> Result<ChatCompletionChoice>)? = null
    ): XRayContextResult {
        val nowMs = nowMsProvider()
        val safeTitle = title.ifBlank { "Now Playing" }
        val cleanCaptions = recentCaptions.trim().takeLast(if (preferLocalOnly) 220 else 2_800)
        val cleanDesc = description.trim().take(if (preferLocalOnly) 180 else 600)
        val soulDigest = if (preferLocalOnly) "" else soulProfile?.takeIf { !it.isEmpty }?.toCompactDigest(300).orEmpty()

        val prompt = buildString {
            appendLine("Title: $safeTitle")
            if (subtitle.isNotBlank()) appendLine("Channel/Context: $subtitle")
            if (soulDigest.isNotBlank()) appendLine("Viewer profile: $soulDigest")
            if (cleanDesc.isNotBlank()) appendLine("Guide Info: $cleanDesc")
            if (director.isNotBlank()) appendLine("Director: $director")
            if (cast.isNotBlank()) appendLine("Cast: $cast")
            if (sportsLine.isNotBlank()) appendLine("Live Game Context: $sportsLine")
            if (cleanCaptions.isNotBlank()) appendLine("Recent Captions: $cleanCaptions")
            if (!preferLocalOnly && !frameDataUrl.isNullOrBlank()) {
                appendLine("A live video frame is attached. Read any visible lower-thirds, chyrons, scorebugs, jerseys, logos, or faces.")
            }
            appendLine()
            if (preferLocalOnly) {
                appendLine("Plain text only:")
                appendLine("SUMMARY: <1-2 crisp sentences on what is on now>")
                appendLine("ENTITY: <Name> | <short detail> (max 2 lines)")
            } else {
                appendLine("Respond ONLY in this exact plain-text format (no markdown):")
                appendLine("SUMMARY: <2 crisp sentences explaining what is happening right now>")
                appendLine("ENTITY: <Name or Topic> | <1 concise line of context>")
                appendLine("Include up to 4 ENTITY lines for key people, teams, places, or topics visible or mentioned.")
            }
        }

        val llmOut = completePrompt(
            systemPrompt = if (preferLocalOnly) {
                "Explain what is currently on in 1-2 complete plain-text sentences using the guide info and captions. Do not invent visual details unless an image is provided."
            } else {
                "You are a concise TV X-Ray assistant. Give viewers instant context on who and what is on screen without fluff or markdown."
            },
            userPrompt = prompt,
            settings = settings,
            temperature = 0.2,
            maxTokens = if (preferLocalOnly) 96 else 260,
            imageDataUrl = if (preferLocalOnly) null else frameDataUrl,
            localVisionReady = localVisionReady && !preferLocalOnly,
            preferLocalOnly = preferLocalOnly,
            forceCloud = forceCloud,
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

            if (summary.isNotBlank() && (!preferLocalOnly || !CatchMeUpService.isLowQualitySummary(summary))) {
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
        soulProfile: SoulProfile? = null,
        epgByStreamId: Map<String, ChannelEpgData> = emptyMap(),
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
            moodLower = moodLower,
            soulProfile = soulProfile,
            epgByStreamId = epgByStreamId,
            nowMs = nowMs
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

        val soulDigest = soulProfile?.takeIf { !it.isEmpty }?.toCompactDigest(400).orEmpty()
        val curatorGuidance = soulProfile?.curatorGuidanceText(400).orEmpty()
            .ifBlank { DEFAULT_CURATOR_GUIDANCE }
        val prompt = buildString {
            appendLine("Viewer mood/request: ${mood.ifBlank { "Best things to watch right now" }}")
            if (soulDigest.isNotBlank()) appendLine("Viewer profile (SOUL.md): $soulDigest")
            appendLine("For You guidance (from SOUL.md): $curatorGuidance")
            appendLine("Candidates (choose up to 5 by index number ONLY):")
            candidates.forEach { c ->
                appendLine("[${c.index}] ${c.contextLine}")
            }
            appendLine()
            appendLine("Respond ONLY with up to 5 lines in this exact format (no markdown):")
            appendLine("PICK: <index> | <short punchy 1-line pitch>")
        }

        val llmOut = completePrompt(
            systemPrompt = "You are a sharp TV curator recommending what to watch right now. Follow the For You guidance closely: prioritize LIVE SPORTS and LIVE EVENT broadcasts first, skip routine SPORTS RERUN entries unless nothing live fits, and only pick an INTERESTING REPLAY if it is a notable matchup or involves a favorite team. Use EPG descriptions and upcoming shows to write sharper pitches. Only pick from the provided index numbers. Keep each pitch under 12 words.",
            userPrompt = prompt,
            settings = settings,
            temperature = 0.3,
            maxTokens = 160,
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

    internal fun classifyEpgBroadcast(
        channel: LiveChannel,
        badge: ChannelSportsBadge?,
        soulProfile: SoulProfile? = null,
        epgByStreamId: Map<String, ChannelEpgData> = emptyMap()
    ): BroadcastKind {
        val curProg = channel.resolvedCurrentProgram(epgByStreamId)
        val epgTitle = curProg?.title.orEmpty()
        val epgDesc = curProg?.description.orEmpty()
        val epgText = "$epgTitle $epgDesc".lowercase()
        val chNameLower = channel.name.lowercase()
        val fullHay = "$chNameLower $epgText"

        val hasHardRerunMarker = hardRerunRegex.containsMatchIn(epgText)
        val hasSoftRerunMarker = softRerunRegex.containsMatchIn(epgText)
        val isSportsChannel = sportsChannelRegex.containsMatchIn(chNameLower)
        val hasSportsKeywords = sportsKeywordRegex.containsMatchIn(epgText)
        val isSports = badge != null || isSportsChannel || hasSportsKeywords
        val hasOldYearRef = oldYearRegex.containsMatchIn(epgText)
        val isRerun = hasHardRerunMarker ||
            (badge?.isLive != true && (hasSoftRerunMarker || (isSports && hasOldYearRef)))

        if (isRerun) {
            if (!isSports) return BroadcastKind.STANDARD
            val favTeamMatch = (badge != null && soulProfile?.matchesTeam(badge.game) == true) ||
                matchesSoulTeamText(fullHay, soulProfile)
            val hasNotableStakes = notableReplayRegex.containsMatchIn(epgText)
            return if (favTeamMatch || hasNotableStakes) {
                BroadcastKind.INTERESTING_REPLAY
            } else {
                BroadcastKind.SPORTS_RERUN
            }
        }

        if (badge?.isLive == true) return BroadcastKind.LIVE_SPORTS
        val hasMatchup = matchupSeparatorRegex.containsMatchIn(epgTitle)
        val hasLiveWord = liveWordRegex.containsMatchIn(epgText)
        if (isSports && (hasMatchup || hasLiveWord)) return BroadcastKind.LIVE_SPORTS
        if (liveEventRegex.containsMatchIn(epgText)) return BroadcastKind.LIVE_EVENT
        return BroadcastKind.STANDARD
    }

    private fun matchesSoulTeamText(hayLower: String, soulProfile: SoulProfile?): Boolean {
        val teams = soulProfile?.favoriteTeams.orEmpty()
        if (teams.isEmpty()) return false
        return teams.any { team ->
            val t = team.trim().lowercase()
            if (t.isBlank()) return@any false
            if (hayLower.contains(t)) return@any true
            val mascot = t.substringAfterLast(' ')
            mascot.length >= 4 && hayLower.contains(mascot)
        }
    }

    private fun buildCuratorCandidates(
        channels: List<LiveChannel>,
        favoriteIds: Set<String>,
        sportsGames: List<LiveSportsGame>,
        sportsByChannelId: Map<String, ChannelSportsBadge>,
        watchedIds: Set<String>,
        movies: List<VodMovie>,
        series: List<VodSeries>,
        moodLower: String,
        soulProfile: SoulProfile? = null,
        epgByStreamId: Map<String, ChannelEpgData> = emptyMap(),
        nowMs: Long = nowMsProvider()
    ): List<CuratorCandidate> {
        val out = mutableListOf<CuratorCandidate>()
        var nextIdx = 1
        val prefersSports = moodLower.contains("sport") || moodLower.contains("game")
        val prefersRelaxing = moodLower.contains("relax") || moodLower.contains("chill") || moodLower.contains("comedy")
        val prefersAction = moodLower.contains("action") || moodLower.contains("thriller")
        val prefersQuick = moodLower.contains("quick") || moodLower.contains("short")
        val tasteTokens = soulProfile?.viewingTaste.orEmpty().flatMap { it.lowercase().split(' ', ',', ';') }.filter { it.length >= 4 }
        val dislikeTokens = soulProfile?.dislikes.orEmpty().flatMap { it.lowercase().split(' ', ',', ';') }.filter { it.length >= 4 }

        val classifiedLive = channels.map { ch ->
            val badge = sportsByChannelId[ch.streamId]
            val kind = classifyEpgBroadcast(ch, badge, soulProfile, epgByStreamId)
            Triple(ch, badge, kind)
        }

        val liveRanked = classifiedLive.sortedByDescending { (ch, badge, kind) ->
            var score = 0
            val curProg = ch.resolvedCurrentProgram(epgByStreamId)
            val curTitle = curProg?.title.orEmpty()
            val curDesc = curProg?.description.orEmpty()
            val hay = "${ch.name} $curTitle $curDesc".lowercase()
            val favTeamMatch = (badge != null && soulProfile?.matchesTeam(badge.game) == true) ||
                matchesSoulTeamText(hay, soulProfile)

            when (kind) {
                BroadcastKind.LIVE_SPORTS -> {
                    score += 110
                    if (prefersSports) score += 60
                    if (badge?.isLive == true && isCloseGame(badge.scoreText)) score += 30
                    if (favTeamMatch) score += 45
                    if (badge != null && soulProfile?.matchesLeague(badge.game.league) == true) score += 15
                }
                BroadcastKind.LIVE_EVENT -> {
                    score += 75
                    if (prefersSports && sportsKeywordRegex.containsMatchIn(hay)) score += 20
                }
                BroadcastKind.INTERESTING_REPLAY -> {
                    score += 12
                    if (favTeamMatch) score += 20
                }
                BroadcastKind.SPORTS_RERUN -> {
                    score -= 55
                }
                BroadcastKind.STANDARD -> {
                    if (badge != null && !badge.isLive) score += 35
                    if (favTeamMatch) score += 20
                }
            }

            if (kind != BroadcastKind.SPORTS_RERUN) {
                if (ch.streamId in favoriteIds) score += 45
                if (soulProfile?.preferredChannels?.any { ch.name.contains(it, ignoreCase = true) } == true) score += 25
            }

            if (curTitle.isNotBlank()) score += 20
            if (curDesc.isNotBlank()) score += 8
            val nextProg = ch.resolvedNextProgram(epgByStreamId)
            if (nextProg != null && nextProg.title.isNotBlank() && nextProg.startTimeMs > nowMs) {
                val nextInMs = nextProg.startTimeMs - nowMs
                if (nextInMs <= 30 * 60_000L) score += 20
            }

            if (tasteTokens.any { hay.contains(it) }) score += 15
            if (dislikeTokens.any { hay.contains(it) }) score -= 30
            if (moodLower.isNotBlank() && hay.contains(moodLower)) {
                score += 40
            }
            if (prefersQuick && curProg != null) {
                val rem = curProg.remainingMinutes(nowMs)
                if (rem in 5..35) score += 25
            }
            score
        }.take(10)

        for ((ch, badge, kind) in liveRanked) {
            val prog = ch.resolvedCurrentProgram(epgByStreamId)
            val progTitle = prog?.title?.takeIf { it.isNotBlank() }
            val remMin = prog?.remainingMinutes(nowMs)
            val badgeLabel = when (kind) {
                BroadcastKind.LIVE_SPORTS -> "LIVE GAME"
                BroadcastKind.LIVE_EVENT -> "LIVE EVENT"
                BroadcastKind.INTERESTING_REPLAY -> "REPLAY"
                BroadcastKind.SPORTS_RERUN -> "RERUN"
                BroadcastKind.STANDARD -> "LIVE"
            }
            val tagLabel = when (kind) {
                BroadcastKind.LIVE_SPORTS -> "LIVE SPORTS"
                BroadcastKind.LIVE_EVENT -> "LIVE EVENT"
                BroadcastKind.INTERESTING_REPLAY -> "INTERESTING REPLAY"
                BroadcastKind.SPORTS_RERUN -> "SPORTS RERUN"
                BroadcastKind.STANDARD -> "LIVE"
            }
            val defaultReason = when {
                kind == BroadcastKind.LIVE_SPORTS && badge?.isLive == true ->
                    "${badge.scoreText} · ${badge.game.statusDetail.ifBlank { "Live now" }}"
                kind == BroadcastKind.LIVE_EVENT && progTitle != null ->
                    "Live event · ${remMin ?: 0}m left"
                kind == BroadcastKind.INTERESTING_REPLAY && progTitle != null ->
                    "Notable replay · ${remMin ?: 0}m left"
                kind == BroadcastKind.SPORTS_RERUN && progTitle != null ->
                    "Sports rerun · ${remMin ?: 0}m left"
                ch.streamId in favoriteIds && progTitle != null ->
                    "Favorite channel · ${remMin ?: 0}m left"
                progTitle != null ->
                    "Live now · ${remMin ?: 0}m left"
                else -> "Live broadcast on ${ch.name}"
            }
            val pick = CuratorPick(
                title = progTitle ?: ch.name,
                subtitle = ch.name,
                reason = defaultReason,
                kind = "LIVE",
                targetId = ch.streamId,
                badge = badgeLabel
            )
            val cleanDesc = prog?.description.orEmpty()
                .replace(whitespaceRegex, " ")
                .trim()
                .let { if (it.length > 120) it.take(119).trimEnd() + "…" else it }
            val nextProg = ch.resolvedNextProgram(epgByStreamId)
            val nextHint = if (nextProg != null && nextProg.title.isNotBlank() && nextProg.startTimeMs > nowMs) {
                val minsAway = ((nextProg.startTimeMs - nowMs + 59_999L) / 60_000L).toInt()
                if (minsAway <= 45) " | Next in ${minsAway}m: ${nextProg.title}" else ""
            } else {
                ""
            }
            val ctx = buildString {
                append("$tagLabel | ${pick.title} on ${ch.name}")
                if (remMin != null && progTitle != null) append(" (${remMin}m left)")
                if (badge != null) append(" | Game: ${badge.scoreText} (${badge.game.statusDetail})")
                if (cleanDesc.isNotBlank()) append(" | EPG: $cleanDesc")
                append(nextHint)
                if (ch.streamId in favoriteIds && kind != BroadcastKind.SPORTS_RERUN) append(" | Favorite")
            }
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
                val hay = "$genre ${m.name.lowercase()}"
                if (prefersAction && (genre.contains("action") || genre.contains("thriller") || genre.contains("sci"))) score += 35
                if (prefersRelaxing && (genre.contains("comedy") || genre.contains("family") || genre.contains("anim"))) score += 35
                if (tasteTokens.any { hay.contains(it) }) score += 20
                if (dislikeTokens.any { hay.contains(it) }) score -= 40
                if (moodLower.isNotBlank() && hay.contains(moodLower)) score += 45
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
                val hay = "$genre ${s.name.lowercase()}"
                if (prefersQuick && genre.contains("comedy")) score += 30
                if (prefersRelaxing && (genre.contains("comedy") || genre.contains("doc"))) score += 35
                if (prefersAction && (genre.contains("action") || genre.contains("crime") || genre.contains("drama"))) score += 30
                if (tasteTokens.any { hay.contains(it) }) score += 20
                if (dislikeTokens.any { hay.contains(it) }) score -= 40
                if (moodLower.isNotBlank() && hay.contains(moodLower)) score += 45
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

    companion object {
        private const val DEFAULT_CURATOR_GUIDANCE =
            "Prioritize live sports and live events first. Deprioritize routine sports reruns; only surface a replay if it is a notable/interesting matchup or involves a favorite team."
        private val whitespaceRegex = Regex("""\s+""")
        private val hardRerunRegex = Regex(
            """\b(replay|replays|rerun|re-run|re-air|reair|encore|repeat|condensed|tape\s*delay|flashback|vault|throwback)\b""",
            RegexOption.IGNORE_CASE
        )
        private val softRerunRegex = Regex(
            """\b(classic|highlights?|best\s+of|top\s+10|30\s+for\s+30|a\s+football\s+life)\b""",
            RegexOption.IGNORE_CASE
        )
        private val oldYearRegex = Regex("""\b(19[6-9]\d|20[0-1]\d|202[0-4])\b""")
        private val sportsChannelRegex = Regex(
            """\b(espn|fs1|fs2|fox\s*sports|nfl|nba|mlb|nhl|golf|tennis|sec\s*network|big\s*ten|btn|acc\s*network|bein|yes\s*network|nesn|msg|sny|marquee|fanduel|bally)\b""",
            RegexOption.IGNORE_CASE
        )
        private val sportsKeywordRegex = Regex(
            """\b(nfl|nba|mlb|nhl|ncaa|ncaaf|ncaab|mls|ufc|mma|boxing|f1|formula\s*1|nascar|pga|golf|tennis|soccer|football|basketball|baseball|hockey|cricket|rugby|wrestling|wwe|game|matchup|sportscenter|sports)\b""",
            RegexOption.IGNORE_CASE
        )
        private val matchupSeparatorRegex = Regex("""(\bvs\.?\b|\s@\s|\bat\b)""", RegexOption.IGNORE_CASE)
        private val liveWordRegex = Regex("""\blive\b""", RegexOption.IGNORE_CASE)
        private val notableReplayRegex = Regex(
            """\b(championship|finals?|game\s*7|game\s*6|overtime|classic|playoffs?|super\s*bowl|world\s*series|stanley\s*cup|bowl\s*game|upset|no-hitter|perfect\s*game|walk-off|buzzer|record|epic|historic|greatest|miracle|all-time|rivalry)\b""",
            RegexOption.IGNORE_CASE
        )
        private val liveEventRegex = Regex(
            """\b(live|premiere|championship|playoffs?|awards|debate|special|fight\s*night|main\s*event|ppv|grand\s*prix|qualifying|draft|tournament|bowl|all-star|opening|finale|concert|oscars|emmys|grammys|breaking\s*news|town\s*hall|keynote)\b""",
            RegexOption.IGNORE_CASE
        )
    }
}
