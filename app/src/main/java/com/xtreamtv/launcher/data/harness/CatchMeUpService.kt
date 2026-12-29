package com.xtreamtv.launcher.data.harness

import com.xtreamtv.launcher.data.assistant.OpenAiAssistantClient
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
    private fun canUseLlm(settings: LauncherSettings): Boolean {
        if (settings.assistantChatModel.isBlank()) return false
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
        soulProfile: SoulProfile? = null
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
            val ldrLine = summary.leaders.take(2).joinToString(" · ") { "${it.playerName} ${it.displayValue} ${it.category}" }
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
            edgeParts.add("Last: ${play.take(80)}")
        }
        if (edgeParts.isNotEmpty()) bullets.add(edgeParts.joinToString(" · "))

        val deterministicSummary = buildString {
            append("$scorePart")
            if (summary.statusDetail.isNotBlank()) append(" (${summary.statusDetail})")
            append(".")
            if (summary.situationText.isNotBlank()) {
                append(" ${summary.situationText}.")
            } else if (summary.awayWinPct != null && summary.homeWinPct != null) {
                val fav = if (summary.homeWinPct >= summary.awayWinPct) "$homeLabel (${summary.homeWinPct}%)" else "$awayLabel (${summary.awayWinPct}%)"
                append(" Win probability favors $fav.")
            }
            val lead = summary.leaders.firstOrNull()
            val lastPlay = summary.recentPlays.firstOrNull()?.text?.takeIf { it.isNotBlank() }
            if (lead != null && lastPlay != null) {
                append(" ${lead.playerName} leads with ${lead.displayValue} ${lead.category}; last play: $lastPlay.")
            } else if (lead != null) {
                append(" ${lead.playerName} leads with ${lead.displayValue} ${lead.category}.")
            } else if (lastPlay != null) {
                append(" Last play: $lastPlay.")
            }
        }.trim()

        val cleanCaptions = recentCaptions.trim().takeLast(800)
        if (canUseLlm(settings)) {
            val contextBlock = buildString {
                appendLine("Game: $headline")
                bullets.forEach { appendLine(it) }
                if (summary.recentPlays.isNotEmpty()) {
                    appendLine("Recent plays:")
                    summary.recentPlays.take(4).forEach { p -> appendLine("- ${p.clock} ${p.period}: ${p.text}") }
                }
                if (cleanCaptions.isNotBlank()) {
                    appendLine("Recent broadcast captions: $cleanCaptions")
                }
            }
            val soulLine = soulProfile?.takeIf { !it.isEmpty }?.toCompactDigest(260)?.let { " Viewer profile: $it" }.orEmpty()
            val messages = JsonArray(
                listOf(
                    buildJsonObject {
                        put("role", "system")
                        put("content", "You are a crisp living-room sports announcer. Summarize the game state in 2 short, punchy plain-text sentences suitable for reading aloud on TV. No markdown or bullet points.$soulLine")
                    },
                    buildJsonObject {
                        put("role", "user")
                        put("content", contextBlock)
                    }
                )
            )
            val llmText = llmClient.chatCompletion(
                baseUrl = settings.assistantBaseUrl,
                apiKey = settings.assistantApiKey,
                model = settings.assistantChatModel,
                messages = messages,
                tools = JsonArray(emptyList())
            ).getOrNull()?.content?.trim()

            if (!llmText.isNullOrBlank()) {
                return CatchMeUpResult(
                    headline = headline,
                    summary = llmText,
                    bullets = bullets.take(4),
                    source = if (cleanCaptions.isNotBlank()) "Live Stats + AI CC" else "Live Stats + AI",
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
        soulProfile: SoulProfile? = null
    ): CatchMeUpResult {
        val nowMs = nowMsProvider()
        val headline = title.ifBlank { "Now Playing" }
        val cleanTranscript = transcript.trim().takeLast(3_500)
        if (cleanTranscript.isBlank()) {
            return CatchMeUpResult(
                headline = headline,
                summary = "No recent captions captured yet. Turn on AI CC in the player HUD to enable Show Recaps.",
                bullets = emptyList(),
                source = "AI CC Off",
                usedLlm = false,
                generatedAtMs = nowMs
            )
        }

        if (canUseLlm(settings)) {
            val prompt = buildString {
                append("Show: $headline")
                if (subtitle.isNotBlank()) append(" ($subtitle)")
                appendLine()
                appendLine("Transcript from the last $minutesLookback minute(s):")
                appendLine(cleanTranscript)
                appendLine()
                append("Reply with a concise 2-sentence catch-up paragraph, then optionally up to 3 short bullet lines starting with '- '.")
            }
            val soulLine = soulProfile?.takeIf { !it.isEmpty }?.toCompactDigest(260)?.let { " Viewer profile: $it" }.orEmpty()
            val messages = JsonArray(
                listOf(
                    buildJsonObject {
                        put("role", "system")
                        put("content", "You help TV viewers catch up when they walk back into the room. Keep it concise, accurate to the transcript, and free of markdown bolding.$soulLine")
                    },
                    buildJsonObject {
                        put("role", "user")
                        put("content", prompt)
                    }
                )
            )
            val llmText = llmClient.chatCompletion(
                baseUrl = settings.assistantBaseUrl,
                apiKey = settings.assistantApiKey,
                model = settings.assistantChatModel,
                messages = messages,
                tools = JsonArray(emptyList())
            ).getOrNull()?.content?.trim()

            if (!llmText.isNullOrBlank()) {
                val lines = llmText.lines().map { it.trim() }.filter { it.isNotBlank() }
                val parsedBullets = lines.filter { it.startsWith("- ") || it.startsWith("• ") }
                    .map { it.removePrefix("- ").removePrefix("• ").trim() }
                    .take(3)
                val summaryLines = lines.filterNot { it.startsWith("- ") || it.startsWith("• ") }
                val parsedSummary = summaryLines.joinToString(" ").ifBlank { llmText }
                return CatchMeUpResult(
                    headline = headline,
                    summary = parsedSummary,
                    bullets = parsedBullets,
                    source = "AI CC + AI",
                    usedLlm = true,
                    generatedAtMs = nowMs
                )
            }
        }

        // Deterministic fallback from recent sentences
        val sentences = cleanTranscript
            .split(Regex("""(?<=[.!?])\s+"""))
            .map { it.trim() }
            .filter { it.length >= 10 }
        val fallbackSummary = if (sentences.isNotEmpty()) {
            sentences.takeLast(2).joinToString(" ")
        } else {
            cleanTranscript.takeLast(240)
        }
        val fallbackBullets = if (sentences.size > 2) {
            sentences.takeLast(3).map { it.take(110) }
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
}
