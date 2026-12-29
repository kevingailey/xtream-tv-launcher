#!/usr/bin/env python3
"""Deterministic synthetic dataset generator for fine-tuning LFM2.5-VL on the 36 Xtream TV tools.

Pure Python stdlib — zero external dependencies.
"""

from __future__ import annotations

import argparse
import json
import random
from pathlib import Path
from typing import Any

from tool_schemas import (
    TOOLS,
    build_system_prompt,
    shortlist_local_tools,
)

CHANNELS = [
    ("ESPN", "101"),
    ("ESPN2", "102"),
    ("FS1", "104"),
    ("TNT", "108"),
    ("TBS", "109"),
    ("NBC", "4"),
    ("CBS", "2"),
    ("ABC", "7"),
    ("FOX", "11"),
    ("CNN", "200"),
    ("MSNBC", "201"),
    ("CNBC", "205"),
    ("HBO", "301"),
    ("Showtime", "310"),
    ("MLB Network", "121"),
    ("NFL Network", "122"),
    ("NBA TV", "123"),
    ("NHL Network", "124"),
    ("USA Network", "115"),
    ("Bravo", "118"),
    ("HGTV", "130"),
    ("Food Network", "131"),
    ("Discovery", "140"),
    ("National Geographic", "142"),
    ("Comedy Central", "150"),
    ("FX", "155"),
    ("AMC", "158"),
    ("Disney Channel", "170"),
    ("Nickelodeon", "171"),
    ("Weather Channel", "190"),
    ("NESN", "210"),
    ("YES Network", "211"),
    ("SNY", "212"),
    ("Marquee Sports", "214"),
]

SHOWS = [
    "SportsCenter",
    "Monday Night Football",
    "Sunday Night Football",
    "Jeopardy",
    "Wheel of Fortune",
    "60 Minutes",
    "Shark Tank",
    "The Last of Us",
    "Severance",
    "White Lotus",
    "Top Chef",
    "Dateline",
    "NBA on TNT",
    "Baseball Tonight",
    "Morning Joe",
    "House Hunters",
    "Meet the Press",
    "The Bear",
    "SNL",
    "South Park",
]

MOVIES = [
    ("Dune", "2021"),
    ("Oppenheimer", "2023"),
    ("Interstellar", "2014"),
    ("The Batman", "2022"),
    ("Heat", "1995"),
    ("Top Gun Maverick", "2022"),
    ("Inception", "2010"),
    ("Blade Runner 2049", "2017"),
    ("Spider-Verse", "2023"),
    ("Moneyball", "2011"),
    ("John Wick", "2014"),
    ("Arrival", "2016"),
]

SERIES = [
    ("Breaking Bad", "2008"),
    ("Better Call Saul", "2015"),
    ("The Wire", "2002"),
    ("Succession", "2018"),
    ("Ted Lasso", "2020"),
    ("Shogun", "2024"),
    ("Andor", "2022"),
    ("Fargo", "2014"),
    ("The Sopranos", "1999"),
    ("True Detective", "2014"),
]

APPS = [
    "HBO Max",
    "Prime Video",
    "Paramount+",
    "MLB",
    "Disney+",
    "Netflix",
    "Channels DVR",
    "YouTube",
    "Spotify",
    "Plex",
]

SHORTCUTS = [
    ("mlb_live", "MLB Live Game"),
    ("hbo_search", "HBO Max Search"),
    ("channels_guide", "Channels DVR Guide"),
    ("prime_tnf", "Prime Thursday Night Football"),
    ("paramount_ucl", "Paramount Champions League"),
    ("disney_kids", "Disney Kids"),
    ("netflix_continue", "Netflix Continue Watching"),
]

ROUTINES = [
    ("bedtime", "Bedtime"),
    ("game_night", "Game Night"),
    ("morning", "Morning"),
    ("quiet", "Quiet"),
    ("movie_night", "Movie Night"),
    ("news_brief", "News Brief"),
]

WEBHOOKS = [
    ("movie_lights", "Movie Lights"),
    ("dim_living_room", "Dim Living Room"),
    ("porch_lights", "Porch Lights"),
    ("bedtime_scene", "Bedtime Scene"),
    ("ntfy_phone", "Notify Phone"),
]

CITIES = [
    "Denver",
    "Seattle",
    "Boston",
    "Austin",
    "Chicago",
    "Miami",
    "Phoenix",
    "Atlanta",
]

PEERS = [
    "bedroom-tv",
    "office-tv",
    "kitchen-tv",
    "basement-tv",
    "patio-tv",
    "guest-room",
]

LEAGUES_AND_TEAMS = [
    ("nfl", "Chiefs", "Bills", "KC", "BUF"),
    ("nfl", "Eagles", "Cowboys", "PHI", "DAL"),
    ("nfl", "49ers", "Lions", "SF", "DET"),
    ("nfl", "Packers", "Bears", "GB", "CHI"),
    ("nba", "Celtics", "Lakers", "BOS", "LAL"),
    ("nba", "Nuggets", "Suns", "DEN", "PHX"),
    ("nba", "Knicks", "Bucks", "NYK", "MIL"),
    ("nba", "Warriors", "Mavericks", "GSW", "DAL"),
    ("mlb", "Yankees", "Red Sox", "NYY", "BOS"),
    ("mlb", "Dodgers", "Padres", "LAD", "SD"),
    ("mlb", "Cubs", "Cardinals", "CHC", "STL"),
    ("mlb", "Braves", "Phillies", "ATL", "PHI"),
    ("nhl", "Rangers", "Bruins", "NYR", "BOS"),
    ("nhl", "Oilers", "Panthers", "EDM", "FLA"),
    ("ncaaf", "Georgia", "Alabama", "UGA", "ALA"),
    ("ncaab", "Duke", "North Carolina", "DUKE", "UNC"),
    ("mls", "Inter Miami", "LAFC", "MIA", "LAFC"),
    ("epl", "Arsenal", "Liverpool", "ARS", "LIV"),
]

LOCAL_TIMES = [
    "Sun, Oct 18, 2026 1:15 PM",
    "Mon, Oct 19, 2026 8:20 PM",
    "Tue, Oct 20, 2026 6:45 PM",
    "Thu, Oct 22, 2026 9:10 PM",
    "Fri, Oct 23, 2026 7:30 PM",
    "Sat, Oct 24, 2026 3:55 PM",
    "Sun, Nov 1, 2026 11:05 AM",
]

PLAYING_STATES = [
    "Currently playing: ESPN HD (SportsCenter).",
    "Currently playing: NBC 4 (Sunday Night Football).",
    "Currently playing: TNT (NBA on TNT).",
    "Currently playing: CNN (Newsroom).",
    "Currently playing: HBO (The Last of Us).",
    "Current screen: HOME.",
    "Current screen: LIVE_TV.",
]

DEEP_LINKS = [
    ("max://search?q=Dune", "HBO Max", "open dune on hbo max"),
    ("https://www.netflix.com/title/80192098", "Netflix", "deep link to money heist on netflix"),
    ("disneyplus://content/starwars", "Disney+", "open the star wars hub on disney plus"),
    ("mlb://game/today", "MLB", "open today's mlb game deep link"),
    ("aiv://aiv/resume?gti=amzn1.dv.gti.123", "Prime Video", "launch prime video uri aiv://aiv/resume?gti=amzn1.dv.gti.123"),
    ("channels://tv/101", "Channels DVR", "open channels://tv/101"),
    ("pplus://live/cbs", "Paramount+", "open paramount plus live cbs link"),
]

POLITE_PREFIXES = [
    "",
    "",
    "",
    "hey tv ",
    "please ",
    "can you ",
    "could you ",
    "hey ",
]


def _maybe_asr_style(rng: random.Random, text: str) -> str:
    prefix = rng.choice(POLITE_PREFIXES)
    out = (prefix + text).strip()
    if rng.random() < 0.45:
        out = out.lower().rstrip("?.!")
    return out


def _tc(idx: int, name: str, arguments: dict[str, Any]) -> dict[str, Any]:
    return {
        "id": f"call_{idx}",
        "type": "function",
        "function": {
            "name": name,
            "arguments": json.dumps(arguments, separators=(",", ":")),
        },
    }


def _random_system_prompt(rng: random.Random, active_tools: set[str] | None = None) -> str:
    apps = rng.sample(APPS, k=rng.randint(5, 8))
    shortcuts = [name for _, name in rng.sample(SHORTCUTS, k=rng.randint(2, 4))]
    routines = [name for _, name in rng.sample(ROUTINES, k=rng.randint(3, 5))]
    webhooks = [name for _, name in rng.sample(WEBHOOKS, k=rng.randint(0, 3))]
    peers = rng.sample(PEERS, k=rng.randint(0, 3))
    custom = rng.choice([None, None, None, "Prefer MLB or ESPN for live sports."])
    soul_digest = rng.choice([
        None,
        None,
        "Teams: Broncos, Nuggets, Cubs. Leagues: NFL, NBA, MLB.",
        "Teams: Lakers, Dodgers. Leagues: NBA, MLB. Likes: sci-fi, comedy.",
        "Teams: Chiefs, Royals. Vibe: concise sports-fan tone.",
        "Teams: Arsenal, Bruins. Rules: avoid spoilers.",
    ])
    ambient_ctx = rng.choice([
        None,
        None,
        "Playback: 14m left · Timeshift on · AI CC on\nRecent: FS1 (18m ago) → TNT (6m ago) → ESPN (now)",
        "Playback: 22m left · AI CC on\nGame: LAL 98-99 BOS (Q4 1:42)\nState: Audio: Night Mode",
        "Recent: NBC (12m ago) → CBS (now)\nState: In commercial · Sleep: 32m",
    ])
    live_tail = rng.choice([
        None,
        None,
        None,
        "Third and four from the 38, shotgun formation, pressure coming off the edge.",
        "And that brings up a big story out of Los Angeles ahead of the trade deadline.",
        "Coming up next after the break we have highlights from tonight's matchup.",
    ])
    return build_system_prompt(
        local_time=rng.choice(LOCAL_TIMES),
        playing_line=rng.choice(PLAYING_STATES),
        apps=apps,
        shortcuts=shortcuts,
        routines=routines,
        webhooks=webhooks or None,
        peers=peers or None,
        custom_note=custom,
        soul_digest=soul_digest,
        ambient_context=ambient_ctx,
        live_captions_tail=live_tail,
        compact_local=True,
        active_tools=active_tools,
    )


def _make_record(
    messages: list[dict[str, Any]],
    category: str,
    expected_tools: list[str],
    rng: random.Random | None = None,
) -> dict[str, Any]:
    user_text = next((m["content"] for m in messages if m.get("role") == "user" and isinstance(m.get("content"), str)), "")
    row_tools = shortlist_local_tools(user_text, ensure_tools=expected_tools, max_tools=14)
    active_names = {t["function"]["name"] for t in row_tools}
    # Rebuild system prompt conditionally matching active shortlisted tools when rng is available
    rewritten_msgs = list(messages)
    if rng is not None and rewritten_msgs and rewritten_msgs[0].get("role") == "system":
        rewritten_msgs[0] = {"role": "system", "content": _random_system_prompt(rng, active_tools=active_names)}
    return {
        "messages": rewritten_msgs,
        "tools": row_tools,
        "meta": {
            "category": category,
            "expected_tools": expected_tools,
        },
    }


def _gen_single_tool(rng: random.Random, tool_name: str) -> dict[str, Any]:
    sys_msg = {"role": "system", "content": _random_system_prompt(rng)}

    if tool_name == "change_channel":
        ch_name, ch_num = rng.choice(CHANNELS)
        if rng.random() < 0.35:
            q = ch_num
            prompts = [
                f"channel {ch_num}",
                f"switch to channel {ch_num}",
                f"tune to {ch_num}",
                f"put on {ch_num}",
                f"go to channel {ch_num}",
            ]
        else:
            q = ch_name
            prompts = [
                f"put on {ch_name}",
                f"switch to {ch_name}",
                f"tune to {ch_name}",
                f"turn the tv to {ch_name}",
                f"change the channel to {ch_name}",
                f"watch {ch_name}",
                f"flip over to {ch_name}",
                f"let's watch {ch_name}",
            ]
        user = _maybe_asr_style(rng, rng.choice(prompts))
        args = {"query": q}

    elif tool_name == "search_guide":
        if rng.random() < 0.7:
            kw = rng.choice(SHOWS)
            prompts = [
                f"when is {kw} on?",
                f"find {kw} in the guide",
                f"is {kw} airing tonight?",
                f"what time does {kw} start?",
                f"search the guide for {kw}",
            ]
        else:
            kw, _ = rng.choice(CHANNELS)
            prompts = [
                f"what's on {kw} later?",
                f"check the schedule for {kw}",
                f"show me what's coming up on {kw}",
            ]
        args = {"query": kw}
        if rng.random() < 0.45:
            hrs = rng.choice([3, 6, 12, 24, 48, 72])
            args["hours_ahead"] = hrs
            prompts = [f"is {kw} on in the next {hrs} hours?"]
        user = _maybe_asr_style(rng, rng.choice(prompts))

    elif tool_name == "set_reminder":
        show = rng.choice(SHOWS)
        ch_name, _ = rng.choice(CHANNELS)
        lead = rng.choice([2, 5, 10, 15])
        variant = rng.randrange(4)
        if variant == 0:
            user = f"remind me when {show} starts"
            args = {"show_title": show}
        elif variant == 1:
            user = f"set a reminder for {show} on {ch_name}"
            args = {"show_title": show, "channel_query": ch_name}
        elif variant == 2:
            user = f"remind me {lead} minutes before {show}"
            args = {"show_title": show, "lead_minutes": lead}
        else:
            user = f"alert me {lead} mins before {show} airs on {ch_name}"
            args = {"show_title": show, "channel_query": ch_name, "lead_minutes": lead}
        user = _maybe_asr_style(rng, user)

    elif tool_name == "list_reminders":
        user = _maybe_asr_style(
            rng,
            rng.choice([
                "what reminders do I have?",
                "list my reminders",
                "show upcoming show reminders",
                "check my tv reminders",
                "did I set any reminders for tonight?",
            ]),
        )
        args = {}

    elif tool_name == "cancel_reminder":
        show = rng.choice(SHOWS)
        if rng.random() < 0.85:
            user = _maybe_asr_style(
                rng,
                rng.choice([
                    f"cancel the reminder for {show}",
                    f"remove my {show} reminder",
                    f"delete the {show} alert",
                    f"forget reminding me about {show}",
                ]),
            )
            args = {"show_title": show}
        else:
            rid = f"rem_{rng.randint(10, 99)}"
            user = f"cancel reminder id {rid}"
            args = {"reminder_id": rid}

    elif tool_name == "toggle_ai_cc":
        enabled = rng.choice([True, False])
        if enabled:
            prompts = [
                "turn on AI captions",
                "enable subtitles",
                "turn captions on",
                "I can't hear what they're saying, turn on CC",
                "switch live captions on",
            ]
        else:
            prompts = [
                "turn off AI captions",
                "disable subtitles",
                "hide the captions",
                "turn CC off",
                "stop live captions",
            ]
        user = _maybe_asr_style(rng, rng.choice(prompts))
        args = {"enabled": enabled}

    elif tool_name == "tv_power":
        action = rng.choice(["wake", "sleep", "toggle"])
        if action == "wake":
            prompts = ["turn on the tv", "wake up the tv", "power on the television"]
        elif action == "sleep":
            prompts = ["turn off the tv", "put the tv to sleep", "power down the tv", "shut off the screen"]
        else:
            prompts = ["toggle tv power", "hit the tv power button"]
        user = _maybe_asr_style(rng, rng.choice(prompts))
        args = {"action": action}

    elif tool_name == "list_apps":
        user = _maybe_asr_style(
            rng,
            rng.choice([
                "what apps are installed?",
                "list my apps and shortcuts",
                "show installed tv apps",
                "what streaming apps do I have?",
            ]),
        )
        args = {}

    elif tool_name == "launch_app":
        app = rng.choice(APPS)
        user = _maybe_asr_style(
            rng,
            rng.choice([
                f"open {app}",
                f"launch {app}",
                f"start the {app} app",
                f"take me to {app}",
                f"switch to {app}",
            ]),
        )
        args = {"app": app}

    elif tool_name == "open_deep_link":
        uri, pkg, phrase = rng.choice(DEEP_LINKS)
        user = _maybe_asr_style(rng, phrase)
        args = {"uri": uri}
        if rng.random() < 0.7:
            args["app_package"] = pkg

    elif tool_name == "run_shortcut":
        sc_id, sc_name = rng.choice(SHORTCUTS)
        if rng.random() < 0.35:
            param = rng.choice(["Dune", "Yankees", "Severance", "NFL"])
            user = _maybe_asr_style(rng, f"run the {sc_name} shortcut for {param}")
            args = {"shortcut": sc_name, "param": param}
        else:
            key = sc_name if rng.random() < 0.75 else sc_id
            user = _maybe_asr_style(
                rng,
                rng.choice([
                    f"run shortcut {key}",
                    f"fire up the {sc_name} shortcut",
                    f"use my {sc_name} deep link shortcut",
                ]),
            )
            args = {"shortcut": key}

    elif tool_name == "control_other_tv":
        peer = rng.choice(PEERS)
        peer_label = peer.replace("-", " ")
        action = rng.choice(["pause", "stop", "sleep", "wake", "tune_channel", "ask"])
        args = {"tv": peer, "action": action}
        if action == "tune_channel":
            ch_name, _ = rng.choice(CHANNELS)
            args["arg"] = ch_name
            user = f"put {ch_name} on the {peer_label}"
        elif action == "ask":
            q = rng.choice(["what's on", "check the Yankees score", "turn on captions"])
            args["arg"] = q
            user = f"ask the {peer_label} to {q}"
        elif action == "pause":
            user = f"pause the {peer_label}"
        elif action == "stop":
            user = f"stop playback on the {peer_label}"
        elif action == "sleep":
            user = f"turn off the {peer_label}"
        else:
            user = f"wake up the {peer_label}"
        user = _maybe_asr_style(rng, user)

    elif tool_name == "playback_control":
        action = rng.choice(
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
        )
        args = {"action": action}
        if action == "play_pause":
            user = rng.choice(["pause", "resume playback", "pause the game", "play"])
        elif action == "stop":
            user = rng.choice(["stop the stream", "stop watching", "stop playback"])
        elif action == "mute":
            user = rng.choice(["mute the tv", "unmute", "silence the audio"])
        elif action == "skip_commercial":
            user = rng.choice(["skip this commercial", "skip the ad break", "skip commercial"])
        elif action == "go_live":
            user = rng.choice(["go live", "jump to live", "catch up to live"])
        elif action == "seek_relative":
            delta = rng.choice([-120, -60, -30, 30, 60, 120, 300])
            args["seconds"] = delta
            if delta < 0:
                secs = -delta
                user = f"go back {secs // 60} minutes" if secs >= 60 and secs % 60 == 0 else f"go back {secs} seconds"
            else:
                user = f"skip ahead {delta // 60} minutes" if delta >= 60 and delta % 60 == 0 else f"jump forward {delta} seconds"
        elif action == "volume_up":
            if rng.random() < 0.5:
                steps = rng.randint(1, 5)
                args["steps"] = steps
                user = f"turn the volume up {steps}"
            else:
                user = rng.choice(["volume up", "louder please", "turn it up"])
        elif action == "volume_down":
            if rng.random() < 0.5:
                steps = rng.randint(1, 5)
                args["steps"] = steps
                user = f"volume down by {steps}"
            else:
                user = rng.choice(["volume down", "quieter", "turn it down a bit"])
        elif action == "rewind":
            if rng.random() < 0.5:
                steps = rng.randint(1, 4)
                args["steps"] = steps
                user = f"rewind {steps} times"
            else:
                user = rng.choice(["rewind", "go back a little", "skip back"])
        else:
            if rng.random() < 0.5:
                steps = rng.randint(1, 4)
                args["steps"] = steps
                user = f"fast forward {steps}"
            else:
                user = rng.choice(["fast forward", "skip ahead", "skip the commercials"])
        user = _maybe_asr_style(rng, user)

    elif tool_name == "restart_show":
        if rng.random() < 0.6:
            user = _maybe_asr_style(
                rng,
                rng.choice([
                    "restart this show",
                    "start this program from the beginning",
                    "watch this from the start",
                    "restart the current game",
                ]),
            )
            args = {}
        else:
            ch_name, _ = rng.choice(CHANNELS)
            user = _maybe_asr_style(rng, f"restart what's on {ch_name} from the beginning")
            args = {"channel": ch_name}

    elif tool_name == "sleep_timer":
        action = rng.choices(["set", "status", "cancel"], weights=[0.6, 0.2, 0.2])[0]
        if action == "set":
            if rng.random() < 0.3:
                user = rng.choice([
                    "turn the tv off when this show ends",
                    "sleep when the game finishes",
                    "set sleep timer for end of show",
                ])
                args = {"action": "set", "when_show_ends": True}
            else:
                mins = rng.choice([15, 20, 30, 45, 60, 90, 120])
                user = rng.choice([
                    f"set a sleep timer for {mins} minutes",
                    f"sleep in {mins} mins",
                    f"shut off the tv in {mins} minutes",
                ])
                args = {"action": "set", "minutes": mins}
        elif action == "status":
            user = rng.choice([
                "how much time is left on the sleep timer?",
                "check the sleep timer",
                "is a sleep timer set?",
            ])
            args = {"action": "status"}
        else:
            user = rng.choice([
                "cancel the sleep timer",
                "turn off the sleep timer",
                "clear sleep timer",
            ])
            args = {"action": "cancel"}
        user = _maybe_asr_style(rng, user)

    elif tool_name == "whats_on_favorites":
        user = _maybe_asr_style(
            rng,
            rng.choice([
                "what's on my favorites?",
                "check my favorite channels",
                "what's playing on my pinned channels?",
                "anything good on favorites right now?",
            ]),
        )
        args = {}

    elif tool_name == "previous_channel":
        user = _maybe_asr_style(
            rng,
            rng.choice([
                "go back to the last channel",
                "previous channel",
                "flip back",
                "jump back to what I was watching",
            ]),
        )
        args = {}

    elif tool_name == "toggle_favorite":
        if rng.random() < 0.6:
            user = _maybe_asr_style(
                rng,
                rng.choice([
                    "favorite this channel",
                    "add this channel to favorites",
                    "unfavorite this channel",
                    "remove this channel from my favorites",
                ]),
            )
            args = {}
        else:
            ch_name, _ = rng.choice(CHANNELS)
            user = _maybe_asr_style(rng, f"add {ch_name} to my favorites")
            args = {"channel": ch_name}

    elif tool_name == "search_vod":
        roll = rng.random()
        if roll < 0.4:
            title, _ = rng.choice(MOVIES)
            kind = "movie"
            prompts = [
                f"find the movie {title}",
                f"do we have {title} on VOD?",
                f"search movies for {title}",
            ]
        elif roll < 0.8:
            title, _ = rng.choice(SERIES)
            kind = "series"
            prompts = [
                f"search shows for {title}",
                f"is {title} in TV shows?",
                f"find the series {title}",
            ]
        else:
            title = rng.choice(["sci-fi", "comedy", "thriller", "action", "documentary"])
            kind = "all"
            prompts = [f"find me a good {title} to watch", f"search VOD for {title}"]
        user = _maybe_asr_style(rng, rng.choice(prompts))
        args = {"query": title, "kind": kind}

    elif tool_name == "play_vod":
        roll = rng.random()
        if roll < 0.3:
            user = _maybe_asr_style(
                rng,
                rng.choice([
                    "resume what I was watching",
                    "continue my last show",
                    "pick up where I left off",
                ]),
            )
            args = {"kind": "continue", "resume_latest": True}
        elif roll < 0.65:
            title, _ = rng.choice(MOVIES)
            user = _maybe_asr_style(rng, f"play the movie {title}")
            args = {"query": title, "kind": "movie"}
        else:
            title, _ = rng.choice(SERIES)
            user = _maybe_asr_style(rng, f"put on {title}")
            args = {"query": title, "kind": "auto"}

    elif tool_name == "find_live_sports":
        league, team_a, team_b, _, _ = rng.choice(LEAGUES_AND_TEAMS)
        variant = rng.randrange(4)
        if variant == 0:
            user = f"is the {team_a} game on right now?"
            args = {"league": league, "team": team_a, "live_only": True}
        elif variant == 1:
            user = f"what channel is {team_a} vs {team_b} on?"
            args = {"league": league, "team": team_a}
        elif variant == 2:
            user = f"show me live {league.upper()} scores"
            args = {"league": league, "live_only": True}
        else:
            user = rng.choice([
                "what sports are live right now?",
                "any live games on?",
                "check today's sports schedule",
            ])
            args = {"league": "all", "live_only": True}
        user = _maybe_asr_style(rng, user)

    elif tool_name == "what_did_they_say":
        if rng.random() < 0.5:
            secs = rng.choice([120, 300, 600, 900, 1200])
            mins = secs // 60
            user = rng.choice([
                f"what did they say in the last {mins} minutes?",
                f"recap the last {mins} minutes of dialogue",
                f"what was talked about {mins} minutes ago?",
            ])
            args = {"seconds": secs}
        else:
            user = rng.choice([
                "what did they just say?",
                "repeat the last line",
                "I missed what the announcer said",
                "read the last captions",
            ])
            args = {}
        user = _maybe_asr_style(rng, user)

    elif tool_name == "get_game_stats":
        league, team_a, _, _, _ = rng.choice(LEAGUES_AND_TEAMS)
        if rng.random() < 0.45:
            user = rng.choice([
                "show me the box score",
                "what are the stats for this game?",
                "who is leading this game in points?",
                "give me the live game stats",
            ])
            args = {}
        else:
            user = rng.choice([
                f"how is {team_a} doing in the box score?",
                f"get stats for the {team_a} game",
                f"who's leading the {team_a} game right now?",
            ])
            args = {"query": team_a, "league": league}
        user = _maybe_asr_style(rng, user)

    elif tool_name == "catch_me_up":
        _, team_a, _, _, _ = rng.choice(LEAGUES_AND_TEAMS)
        variant = rng.randrange(3)
        if variant == 0:
            user = rng.choice([
                "catch me up",
                "what did I miss?",
                "recap what just happened",
                "give me a quick recap",
            ])
            args = {}
        elif variant == 1:
            mins = rng.choice([2, 3, 5, 10])
            user = f"catch me up on the last {mins} minutes"
            args = {"minutes": mins}
        else:
            user = f"catch me up on the {team_a} game"
            args = {"query": team_a, "minutes": 5}
        user = _maybe_asr_style(rng, user)

    elif tool_name == "run_routine":
        r_id, r_name = rng.choice(ROUTINES)
        key = r_name if rng.random() < 0.7 else r_id
        user = _maybe_asr_style(
            rng,
            rng.choice([
                f"run {r_name}",
                f"start {r_name} mode",
                f"activate the {r_name} routine",
                f"run the {key} routine",
            ]),
        )
        args = {"routine": key}

    elif tool_name == "pin_game_score":
        _, team_a, _, _, _ = rng.choice(LEAGUES_AND_TEAMS)
        action = rng.choices(["pin", "unpin", "clear", "toggle"], weights=[0.5, 0.2, 0.2, 0.1])[0]
        if action == "clear":
            user = rng.choice(["clear all pinned scores", "unpin all games", "hide the score bugs"])
            args = {"action": "clear"}
        elif action == "unpin":
            user = f"unpin the {team_a} score"
            args = {"query": team_a, "action": "unpin"}
        elif action == "toggle":
            user = f"toggle the score bug for {team_a}"
            args = {"query": team_a, "action": "toggle"}
        else:
            if rng.random() < 0.7:
                user = rng.choice([
                    f"pin the {team_a} score to the corner",
                    f"keep an eye on the {team_a} game",
                    f"put the {team_a} score in the corner",
                ])
                args = {"query": team_a, "action": "pin"}
            else:
                user = "pin this game's score"
                args = {"action": "pin"}
        user = _maybe_asr_style(rng, user)

    elif tool_name == "jump_to_moment":
        action = rng.choice(["search_quote", "next_highlight", "prev_highlight", "bookmark", "list"])
        if action == "search_quote":
            kw = rng.choice(["trade", "injury", "touchdown", "overtime", "contract", "election"])
            user = rng.choice([f"jump to when they mentioned {kw}", f"find where they talked about {kw}"])
            args = {"action": "search_quote", "query": kw}
        elif action == "next_highlight":
            user = rng.choice(["jump to the next highlight", "skip to next moment"])
            args = {"action": "next_highlight"}
        elif action == "prev_highlight":
            user = rng.choice(["go back to the last highlight", "previous big play"])
            args = {"action": "prev_highlight"}
        elif action == "bookmark":
            if rng.random() < 0.5:
                lbl = rng.choice(["great play", "funny line", "halftime"])
                user = f"bookmark this moment as {lbl}"
                args = {"action": "bookmark", "query": lbl}
            else:
                user = rng.choice(["bookmark this moment", "save this moment"])
                args = {"action": "bookmark"}
        else:
            user = rng.choice(["list my bookmarks", "what highlights are saved?"])
            args = {"action": "list"}
        user = _maybe_asr_style(rng, user)

    elif tool_name == "player_settings":
        variant = rng.randrange(5)
        if variant == 0:
            prof = rng.choice(["night_mode", "smart_tv_2_1", "off"])
            user = {
                "night_mode": "turn on late night audio",
                "smart_tv_2_1": "turn on smart 2.1 dialogue boost",
                "off": "turn off smart audio processing",
            }[prof]
            args = {"audio_profile": prof}
        elif variant == 1:
            size = rng.choice(["small", "medium", "large", "extra_large"])
            user = f"make captions {size.replace('_', ' ')}"
            args = {"caption_size": size}
        elif variant == 2:
            color = rng.choice(["yellow", "white", "cyan", "amber"])
            user = f"change caption color to {color}"
            args = {"caption_color": color}
        elif variant == 3:
            pos = rng.choice(["top", "bottom", "bottom_high"])
            user = f"move captions to the {pos.replace('_', ' ')}"
            args = {"caption_position": pos}
        else:
            lang = rng.choice(["es", "en", "fr"])
            lang_word = {"es": "Spanish", "en": "English", "fr": "French"}[lang]
            if rng.random() < 0.5:
                user = f"switch audio language to {lang_word}"
                args = {"audio_language": lang}
            else:
                user = f"turn on {lang_word} subtitles"
                args = {"native_cc": True, "subtitle_language": lang}
        user = _maybe_asr_style(rng, user)

    elif tool_name == "tv_intelligence":
        if rng.random() < 0.5:
            user = rng.choice(["pop up X-Ray", "show X-Ray for this scene", "run live X-Ray"])
            args = {"mode": "xray", "open_ui": True}
        else:
            mood = rng.choice(["Live Sports", "Comedy", "Action", "Chill"])
            if rng.random() < 0.6:
                user = f"what should I watch tonight? feeling like {mood}"
                args = {"mode": "curate", "mood": mood, "open_ui": True}
            else:
                user = "what should I watch tonight?"
                args = {"mode": "curate", "open_ui": True}
        user = _maybe_asr_style(rng, user)

    elif tool_name == "device_network":
        action = rng.choice([
            "diagnostics",
            "wifi_status",
            "tailscale_status",
            "tailscale_connect",
            "tailscale_disconnect",
            "tailscale_exit_node",
            "free_memory",
        ])
        if action == "diagnostics":
            user = rng.choice(["why is it buffering?", "run network diagnostics", "check connection health"])
            args = {"action": "diagnostics"}
        elif action == "wifi_status":
            user = rng.choice(["check wifi status", "what wifi am I connected to?"])
            args = {"action": "wifi_status"}
        elif action == "tailscale_status":
            user = rng.choice(["is tailscale connected?", "check tailscale status"])
            args = {"action": "tailscale_status"}
        elif action == "tailscale_connect":
            user = "connect tailscale"
            args = {"action": "tailscale_connect"}
        elif action == "tailscale_disconnect":
            user = "disconnect tailscale"
            args = {"action": "tailscale_disconnect"}
        elif action == "tailscale_exit_node":
            node = rng.choice(["home-router", "exit-us", "off"])
            user = "turn off tailscale exit node" if node == "off" else f"use tailscale exit node {node}"
            args = {"action": "tailscale_exit_node", "arg": "" if node == "off" else node}
        else:
            user = rng.choice(["free up memory", "kill background apps", "clear RAM"])
            args = {"action": "free_memory"}
        user = _maybe_asr_style(rng, user)

    elif tool_name == "play_in_app":
        app_pair = rng.choice([
            ("YouTube", "NBA highlights"),
            ("Prime Video", "Severance"),
            ("Netflix", "Breaking Bad"),
            ("HBO Max", "The Last of Us"),
            ("Disney+", "Andor"),
            ("Paramount+", "Champions League"),
            ("Channels DVR", "101"),
        ])
        app, q = app_pair
        if rng.random() < 0.75:
            user = f"search {app} for {q}"
            args = {"app": app, "query": q, "mode": "search"}
        else:
            user = f"open {app} live"
            args = {"app": app, "mode": "live"}
        user = _maybe_asr_style(rng, user)

    elif tool_name == "watch_automation":
        variant = rng.randrange(5)
        if variant == 0:
            _, team_a, _, _, _ = rng.choice(LEAGUES_AND_TEAMS)
            margin = rng.choice([3, 5, 6, 8])
            user = f"switch to the {team_a} game if it's within {margin} points late"
            args = {
                "action": "create",
                "name": f"Close {team_a} Game",
                "trigger_type": "close_game",
                "team_or_league": team_a,
                "point_margin": margin,
                "action_type": "tune_game",
                "one_shot": True,
            }
        elif variant == 1:
            user = "alert me when this commercial break ends"
            args = {
                "action": "create",
                "name": "Commercial End Alert",
                "trigger_type": "commercial_end",
                "action_type": "notify",
                "action_arg": "Commercial break is over!",
                "one_shot": True,
            }
        elif variant == 2:
            user = "run the bedtime routine every night at 10pm"
            args = {
                "action": "create",
                "name": "Nightly Bedtime",
                "trigger_type": "cron",
                "cron_expr": "0 22 * * *",
                "action_type": "run_routine",
                "action_arg": "bedtime",
            }
        elif variant == 3:
            mins = rng.choice([15, 30, 60])
            user = f"check close games every {mins} minutes"
            args = {
                "action": "create",
                "name": f"Heartbeat {mins}m",
                "trigger_type": "heartbeat",
                "interval_minutes": mins,
                "action_type": "ask_assistant",
                "action_arg": "Are there any close live games right now?",
            }
        else:
            user = rng.choice(["list my watch automations", "show my cron schedules"])
            args = {"action": "list"}
        user = _maybe_asr_style(rng, user)

    elif tool_name == "call_webhook":
        wh_id, wh_name = rng.choice(WEBHOOKS)
        user = rng.choice([f"trigger {wh_name}", f"run {wh_name} webhook", wh_name.lower()])
        args = {"name": wh_name if rng.random() < 0.7 else wh_id}
        user = _maybe_asr_style(rng, user)

    elif tool_name == "web_lookup":
        if rng.random() < 0.55:
            city = rng.choice(CITIES)
            user = rng.choice([f"what's the weather in {city}?", f"forecast for {city} tomorrow"])
            args = {"query": f"weather in {city}", "kind": "weather"}
        else:
            q = rng.choice([
                "who directed Dune Part Two?",
                "who won the NBA Finals in 2024?",
                "what year did The Wire premiere?",
                "how tall is Mount Rainier?",
            ])
            user = q
            args = {"query": q, "kind": "fact"}
        user = _maybe_asr_style(rng, user)

    elif tool_name == "update_soul":
        variant = rng.randrange(4)
        if variant == 0:
            lg, team_a, _, _, _ = rng.choice(LEAGUES_AND_TEAMS)
            if rng.random() < 0.75:
                user = rng.choice([
                    f"remember I'm a {team_a} fan",
                    f"add the {team_a} to my favorite teams",
                    f"save {team_a} as one of my teams",
                ])
                args = {"section": "favorite_teams", "entry": f"{team_a} ({lg.upper()})", "mode": "add"}
            else:
                user = f"remove {team_a} from my favorite teams"
                args = {"section": "favorite_teams", "entry": team_a, "mode": "remove"}
        elif variant == 1:
            lg = rng.choice(["NFL", "NBA", "MLB", "NHL", "EPL", "NCAAF"])
            user = f"add {lg} to my favorite leagues"
            args = {"section": "favorite_leagues", "entry": lg, "mode": "add"}
        elif variant == 2:
            genre = rng.choice(["sci-fi", "horror", "stand-up comedy", "documentaries", "prestige drama"])
            if genre == "horror":
                user = "remember I'm not into horror"
                args = {"section": "viewing_taste", "entry": "avoid horror", "mode": "add"}
            else:
                user = f"remember I like {genre}"
                args = {"section": "viewing_taste", "entry": genre, "mode": "add"}
        else:
            user = rng.choice(["keep replies extra short", "use a concise sports fan tone"])
            args = {"section": "vibe", "entry": user, "mode": "add"}
        user = _maybe_asr_style(rng, user)

    elif tool_name == "recall_history":
        variant = rng.randrange(3)
        if variant == 0:
            kw = rng.choice(["trade deadline", "Lakers injury", "touchdown", "overtime", "contract", "interest rates"])
            user = rng.choice([
                f"what channel was I watching when they said {kw}?",
                f"which channel talked about {kw}?",
                f"where did I hear {kw} earlier?",
            ])
            args = {"kind": "quote", "query": kw, "minutes": 60}
        elif variant == 1:
            user = rng.choice([
                "what channels have I watched tonight?",
                "show my recent channel history",
                "what was I watching before this?",
            ])
            args = {"kind": "channels", "minutes": 180}
        else:
            user = rng.choice([
                "what apps did I open earlier?",
                "what did I ask you to change?",
                "show my recent TV actions",
            ])
            args = {"kind": "interactions", "minutes": 120}
        user = _maybe_asr_style(rng, user)

    else:
        raise ValueError(f"Unhandled tool: {tool_name}")

    messages = [
        sys_msg,
        {"role": "user", "content": user},
        {"role": "assistant", "content": "", "tool_calls": [_tc(0, tool_name, args)]},
    ]
    return _make_record(messages, category="single_tool", expected_tools=[tool_name], rng=rng)


def _gen_round2_reply(rng: random.Random) -> dict[str, Any]:
    sys_msg = {"role": "system", "content": _random_system_prompt(rng)}
    kind = rng.choice([
        "search_guide",
        "find_live_sports",
        "get_game_stats",
        "catch_me_up",
        "whats_on_favorites",
        "what_did_they_say",
        "list_reminders",
        "list_apps",
        "search_vod",
        "sleep_timer",
        "web_lookup",
        "device_network",
        "watch_automation",
        "recall_history",
    ])

    if kind == "search_guide":
        show = rng.choice(SHOWS)
        ch, num = rng.choice(CHANNELS)
        time_str = rng.choice(["8:00 PM", "9:30 PM", "7:00 PM", "10:00 PM"])
        mins = rng.choice([18, 45, 72, 125])
        user = f"when is {show} on?"
        tc = _tc(0, "search_guide", {"query": show})
        tool_out = {
            "ok": True,
            "query": show,
            "count": 1,
            "results": [{
                "channelName": ch,
                "channelNumber": num,
                "title": show,
                "startTimeLocal": f"Tonight {time_str}",
                "isLiveNow": False,
                "minutesUntilStart": mins,
            }],
        }
        reply = f"{show} is on {ch} at {time_str}, starting in {mins} minutes."

    elif kind == "find_live_sports":
        league, a, b, ab_a, ab_b = rng.choice(LEAGUES_AND_TEAMS)
        sa, sb = rng.randint(0, 105), rng.randint(0, 105)
        ch, _ = rng.choice(CHANNELS)
        detail = rng.choice(["Q3 4:12", "2nd Half 67'", "Top 7th", "3rd 8:50"])
        user = f"what's the score of the {a} game?"
        tc = _tc(0, "find_live_sports", {"league": league, "team": a, "live_only": True})
        tool_out = {
            "ok": True,
            "count": 1,
            "games": [{
                "league": league.upper(),
                "shortName": f"{ab_a} @ {ab_b}",
                "state": "in",
                "status": detail,
                "score": f"{a} {sa} - {b} {sb}",
                "matchedChannels": [{"streamId": "101", "name": ch}],
            }],
        }
        reply = f"The {a} and {b} are at {sa} to {sb} in {detail}. You can watch it on {ch}."

    elif kind == "get_game_stats":
        league, a, b, ab_a, ab_b = rng.choice(LEAGUES_AND_TEAMS)
        sa, sb = rng.randint(10, 110), rng.randint(10, 110)
        player = rng.choice(["J. Tatum", "P. Mahomes", "A. Judge", "S. Curry", "J. Allen"])
        stat_line = rng.choice(["28 pts, 7 reb", "245 yds, 2 TD", "2-for-3, 1 HR", "31 pts, 6 ast"])
        user = f"get stats for the {a} game"
        tc = _tc(0, "get_game_stats", {"query": a, "league": league})
        tool_out = {
            "ok": True,
            "league": league.upper(),
            "score": f"{ab_a} {sa} - {sb} {ab_b}",
            "status": "Q4 2:15",
            "leaders": [{"team": ab_a, "category": "Leader", "player": player, "value": stat_line}],
        }
        reply = f"It's {ab_a} {sa}, {ab_b} {sb} with 2:15 left in the fourth. {player} leads with {stat_line}."

    elif kind == "catch_me_up":
        _, a, b, _, _ = rng.choice(LEAGUES_AND_TEAMS)
        user = "catch me up"
        tc = _tc(0, "catch_me_up", {"minutes": 5})
        tool_out = {
            "ok": True,
            "headline": f"{a} rally late against {b}",
            "summary": f"{a} scored twice in the last five minutes to take a one-score lead while {b} called timeout.",
            "source": "ESPN + AI CC",
            "usedLlm": False,
        }
        reply = f"In the last five minutes, {a} scored twice to take a one-score lead, and {b} just called timeout."

    elif kind == "whats_on_favorites":
        c1, _ = rng.choice(CHANNELS)
        s1 = rng.choice(SHOWS)
        user = "what's on my favorites?"
        tc = _tc(0, "whats_on_favorites", {})
        tool_out = {
            "ok": True,
            "count": 1,
            "favorites": [{"name": c1, "currentProgram": s1, "remainingMinutes": 24}],
        }
        reply = f"On your favorites right now, {c1} is airing {s1} with 24 minutes left."

    elif kind == "what_did_they_say":
        user = "what did they just say?"
        tc = _tc(0, "what_did_they_say", {"seconds": 60})
        quote = rng.choice([
            "That review is going to take a closer look at whether his foot stayed in bounds.",
            "Expect rain to move in around midnight with gusts up to twenty miles per hour.",
            "The trade deadline is officially one week away.",
        ])
        tool_out = {"ok": True, "aiCcEnabled": True, "windowSeconds": 60, "transcript": quote}
        reply = f"They just said: {quote}"

    elif kind == "list_reminders":
        user = "what reminders do I have?"
        tc = _tc(0, "list_reminders", {})
        if rng.random() < 0.35:
            tool_out = {"ok": True, "count": 0, "reminders": []}
            reply = "You don't have any upcoming show reminders set."
        else:
            show = rng.choice(SHOWS)
            ch, _ = rng.choice(CHANNELS)
            tool_out = {
                "ok": True,
                "count": 1,
                "reminders": [{"showTitle": show, "channelName": ch, "startTimeLocal": "Tonight 8:00 PM"}],
            }
            reply = f"You have one reminder: {show} on {ch} tonight at 8:00 PM."

    elif kind == "list_apps":
        user = "what apps are installed?"
        tc = _tc(0, "list_apps", {})
        sample_apps = rng.sample(APPS, 3)
        tool_out = {
            "ok": True,
            "apps": [{"label": a, "packageName": f"com.example.{i}"} for i, a in enumerate(sample_apps)],
            "shortcuts": [],
        }
        reply = f"You have {', '.join(sample_apps[:2])}, and {sample_apps[2]} installed."

    elif kind == "search_vod":
        title, yr = rng.choice(MOVIES)
        user = f"do we have {title}?"
        tc = _tc(0, "search_vod", {"query": title, "kind": "movie"})
        tool_out = {"ok": True, "count": 1, "results": [{"kind": "movie", "title": title, "year": yr}]}
        reply = f"Yes, {title} ({yr}) is available in your movies. Want me to play it?"

    elif kind == "web_lookup":
        city = rng.choice(CITIES)
        temp = rng.randint(42, 88)
        user = f"what's the weather in {city}?"
        tc = _tc(0, "web_lookup", {"query": f"weather in {city}", "kind": "weather"})
        tool_out = {"ok": True, "kind": "weather", "title": f"Weather · {city}", "summary": f"Currently {temp}°F and partly cloudy.", "source": "Open-Meteo"}
        reply = f"It's currently {temp} degrees and partly cloudy in {city}."

    elif kind == "device_network":
        user = "why is it buffering?"
        tc = _tc(0, "device_network", {"action": "diagnostics"})
        tool_out = {"ok": True, "summary": "Wi-Fi strong, Xtream reachable", "wifiRssiDbm": -52, "memAvailableMb": 590}
        reply = "Wi-Fi signal is strong (-52 dBm) and you have 590 MB of RAM free, so the stream server may be congested."

    elif kind == "watch_automation":
        user = "list my watch automations"
        tc = _tc(0, "watch_automation", {"action": "list"})
        tool_out = {"ok": True, "count": 1, "rules": [{"name": "Nightly Bedtime", "triggerType": "cron", "cronExpr": "0 22 * * *", "actionType": "run_routine"}]}
        reply = "You have 1 automation: Nightly Bedtime, which runs every night at 10 PM."

    elif kind == "recall_history":
        ch, _ = rng.choice(CHANNELS)
        kw = rng.choice(["trade deadline", "Lakers injury", "fourth down"])
        mins = rng.choice([8, 14, 22])
        user = f"what channel was I watching when they said {kw}?"
        tc = _tc(0, "recall_history", {"kind": "quote", "query": kw, "minutes": 60})
        tool_out = {"ok": True, "kind": "quote", "count": 1, "hits": [{"channelName": ch, "minutesAgo": mins, "text": f"Big update on the {kw}."}]}
        reply = f"You were watching {ch} about {mins} minutes ago when they mentioned {kw}."

    else:
        user = "check the sleep timer"
        tc = _tc(0, "sleep_timer", {"action": "status"})
        mins = rng.choice([12, 25, 42])
        tool_out = {"ok": True, "message": f"Sleep timer active: {mins} minutes remaining."}
        reply = f"Your sleep timer is set with {mins} minutes left."

    messages = [
        sys_msg,
        {"role": "user", "content": _maybe_asr_style(rng, user)},
        {"role": "assistant", "content": "", "tool_calls": [tc]},
        {"role": "tool", "tool_call_id": "call_0", "content": json.dumps(tool_out, separators=(",", ":"))},
        {"role": "assistant", "content": reply},
    ]
    return _make_record(messages, category="round2_reply", expected_tools=[kind], rng=rng)


def _gen_multi_tool(rng: random.Random) -> dict[str, Any]:
    sys_msg = {"role": "system", "content": _random_system_prompt(rng)}
    pattern = rng.randrange(5)
    if pattern == 0:
        ch, _ = rng.choice(CHANNELS)
        user = f"put on {ch} and turn on AI captions"
        calls = [
            _tc(0, "change_channel", {"query": ch}),
            _tc(1, "toggle_ai_cc", {"enabled": True}),
        ]
    elif pattern == 1:
        ch, _ = rng.choice(CHANNELS)
        user = f"switch to {ch} and mute the tv"
        calls = [
            _tc(0, "change_channel", {"query": ch}),
            _tc(1, "playback_control", {"action": "mute"}),
        ]
    elif pattern == 2:
        league, a, _, _, _ = rng.choice(LEAGUES_AND_TEAMS)
        user = f"check the {a} score and pin it to the corner"
        calls = [
            _tc(0, "find_live_sports", {"league": league, "team": a, "live_only": True}),
            _tc(1, "pin_game_score", {"query": a, "action": "pin"}),
        ]
    elif pattern == 3:
        mins = rng.choice([30, 45, 60])
        show = rng.choice(SHOWS)
        user = f"set a reminder for {show} and a {mins} minute sleep timer"
        calls = [
            _tc(0, "set_reminder", {"show_title": show}),
            _tc(1, "sleep_timer", {"action": "set", "minutes": mins}),
        ]
    else:
        peer = rng.choice(PEERS)
        user = f"turn off the {peer.replace('-', ' ')} and pause here"
        calls = [
            _tc(0, "control_other_tv", {"tv": peer, "action": "sleep"}),
            _tc(1, "playback_control", {"action": "play_pause"}),
        ]

    messages = [
        sys_msg,
        {"role": "user", "content": _maybe_asr_style(rng, user)},
        {"role": "assistant", "content": "", "tool_calls": calls},
    ]
    expected = [c["function"]["name"] for c in calls]
    return _make_record(messages, category="multi_tool", expected_tools=expected, rng=rng)


NO_TOOL_EXAMPLES = [
    ("hello", "Hey! What would you like to watch?"),
    ("thanks", "You're welcome!"),
    ("good night", "Good night! Say 'Bedtime' if you want me to run your bedtime routine."),
    (
        "what can you do?",
        "I can tune channels, search the guide, set reminders, check sports scores and box scores, pin games, launch apps, run routines, and control other TVs.",
    ),
    ("who won the World Series in 1986?", "The New York Mets won the 1986 World Series in seven games."),
    ("how many innings are in baseball?", "A standard baseball game has nine innings."),
    ("cancel that never mind", "Okay, I didn't change anything."),
    ("can you order me a pizza?", "I can only control your TV, channels, sports, and streaming apps."),
    ("set a reminder", "Which show would you like me to remind you about?"),
    ("open an app", "Which app should I open?"),
    ("change the channel", "Which channel would you like to switch to?"),
    ("explain offside in soccer briefly", "In soccer, a player is offside if they are closer to the opponent's goal than both the ball and the second-last defender when passed to."),
]


def _gen_no_tool(rng: random.Random) -> dict[str, Any]:
    sys_msg = {"role": "system", "content": _random_system_prompt(rng)}
    user, reply = rng.choice(NO_TOOL_EXAMPLES)
    messages = [
        sys_msg,
        {"role": "user", "content": _maybe_asr_style(rng, user)},
        {"role": "assistant", "content": reply},
    ]
    return _make_record(messages, category="no_tool", expected_tools=[], rng=rng)


def generate_split(rng: random.Random, count: int) -> list[dict[str, Any]]:
    from tool_schemas import TOOL_NAMES

    n_single = round(count * 0.65)
    n_round2 = round(count * 0.20)
    n_multi = round(count * 0.08)
    n_no_tool = max(1, count - n_single - n_round2 - n_multi)

    records: list[dict[str, Any]] = []
    # Guarantee balanced coverage across all 36 tools
    for i in range(n_single):
        tool_name = TOOL_NAMES[i % len(TOOL_NAMES)]
        records.append(_gen_single_tool(rng, tool_name))
    for _ in range(n_round2):
        records.append(_gen_round2_reply(rng))
    for _ in range(n_multi):
        records.append(_gen_multi_tool(rng))
    for _ in range(n_no_tool):
        records.append(_gen_no_tool(rng))

    rng.shuffle(records)
    return records


def write_jsonl(path: Path, records: list[dict[str, Any]]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", encoding="utf-8") as f:
        for rec in records:
            f.write(json.dumps(rec, ensure_ascii=False) + "\n")


def main() -> None:
    parser = argparse.ArgumentParser(description="Generate Xtream TV LFM2 tool-calling dataset.")
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--train-size", type=int, default=4800)
    parser.add_argument("--val-size", type=int, default=400)
    parser.add_argument("--test-size", type=int, default=400)
    parser.add_argument("--out-dir", type=Path, default=Path("training/data"))
    parser.add_argument("--write-preview", type=Path, default=None)
    args = parser.parse_args()

    rng = random.Random(args.seed)
    train = generate_split(rng, args.train_size)
    val = generate_split(rng, args.val_size)
    test = generate_split(rng, args.test_size)

    write_jsonl(args.out_dir / "train.jsonl", train)
    write_jsonl(args.out_dir / "val.jsonl", val)
    write_jsonl(args.out_dir / "test.jsonl", test)

    if args.write_preview is not None:
        write_jsonl(args.write_preview, test[:10])

    print(f"Generated train={len(train)}, val={len(val)}, test={len(test)} in {args.out_dir}")
    for split_name, rows in (("train", train), ("val", val), ("test", test)):
        counts: dict[str, int] = {}
        char_lens: list[int] = []
        tool_counts: list[int] = []
        for r in rows:
            cat = r["meta"]["category"]
            counts[cat] = counts.get(cat, 0) + 1
            t_chars = len(json.dumps(r["tools"], separators=(",", ":")))
            m_chars = len(json.dumps(r["messages"], separators=(",", ":")))
            char_lens.append(t_chars + m_chars)
            tool_counts.append(len(r["tools"]))
        char_lens.sort()
        n = len(char_lens)
        med = char_lens[n // 2]
        p95 = char_lens[min(n - 1, int(n * 0.95))]
        print(
            f"  {split_name}: {counts} | tools={min(tool_counts)}-{max(tool_counts)} "
            f"| chars min={char_lens[0]} med={med} p95={p95} max={char_lens[-1]} "
            f"(~tok med={med // 3.4:.0f} p95={p95 // 3.4:.0f} max={char_lens[-1] // 3.4:.0f})"
        )


if __name__ == "__main__":
    main()
