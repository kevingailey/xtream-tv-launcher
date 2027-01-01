package com.xtreamtv.launcher.data.harness

import com.xtreamtv.launcher.data.assistant.ChatCompletionChoice
import com.xtreamtv.launcher.data.assistant.LocalLlmManager
import com.xtreamtv.launcher.data.assistant.OpenAiAssistantClient
import com.xtreamtv.launcher.data.captions.MultimodalBroadcastClassifier
import com.xtreamtv.launcher.data.model.LauncherSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.URI

@Serializable
data class CatchMeUpResult(
    val headline: String,
    val summary: String,
    val bullets: List<String> = emptyList(),
    val source: String,
    val usedLlm: Boolean = false,
    val generatedAtMs: Long = 0L
)

class CatchMeUpService(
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

    suspend fun buildGameRecap(
        summary: GameStatsSummary,
        recentCaptions: String = "",
        settings: LauncherSettings,
        soulProfile: SoulProfile? = null,
        preferLocalOnly: Boolean = false,
        forceCloud: Boolean = false,
        localLlmRunner: (suspend (JsonArray) -> Result<ChatCompletionChoice>)? = null
    ): CatchMeUpResult {
        val nowMs = nowMsProvider()
        val awayLabel = summary.awayAbbrev.ifBlank { summary.awayTeam.ifBlank { "AWAY" } }
        val homeLabel = summary.homeAbbrev.ifBlank { summary.homeTeam.ifBlank { "HOME" } }
        val scorePart = if (summary.awayScore.isNotBlank() && summary.homeScore.isNotBlank()) {
            "$awayLabel ${summary.awayScore}–${summary.homeScore} $homeLabel"
        } else {
            "$awayLabel @ $homeLabel"
        }
        val statusSuffix = if (summary.statusDetail.isNotBlank()) " (${summary.statusDetail})" else ""
        val headline = "${summary.league} · $scorePart$statusSuffix"

        val bullets = mutableListOf<String>()
        if (summary.awayLinescores.isNotEmpty() && summary.homeLinescores.isNotEmpty()) {
            bullets.add("Periods: $awayLabel ${summary.awayLinescores.joinToString("-")} | $homeLabel ${summary.homeLinescores.joinToString("-")}")
        }
        val sitParts = mutableListOf<String>()
        if (summary.situationText.isNotBlank()) sitParts.add(summary.situationText)
        if (summary.awayWinPct != null && summary.homeWinPct != null) {
            val fav = if (summary.homeWinPct >= summary.awayWinPct) "$homeLabel ${summary.homeWinPct}%" else "$awayLabel ${summary.awayWinPct}%"
            sitParts.add("Win Prob: $fav")
        }
        if (sitParts.isNotEmpty()) bullets.add(sitParts.joinToString(" · "))

        if (summary.leaders.isNotEmpty()) {
            val ldrLine = summary.leaders.take(2).joinToString(" · ") { ldr ->
                val cat = formatLeaderCategory(ldr.displayValue, ldr.category)
                if (cat.isNotBlank()) "${ldr.playerName} ${ldr.displayValue} $cat" else "${ldr.playerName} ${ldr.displayValue}"
            }
            bullets.add("Leaders: $ldrLine")
        } else if (summary.topPlayers.isNotEmpty()) {
            val topLine = summary.topPlayers.take(2).joinToString(" · ") { "${it.playerName} (${it.summaryLine})" }
            bullets.add("Top: $topLine")
        }

        val edgeParts = mutableListOf<String>()
        summary.teamStats.firstOrNull()?.let { ts ->
            edgeParts.add("${ts.label}: ${ts.awayValue} vs ${ts.homeValue}")
        }
        summary.recentPlays.firstOrNull()?.text?.takeIf { it.isNotBlank() }?.let { play ->
            edgeParts.add("Last: ${truncateAtWord(play, 88)}")
        }
        if (edgeParts.isNotEmpty()) bullets.add(edgeParts.joinToString(" · "))

        val deterministicSummary = buildString {
            append(scorePart)
            if (summary.statusDetail.isNotBlank()) append(" (${summary.statusDetail})")
            append(".")
            if (summary.situationText.isNotBlank()) {
                append(" ${summary.situationText}.")
            } else if (summary.awayWinPct != null && summary.homeWinPct != null) {
                val fav = if (summary.homeWinPct >= summary.awayWinPct) "$homeLabel (${summary.homeWinPct}%)" else "$awayLabel (${summary.awayWinPct}%)"
                append(" Win probability favors $fav.")
            }
            val lead = summary.leaders.firstOrNull()
            val lastPlay = summary.recentPlays.firstOrNull()?.text?.takeIf { it.isNotBlank() }?.let { truncateAtWord(it, 100) }
            if (lead != null && lastPlay != null) {
                val cat = formatLeaderCategory(lead.displayValue, lead.category)
                val leadStat = if (cat.isNotBlank()) "${lead.displayValue} $cat" else lead.displayValue
                append(" ${lead.playerName} leads with $leadStat; last play: $lastPlay.")
            } else if (lead != null) {
                val cat = formatLeaderCategory(lead.displayValue, lead.category)
                val leadStat = if (cat.isNotBlank()) "${lead.displayValue} $cat" else lead.displayValue
                append(" ${lead.playerName} leads with $leadStat.")
            } else if (lastPlay != null) {
                append(" Last play: $lastPlay.")
            }
        }.trim()

        val explicitLocal = settings.assistantChatModel.equals(LocalLlmManager.LOCAL_MODEL_ID, ignoreCase = true)
        val useLocal = !forceCloud && (preferLocalOnly || explicitLocal) && localLlmRunner != null
        val useRemote = !preferLocalOnly && !useLocal && canUseRemoteLlm(settings)
        val cleanCaptions = filterBroadcastCaptions(recentCaptions, maxChars = if (useLocal) 200 else 360)
        if (useLocal || useRemote) {
            val contextBlock = if (useLocal) {
                buildString {
                    appendLine("Teams: $awayLabel vs $homeLabel")
                    appendLine("Score: $scorePart")
                    if (summary.statusDetail.isNotBlank()) appendLine("Status: ${summary.statusDetail}")
                    if (summary.situationText.isNotBlank()) appendLine("Situation: ${summary.situationText}")
                    summary.leaders.firstOrNull()?.let { lead ->
                        val cat = formatLeaderCategory(lead.displayValue, lead.category)
                        val leadStat = if (cat.isNotBlank()) "${lead.displayValue} $cat" else lead.displayValue
                        appendLine("Leader: ${lead.playerName} ($leadStat)")
                    }
                    summary.recentPlays.firstOrNull()?.text?.takeIf { it.isNotBlank() }?.let { play ->
                        appendLine("Last play: ${truncateAtWord(play, 100)}")
                    }
                    if (cleanCaptions.isNotBlank()) {
                        appendLine("Commentary: $cleanCaptions")
                    }
                }
            } else {
                buildString {
                    appendLine("Game: $headline")
                    bullets.take(4).forEach { appendLine(it) }
                    if (summary.recentPlays.isNotEmpty()) {
                        appendLine("Recent plays:")
                        summary.recentPlays.take(3).forEach { p ->
                            appendLine("- ${p.clock} ${p.period}: ${truncateAtWord(p.text, 110)}")
                        }
                    }
                    if (cleanCaptions.isNotBlank()) {
                        appendLine("Commentary: $cleanCaptions")
                    }
                }
            }
            val soulLine = if (useLocal) "" else soulProfile?.takeIf { !it.isEmpty }?.toCompactDigest(200)?.let { " Viewer profile: $it" }.orEmpty()
            val sysPrompt = if (useLocal) {
                "Summarize the latest game events in 2 short plain-text sentences (max 35 words). State who is leading and what just happened. Use only the facts provided; do not repeat isolated percentages or stat codes."
            } else {
                "You are a crisp living-room sports announcer. Ignore any commercial ad copy or garbled ASR fragments; rely strictly on the verified stats/plays for scores, clock, and player names. Reply in 2 concise plain-text sentences (max 45 words total), no markdown or bullet points.$soulLine"
            }
            val messages = JsonArray(
                listOf(
                    buildJsonObject {
                        put("role", "system")
                        put("content", sysPrompt)
                    },
                    buildJsonObject {
                        put("role", "user")
                        put("content", contextBlock)
                    }
                )
            )
            val llmRaw = if (useLocal) {
                localLlmRunner!!(messages).getOrNull()?.content
            } else {
                llmClient.chatCompletion(
                    baseUrl = settings.assistantBaseUrl,
                    apiKey = settings.assistantApiKey,
                    model = settings.assistantChatModel,
                    messages = messages,
                    tools = JsonArray(emptyList()),
                    maxTokens = 140
                ).getOrNull()?.content
            }
            val llmText = sanitizeRecapText(llmRaw.orEmpty(), maxChars = 320)

            if (llmText.isNotBlank() && (!useLocal || !isLowQualitySummary(llmText))) {
                val srcLabel = when {
                    preferLocalOnly -> "Live Stats + Local AI"
                    cleanCaptions.isNotBlank() -> "Live Stats + AI CC"
                    else -> "Live Stats + AI"
                }
                return CatchMeUpResult(
                    headline = headline,
                    summary = llmText,
                    bullets = bullets.take(4),
                    source = srcLabel,
                    usedLlm = true,
                    generatedAtMs = nowMs
                )
            }
        }

        return CatchMeUpResult(
            headline = headline,
            summary = deterministicSummary,
            bullets = bullets.take(4),
            source = "Live Stats",
            usedLlm = false,
            generatedAtMs = nowMs
        )
    }

    suspend fun buildShowRecap(
        title: String,
        subtitle: String,
        transcript: String,
        minutesLookback: Int,
        settings: LauncherSettings,
        soulProfile: SoulProfile? = null,
        preferLocalOnly: Boolean = false,
        forceCloud: Boolean = false,
        localLlmRunner: (suspend (JsonArray) -> Result<ChatCompletionChoice>)? = null
    ): CatchMeUpResult {
        val nowMs = nowMsProvider()
        val headline = title.ifBlank { "Now Playing" }
        val explicitLocal = settings.assistantChatModel.equals(LocalLlmManager.LOCAL_MODEL_ID, ignoreCase = true)
        val useLocal = !forceCloud && (preferLocalOnly || explicitLocal) && localLlmRunner != null
        val useRemote = !preferLocalOnly && !useLocal && canUseRemoteLlm(settings)
        val cleanTranscript = filterBroadcastCaptions(transcript, maxChars = if (useLocal) 520 else 1_600)
        if (cleanTranscript.isBlank()) {
            return CatchMeUpResult(
                headline = headline,
                summary = "No recent program captions captured yet. Turn on AI CC in the player HUD to enable Show Recaps.",
                bullets = emptyList(),
                source = "AI CC Off",
                usedLlm = false,
                generatedAtMs = nowMs
            )
        }

        if (useLocal || useRemote) {
            val prompt = buildString {
                append("Show: $headline")
                if (subtitle.isNotBlank()) append(" ($subtitle)")
                appendLine()
                appendLine("Transcript (last ${minutesLookback}m):")
                appendLine(cleanTranscript)
                appendLine()
                if (useLocal) {
                    append("Reply with 2 crisp plain-text sentences (max 38 words).")
                } else {
                    append("Reply with a concise 2-sentence catch-up paragraph (max 50 words), then optionally up to 3 short bullet lines starting with '- '.")
                }
            }
            val soulLine = if (useLocal) "" else soulProfile?.takeIf { !it.isEmpty }?.toCompactDigest(200)?.let { " Viewer profile: $it" }.orEmpty()
            val sysPrompt = if (useLocal) {
                "Explain what just happened on this program in 2 complete plain-text sentences using the recent dialogue. Ignore ads and incomplete speech. Do not invent missing details."
            } else {
                "You help TV viewers catch up when they walk back into the room. Ignore any stray commercials or garbled ASR fragments. Keep it concise, accurate to the transcript, and free of markdown bolding or headers.$soulLine"
            }
            val messages = JsonArray(
                listOf(
                    buildJsonObject {
                        put("role", "system")
                        put("content", sysPrompt)
                    },
                    buildJsonObject {
                        put("role", "user")
                        put("content", prompt)
                    }
                )
            )
            val llmRaw = if (useLocal) {
                localLlmRunner!!(messages).getOrNull()?.content
            } else {
                llmClient.chatCompletion(
                    baseUrl = settings.assistantBaseUrl,
                    apiKey = settings.assistantApiKey,
                    model = settings.assistantChatModel,
                    messages = messages,
                    tools = JsonArray(emptyList()),
                    maxTokens = 200
                ).getOrNull()?.content
            }
            val cleaned = stripReasoningAndMarkdown(llmRaw.orEmpty())

            if (cleaned.isNotBlank()) {
                val lines = cleaned.lines().map { it.trim() }.filter { it.isNotBlank() }
                val parsedBullets = lines.filter { it.startsWith("- ") || it.startsWith("• ") }
                    .map { truncateAtWord(it.removePrefix("- ").removePrefix("• ").trim(), 110) }
                    .take(3)
                val summaryLines = lines.filterNot { it.startsWith("- ") || it.startsWith("• ") }
                val parsedSummary = sanitizeRecapText(summaryLines.joinToString(" ").ifBlank { cleaned }, maxChars = 320)
                if (!useLocal || !isLowQualitySummary(parsedSummary)) {
                    return CatchMeUpResult(
                        headline = headline,
                        summary = parsedSummary,
                        bullets = parsedBullets,
                        source = if (preferLocalOnly) "Local AI + AI CC" else "AI CC + AI",
                        usedLlm = true,
                        generatedAtMs = nowMs
                    )
                }
            }
        }

        // Deterministic fallback from recent sentences
        val sentences = cleanTranscript
            .split(sentenceSplitRegex)
            .map { it.trim() }
            .filter { it.length >= 10 }
        val fallbackSummary = if (sentences.isNotEmpty()) {
            truncateAtWord(sentences.takeLast(2).joinToString(" "), 300)
        } else {
            truncateAtWord(cleanTranscript, 240)
        }
        val fallbackBullets = if (sentences.size > 2) {
            sentences.takeLast(3).map { truncateAtWord(it, 110) }
        } else {
            emptyList()
        }
        return CatchMeUpResult(
            headline = headline,
            summary = fallbackSummary,
            bullets = fallbackBullets,
            source = "AI CC Transcript",
            usedLlm = false,
            generatedAtMs = nowMs
        )
    }

    companion object {
        private val thinkBlockRegex = Regex("""<think>[\s\S]*?</think>""", RegexOption.IGNORE_CASE)
        private val markdownHeaderRegex = Regex("""(?m)^#+\s*""")
        private val whitespaceRegex = Regex("""\s+""")
        private val sentenceSplitRegex = Regex("""(?<=[.!?])\s+""")
        private val adHintPhrases = listOf(
            "ask your doctor", "side effects", "1-800", "no credit hit", "credit score",
            "big deal meal", "free trial", "limited time", "promo code", "save up to",
            "switch and save", "terms apply", "download the app", "sponsored by",
            "brought to you by", "prescription", "offer ends", "participating locations"
        )

        internal fun filterBroadcastCaptions(raw: String, maxChars: Int): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || maxChars <= 0) return ""
            val segments = trimmed
                .split(sentenceSplitRegex)
                .map { it.replace(whitespaceRegex, " ").trim() }
                .filter { it.length >= 8 }

            val seen = HashSet<String>()
            val kept = mutableListOf<String>()
            for (seg in segments) {
                val low = seg.lowercase()
                if (adHintPhrases.any { low.contains(it) }) continue
                val wordCount = low.split(' ').count { it.isNotBlank() }
                if (wordCount >= 4) {
                    val ml = MultimodalBroadcastClassifier.classify(low)
                    if (ml != null && ml.pCommercial >= 0.78f) continue
                }
                if (!seen.add(low)) continue
                kept.add(seg)
            }
            if (kept.isEmpty()) return ""
            val joined = kept.joinToString(" ")
            return if (joined.length <= maxChars) {
                joined
            } else {
                // Keep the most recent portion, cut cleanly at a word boundary
                val tail = joined.takeLast(maxChars)
                val firstSpace = tail.indexOf(' ')
                if (firstSpace in 1 until (tail.length / 2)) tail.substring(firstSpace + 1).trim() else tail.trim()
            }
        }

        internal fun stripReasoningAndMarkdown(raw: String): String {
            return raw
                .replace(thinkBlockRegex, "")
                .replace(markdownHeaderRegex, "")
                .replace("**", "")
                .replace("__", "")
                .trim()
        }

        internal fun isLowQualitySummary(text: String): Boolean {
            val clean = text.replace(whitespaceRegex, " ").trim()
            if (clean.length < 24) return true
            val alphaWords = Regex("""[A-Za-z]{2,}""").findAll(clean).map { it.value }.toList()
            if (alphaWords.size <= 4) return true
            val nonSpace = clean.count { !it.isWhitespace() }.coerceAtLeast(1)
            val digitsOrPunct = clean.count { it.isDigit() || (!it.isLetterOrDigit() && !it.isWhitespace()) }
            if (digitsOrPunct.toFloat() / nonSpace.toFloat() > 0.45f) return true
            val upperTokens = Regex("""\b[A-Z]{2,}\b""").findAll(clean).map { it.value }.toList()
            if (upperTokens.size >= 2 && upperTokens.size > alphaWords.size / 2) return true
            val lowerWords = alphaWords.map { it.lowercase() }
            if (lowerWords.size >= 2 && lowerWords.toSet().size <= lowerWords.size / 2) return true
            return false
        }

        internal fun sanitizeRecapText(raw: String, maxChars: Int = 320): String {
            val cleaned = stripReasoningAndMarkdown(raw)
                .replace(whitespaceRegex, " ")
                .trim()
            return truncateAtWord(cleaned, maxChars)
        }

        internal fun truncateAtWord(text: String, maxChars: Int): String {
            val clean = text.replace(whitespaceRegex, " ").trim()
            if (clean.length <= maxChars) return clean
            val slice = clean.take(maxChars)
            val lastSpace = slice.lastIndexOf(' ')
            val cut = if (lastSpace >= maxChars / 2) slice.substring(0, lastSpace) else slice
            return cut.trimEnd(',', ';', ':', '-', ' ') + "…"
        }

        internal fun formatLeaderCategory(displayValue: String, rawCategory: String): String {
            val cat = rawCategory.trim()
            if (cat.isBlank()) return ""
            val dvUpper = displayValue.uppercase()
            if (dvUpper.contains("YDS") && cat.endsWith("Yards", ignoreCase = true)) {
                return cat.removeSuffix("Yards").removeSuffix("yards").trim()
            }
            return cat
        }
    }
}
