package com.xtreamtv.launcher.data.assistant

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Deterministic 10–14 tool shortlister for on-device LFM2.5-VL.
 * Keeps cloud APIs on all 36 tools while shrinking local prompt schemas from ~3,500 tok to ~800–1,050 tok.
 * Mirrors training/tool_schemas.py LOCAL_TOOL_GROUPS so fine-tuning matches runtime inference.
 */
object LocalToolShortlister {
    const val MAX_LOCAL_TOOLS = 14

    val CORE_TOOLS: List<String> = listOf(
        "change_channel",
        "playback_control",
        "search_guide",
        "find_live_sports",
        "what_did_they_say",
        "recall_history"
    )

    val FALLBACK_EXTRA_TOOLS: List<String> = listOf(
        "launch_app",
        "set_reminder",
        "tv_intelligence",
        "web_lookup"
    )

    private data class ToolGroup(
        val id: String,
        val regex: Regex,
        val tools: List<String>
    )

    private val GROUPS: List<ToolGroup> = listOf(
        ToolGroup(
            id = "guide",
            regex = Regex(
                """\b(guide|epg|when\s+is|what\s+channel\s+is|what'?s\s+on|airing|showing|tonight|tv\s+schedule|schedule)\b""",
                RegexOption.IGNORE_CASE
            ),
            tools = listOf("search_guide", "set_reminder", "change_channel")
        ),
        ToolGroup(
            id = "playback_tune",
            regex = Regex(
                """\b(put\s+on|tune|switch\s+to|change\s+channel|mute|unmute|pause|resume|volume|louder|quieter|rewind|fast\s+forward|skip\s+ahead|skip\s+forward|stop\s+playing|channel\s+up|channel\s+down)\b""",
                RegexOption.IGNORE_CASE
            ),
            tools = listOf("change_channel", "playback_control")
        ),
        ToolGroup(
            id = "transcript_history",
            regex = Regex(
                """\b(what\s+did\s+they\s+say|just\s+said|did\s+they\s+say|transcript|history|earlier|watching\s+earlier|previously|recall|remember\s+when)\b""",
                RegexOption.IGNORE_CASE
            ),
            tools = listOf("what_did_they_say", "recall_history", "catch_me_up")
        ),
        ToolGroup(
            id = "channel_ops",
            regex = Regex(
                """\b(previous|last\s+channel|go\s+back|flip\s+back|jump\s+back|what\s+i\s+was\s+watching|back\s+to\s+(?:the\s+)?last|favorite|favorites|fav|unfavorite|pin\s+channel|restart|start\s+over|from\s+the\s+start|beginning)\b""",
                RegexOption.IGNORE_CASE
            ),
            tools = listOf("previous_channel", "toggle_favorite", "whats_on_favorites", "restart_show")
        ),
        ToolGroup(
            id = "sports_deep",
            regex = Regex(
                """\b(stat|stats|box\s*score|leader|leaders|passing|rushing|rebound|rebounds|win\s+prob|catch\s+me\s+up|recap|did\s+i\s+miss|what\s+happened|pin|unpin|score\s*bug|corner|scoreboard|game|games|score|scores|nfl|nba|mlb|nhl|ncaa|ncaaf|ncaab|ufc|f1|mls|soccer|football|basketball|baseball|hockey|quarter|inning|period|matchup|standings|close\s+game)\b""",
                RegexOption.IGNORE_CASE
            ),
            tools = listOf("find_live_sports", "get_game_stats", "catch_me_up", "pin_game_score")
        ),
        ToolGroup(
            id = "reminders_auto",
            regex = Regex(
                """\b(remind|reminder|reminders|forget\s+reminding|alert|alerts|notify|notification|when\s+.+\s+starts|schedule|cron|every|automation|automations|heartbeat|watch\s+rule|close\s+game|commercial\s+end|within\s+\d+\s+points?|if\s+it'?s\s+(?:close|within)|sleep|sleep\s+timer|timer|shut\s+off\s+in|turn\s+off\s+in|minutes?|mins?|hours?)\b""",
                RegexOption.IGNORE_CASE
            ),
            tools = listOf("set_reminder", "list_reminders", "cancel_reminder", "watch_automation", "sleep_timer")
        ),
        ToolGroup(
            id = "vod_media",
            regex = Regex(
                """\b(movie|movies|film|series|show\s+library|tv\s+shows?|search\s+shows?|do\s+we\s+have|episode|season|vod|on\s+demand|continue\s+watching|pick\s+up\s+where|left\s+off|put\s+on|resume|binge|recommend|for\s+you|tonight|curate|what\s+should\s+i\s+watch|x-?ray|who\s+is\s+that|actor|actress|cast|director|highlight|highlights|big\s+play|next\s+play|previous\s+play|moment|moments|bookmark|bookmarks|quote|jump\s+to|find\s+when|scene)\b""",
                RegexOption.IGNORE_CASE
            ),
            tools = listOf("search_vod", "play_vod", "tv_intelligence", "jump_to_moment")
        ),
        ToolGroup(
            id = "apps_links",
            regex = Regex(
                """\b(apps?|open|launch|installed|netflix|hbo|max|prime\s+video|prime|paramount|disney|mlb\s+app|hulu|espn\+|youtube|plex|spotify|channels\s+dvr|deep\s*link|uri|url|shortcut|shortcuts|search\s+.+\s+(?:on|in)|play\s+.+\s+(?:on|in))\b""",
                RegexOption.IGNORE_CASE
            ),
            tools = listOf("list_apps", "launch_app", "play_in_app", "open_deep_link", "run_shortcut")
        ),
        ToolGroup(
            id = "player_tv",
            regex = Regex(
                """\b(caption|captions|subtitles?|cc|ai\s+cc|power|wake|turn\s+off|turn\s+on|shut\s+down|hdmi|audio|sound|night\s+mode|smart\s+tv|2\.1|language|spanish|english|bedroom|living\s+room|basement|office|kitchen|den|other\s+tv|tailnet\s+tv|another\s+tv|screen\s+size|text\s+color)\b""",
                RegexOption.IGNORE_CASE
            ),
            tools = listOf("toggle_ai_cc", "tv_power", "player_settings", "control_other_tv")
        ),
        ToolGroup(
            id = "home_routines",
            regex = Regex(
                """\b(routine|routines|bedtime|movie\s+night|game\s+day|game\s+night|news\s+brief|morning|mode|webhook|webhooks|lights?|lamp|hue|home\s+assistant|smart\s+home|dim|brighten|wi-?fi|tailscale|exit\s+node|diagnos\w*|buffer|buffering|lag|slow|ram|memory|free\s+memory|kill\s+background|connection\s+health|health\s+check|network|internet|speed|signal|rssi)\b""",
                RegexOption.IGNORE_CASE
            ),
            tools = listOf("run_routine", "call_webhook", "device_network")
        ),
        ToolGroup(
            id = "profile_web",
            regex = Regex(
                """\b(soul|remember\s+that|remember\s+i'?m|not\s+into|my\s+favorite\s+teams?|favorite\s+teams?|my\s+favorite\s+leagues?|favorite\s+leagues?|my\s+team|my\s+league|i\s+like|i\s+hate|i\s+love|avoid|prefer|for\s+you\s+guidance|rerun|replay|weather|forecast|temperature|rain|snow|who\s+won|what\s+is|when\s+was|how\s+tall|how\s+many|define|wiki|wikipedia|fact|look\s*up)\b""",
                RegexOption.IGNORE_CASE
            ),
            tools = listOf("update_soul", "web_lookup")
        )
    )

    private val TOOL_BOOST_KEYWORDS: Map<String, List<String>> = mapOf(
        "previous_channel" to listOf("previous", "last channel", "go back", "flip back"),
        "toggle_favorite" to listOf("favorite", "unfavorite", "fav", "pin channel", "add to fav", "remove from fav"),
        "whats_on_favorites" to listOf("on my favorite", "on favorite", "favorites", "favs"),
        "restart_show" to listOf("restart", "start over", "from the start", "beginning"),
        "get_game_stats" to listOf("stat", "box score", "leader", "passing", "rushing", "rebound", "win prob"),
        "catch_me_up" to listOf("catch me up", "recap", "did i miss", "what happened"),
        "pin_game_score" to listOf("pin", "unpin", "score bug", "corner"),
        "set_reminder" to listOf("remind", "reminder", "alert", "notify"),
        "list_reminders" to listOf("list", "what reminder", "my reminder", "show reminder", "upcoming reminder"),
        "cancel_reminder" to listOf("cancel", "delete", "remove", "clear"),
        "watch_automation" to listOf("cron", "automation", "heartbeat", "every", "schedule", "watch rule", "commercial end", "close game", "within", "points late"),
        "sleep_timer" to listOf("sleep", "timer", "shut off in", "turn off in"),
        "search_vod" to listOf("find", "search", "do we have", "tv shows", "search shows", "movie", "series", "continue watching", "list"),
        "play_vod" to listOf("play", "watch", "resume", "put on", "pick up where", "left off", "movie", "episode", "series"),
        "tv_intelligence" to listOf("recommend", "tonight", "curate", "for you", "what should i watch", "x-ray", "xray", "who is that", "actor", "cast"),
        "jump_to_moment" to listOf("highlight", "moment", "bookmark", "jump to", "find when", "quote", "big play"),
        "list_apps" to listOf("installed", "what apps", "list apps", "which apps"),
        "launch_app" to listOf("open", "launch", "start"),
        "play_in_app" to listOf("search", "play", "on ", "in "),
        "open_deep_link" to listOf("deep link", "uri", "url", "http", "://"),
        "run_shortcut" to listOf("shortcut"),
        "toggle_ai_cc" to listOf("caption", "subtitle", "cc", "subtitles"),
        "tv_power" to listOf("power", "wake", "turn off", "turn on", "shut down", "hdmi"),
        "player_settings" to listOf("audio", "sound", "night mode", "smart tv", "2.1", "language", "spanish", "english", "color", "position", "size", "native"),
        "control_other_tv" to listOf("bedroom", "living room", "basement", "office", "kitchen", "den", "other tv", "another tv", "tailnet tv"),
        "run_routine" to listOf("routine", "bedtime", "movie night", "game day", "game night", "news brief", "morning", "mode"),
        "call_webhook" to listOf("webhook", "light", "lamp", "hue", "dim", "brighten", "home assistant", "smart home"),
        "device_network" to listOf("wifi", "wi-fi", "tailscale", "exit node", "diagnos", "buffer", "lag", "slow", "ram", "memory", "kill background", "connection health", "network", "internet", "signal"),
        "update_soul" to listOf("soul", "remember that", "remember i'm", "not into", "favorite team", "favorite teams", "favorite league", "favorite leagues", "my team", "my league", "i like", "i hate", "i love", "avoid", "prefer", "guidance", "rerun", "replay"),
        "web_lookup" to listOf("weather", "forecast", "temperature", "rain", "snow", "who won", "what is", "when was", "how tall", "how many", "define", "wiki", "fact", "look up")
    )

    fun selectToolNames(userText: String, maxTools: Int = MAX_LOCAL_TOOLS): Set<String> {
        val text = userText.trim().lowercase()
        val matchedGroups = GROUPS.filter { it.regex.containsMatchIn(text) }
        val selected = linkedSetOf<String>()

        when (matchedGroups.size) {
            0 -> {
                selected.addAll(CORE_TOOLS)
            }
            1 -> {
                // Single high-confidence family: emit its exact compact canonical tool list
                // so every turn in the family yields a byte-identical prefix for KV-cache reuse.
                matchedGroups[0].tools.take(maxTools).forEach { selected.add(it) }
            }
            else -> {
                val matchedCandidates = linkedSetOf<String>()
                for (group in matchedGroups) {
                    matchedCandidates.addAll(group.tools)
                }
                if (matchedCandidates.size <= maxTools) {
                    selected.addAll(matchedCandidates)
                } else {
                    val ranked = matchedCandidates.mapIndexed { idx, name ->
                        val keywords = TOOL_BOOST_KEYWORDS[name].orEmpty()
                        var score = 0
                        for (kw in keywords) {
                            if (text.contains(kw)) {
                                score += if (kw.contains(' ')) 3 else 2
                            }
                        }
                        Triple(name, score, idx)
                    }.sortedWith(compareByDescending<Triple<String, Int, Int>> { it.second }.thenBy { it.third })
                    ranked.take(maxTools).forEach { selected.add(it.first) }
                }
            }
        }
        return selected
    }

    fun filterToolsSchema(fullTools: JsonArray, selectedNames: Set<String>): JsonArray {
        val byName = LinkedHashMap<String, kotlinx.serialization.json.JsonElement>(fullTools.size)
        for (el in fullTools) {
            val name = runCatching {
                el.jsonObject["function"]?.jsonObject?.get("name")?.jsonPrimitive?.content
            }.getOrNull()
            if (name != null) {
                byName[name] = el
            }
        }
        return JsonArray(selectedNames.mapNotNull { byName[it] })
    }

    /**
     * Trims verbose tool & property descriptions for on-device llama.cpp prompt evaluation
     * while preserving exact tool names, parameter names, types, enums, and `required` lists.
     */
    fun compactToolsSchema(tools: JsonArray): JsonArray {
        val compacted = tools.map { el ->
            val obj = runCatching { el.jsonObject }.getOrNull() ?: return@map el
            val fn = obj["function"]?.let { runCatching { it.jsonObject }.getOrNull() } ?: return@map el
            val params = fn["parameters"]?.let { runCatching { it.jsonObject }.getOrNull() }
            val compactParams = params?.let { p ->
                val rawProps = p["properties"]?.let { runCatching { it.jsonObject }.getOrNull() }
                val compactProps = rawProps?.let { props ->
                    buildJsonObject {
                        props.forEach { (propName, propVal) ->
                            val propObj = runCatching { propVal.jsonObject }.getOrNull()
                            if (propObj != null) {
                                put(propName, buildJsonObject {
                                    propObj["type"]?.let { put("type", it) }
                                    propObj["enum"]?.let { put("enum", it) }
                                })
                            } else {
                                put(propName, propVal)
                            }
                        }
                    }
                }
                buildJsonObject {
                    p["type"]?.let { put("type", it) }
                    if (compactProps != null) put("properties", compactProps)
                    p["required"]?.let { put("required", it) }
                }
            }
            val desc = fn["description"]?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }
                ?.trim()
                ?.let { d ->
                    val firstSentence = d.substringBefore('.').trim()
                    val candidate = if (firstSentence.isNotBlank()) firstSentence else d
                    if (candidate.length <= 44) candidate else candidate.take(43).trimEnd()
                }
            buildJsonObject {
                obj["type"]?.let { put("type", it) }
                put("function", buildJsonObject {
                    fn["name"]?.let { put("name", it) }
                    if (!desc.isNullOrBlank()) put("description", JsonPrimitive(desc))
                    if (compactParams != null) put("parameters", compactParams)
                })
            }
        }
        return JsonArray(compacted)
    }
}
