package com.xtreamtv.launcher.data.assistant

import com.xtreamtv.launcher.data.harness.BuiltInAppDirectory
import com.xtreamtv.launcher.data.harness.TvRoutine
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.TvAppInfo
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class FastIntentMatch(
    val toolName: String,
    val argumentsJson: String
)

/**
 * Deterministic <50 ms local intent router for unambiguous single-action TV voice commands.
 * Bypasses the upstream LLM completely while safely returning null for conversational or
 * multi-clause requests.
 */
object LocalVoiceIntentRouter {

    private val politePrefixRegex = Regex("""^(?:hey\s+tv[\s,]*|ok(?:ay)?\s+tv[\s,]*|please\s+|can\s+you\s+|could\s+you\s+|would\s+you\s+)+""")
    private val trailingPunctRegex = Regex("""[.!]+$""")
    private val runRoutineRegex = Regex("""^(?:run|start|activate)\s+(?:the\s+)?(.+?)(?:\s+routine|\s+mode)?$""")
    private val prevChannelRegex = Regex("""^(?:(?:previous|last|prior)\s+channel|go\s+back(?:\s+to\s+(?:the\s+)?(?:previous|last)\s+channel)?|jump\s+back)$""")
    private val toggleCcOnOffRegex = Regex("""^(?:turn|switch)\s+(on|off)\s+(?:the\s+)?(?:ai\s+)?(?:cc|captions?|subtitles?)$""")
    private val toggleCcTailRegex = Regex("""^(?:turn|switch)\s+(?:the\s+)?(?:ai\s+)?(?:cc|captions?|subtitles?)\s+(on|off)$""")
    private val enableDisableCcRegex = Regex("""^(enable|disable)\s+(?:the\s+)?(?:ai\s+)?(?:cc|captions?|subtitles?)$""")
    private val tvPowerRegex = Regex("""^(?:turn|power)\s+(on|off)\s+(?:the\s+)?tv$""")
    private val tvWakeSleepRegex = Regex("""^(wake(?:\s+up)?|sleep)\s+(?:the\s+)?tv$""")
    private val playPauseRegex = Regex("""^(?:pause|play|resume|play\s+pause)(?:\s+(?:the\s+)?(?:video|tv|playback|show|stream))?$""")
    private val muteRegex = Regex("""^(?:mute|unmute)(?:\s+(?:the\s+)?tv)?$""")
    private val volUpRegex = Regex("""^(?:volume\s+up|turn\s+(?:the\s+)?volume\s+up|louder)(?:\s+(\d+))?$""")
    private val volDownRegex = Regex("""^(?:volume\s+down|turn\s+(?:the\s+)?volume\s+down|quieter|lower\s+(?:the\s+)?volume)(?:\s+(\d+))?$""")
    private val rewindRegex = Regex("""^rewind(?:\s+(\d+))?$""")
    private val ffRegex = Regex("""^(?:fast\s+forward|skip\s+ahead|skip\s+forward)(?:\s+(\d+))?$""")
    private val stopRegex = Regex("""^stop(?:\s+(?:playing|playback|video|tv|stream))?$""")
    private val restartShowRegex = Regex("""^(?:restart(?:\s+(?:this|the|current))?\s+(?:show|program|episode|game)|start(?:\s+(?:this|the))?\s+(?:show|program)\s+over)$""")
    private val sleepTimerMinRegex = Regex("""^(?:set\s+(?:a\s+)?)?sleep\s+timer(?:\s+(?:for|to))?\s+(\d+)\s*(?:min|mins|minutes?)$""")
    private val sleepShowEndsRegex = Regex("""^sleep\s+(?:when|after)\s+(?:this|the)\s+(?:show|program|game)\s+ends$""")
    private val cancelSleepTimerRegex = Regex("""^cancel\s+(?:the\s+)?sleep\s+timer$""")
    private val favoriteRegex = Regex("""^(?:favorite|unfavorite|add\s+to\s+favorites?|remove\s+from\s+favorites?)(?:\s+(?:this|the|current)\s+channel)?$""")
    private val unpinScoresRegex = Regex("""^(?:unpin\s+(?:all\s+)?(?:scores?|games?)|clear\s+pinned\s+(?:scores?|games?))$""")
    private val skipCommercialRegex = Regex("""^(?:skip\s+(?:this\s+|the\s+)?(?:commercials?|ads?|break))$""")
    private val goLiveRegex = Regex("""^(?:go\s+live|jump\s+to\s+live|back\s+to\s+live|catch\s+up\s+to\s+live)$""")
    private val seekRelativeRegex = Regex("""^(?:(go\s+back|rewind|skip\s+back|jump\s+back)|(skip\s+ahead|skip\s+forward|fast\s+forward|jump\s+ahead|jump\s+forward))\s+(\d+)\s*(s|sec|secs|seconds?|m|min|mins|minutes?)$""")
    private val bookmarkMomentRegex = Regex("""^(?:bookmark(?:\s+(?:this|the))?(?:\s+moment)?|save\s+this\s+moment)$""")
    private val nightAudioRegex = Regex("""^(?:(?:turn\s+on|enable|use|switch\s+to)\s+)?(?:late\s+night|night\s+mode)\s+audio$""")
    private val smartAudioOnRegex = Regex("""^(?:(?:turn\s+on|enable|use|switch\s+to)\s+)?smart\s+(?:2\.1\s+)?audio$""")
    private val smartAudioOffRegex = Regex("""^(?:turn\s+off|disable)\s+smart\s+(?:2\.1\s+)?audio$""")
    private val launchAppRegex = Regex("""^(?:open|launch|start)\s+(.+)$""")
    private val tuneChannelRegex = Regex("""^(?:(?:switch|change|tune|put|go|turn)(?:\s+the\s+tv)?\s+(?:to|on|over\s+to)|watch)\s+(.+)$""")

    fun match(
        rawInput: String,
        channels: List<LiveChannel>,
        apps: List<TvAppInfo>,
        routines: List<TvRoutine>
    ): FastIntentMatch? {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank() || trimmed.length > 80 || trimmed.contains('?')) return null
        val lowerRaw = trimmed.lowercase()
        if (
            lowerRaw.contains(" and then ") ||
            lowerRaw.contains(" then ") ||
            lowerRaw.contains(" also ") ||
            lowerRaw.contains(" plus ") ||
            lowerRaw.contains(';')
        ) {
            return null
        }

        val cleaned = lowerRaw
            .replace(trailingPunctRegex, "")
            .replace(politePrefixRegex, "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (cleaned.isBlank()) return null

        // 1. Exact or explicit routine
        findDirectRoutine(cleaned, routines)?.let { r ->
            return FastIntentMatch("run_routine", buildJsonObject { put("routine", r.id) }.toString())
        }
        runRoutineRegex.matchEntire(cleaned)?.let { m ->
            val target = m.groupValues[1].trim()
            val found = findRoutineByNormalized(target, routines)
            if (found != null) {
                return FastIntentMatch("run_routine", buildJsonObject { put("routine", found.id) }.toString())
            }
        }

        // 2. Previous channel
        if (prevChannelRegex.matches(cleaned)) {
            return FastIntentMatch("previous_channel", "{}")
        }

        // 3. Toggle AI CC
        toggleCcOnOffRegex.matchEntire(cleaned)?.let { m ->
            return FastIntentMatch("toggle_ai_cc", buildJsonObject { put("enabled", m.groupValues[1] == "on") }.toString())
        }
        toggleCcTailRegex.matchEntire(cleaned)?.let { m ->
            return FastIntentMatch("toggle_ai_cc", buildJsonObject { put("enabled", m.groupValues[1] == "on") }.toString())
        }
        enableDisableCcRegex.matchEntire(cleaned)?.let { m ->
            return FastIntentMatch("toggle_ai_cc", buildJsonObject { put("enabled", m.groupValues[1] == "enable") }.toString())
        }

        // 4. HDMI-CEC TV Power
        tvPowerRegex.matchEntire(cleaned)?.let { m ->
            val act = if (m.groupValues[1] == "on") "wake" else "sleep"
            return FastIntentMatch("tv_power", buildJsonObject { put("action", act) }.toString())
        }
        tvWakeSleepRegex.matchEntire(cleaned)?.let { m ->
            val act = if (m.groupValues[1].startsWith("wake")) "wake" else "sleep"
            return FastIntentMatch("tv_power", buildJsonObject { put("action", act) }.toString())
        }

        // 5. Playback & Volume
        if (playPauseRegex.matches(cleaned)) {
            return FastIntentMatch("playback_control", buildJsonObject { put("action", "play_pause") }.toString())
        }
        if (muteRegex.matches(cleaned)) {
            return FastIntentMatch("playback_control", buildJsonObject { put("action", "mute") }.toString())
        }
        volUpRegex.matchEntire(cleaned)?.let { m ->
            val steps = (m.groupValues[1].toIntOrNull() ?: 1).coerceIn(1, 5)
            return FastIntentMatch("playback_control", buildJsonObject { put("action", "volume_up"); put("steps", steps) }.toString())
        }
        volDownRegex.matchEntire(cleaned)?.let { m ->
            val steps = (m.groupValues[1].toIntOrNull() ?: 1).coerceIn(1, 5)
            return FastIntentMatch("playback_control", buildJsonObject { put("action", "volume_down"); put("steps", steps) }.toString())
        }
        rewindRegex.matchEntire(cleaned)?.let { m ->
            val steps = (m.groupValues[1].toIntOrNull() ?: 1).coerceIn(1, 5)
            return FastIntentMatch("playback_control", buildJsonObject { put("action", "rewind"); put("steps", steps) }.toString())
        }
        ffRegex.matchEntire(cleaned)?.let { m ->
            val steps = (m.groupValues[1].toIntOrNull() ?: 1).coerceIn(1, 5)
            return FastIntentMatch("playback_control", buildJsonObject { put("action", "fast_forward"); put("steps", steps) }.toString())
        }
        if (stopRegex.matches(cleaned)) {
            return FastIntentMatch("playback_control", buildJsonObject { put("action", "stop") }.toString())
        }

        // 6. Restart show
        if (restartShowRegex.matches(cleaned)) {
            return FastIntentMatch("restart_show", "{}")
        }

        // 7. Sleep timer
        sleepTimerMinRegex.matchEntire(cleaned)?.let { m ->
            val mins = (m.groupValues[1].toIntOrNull() ?: 30).coerceIn(1, 240)
            return FastIntentMatch("sleep_timer", buildJsonObject { put("action", "set"); put("minutes", mins) }.toString())
        }
        if (sleepShowEndsRegex.matches(cleaned)) {
            return FastIntentMatch("sleep_timer", buildJsonObject { put("action", "set"); put("when_show_ends", true) }.toString())
        }
        if (cancelSleepTimerRegex.matches(cleaned)) {
            return FastIntentMatch("sleep_timer", buildJsonObject { put("action", "cancel") }.toString())
        }

        // 8. Favorite current channel
        if (favoriteRegex.matches(cleaned)) {
            return FastIntentMatch("toggle_favorite", "{}")
        }

        // 9. Unpin scores
        if (unpinScoresRegex.matches(cleaned)) {
            return FastIntentMatch("pin_game_score", buildJsonObject { put("action", "clear") }.toString())
        }

        // 9b. Commercial skip, go live, relative seek, bookmark, and smart audio
        if (skipCommercialRegex.matches(cleaned)) {
            return FastIntentMatch("playback_control", buildJsonObject { put("action", "skip_commercial") }.toString())
        }
        if (goLiveRegex.matches(cleaned)) {
            return FastIntentMatch("playback_control", buildJsonObject { put("action", "go_live") }.toString())
        }
        seekRelativeRegex.matchEntire(cleaned)?.let { m ->
            val isBack = m.groupValues[1].isNotBlank()
            val amount = m.groupValues[3].toIntOrNull() ?: return@let
            val unit = m.groupValues[4]
            val secs = (if (unit.startsWith("m")) amount * 60 else amount).coerceIn(5, 3600)
            val delta = if (isBack) -secs else secs
            return FastIntentMatch(
                "playback_control",
                buildJsonObject { put("action", "seek_relative"); put("seconds", delta) }.toString()
            )
        }
        if (bookmarkMomentRegex.matches(cleaned)) {
            return FastIntentMatch("jump_to_moment", buildJsonObject { put("action", "bookmark") }.toString())
        }
        if (nightAudioRegex.matches(cleaned)) {
            return FastIntentMatch("player_settings", buildJsonObject { put("audio_profile", "night_mode") }.toString())
        }
        if (smartAudioOnRegex.matches(cleaned)) {
            return FastIntentMatch("player_settings", buildJsonObject { put("audio_profile", "smart_tv_2_1") }.toString())
        }
        if (smartAudioOffRegex.matches(cleaned)) {
            return FastIntentMatch("player_settings", buildJsonObject { put("audio_profile", "off") }.toString())
        }

        // 10. Launch installed app
        launchAppRegex.matchEntire(cleaned)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotBlank() && apps.isNotEmpty() && BuiltInAppDirectory.matchInstalledApp(target, apps) != null) {
                return FastIntentMatch("launch_app", buildJsonObject { put("app", target) }.toString())
            }
        }

        // 11. Tune live channel (only when it matches a real channel and not an installed app)
        tuneChannelRegex.matchEntire(cleaned)?.let { m ->
            val target = m.groupValues[1].trim().removePrefix("channel ").trim()
            if (target.isNotBlank() && !target.contains(" and ")) {
                val isApp = apps.isNotEmpty() && BuiltInAppDirectory.matchInstalledApp(target, apps) != null
                if (!isApp && hasMatchingChannel(channels, target)) {
                    return FastIntentMatch("change_channel", buildJsonObject { put("query", target) }.toString())
                }
            }
        }

        return null
    }

    private fun findDirectRoutine(cleaned: String, routines: List<TvRoutine>): TvRoutine? {
        if (routines.isEmpty()) return null
        val stripped = cleaned
            .removeSuffix(" routine")
            .removeSuffix(" mode")
            .trim()
        return routines.firstOrNull { r ->
            val rName = r.name.lowercase()
            val rNameStripped = rName.removeSuffix(" routine").removeSuffix(" mode").trim()
            val rId = r.id.lowercase().replace('_', ' ')
            cleaned == rName || cleaned == rId || stripped == rNameStripped || stripped == rId
        }
    }

    private fun findRoutineByNormalized(target: String, routines: List<TvRoutine>): TvRoutine? {
        if (target.isBlank() || routines.isEmpty()) return null
        val stripped = target.removeSuffix(" routine").removeSuffix(" mode").trim()
        return routines.firstOrNull { r ->
            val rName = r.name.lowercase()
            val rNameStripped = rName.removeSuffix(" routine").removeSuffix(" mode").trim()
            val rId = r.id.lowercase().replace('_', ' ')
            r.id.equals(target, ignoreCase = true) ||
                rName == target ||
                rId == target ||
                rNameStripped == stripped ||
                rId == stripped
        }
    }

    private fun hasMatchingChannel(channels: List<LiveChannel>, query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isBlank() || channels.isEmpty()) return false
        return channels.any { ch ->
            ch.number.equals(q, ignoreCase = true) ||
                ch.name.equals(q, ignoreCase = true) ||
                ch.name.lowercase().startsWith(q) ||
                (q.length >= 3 && ch.name.lowercase().contains(q))
        }
    }
}
