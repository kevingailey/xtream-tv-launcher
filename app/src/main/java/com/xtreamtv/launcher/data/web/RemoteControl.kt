package com.xtreamtv.launcher.data.web

enum class RemoteAction(val apiName: String) {
    // D-pad & navigation
    UP("up"),
    DOWN("down"),
    LEFT("left"),
    RIGHT("right"),
    SELECT("select"),
    BACK("back"),

    // Media & channel controls
    PLAY_PAUSE("play_pause"),
    REWIND("rewind"),
    FAST_FORWARD("fast_forward"),
    CHANNEL_UP("channel_up"),
    CHANNEL_DOWN("channel_down"),
    RESTART_SHOW("restart_show"),
    SKIP_COMMERCIAL("skip_commercial"),
    TOGGLE_AI_CC("toggle_ai_cc"),
    TOGGLE_CC("toggle_cc"),
    STOP("stop"),

    // TV volume controls
    VOLUME_UP("volume_up"),
    VOLUME_DOWN("volume_down"),
    VOLUME_MUTE("volume_mute"),

    // TV power (HDMI-CEC via root)
    TV_WAKE("tv_wake"),
    TV_SLEEP("tv_sleep"),

    // Direct screen shortcuts
    HOME("home"),
    LIVE_TV("live_tv"),
    MOVIES("movies"),
    SERIES("series"),
    SEARCH("search"),
    APPS("apps"),
    WIFI("wifi"),
    SETTINGS("settings"),
    TAILSCALE("tailscale"),
    ASSISTANT("assistant"),

    // Text entry
    SEARCH_TEXT("search_text"),
    TYPE_TEXT("type_text");

    companion object {
        private val byName: Map<String, RemoteAction> = entries.associateBy { it.apiName }

        fun fromApiName(raw: String): RemoteAction? = byName[raw.trim().lowercase()]
    }
}

data class RemoteCommand(
    val action: RemoteAction,
    val text: String? = null
)

data class RemoteNowPlaying(
    val screen: String = "Home",
    val title: String = "",
    val subtitle: String = "",
    val isPlaying: Boolean = false,
    val isLive: Boolean = false,
    val canRestart: Boolean = false,
    val aiCcEnabled: Boolean = false,
    val aiCcListening: Boolean = false,
    val nativeCcEnabled: Boolean = false,
    val inCommercial: Boolean = false,
    val commercialSpanCount: Int = 0,
    val streamId: String = "",
    val hasLogo: Boolean = false,
    val mediaKind: String = "idle",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val seekable: Boolean = false,
    val isPaused: Boolean = false,
    val programRemainingMinutes: Int = -1,
    val tvMutedForListen: Boolean = false,
    val remoteAudioActive: Boolean = false
)

data class WebChannelSummary(
    val streamId: String,
    val number: String,
    val name: String,
    val categoryId: String,
    val categoryName: String,
    val hasCatchUp: Boolean,
    val isFavorite: Boolean,
    val currentProgramTitle: String = "",
    val remainingMinutes: Int? = null,
    val hasLogo: Boolean = false,
    val accountId: String = "",
    val accountLabel: String = ""
)
