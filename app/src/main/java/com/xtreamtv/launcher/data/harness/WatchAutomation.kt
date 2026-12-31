package com.xtreamtv.launcher.data.harness

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs

@Serializable
data class WatchAutomationRule(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    val oneShot: Boolean = false,
    val triggerType: String,
    val cronExpr: String = "",
    val intervalMinutes: Int = 30,
    val teamOrLeague: String = "",
    val pointMargin: Int = 6,
    val actionType: String,
    val actionArg: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val lastTriggeredAtMs: Long = 0L,
    val triggerCount: Int = 0,
    val lastResult: String = ""
)

object CronMatcher {
    private val whitespaceRegex = Regex("""\s+""")

    fun isValid(expr: String): Boolean {
        val parts = expr.trim().split(whitespaceRegex)
        if (parts.size != 5) return false
        return parseField(parts[0], 0, 59, isDow = false) != null &&
            parseField(parts[1], 0, 23, isDow = false) != null &&
            parseField(parts[2], 1, 31, isDow = false) != null &&
            parseField(parts[3], 1, 12, isDow = false) != null &&
            parseField(parts[4], 0, 7, isDow = true) != null
    }

    fun matches(expr: String, epochMs: Long, tz: TimeZone = TimeZone.getDefault()): Boolean {
        val parts = expr.trim().split(whitespaceRegex)
        if (parts.size != 5) return false
        val minutes = parseField(parts[0], 0, 59, isDow = false) ?: return false
        val hours = parseField(parts[1], 0, 23, isDow = false) ?: return false
        val doms = parseField(parts[2], 1, 31, isDow = false) ?: return false
        val months = parseField(parts[3], 1, 12, isDow = false) ?: return false
        val dows = parseField(parts[4], 0, 7, isDow = true) ?: return false

        val cal = Calendar.getInstance(tz).apply { timeInMillis = epochMs }
        val minute = cal.get(Calendar.MINUTE)
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val dom = cal.get(Calendar.DAY_OF_MONTH)
        val month = cal.get(Calendar.MONTH) + 1
        val dow = cal.get(Calendar.DAY_OF_WEEK) - 1 // Sunday = 0 .. Saturday = 6

        if (minute !in minutes || hour !in hours || month !in months) return false

        val domWild = parts[2] == "*"
        val dowWild = parts[4] == "*"
        return when {
            !domWild && !dowWild -> dom in doms || dow in dows
            else -> dom in doms && dow in dows
        }
    }

    private fun parseField(token: String, min: Int, max: Int, isDow: Boolean): Set<Int>? {
        val clean = token.trim()
        if (clean.isEmpty()) return null
        val out = mutableSetOf<Int>()
        for (segment in clean.split(',')) {
            val part = segment.trim()
            if (part.isEmpty()) return null
            val stepSplit = part.split('/')
            if (stepSplit.size > 2) return null
            val rangePart = stepSplit[0]
            val step = if (stepSplit.size == 2) {
                stepSplit[1].toIntOrNull()?.takeIf { it > 0 } ?: return null
            } else {
                1
            }
            val (start, end) = when {
                rangePart == "*" -> min to max
                rangePart.contains('-') -> {
                    val bounds = rangePart.split('-')
                    if (bounds.size != 2) return null
                    val a = bounds[0].toIntOrNull() ?: return null
                    val b = bounds[1].toIntOrNull() ?: return null
                    if (a < min || b > max || a > b) return null
                    a to b
                }
                else -> {
                    val single = rangePart.toIntOrNull() ?: return null
                    if (single < min || single > max) return null
                    if (stepSplit.size == 2) single to max else single to single
                }
            }
            var v = start
            while (v <= end) {
                out.add(if (isDow && v == 7) 0 else v)
                v += step
            }
        }
        return if (out.isEmpty()) null else out
    }
}

class WatchAutomationStore(private val storageFile: File?) {
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }
    private val rules = mutableListOf<WatchAutomationRule>()

    init {
        loadFromDisk()
    }

    fun listAll(): List<WatchAutomationRule> = synchronized(lock) { rules.toList() }

    fun hasEnabledRules(): Boolean = synchronized(lock) { rules.any { it.enabled } }

    fun findMatching(idOrName: String): WatchAutomationRule? = synchronized(lock) {
        val q = idOrName.trim().lowercase()
        if (q.isBlank()) return null
        rules.firstOrNull { it.id.equals(q, ignoreCase = true) }
            ?: rules.firstOrNull { it.name.equals(q, ignoreCase = true) }
            ?: rules.firstOrNull { it.name.lowercase().startsWith(q) }
            ?: rules.firstOrNull { it.name.lowercase().contains(q) }
    }

    fun upsert(
        name: String,
        triggerType: String,
        actionType: String,
        actionArg: String = "",
        cronExpr: String = "",
        intervalMinutes: Int = 30,
        teamOrLeague: String = "",
        pointMargin: Int = 6,
        oneShot: Boolean = false,
        enabled: Boolean = true,
        id: String? = null,
        nowMs: Long = System.currentTimeMillis()
    ): Result<WatchAutomationRule> = synchronized(lock) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("Automation name is required"))
        }
        val cleanTrigger = triggerType.trim().lowercase()
        if (cleanTrigger !in VALID_TRIGGERS) {
            return Result.failure(IllegalArgumentException("Invalid triggerType '$triggerType'. Valid: ${VALID_TRIGGERS.joinToString()}"))
        }
        val cleanAction = actionType.trim().lowercase()
        if (cleanAction !in VALID_ACTIONS) {
            return Result.failure(IllegalArgumentException("Invalid actionType '$actionType'. Valid: ${VALID_ACTIONS.joinToString()}"))
        }
        val cleanCron = cronExpr.trim()
        if (cleanTrigger == "cron" && !CronMatcher.isValid(cleanCron)) {
            return Result.failure(IllegalArgumentException("Invalid 5-field cron expression '$cronExpr'"))
        }
        val slug = id?.trim()?.takeIf { it.isNotBlank() }
            ?: ("auto_" + cleanName.lowercase().replace(Regex("""[^a-z0-9]+"""), "_").trim('_').ifBlank { "rule" })
        val existing = rules.firstOrNull { it.id == slug }
        if (existing == null && rules.size >= MAX_RULES) {
            return Result.failure(IllegalStateException("Maximum of $MAX_RULES watch automations reached"))
        }
        val rule = WatchAutomationRule(
            id = slug,
            name = cleanName,
            enabled = enabled,
            oneShot = oneShot,
            triggerType = cleanTrigger,
            cronExpr = cleanCron,
            intervalMinutes = intervalMinutes.coerceIn(5, 1440),
            teamOrLeague = teamOrLeague.trim(),
            pointMargin = pointMargin.coerceIn(1, 30),
            actionType = cleanAction,
            actionArg = actionArg.trim(),
            createdAtMs = existing?.createdAtMs ?: nowMs,
            lastTriggeredAtMs = existing?.lastTriggeredAtMs ?: 0L,
            triggerCount = existing?.triggerCount ?: 0,
            lastResult = existing?.lastResult.orEmpty()
        )
        rules.removeAll { it.id == slug }
        rules.add(rule)
        persistLocked()
        Result.success(rule)
    }

    fun setEnabled(idOrName: String, enabled: Boolean): WatchAutomationRule? = synchronized(lock) {
        val target = findMatching(idOrName) ?: return null
        val idx = rules.indexOfFirst { it.id == target.id }
        if (idx < 0) return null
        val updated = rules[idx].copy(enabled = enabled)
        rules[idx] = updated
        persistLocked()
        updated
    }

    fun delete(idOrName: String): Boolean = synchronized(lock) {
        val target = findMatching(idOrName) ?: return false
        val removed = rules.removeAll { it.id == target.id }
        if (removed) persistLocked()
        removed
    }

    fun recordFired(id: String, nowMs: Long, summary: String): WatchAutomationRule? = synchronized(lock) {
        val idx = rules.indexOfFirst { it.id == id }
        if (idx < 0) return null
        val cur = rules[idx]
        val updated = cur.copy(
            lastTriggeredAtMs = nowMs,
            triggerCount = cur.triggerCount + 1,
            lastResult = summary.take(240),
            enabled = if (cur.oneShot) false else cur.enabled
        )
        rules[idx] = updated
        persistLocked()
        updated
    }

    private fun loadFromDisk() {
        val file = storageFile ?: return
        if (!file.exists()) return
        runCatching {
            val loaded = json.decodeFromString<List<WatchAutomationRule>>(file.readText())
            synchronized(lock) {
                rules.clear()
                rules.addAll(
                    loaded.filter {
                        it.name.isNotBlank() && it.triggerType in VALID_TRIGGERS && it.actionType in VALID_ACTIONS
                    }.take(MAX_RULES)
                )
            }
        }
    }

    private fun persistLocked() {
        val file = storageFile ?: return
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(rules))
            tmp.renameTo(file)
        }
    }

    companion object {
        const val MAX_RULES = 32
        val VALID_TRIGGERS = setOf("close_game", "commercial_end", "game_start", "cron", "heartbeat")
        val VALID_ACTIONS = setOf(
            "notify",
            "tune_channel",
            "tune_game",
            "run_routine",
            "call_webhook",
            "ask_assistant",
            "curate_tonight"
        )
    }
}

object WatchTriggerEvaluator {
    private val soccerMinuteRegex = Regex("""(\d+)'""")
    private val lateOvertimeRegex = Regex("""\b(ot|overtime|extra|so|pen|penalties)\b""")
    private const val CLOSE_GAME_COOLDOWN_MS = 10 * 60_000L

    fun matchesTeamOrLeague(query: String, game: LiveSportsGame): Boolean {
        val q = query.trim().lowercase()
        if (q.isBlank() || q == "all" || q == "any") return true
        return game.league.equals(q, ignoreCase = true) ||
            game.name.lowercase().contains(q) ||
            game.shortName.lowercase().contains(q) ||
            game.homeTeam.lowercase().contains(q) ||
            game.awayTeam.lowercase().contains(q) ||
            game.homeAbbrev.equals(q, ignoreCase = true) ||
            game.awayAbbrev.equals(q, ignoreCase = true)
    }

    fun isLatePeriod(game: LiveSportsGame): Boolean {
        val s = game.statusDetail.lowercase()
        val lg = game.league.uppercase()
        if (lateOvertimeRegex.containsMatchIn(s)) {
            return true
        }
        return when (lg) {
            "NFL", "NBA", "NCAAF" -> s.contains("4th") || s.contains("q4") || s.contains("2nd half")
            "NCAAB" -> s.contains("2nd half") || s.contains("2nd")
            "NHL" -> s.contains("3rd") || s.contains("p3")
            "MLB" -> s.contains("7th") || s.contains("8th") || s.contains("9th") || s.contains("10th") || s.contains("11th") || s.contains("12th")
            "MLS", "EPL" -> {
                val min = soccerMinuteRegex.find(s)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                min >= 75 || s.contains("2nd")
            }
            else -> s.contains("4th") || s.contains("2nd half") || s.contains("9th") || s.contains("3rd")
        }
    }

    fun findMatchingCloseGame(
        rule: WatchAutomationRule,
        games: List<LiveSportsGame>,
        nowMs: Long = System.currentTimeMillis()
    ): LiveSportsGame? {
        if (!rule.enabled || rule.triggerType != "close_game") return null
        if (rule.lastTriggeredAtMs > 0L && nowMs - rule.lastTriggeredAtMs < CLOSE_GAME_COOLDOWN_MS) return null
        return games.firstOrNull { g ->
            if (!g.state.equals("in", ignoreCase = true)) return@firstOrNull false
            if (!matchesTeamOrLeague(rule.teamOrLeague, g)) return@firstOrNull false
            if (!isLatePeriod(g)) return@firstOrNull false
            val away = g.awayScore.toIntOrNull() ?: return@firstOrNull false
            val home = g.homeScore.toIntOrNull() ?: return@firstOrNull false
            abs(away - home) <= rule.pointMargin
        }
    }

    fun findNewlyStartedGame(
        rule: WatchAutomationRule,
        games: List<LiveSportsGame>,
        previouslyLiveIds: Set<String>
    ): LiveSportsGame? {
        if (!rule.enabled || rule.triggerType != "game_start") return null
        return games.firstOrNull { g ->
            g.state.equals("in", ignoreCase = true) &&
                g.id !in previouslyLiveIds &&
                matchesTeamOrLeague(rule.teamOrLeague, g)
        }
    }

    fun isHeartbeatDue(rule: WatchAutomationRule, nowMs: Long): Boolean {
        if (!rule.enabled || rule.triggerType != "heartbeat") return false
        val anchor = maxOf(rule.lastTriggeredAtMs, rule.createdAtMs)
        val intervalMs = rule.intervalMinutes.coerceIn(5, 1440) * 60_000L
        return nowMs - anchor >= intervalMs
    }

    fun isCronDue(
        rule: WatchAutomationRule,
        nowMs: Long,
        tz: TimeZone = TimeZone.getDefault()
    ): Boolean {
        if (!rule.enabled || rule.triggerType != "cron" || rule.cronExpr.isBlank()) return false
        if (rule.lastTriggeredAtMs > 0L && rule.lastTriggeredAtMs / 60_000L == nowMs / 60_000L) return false
        return CronMatcher.matches(rule.cronExpr, nowMs, tz)
    }
}
