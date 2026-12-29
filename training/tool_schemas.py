"""Exact 36-tool JSON schemas and system prompt builder mirroring AssistantHarness.kt."""

from __future__ import annotations

import re
from typing import Any


def _str_prop(desc: str) -> dict[str, Any]:
    return {"type": "string", "description": desc}


def _int_prop(desc: str) -> dict[str, Any]:
    return {"type": "integer", "description": desc}


def _bool_prop(desc: str) -> dict[str, Any]:
    return {"type": "boolean", "description": desc}


def _enum_prop(values: list[str], desc: str | None = None) -> dict[str, Any]:
    prop: dict[str, Any] = {"type": "string", "enum": values}
    if desc is not None:
        prop["description"] = desc
    return prop


def _tool(
    name: str,
    description: str,
    properties: dict[str, Any],
    required: list[str] | None = None,
) -> dict[str, Any]:
    params: dict[str, Any] = {
        "type": "object",
        "properties": properties,
    }
    if required:
        params["required"] = required
    return {
        "type": "function",
        "function": {
            "name": name,
            "description": description,
            "parameters": params,
        },
    }


TOOLS: list[dict[str, Any]] = [
    _tool(
        name="change_channel",
        description="Tune live TV by channel name or number.",
        properties={"query": _str_prop("Channel name or number")},
        required=["query"],
    ),
    _tool(
        name="search_guide",
        description="Search TV guide for current/upcoming show times.",
        properties={
            "query": _str_prop("Show or channel keyword"),
            "hours_ahead": _int_prop("Hours ahead (default 24)"),
        },
        required=["query"],
    ),
    _tool(
        name="set_reminder",
        description="Set reminder for an upcoming show.",
        properties={
            "channel_query": _str_prop("Channel name/number"),
            "show_title": _str_prop("Show title"),
            "start_time_ms": _int_prop("Optional epoch ms"),
            "lead_minutes": _int_prop("Minutes before start (default 2)"),
        },
        required=["show_title"],
    ),
    _tool(
        name="list_reminders",
        description="List upcoming show reminders.",
        properties={},
    ),
    _tool(
        name="cancel_reminder",
        description="Cancel a show reminder by ID or title.",
        properties={
            "reminder_id": _str_prop("Reminder ID"),
            "show_title": _str_prop("Show title"),
        },
    ),
    _tool(
        name="toggle_ai_cc",
        description="Toggle on-device AI captions.",
        properties={"enabled": _bool_prop("true=on, false=off")},
        required=["enabled"],
    ),
    _tool(
        name="tv_power",
        description="HDMI-CEC TV power control.",
        properties={
            "action": _enum_prop(["wake", "sleep", "toggle"], "Power action"),
        },
        required=["action"],
    ),
    _tool(
        name="list_apps",
        description="List installed apps and deep-link shortcuts.",
        properties={},
    ),
    _tool(
        name="launch_app",
        description="Launch an installed TV app.",
        properties={"app": _str_prop("App name or package ID")},
        required=["app"],
    ),
    _tool(
        name="open_deep_link",
        description="Open a deep-link URI.",
        properties={
            "uri": _str_prop("Deep-link URI"),
            "app_package": _str_prop("Optional app/package"),
        },
        required=["uri"],
    ),
    _tool(
        name="run_shortcut",
        description="Run a saved deep-link shortcut.",
        properties={
            "shortcut": _str_prop("Shortcut name or ID"),
            "param": _str_prop("Optional parameter"),
        },
        required=["shortcut"],
    ),
    _tool(
        name="control_other_tv",
        description="Control another Xtream TV on Tailscale.",
        properties={
            "tv": _str_prop("Target TV hostname"),
            "action": _enum_prop(
                ["pause", "stop", "sleep", "wake", "tune_channel", "ask"], "Action"
            ),
            "arg": _str_prop("Optional argument"),
        },
        required=["tv", "action"],
    ),
    _tool(
        name="playback_control",
        description="Playback, seek, skip ad, or volume.",
        properties={
            "action": _enum_prop(
                [
                    "play_pause",
                    "rewind",
                    "fast_forward",
                    "stop",
                    "mute",
                    "volume_up",
                    "volume_down",
                    "skip_commercial",
                    "go_live",
                    "seek_relative",
                ]
            ),
            "steps": _int_prop("1-5"),
            "seconds": _int_prop("+/-s"),
        },
        required=["action"],
    ),
    _tool(
        name="restart_show",
        description="Restart live show from start via Catch-Up.",
        properties={"channel": _str_prop("Optional channel")},
    ),
    _tool(
        name="sleep_timer",
        description="Set, check, or cancel HDMI-CEC sleep timer.",
        properties={
            "action": _enum_prop(["set", "status", "cancel"], "Action"),
            "minutes": _int_prop("Minutes from now"),
            "when_show_ends": _bool_prop("Sleep when show ends"),
        },
        required=["action"],
    ),
    _tool(
        name="whats_on_favorites",
        description="Show what is on pinned favorite channels.",
        properties={},
    ),
    _tool(
        name="previous_channel",
        description="Switch to previous live channel.",
        properties={},
    ),
    _tool(
        name="toggle_favorite",
        description="Favorite or unfavorite a live channel.",
        properties={"channel": _str_prop("Optional channel")},
    ),
    _tool(
        name="search_vod",
        description="Search movies, series, and Continue Watching.",
        properties={
            "query": _str_prop("Title or genre"),
            "kind": _enum_prop(["all", "continue", "movie", "series"]),
        },
        required=["query"],
    ),
    _tool(
        name="play_vod",
        description="Resume or play a movie/series.",
        properties={
            "query": _str_prop("Title or ID"),
            "kind": _enum_prop(["auto", "continue", "movie", "series"]),
            "resume_latest": _bool_prop("Resume latest item"),
        },
    ),
    _tool(
        name="find_live_sports",
        description="Find live/upcoming games, scores, and channels.",
        properties={
            "league": _str_prop("all/nfl/nba/mlb/nhl/ncaaf/ncaab/mls/epl"),
            "team": _str_prop("Optional team"),
            "live_only": _bool_prop("Live only"),
        },
    ),
    _tool(
        name="what_did_they_say",
        description="Read recent AI CC captions.",
        properties={"seconds": _int_prop("Lookback seconds (10-1800)")},
    ),
    _tool(
        name="get_game_stats",
        description="Get live box score, stats, and plays for current or specified game.",
        properties={
            "query": _str_prop("Optional team"),
            "league": _str_prop("Optional league"),
            "event_id": _str_prop("Optional event ID"),
        },
    ),
    _tool(
        name="catch_me_up",
        description="Recap recent action in current game or show.",
        properties={
            "query": _str_prop("Optional team"),
            "minutes": _int_prop("Lookback minutes (1-10)"),
        },
    ),
    _tool(
        name="run_routine",
        description="Run a saved TV routine/macro (e.g. Bedtime, Game Night).",
        properties={"routine": _str_prop("Routine name or ID")},
        required=["routine"],
    ),
    _tool(
        name="pin_game_score",
        description="Pin, unpin, or clear live game score bug in TV corner.",
        properties={
            "query": _str_prop("Optional team or event ID"),
            "action": _enum_prop(["toggle", "pin", "unpin", "clear"]),
        },
    ),
    _tool(
        name="jump_to_moment",
        description="Search quote, jump highlight, or bookmark.",
        properties={
            "action": _enum_prop(
                ["search_quote", "next_highlight", "prev_highlight", "bookmark", "list"]
            ),
            "query": _str_prop("Keyword/label"),
        },
        required=["action"],
    ),
    _tool(
        name="player_settings",
        description="Audio, CC style, or track language.",
        properties={
            "audio_profile": _enum_prop(["off", "smart_tv_2_1", "night_mode"]),
            "native_cc": {"type": "boolean"},
            "caption_size": _enum_prop(["small", "medium", "large", "extra_large"]),
            "caption_color": _enum_prop(["white", "yellow", "cyan", "green", "amber", "magenta"]),
            "caption_position": _enum_prop(["bottom", "bottom_high", "top_lower", "top"]),
            "audio_language": _str_prop("e.g. en/es"),
            "subtitle_language": _str_prop("e.g. en/es"),
        },
    ),
    _tool(
        name="tv_intelligence",
        description="Live X-Ray or Tonight picks.",
        properties={
            "mode": _enum_prop(["xray", "curate"]),
            "mood": _str_prop("Mood"),
            "open_ui": {"type": "boolean"},
        },
        required=["mode"],
    ),
    _tool(
        name="device_network",
        description="Diagnostics, Wi-Fi, Tailscale, or free RAM.",
        properties={
            "action": _enum_prop(
                [
                    "diagnostics",
                    "wifi_status",
                    "wifi_connect",
                    "tailscale_status",
                    "tailscale_connect",
                    "tailscale_disconnect",
                    "tailscale_exit_node",
                    "free_memory",
                ]
            ),
            "arg": _str_prop("SSID/node"),
        },
        required=["action"],
    ),
    _tool(
        name="play_in_app",
        description="Search or open streaming app.",
        properties={
            "app": _str_prop("App"),
            "query": _str_prop("Title/ch"),
            "mode": _enum_prop(["search", "open", "live"]),
        },
        required=["app"],
    ),
    _tool(
        name="watch_automation",
        description="Alerts, heartbeats, and cron rules.",
        properties={
            "action": _enum_prop(["create", "list", "delete", "toggle", "run_now"]),
            "rule_id": _str_prop("ID/name"),
            "name": _str_prop("Name"),
            "trigger_type": _enum_prop(["close_game", "commercial_end", "game_start", "cron", "heartbeat"]),
            "cron_expr": _str_prop("5-field"),
            "interval_minutes": _int_prop("5-1440"),
            "team_or_league": _str_prop("Team/lg"),
            "point_margin": _int_prop("1-30"),
            "action_type": _enum_prop(
                ["notify", "tune_channel", "tune_game", "run_routine", "call_webhook", "ask_assistant", "curate_tonight"]
            ),
            "action_arg": _str_prop("Target"),
            "one_shot": {"type": "boolean"},
        },
        required=["action"],
    ),
    _tool(
        name="call_webhook",
        description="Trigger saved webhook.",
        properties={
            "name": _str_prop("Name/ID"),
            "payload": _str_prop("Payload"),
        },
        required=["name"],
    ),
    _tool(
        name="web_lookup",
        description="Weather or fact lookup.",
        properties={
            "query": _str_prop("Query"),
            "kind": _enum_prop(["auto", "weather", "fact"]),
        },
        required=["query"],
    ),
    _tool(
        name="update_soul",
        description="Save or remove a preference in SOUL.md (teams, leagues, taste, vibe).",
        properties={
            "section": _enum_prop(
                ["favorite_teams", "favorite_leagues", "viewing_taste", "spoilers_alerts", "curator_guidance", "vibe", "notes"]
            ),
            "entry": _str_prop("Preference"),
            "mode": _enum_prop(["add", "remove"]),
        },
        required=["section", "entry"],
    ),
    _tool(
        name="recall_history",
        description="Search quotes across channels or recall recent channels/actions.",
        properties={
            "kind": _enum_prop(["quote", "channels", "interactions"]),
            "query": _str_prop("Quote/keyword"),
            "minutes": _int_prop("Lookback min"),
        },
        required=["kind"],
    ),
]

TOOL_NAMES: list[str] = [t["function"]["name"] for t in TOOLS]
TOOLS_BY_NAME: dict[str, dict[str, Any]] = {t["function"]["name"]: t for t in TOOLS}

BASE_SYSTEM_PROMPT = (
    "You are a concise living-room TV voice assistant inside an Android TV IPTV launcher. "
    "Use the provided tools to control channels, guide, reminders, sports scores/stats/recaps, "
    "pinned score bugs, routines, VOD, playback/volume/seeking, moments/bookmarks, audio/caption settings, "
    "Live X-Ray/Tonight curation, device/network diagnostics, AI captions, HDMI-CEC power, apps, "
    "in-app search, deep links, shortcuts, watch automations/cron schedules, smart-home webhooks, "
    "web/weather lookup, SOUL.md preferences, session/quote history, and tailnet TVs. "
    "Keep replies short (1-2 sentences) for TV display and speech."
)

LOCAL_BASE_SYSTEM_PROMPT = (
    "You are a concise TV voice assistant inside an Android TV IPTV launcher. "
    "Use the provided tools when needed. Reply in 1-2 short sentences for TV display and speech."
)

LOCAL_MAX_TOOLS = 14

LOCAL_CORE_TOOLS: list[str] = [
    "change_channel",
    "playback_control",
    "search_guide",
    "find_live_sports",
    "what_did_they_say",
    "recall_history",
]

LOCAL_FALLBACK_EXTRA_TOOLS: list[str] = [
    "launch_app",
    "set_reminder",
    "tv_intelligence",
    "web_lookup",
]

LOCAL_TOOL_GROUPS: list[tuple[str, re.Pattern[str], list[str]]] = [
    (
        "channel_ops",
        re.compile(
            r"\b(previous|last\s+channel|go\s+back|flip\s+back|jump\s+back|what\s+i\s+was\s+watching|back\s+to\s+(?:the\s+)?last|favorite|favorites|fav|unfavorite|pin\s+channel|restart|start\s+over|from\s+the\s+start|beginning)\b",
            re.IGNORECASE,
        ),
        ["previous_channel", "toggle_favorite", "whats_on_favorites", "restart_show"],
    ),
    (
        "sports_deep",
        re.compile(
            r"\b(stat|stats|box\s*score|leader|leaders|passing|rushing|rebound|rebounds|win\s+prob|catch\s+me\s+up|recap|did\s+i\s+miss|what\s+happened|pin|unpin|score\s*bug|corner|scoreboard|game|games|score|scores|nfl|nba|mlb|nhl|ncaa|ncaaf|ncaab|ufc|f1|mls|soccer|football|basketball|baseball|hockey|quarter|inning|period|matchup|standings|close\s+game)\b",
            re.IGNORECASE,
        ),
        ["get_game_stats", "catch_me_up", "pin_game_score"],
    ),
    (
        "reminders_auto",
        re.compile(
            r"\b(remind|reminder|reminders|forget\s+reminding|alert|alerts|notify|notification|when\s+.+\s+starts|schedule|cron|every|automation|automations|heartbeat|watch\s+rule|close\s+game|commercial\s+end|within\s+\d+\s+points?|if\s+it'?s\s+(?:close|within)|sleep|sleep\s+timer|timer|shut\s+off\s+in|turn\s+off\s+in|minutes?|mins?|hours?)\b",
            re.IGNORECASE,
        ),
        ["set_reminder", "list_reminders", "cancel_reminder", "watch_automation", "sleep_timer"],
    ),
    (
        "vod_media",
        re.compile(
            r"\b(movie|movies|film|series|show\s+library|tv\s+shows?|search\s+shows?|do\s+we\s+have|episode|season|vod|on\s+demand|continue\s+watching|pick\s+up\s+where|left\s+off|put\s+on|resume|binge|recommend|for\s+you|tonight|curate|what\s+should\s+i\s+watch|x-?ray|who\s+is\s+that|actor|actress|cast|director|highlight|highlights|big\s+play|next\s+play|previous\s+play|moment|moments|bookmark|bookmarks|quote|jump\s+to|find\s+when|scene)\b",
            re.IGNORECASE,
        ),
        ["search_vod", "play_vod", "tv_intelligence", "jump_to_moment"],
    ),
    (
        "apps_links",
        re.compile(
            r"\b(apps?|open|launch|installed|netflix|hbo|max|prime\s+video|prime|paramount|disney|mlb\s+app|hulu|espn\+|youtube|plex|spotify|channels\s+dvr|deep\s*link|uri|url|shortcut|shortcuts|search\s+.+\s+(?:on|in)|play\s+.+\s+(?:on|in))\b",
            re.IGNORECASE,
        ),
        ["list_apps", "launch_app", "play_in_app", "open_deep_link", "run_shortcut"],
    ),
    (
        "player_tv",
        re.compile(
            r"\b(caption|captions|subtitles?|cc|ai\s+cc|power|wake|turn\s+off|turn\s+on|shut\s+down|hdmi|audio|sound|night\s+mode|smart\s+tv|2\.1|language|spanish|english|bedroom|living\s+room|basement|office|kitchen|den|other\s+tv|tailnet\s+tv|another\s+tv|screen\s+size|text\s+color)\b",
            re.IGNORECASE,
        ),
        ["toggle_ai_cc", "tv_power", "player_settings", "control_other_tv"],
    ),
    (
        "home_routines",
        re.compile(
            r"\b(routine|routines|bedtime|movie\s+night|game\s+day|game\s+night|news\s+brief|morning|mode|webhook|webhooks|lights?|lamp|hue|home\s+assistant|smart\s+home|dim|brighten|wi-?fi|tailscale|exit\s+node|diagnos\w*|buffer|buffering|lag|slow|ram|memory|free\s+memory|kill\s+background|connection\s+health|health\s+check|network|internet|speed|signal|rssi)\b",
            re.IGNORECASE,
        ),
        ["run_routine", "call_webhook", "device_network"],
    ),
    (
        "profile_web",
        re.compile(
            r"\b(soul|remember\s+that|remember\s+i'?m|not\s+into|my\s+favorite\s+teams?|favorite\s+teams?|my\s+favorite\s+leagues?|favorite\s+leagues?|my\s+team|my\s+league|i\s+like|i\s+hate|i\s+love|avoid|prefer|for\s+you\s+guidance|rerun|replay|weather|forecast|temperature|rain|snow|who\s+won|what\s+is|when\s+was|how\s+tall|how\s+many|define|wiki|wikipedia|fact|look\s*up)\b",
            re.IGNORECASE,
        ),
        ["update_soul", "web_lookup"],
    ),
]

LOCAL_TOOL_BOOST_KEYWORDS: dict[str, list[str]] = {
    "previous_channel": ["previous", "last channel", "go back", "flip back"],
    "toggle_favorite": ["favorite", "unfavorite", "fav", "pin channel", "add to fav", "remove from fav"],
    "whats_on_favorites": ["on my favorite", "on favorite", "favorites", "favs"],
    "restart_show": ["restart", "start over", "from the start", "beginning"],
    "get_game_stats": ["stat", "box score", "leader", "passing", "rushing", "rebound", "win prob"],
    "catch_me_up": ["catch me up", "recap", "did i miss", "what happened"],
    "pin_game_score": ["pin", "unpin", "score bug", "corner"],
    "set_reminder": ["remind", "reminder", "alert", "notify"],
    "list_reminders": ["list", "what reminder", "my reminder", "show reminder", "upcoming reminder"],
    "cancel_reminder": ["cancel", "delete", "remove", "clear"],
    "watch_automation": ["cron", "automation", "heartbeat", "every", "schedule", "watch rule", "commercial end", "close game", "within", "points late"],
    "sleep_timer": ["sleep", "timer", "shut off in", "turn off in"],
    "search_vod": ["find", "search", "do we have", "tv shows", "search shows", "movie", "series", "continue watching", "list"],
    "play_vod": ["play", "watch", "resume", "put on", "pick up where", "left off", "movie", "episode", "series"],
    "tv_intelligence": ["recommend", "tonight", "curate", "for you", "what should i watch", "x-ray", "xray", "who is that", "actor", "cast"],
    "jump_to_moment": ["highlight", "moment", "bookmark", "jump to", "find when", "quote", "big play"],
    "list_apps": ["installed", "what apps", "list apps", "which apps"],
    "launch_app": ["open", "launch", "start"],
    "play_in_app": ["search", "play", "on ", "in "],
    "open_deep_link": ["deep link", "uri", "url", "http", "://"],
    "run_shortcut": ["shortcut"],
    "toggle_ai_cc": ["caption", "subtitle", "cc", "subtitles"],
    "tv_power": ["power", "wake", "turn off", "turn on", "shut down", "hdmi"],
    "player_settings": ["audio", "sound", "night mode", "smart tv", "2.1", "language", "spanish", "english", "color", "position", "size", "native"],
    "control_other_tv": ["bedroom", "living room", "basement", "office", "kitchen", "den", "other tv", "another tv", "tailnet tv"],
    "run_routine": ["routine", "bedtime", "movie night", "game day", "game night", "news brief", "morning", "mode"],
    "call_webhook": ["webhook", "light", "lamp", "hue", "dim", "brighten", "home assistant", "smart home"],
    "device_network": ["wifi", "wi-fi", "tailscale", "exit node", "diagnos", "buffer", "lag", "slow", "ram", "memory", "kill background", "connection health", "network", "internet", "signal"],
    "update_soul": ["soul", "remember that", "remember i'm", "not into", "favorite team", "favorite teams", "favorite league", "favorite leagues", "my team", "my league", "i like", "i hate", "i love", "avoid", "prefer", "guidance", "rerun", "replay"],
    "web_lookup": ["weather", "forecast", "temperature", "rain", "snow", "who won", "what is", "when was", "how tall", "how many", "define", "wiki", "fact", "look up"],
}


def shortlist_local_tool_names(
    user_text: str,
    ensure_tools: list[str] | None = None,
    max_tools: int = LOCAL_MAX_TOOLS,
) -> set[str]:
    """Mirror of LocalToolShortlister.selectToolNames() for zero-skew fine-tuning."""
    text = (user_text or "").strip().lower()
    selected: list[str] = []
    seen: set[str] = set()

    def add_unique(name: str) -> None:
        if name in TOOLS_BY_NAME and name not in seen:
            seen.add(name)
            selected.append(name)

    for name in LOCAL_CORE_TOOLS:
        add_unique(name)
    for name in ensure_tools or []:
        add_unique(name)

    matched: list[str] = []
    matched_set: set[str] = set()
    for _, pattern, group_tools in LOCAL_TOOL_GROUPS:
        if pattern.search(text):
            for t in group_tools:
                if t not in seen and t not in matched_set:
                    matched_set.add(t)
                    matched.append(t)

    if not matched:
        for t in LOCAL_FALLBACK_EXTRA_TOOLS:
            if t not in seen and t not in matched_set:
                matched_set.add(t)
                matched.append(t)

    budget = max(0, max_tools - len(selected))
    if len(matched) <= budget:
        for t in matched:
            add_unique(t)
    else:
        scored = []
        for idx, name in enumerate(matched):
            score = 0
            for kw in LOCAL_TOOL_BOOST_KEYWORDS.get(name, []):
                if kw in text:
                    score += 3 if " " in kw else 2
            scored.append((-score, idx, name))
        scored.sort()
        for _, _, name in scored[:budget]:
            add_unique(name)

    return seen


def shortlist_local_tools(
    user_text: str,
    ensure_tools: list[str] | None = None,
    max_tools: int = LOCAL_MAX_TOOLS,
) -> list[dict[str, Any]]:
    """Return compact local tool schemas in canonical TOOLS order."""
    names = shortlist_local_tool_names(user_text, ensure_tools=ensure_tools, max_tools=max_tools)
    return [t for t in TOOLS if t["function"]["name"] in names]


def build_system_prompt(
    local_time: str = "Sat, Oct 24, 2026 7:42 PM",
    playing_line: str = "Currently playing: ESPN HD (SportsCenter).",
    apps: list[str] | None = None,
    shortcuts: list[str] | None = None,
    routines: list[str] | None = None,
    webhooks: list[str] | None = None,
    peers: list[str] | None = None,
    custom_note: str | None = None,
    soul_digest: str | None = None,
    ambient_context: str | None = None,
    live_captions_tail: str | None = None,
    compact_local: bool = False,
    active_tools: set[str] | None = None,
) -> str:
    """Build a KV-cache-friendly system prompt matching AssistantHarness.buildSystemPrompt()."""
    base = LOCAL_BASE_SYSTEM_PROMPT if compact_local else BASE_SYSTEM_PROMPT
    include_apps = not compact_local or active_tools is None or bool(active_tools & {"launch_app", "play_in_app", "list_apps"})
    include_shortcuts = not compact_local or active_tools is None or bool(active_tools & {"run_shortcut", "open_deep_link"})
    include_routines = not compact_local or active_tools is None or "run_routine" in active_tools
    include_webhooks = not compact_local or active_tools is None or "call_webhook" in active_tools
    include_peers = not compact_local or active_tools is None or "control_other_tv" in active_tools

    parts = [base]
    if soul_digest:
        s_txt = soul_digest[:259].rstrip() + "…" if (compact_local and len(soul_digest) > 260) else soul_digest
        parts.append(f"\nViewer profile (SOUL.md):\n{s_txt}")
    if custom_note:
        c_txt = custom_note[:199].rstrip() + "…" if (compact_local and len(custom_note) > 200) else custom_note
        parts.append(f"\nUser preferences: {c_txt}")
    if include_apps and apps:
        parts.append(f"\nInstalled apps: {', '.join(apps[:12] if compact_local else apps)}.")
    if include_shortcuts and shortcuts:
        parts.append(f"\nSaved deep-link shortcuts: {', '.join(shortcuts[:10] if compact_local else shortcuts)}.")
    if include_routines and routines:
        parts.append(f"\nSaved routines: {', '.join(routines[:8] if compact_local else routines)}.")
    if include_webhooks and webhooks:
        parts.append(f"\nSaved webhooks: {', '.join(webhooks[:8] if compact_local else webhooks)}.")
    ambient_line = f"\n{ambient_context}" if ambient_context else ""
    if live_captions_tail:
        tail = live_captions_tail[-100:].lstrip() if (compact_local and len(live_captions_tail) > 100) else live_captions_tail
        cap_line = f"\nLive captions (last 25s): {tail}"
    else:
        cap_line = ""
    peer_line = f"\nOther online TVs on tailnet: {', '.join(peers[:6] if compact_local else peers)}." if (include_peers and peers) else ""
    parts.append(f"\n\nContext:\nLocal time: {local_time}\n{playing_line}{ambient_line}{cap_line}{peer_line}")
    return "".join(parts)
