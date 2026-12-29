"""Exact 36-tool JSON schemas and system prompt builder mirroring AssistantHarness.kt."""

from __future__ import annotations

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
) -> str:
    """Build a KV-cache-friendly system prompt matching AssistantHarness.buildSystemPrompt()."""
    parts = [BASE_SYSTEM_PROMPT]
    if soul_digest:
        parts.append(f"\nViewer profile (SOUL.md):\n{soul_digest}")
    if custom_note:
        parts.append(f"\nUser preferences: {custom_note}")
    if apps:
        parts.append(f"\nInstalled apps: {', '.join(apps)}.")
    if shortcuts:
        parts.append(f"\nSaved deep-link shortcuts: {', '.join(shortcuts)}.")
    if routines:
        parts.append(f"\nSaved routines: {', '.join(routines)}.")
    if webhooks:
        parts.append(f"\nSaved webhooks: {', '.join(webhooks)}.")
    ambient_line = f"\n{ambient_context}" if ambient_context else ""
    cap_line = f"\nLive captions (last 25s): {live_captions_tail}" if live_captions_tail else ""
    peer_line = f"\nOther online TVs on tailnet: {', '.join(peers)}." if peers else ""
    parts.append(f"\n\nContext:\nLocal time: {local_time}\n{playing_line}{ambient_line}{cap_line}{peer_line}")
    return "".join(parts)
