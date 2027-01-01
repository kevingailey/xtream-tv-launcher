package com.xtreamtv.launcher.data.assistant

import com.xtreamtv.launcher.data.harness.BuiltInAppDirectory
import com.xtreamtv.launcher.data.harness.TvRoutine
import com.xtreamtv.launcher.data.harness.TvWebhook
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
    private val trailingPunctRegex = Regex("""[.!?]+$""")

    // Safe read-only status/score queries (allowed even when ending with '?')
    private val sleepStatusRegex = Regex("""^(?:(?:check\s+|show\s+)?sleep\s+timer(?:\s+status)?|how\s+much\s+time(?:\s+is)?\s+left\s+on\s+(?:the\s+)?sleep\s+timer)$""")
    private val nowPlayingRegex = Regex("""^(?:what(?:'s|s|\s+is)\s+(?:currently\s+)?(?:playing|on(?:\s+(?:tv|right\s+now|now))?)|what\s+am\s+i\s+watching|what\s+channel\s+(?:is\s+this|am\s+i\s+(?:on|watching)))$""")
    private val currentScoreRegex = Regex("""^(?:what(?:'s|s|\s+is)\s+(?:the\s+)?(?:current\s+|live\s+|game\s+)?score|current\s+score|score)$""")
    private val liveSportsRegex = Regex("""^(?:what\s+(?:live\s+)?(?:sports|games|sports\s+games)\s+are\s+on(?:\s+(?:tv|right\s+now|now|today|tonight))?|(?:show|list)\s+(?:me\s+)?live\s+(?:sports|games)|live\s+sports(?:\s+games)?)$""")
    private val whatDidTheySayRegex = Regex("""^(?:what\s+did\s+(?:they|he|she|the\s+announcers?)\s+(?:just\s+)?say|repeat\s+(?:what\s+)?(?:they|he|she)\s+(?:just\s+)?said|what\s+was\s+that)$""")
    private val catchMeUpRegex = Regex("""^(?:catch\s+me\s+up(?:\s+on\s+what\s+i\s+missed)?|what\s+did\s+i\s+miss|(?:give\s+me\s+a\s+)?(?:smart\s+)?recap)$""")
    private val listRemindersRegex = Regex("""^(?:show|list|check|what\s+are)(?:\s+all)?\s+(?:my\s+)?reminders$""")
    private val wifiStatusRegex = Regex("""^(?:(?:check\s+|show\s+)?wi-?fi(?:\s+status)?|am\s+i\s+connected\s+to\s+wi-?fi)$""")
    private val tailscaleStatusRegex = Regex("""^(?:check\s+|show\s+)?tailscale(?:\s+status)?$""")
    private val diagnosticsRegex = Regex("""^(?:(?:run\s+|check\s+)?(?:network|connection|system)\s+diagnostics|check\s+(?:my\s+)?(?:network|internet|connection)(?:\s+status)?)$""")
    private val guideSearchRegexes = listOf(
        Regex("""^search\s+(?:the\s+)?(?:tv\s+)?guide\s+for\s+(.+)$"""),
        Regex("""^find\s+(.+?)\s+(?:in|on)\s+(?:the\s+)?(?:tv\s+)?guide$"""),
        Regex("""^when\s+is\s+(.+?)\s+on(?:\s+(?:tv|tonight|today|next))?$"""),
        Regex("""^what\s+channel\s+is\s+(.+?)\s+on(?:\s+(?:tv|tonight|today|right\s+now))?$"""),
        Regex("""^is\s+(.+?)\s+on(?:\s+(?:tv|tonight|today|right\s+now))?$""")
    )
    private val ambiguousGuidePhrases = listOf(
        "something", "anything", "good", "worth watching", "recommend",
        "after ", "before ", "my favorite", "favorites", "favs", "instead"
    )
    private val teamScoreRegex = Regex("""^(?:what(?:'s|s|\s+is)\s+(?:the\s+)?)?([a-z0-9 .'-]{2,28})\s+score$""")
    private val ignoredScoreWords = setOf(
        "my", "the", "current", "live", "game", "final", "pinned", "this",
        "today", "todays", "today's", "all", "sports", "box"
    )
    private val blockedScorePrefixes = listOf(
        "pin ", "unpin ", "clear ", "remove ", "hide ", "delete ",
        "show ", "list ", "check ", "set ", "turn ", "change ",
        "switch ", "put ", "watch ", "open ", "run ", "trigger "
    )

    private val runRoutineRegex = Regex("""^(?:run|start|activate)\s+(?:the\s+)?(.+?)(?:\s+routine|\s+mode)?$""")
    private val prevChannelRegex = Regex("""^(?:(?:previous|last|prior)\s+channel|go\s+back(?:\s+to\s+(?:the\s+)?(?:previous|last)\s+channel)?|jump\s+back)$""")
    private val channelUpRegex = Regex("""^(?:channel\s+up|next\s+channel)(?:\s+(\d+))?$""")
    private val channelDownRegex = Regex("""^channel\s+down(?:\s+(\d+))?$""")

    // Native CC & caption customization (checked before AI CC toggle regexes)
    private val toggleNativeCcOnOffRegex = Regex("""^(?:turn|switch)\s+(on|off)\s+(?:the\s+)?native\s+(?:cc|captions?|subtitles?)$""")
    private val toggleNativeCcTailRegex = Regex("""^(?:turn|switch)\s+(?:the\s+)?native\s+(?:cc|captions?|subtitles?)\s+(on|off)$""")
    private val enableDisableNativeCcRegex = Regex("""^(enable|disable)\s+(?:the\s+)?native\s+(?:cc|captions?|subtitles?)$""")
    private val captionSizeRegex = Regex("""^(?:set\s+|change\s+|make\s+)?(?:the\s+)?(?:ai\s+)?(?:cc|captions?|subtitles?)\s+(?:size\s+)?(?:to\s+)?(small|smaller|medium|normal|large|larger|bigger|extra\s+large|xl)$""")
    private val captionColorRegex = Regex("""^(?:set\s+|change\s+|make\s+)?(?:the\s+)?(?:ai\s+)?(?:cc|captions?|subtitles?)\s+(?:color\s+)?(?:to\s+)?(white|yellow|cyan|green|amber|magenta)$""")
    private val captionPositionRegex = Regex("""^(?:move\s+|set\s+|put\s+)?(?:the\s+)?(?:ai\s+)?(?:cc|captions?|subtitles?)\s+(?:position\s+)?(?:to\s+)?(?:the\s+)?(top|bottom|upper\s+third|bottom\s+raised)$""")
    private val audioLangRegex = Regex("""^(?:switch|change|set)\s+(?:the\s+)?audio(?:\s+language)?\s+to\s+(english|spanish|french|german|portuguese|italian|japanese|korean)$""")
    private val subtitleLangRegex = Regex("""^(?:switch|change|set)\s+(?:the\s+)?(?:subtitles?|captions?)(?:\s+language)?\s+to\s+(english|spanish|french|german|portuguese|italian|japanese|korean)$""")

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
    private val pinCurrentGameRegex = Regex("""^pin\s+(?:this\s+game|the\s+score|this\s+score|current\s+game)$""")
    private val pinTeamGameRegex = Regex("""^pin\s+(?:the\s+)?([a-z0-9 .'-]{2,28})\s+(?:game|score)$""")
    private val skipCommercialRegex = Regex("""^(?:skip\s+(?:this\s+|the\s+)?(?:commercials?|ads?|break))$""")
    private val goLiveRegex = Regex("""^(?:go\s+live|jump\s+to\s+live|back\s+to\s+live|catch\s+up\s+to\s+live)$""")
    private val seekRelativeRegex = Regex("""^(?:(go\s+back|rewind|skip\s+back|jump\s+back)|(skip\s+ahead|skip\s+forward|fast\s+forward|jump\s+ahead|jump\s+forward))\s+(\d+)\s*(s|sec|secs|seconds?|m|min|mins|minutes?)$""")
    private val bookmarkMomentRegex = Regex("""^(?:bookmark(?:\s+(?:this|the))?(?:\s+moment)?|save\s+this\s+moment)$""")
    private val nextHighlightRegex = Regex("""^(?:jump\s+to\s+|go\s+to\s+)?next\s+highlight$""")
    private val prevHighlightRegex = Regex("""^(?:jump\s+to\s+|go\s+to\s+)?(?:previous|last|prev)\s+highlight$""")
    private val nightAudioRegex = Regex("""^(?:(?:turn\s+on|enable|use|switch\s+to)\s+)?(?:late\s+night|night\s+mode)\s+audio$""")
    private val nightAudioOffRegex = Regex("""^(?:(?:turn\s+off|disable)\s+(?:late\s+night|night\s+mode)\s+audio|audio\s+passthrough|passthrough\s+audio)$""")
    private val dialogueAudioRegex = Regex("""^(?:(?:turn\s+on|enable|use|switch\s+to)\s+)?dialogue\s+(?:clarity|audio)$""")
    private val smartAudioOnRegex = Regex("""^(?:(?:turn\s+on|enable|use|switch\s+to)\s+)?smart\s+(?:2\.1\s+)?audio$""")
    private val smartAudioOffRegex = Regex("""^(?:turn\s+off|disable)\s+smart\s+(?:2\.1\s+)?audio$""")
    private val tailscaleConnectRegex = Regex("""^(?:connect|start|turn\s+on|enable)\s+tailscale$""")
    private val tailscaleDisconnectRegex = Regex("""^(?:disconnect|stop|turn\s+off|disable)\s+tailscale$""")
    private val webhookRegex = Regex("""^(?:trigger|run|fire|call)\s+(?:the\s+|my\s+)?(.+?)(?:\s+webhook)?$""")
    private val launchAppRegex = Regex("""^(?:open|launch|start)\s+(.+)$""")
    private val tuneChannelRegex = Regex("""^(?:(?:switch|change|tune|put|go|turn)(?:\s+the)?(?:\s+(?:tv|channel))?\s+(?:to|on|over\s+to)|put\s+on|watch)\s+(.+)$""")
    private val putChannelOnRegex = Regex("""^put\s+(.+?)\s+on$""")
    private val channelNumberRegex = Regex("""^channel\s+(\d+)$""")

    fun match(
        rawInput: String,
        channels: List<LiveChannel>,
        apps: List<TvAppInfo>,
        routines: List<TvRoutine>,
        webhooks: List<TvWebhook> = emptyList()
    ): FastIntentMatch? {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank() || trimmed.length > 80) return null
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

        val isQuestion = trimmed.contains('?')
        val cleaned = lowerRaw
            .replace(trailingPunctRegex, "")
            .replace(politePrefixRegex, "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (cleaned.isBlank()) return null

        // 0. Safe read-only status & score queries (allowed even with '?')
        if (nowPlayingRegex.matches(cleaned)) {
            return FastIntentMatch("now_playing_status", "{}")
        }
        if (currentScoreRegex.matches(cleaned)) {
            return FastIntentMatch("get_game_stats", """{"query":""}""")
        }
        if (liveSportsRegex.matches(cleaned)) {
            return FastIntentMatch("find_live_sports", """{"league":"all","live_only":true}""")
        }
        if (whatDidTheySayRegex.matches(cleaned)) {
            return FastIntentMatch("what_did_they_say", """{"seconds":45}""")
        }
        if (catchMeUpRegex.matches(cleaned)) {
            return FastIntentMatch("catch_me_up", """{"minutes":5}""")
        }
        if (sleepStatusRegex.matches(cleaned)) {
            return FastIntentMatch("sleep_timer", buildJsonObject { put("action", "status") }.toString())
        }
        if (listRemindersRegex.matches(cleaned)) {
            return FastIntentMatch("list_reminders", "{}")
        }
        if (wifiStatusRegex.matches(cleaned)) {
            return FastIntentMatch("device_network", buildJsonObject { put("action", "wifi_status") }.toString())
        }
        if (tailscaleStatusRegex.matches(cleaned)) {
            return FastIntentMatch("device_network", buildJsonObject { put("action", "tailscale_status") }.toString())
        }
        if (diagnosticsRegex.matches(cleaned)) {
            return FastIntentMatch("device_network", buildJsonObject { put("action", "diagnostics") }.toString())
        }
        for (re in guideSearchRegexes) {
            val m = re.matchEntire(cleaned) ?: continue
            val query = m.groupValues[1]
                .trim()
                .removePrefix("the ")
                .removePrefix("a ")
                .removeSuffix(" tonight")
                .removeSuffix(" today")
                .trim()
            if (
                query.length in 2..48 &&
                ambiguousGuidePhrases.none { query.contains(it) || cleaned.contains(it) } &&
                !query.contains(" and ")
            ) {
                return FastIntentMatch(
                    "search_guide",
                    buildJsonObject {
                        put("query", query)
                        put("hours_ahead", 24)
                    }.toString()
                )
            }
        }
        teamScoreRegex.matchEntire(cleaned)?.let { m ->
            val team = m.groupValues[1]
                .trim()
                .removePrefix("the ")
                .removeSuffix(" game")
                .trim()
            if (
                team.isNotBlank() &&
                team !in ignoredScoreWords &&
                !team.contains(" and ") &&
                blockedScorePrefixes.none { team.startsWith(it) }
            ) {
                return FastIntentMatch(
                    "find_live_sports",
                    buildJsonObject {
                        put("league", "all")
                        put("team", team)
                        put("live_only", false)
                    }.toString()
                )
            }
        }

        if (isQuestion) return null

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

        // 1b. Webhooks (exact match on id or name)
        webhookRegex.matchEntire(cleaned)?.let { m ->
            val target = m.groupValues[1].trim()
            val hook = findWebhookByNormalized(target, webhooks)
            if (hook != null) {
                return FastIntentMatch("call_webhook", buildJsonObject { put("name", hook.name) }.toString())
            }
        }

        // 2. Previous channel / channel up / channel down
        if (prevChannelRegex.matches(cleaned)) {
            return FastIntentMatch("previous_channel", "{}")
        }
        channelUpRegex.matchEntire(cleaned)?.let { m ->
            val steps = (m.groupValues[1].toIntOrNull() ?: 1).coerceIn(1, 5)
            return FastIntentMatch("playback_control", buildJsonObject { put("action", "channel_up"); put("steps", steps) }.toString())
        }
        channelDownRegex.matchEntire(cleaned)?.let { m ->
            val steps = (m.groupValues[1].toIntOrNull() ?: 1).coerceIn(1, 5)
            return FastIntentMatch("playback_control", buildJsonObject { put("action", "channel_down"); put("steps", steps) }.toString())
        }

        // 2b. Native CC & caption customization (checked before AI CC regexes)
        toggleNativeCcOnOffRegex.matchEntire(cleaned)?.let { m ->
            return FastIntentMatch("player_settings", buildJsonObject { put("native_cc", m.groupValues[1] == "on") }.toString())
        }
        toggleNativeCcTailRegex.matchEntire(cleaned)?.let { m ->
            return FastIntentMatch("player_settings", buildJsonObject { put("native_cc", m.groupValues[1] == "on") }.toString())
        }
        enableDisableNativeCcRegex.matchEntire(cleaned)?.let { m ->
            return FastIntentMatch("player_settings", buildJsonObject { put("native_cc", m.groupValues[1] == "enable") }.toString())
        }
        captionSizeRegex.matchEntire(cleaned)?.let { m ->
            val size = when (m.groupValues[1].replace(Regex("""\s+"""), " ")) {
                "small", "smaller" -> "SMALL"
                "medium", "normal" -> "MEDIUM"
                "large", "larger", "bigger" -> "LARGE"
                "extra large", "xl" -> "EXTRA_LARGE"
                else -> null
            }
            if (size != null) {
                return FastIntentMatch("player_settings", buildJsonObject { put("caption_size", size) }.toString())
            }
        }
        captionColorRegex.matchEntire(cleaned)?.let { m ->
            return FastIntentMatch("player_settings", buildJsonObject { put("caption_color", m.groupValues[1].uppercase()) }.toString())
        }
        captionPositionRegex.matchEntire(cleaned)?.let { m ->
            val pos = when (m.groupValues[1].replace(Regex("""\s+"""), " ")) {
                "top" -> "TOP"
                "bottom" -> "BOTTOM"
                "upper third" -> "TOP_LOWER"
                "bottom raised" -> "BOTTOM_HIGH"
                else -> null
            }
            if (pos != null) {
                return FastIntentMatch("player_settings", buildJsonObject { put("caption_position", pos) }.toString())
            }
        }
        audioLangRegex.matchEntire(cleaned)?.let { m ->
            return FastIntentMatch("player_settings", buildJsonObject { put("audio_language", m.groupValues[1]) }.toString())
        }
        subtitleLangRegex.matchEntire(cleaned)?.let { m ->
            return FastIntentMatch("player_settings", buildJsonObject { put("subtitle_language", m.groupValues[1]) }.toString())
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

        // 4. HDMI-CEC TV Power & Tailscale controls
        tvPowerRegex.matchEntire(cleaned)?.let { m ->
            val act = if (m.groupValues[1] == "on") "wake" else "sleep"
            return FastIntentMatch("tv_power", buildJsonObject { put("action", act) }.toString())
        }
        tvWakeSleepRegex.matchEntire(cleaned)?.let { m ->
            val act = if (m.groupValues[1].startsWith("wake")) "wake" else "sleep"
            return FastIntentMatch("tv_power", buildJsonObject { put("action", act) }.toString())
        }
        if (tailscaleConnectRegex.matches(cleaned)) {
            return FastIntentMatch("device_network", buildJsonObject { put("action", "tailscale_connect") }.toString())
        }
        if (tailscaleDisconnectRegex.matches(cleaned)) {
            return FastIntentMatch("device_network", buildJsonObject { put("action", "tailscale_disconnect") }.toString())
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

        // 9. Pin / Unpin scores
        if (unpinScoresRegex.matches(cleaned)) {
            return FastIntentMatch("pin_game_score", buildJsonObject { put("action", "clear") }.toString())
        }
        if (pinCurrentGameRegex.matches(cleaned)) {
            return FastIntentMatch("pin_game_score", buildJsonObject { put("action", "pin"); put("query", "") }.toString())
        }
        pinTeamGameRegex.matchEntire(cleaned)?.let { m ->
            val team = m.groupValues[1].trim()
            if (team.isNotBlank() && !team.contains(" and ")) {
                return FastIntentMatch("pin_game_score", buildJsonObject { put("action", "pin"); put("query", team) }.toString())
            }
        }

        // 9b. Commercial skip, go live, relative seek, bookmark, highlights, and smart audio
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
        if (nextHighlightRegex.matches(cleaned)) {
            return FastIntentMatch("jump_to_moment", buildJsonObject { put("action", "next_highlight") }.toString())
        }
        if (prevHighlightRegex.matches(cleaned)) {
            return FastIntentMatch("jump_to_moment", buildJsonObject { put("action", "prev_highlight") }.toString())
        }
        if (nightAudioRegex.matches(cleaned)) {
            return FastIntentMatch("player_settings", buildJsonObject { put("audio_profile", "night_mode") }.toString())
        }
        if (nightAudioOffRegex.matches(cleaned)) {
            return FastIntentMatch("player_settings", buildJsonObject { put("audio_profile", "off") }.toString())
        }
        if (dialogueAudioRegex.matches(cleaned) || smartAudioOnRegex.matches(cleaned)) {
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

        // 11. Tune live channel (prioritize live channels even if a matching app like ESPN is installed;
        // app launching explicitly uses "open" / "launch" / "start" above)
        val channelCandidate = tuneChannelRegex.matchEntire(cleaned)?.groupValues?.get(1)
            ?: putChannelOnRegex.matchEntire(cleaned)?.groupValues?.get(1)
            ?: channelNumberRegex.matchEntire(cleaned)?.groupValues?.get(1)
        channelCandidate?.let { rawTarget ->
            val target = rawTarget.trim().removePrefix("channel ").trim()
            if (target.isNotBlank() && !target.contains(" and ") && hasMatchingChannel(channels, target)) {
                return FastIntentMatch("change_channel", buildJsonObject { put("query", target) }.toString())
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

    private fun findWebhookByNormalized(target: String, webhooks: List<TvWebhook>): TvWebhook? {
        if (target.isBlank() || webhooks.isEmpty()) return null
        val stripped = target.removeSuffix(" webhook").trim()
        return webhooks.firstOrNull { hook ->
            val hName = hook.name.lowercase().trim()
            val hNameStripped = hName.removeSuffix(" webhook").trim()
            val hId = hook.id.lowercase().replace('_', ' ')
            hook.id.equals(target, ignoreCase = true) ||
                hName == target ||
                hId == target ||
                hNameStripped == stripped ||
                hId == stripped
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
