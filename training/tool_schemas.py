"""Exact 26-tool JSON schemas and system prompt builder mirroring AssistantHarness.kt."""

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
        description="Control playback or TV volume.",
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
                ],
                "Action",
            ),
            "steps": _int_prop("Repeat count (1-5)"),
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
        properties={"seconds": _int_prop("Lookback seconds (10-600)")},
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
]

TOOL_NAMES: list[str] = [t["function"]["name"] for t in TOOLS]
TOOLS_BY_NAME: dict[str, dict[str, Any]] = {t["function"]["name"]: t for t in TOOLS}

BASE_SYSTEM_PROMPT = (
    "You are a concise living-room TV voice assistant inside an Android TV IPTV launcher. "
    "Use the provided tools to control channels, guide, reminders, sports scores/stats/recaps, "
    "pinned score bugs, routines, VOD, playback/volume, sleep timer, AI captions, HDMI-CEC power, "
    "apps, deep links, shortcuts, and tailnet TVs. "
    "Keep replies short (1-2 sentences) for TV display and speech."
)


def build_system_prompt(
    local_time: str = "Sat, Oct 24, 2026 7:42 PM",
    playing_line: str = "Currently playing: ESPN HD (SportsCenter).",
    apps: list[str] | None = None,
    shortcuts: list[str] | None = None,
    routines: list[str] | None = None,
    peers: list[str] | None = None,
    custom_note: str | None = None,
) -> str:
    """Build a system prompt matching AssistantHarness.buildSystemPrompt()."""
    parts = [BASE_SYSTEM_PROMPT]
    if custom_note:
        parts.append(f"\nUser preferences: {custom_note}")
    if apps:
        parts.append(f"\nInstalled apps: {', '.join(apps)}.")
    if shortcuts:
        parts.append(f"\nSaved deep-link shortcuts: {', '.join(shortcuts)}.")
    if routines:
        parts.append(f"\nSaved routines: {', '.join(routines)}.")
    peer_line = f"\nOther online TVs on tailnet: {', '.join(peers)}." if peers else ""
    parts.append(f"\n\nContext:\nLocal time: {local_time}\n{playing_line}{peer_line}")
    return "".join(parts)
