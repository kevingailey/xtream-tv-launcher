package com.xtreamtv.launcher.data.settings

import com.xtreamtv.launcher.data.model.AiCaptionModel
import com.xtreamtv.launcher.data.model.AppTintColor
import com.xtreamtv.launcher.data.model.BufferProfile
import com.xtreamtv.launcher.data.model.CaptionBackgroundStyle
import com.xtreamtv.launcher.data.model.CaptionPosition
import com.xtreamtv.launcher.data.model.CaptionTextColor
import com.xtreamtv.launcher.data.model.CaptionTextSize
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.model.SidebarBrandIcon
import com.xtreamtv.launcher.data.model.SmartAudioProfile
import com.xtreamtv.launcher.data.model.StreamFormat
import com.xtreamtv.launcher.data.root.RemapButtonAction
import com.xtreamtv.launcher.data.root.RootToolsParsers
import com.xtreamtv.launcher.data.root.SwappinessProfile
import com.xtreamtv.launcher.data.xtream.XtreamUrlBuilder
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

enum class SettingInputType {
    TEXT,
    PASSWORD,
    SINGLE_SELECT,
    TOGGLE,
    STRING_LIST,
    STRING_SET,
    COLOR_SELECT
}

enum class SettingKey(
    val jsonKey: String,
    val label: String,
    val section: String,
    val inputType: SettingInputType
) {
    SERVER_URL("serverUrl", "Server URL", "Xtream Codes Account", SettingInputType.TEXT),
    USERNAME("username", "Username", "Xtream Codes Account", SettingInputType.TEXT),
    PASSWORD("password", "Password", "Xtream Codes Account", SettingInputType.PASSWORD),
    STREAM_FORMAT("streamFormat", "Live TV Stream Format", "Playback & Catch-Up", SettingInputType.SINGLE_SELECT),
    CATCH_UP_FORMAT("catchUpFormat", "Catch-Up / Restart Format", "Playback & Catch-Up", SettingInputType.SINGLE_SELECT),
    BUFFER_PROFILE("bufferProfile", "Stream Buffer Profile", "Playback & Catch-Up", SettingInputType.SINGLE_SELECT),
    AI_CAPTION_MODEL("aiCaptionModel", "AI Caption Model", "Playback & Catch-Up", SettingInputType.SINGLE_SELECT),
    PRELOAD_AI_CAPTION_ENGINE("preloadAiCaptionEngine", "Preload AI Caption Engine on Launch", "Playback & Catch-Up", SettingInputType.TOGGLE),
    AI_CC_ALWAYS_LISTEN("aiCcAlwaysListen", "Always-On AI CC Engine (Background Harness)", "Playback & Catch-Up", SettingInputType.TOGGLE),
    TINT_COLOR("tintColor", "Tint Color", "Appearance & Tint Color", SettingInputType.COLOR_SELECT),
    SIDEBAR_NAME("sidebarName", "Sidebar Name", "Appearance & Tint Color", SettingInputType.TEXT),
    SIDEBAR_ICON("sidebarIcon", "Sidebar Icon", "Appearance & Tint Color", SettingInputType.SINGLE_SELECT),
    PREVIEW_DWELL_MS("previewDwellMs", "Hero Preview Dwell Delay", "Playback & Catch-Up", SettingInputType.SINGLE_SELECT),
    MUTE_PREVIEW("mutePreview", "Mute Hero Preview", "Playback & Catch-Up", SettingInputType.TOGGLE),
    DEMO_MODE("demoMode", "Demo Mode", "Tailscale, Rows & Launcher", SettingInputType.TOGGLE),
    AUTO_START_TAILSCALE("autoStartTailscale", "Auto-Connect Tailscale on Boot", "Travel & Startup", SettingInputType.TOGGLE),
    BOOT_TO_LAST_CHANNEL("bootToLastChannel", "Boot to Last Watched Channel", "Travel & Startup", SettingInputType.TOGGLE),
    TRAVEL_WIFI_PRIORITY("travelWifiPriority", "Travel Wi-Fi Priority SSIDs", "Travel & Startup", SettingInputType.STRING_LIST),
    ROW_ORDER("rowOrder", "Home Row Order", "Tailscale, Rows & Launcher", SettingInputType.STRING_LIST),
    HIDDEN_ROW_IDS("hiddenRowIds", "Hidden Home Rows", "Tailscale, Rows & Launcher", SettingInputType.STRING_SET),
    FAVORITE_CHANNEL_IDS("favoriteChannelIds", "Favorite Channels", "Tailscale, Rows & Launcher", SettingInputType.STRING_SET),
    ASSISTANT_BASE_URL("assistantBaseUrl", "Assistant API Base URL", "Voice Assistant (OpenAI API)", SettingInputType.TEXT),
    ASSISTANT_API_KEY("assistantApiKey", "Assistant API Key", "Voice Assistant (OpenAI API)", SettingInputType.PASSWORD),
    ASSISTANT_CHAT_MODEL("assistantChatModel", "Conversation Model", "Voice Assistant (OpenAI API)", SettingInputType.TEXT),
    ASSISTANT_STT_MODEL("assistantSttModel", "Speech-to-Text (STT) Model", "Voice Assistant (OpenAI API)", SettingInputType.TEXT),
    ASSISTANT_TTS_MODEL("assistantTtsModel", "Text-to-Speech (TTS) Model", "Voice Assistant (OpenAI API)", SettingInputType.TEXT),
    ASSISTANT_TTS_VOICE("assistantTtsVoice", "TTS Voice", "Voice Assistant (OpenAI API)", SettingInputType.TEXT),
    ASSISTANT_LOCAL_MODEL_URL("assistantLocalModelUrl", "On-Device LLM GGUF URL", "Voice Assistant (OpenAI API)", SettingInputType.TEXT),
    ASSISTANT_VISION_MODEL("assistantVisionModel", "Vision Model (Optional · X-Ray & Screen)", "Voice Assistant (OpenAI API)", SettingInputType.TEXT),
    PRIVATE_DNS_HOST("privateDnsHost", "Private DNS / Ad Blocker", "Root Power Tools", SettingInputType.TEXT),
    SWAPPINESS_PROFILE("swappinessProfile", "Memory Swappiness Profile", "Root Power Tools", SettingInputType.SINGLE_SELECT),
    BUTTON_REMAP_ENABLED("buttonRemapEnabled", "Remap Fire TV Remote Buttons", "Root Power Tools", SettingInputType.TOGGLE),
    REMAP_ALEXA_ACTION("remapAlexaAction", "Alexa / Voice Button Action", "Root Power Tools", SettingInputType.SINGLE_SELECT),
    REMAP_LIVE_TV_ACTION("remapLiveTvAction", "Live TV Button Action", "Root Power Tools", SettingInputType.SINGLE_SELECT),
    REMAP_APP1_ACTION("remapApp1Action", "App 1 (Prime Video) Action", "Root Power Tools", SettingInputType.SINGLE_SELECT),
    REMAP_APP2_ACTION("remapApp2Action", "App 2 (Netflix) Action", "Root Power Tools", SettingInputType.SINGLE_SELECT),
    REMAP_APP3_ACTION("remapApp3Action", "App 3 (Disney+) Action", "Root Power Tools", SettingInputType.SINGLE_SELECT),
    REMAP_APP4_ACTION("remapApp4Action", "App 4 (Hulu) Action", "Root Power Tools", SettingInputType.SINGLE_SELECT),
    ASSISTANT_CUSTOM_PROMPT("assistantCustomPrompt", "Assistant Custom Instructions", "Voice Assistant (OpenAI API)", SettingInputType.TEXT),
    TRIM_AMAZON_APPS_ON_BOOT("trimAmazonAppsOnBoot", "Trim Idle Amazon Apps on Boot", "Root Power Tools", SettingInputType.TOGGLE),
    TAILSCALE_REMOTE_ADB("tailscaleRemoteAdb", "Remote ADB over Tailscale (:5555)", "Tailscale, Rows & Launcher", SettingInputType.TOGGLE),
    TAILSCALE_EXIT_NODE("tailscaleExitNode", "Tailscale Exit Node", "Tailscale, Rows & Launcher", SettingInputType.TEXT),
    CRUNCH_TIME_ALERTS_ENABLED("crunchTimeAlertsEnabled", "Crunch-Time Sports Alerts", "Playback & Display", SettingInputType.TOGGLE),
    COMMERCIAL_DETECTION_ENABLED("commercialDetectionEnabled", "AI CC Commercial Detection", "Playback & Catch-Up", SettingInputType.TOGGLE),
    AUTO_SKIP_COMMERCIALS("autoSkipCommercials", "Auto-Skip Detected Commercials", "Playback & Catch-Up", SettingInputType.TOGGLE),
    AUTO_MUTE_COMMERCIALS("autoMuteCommercials", "Auto-Mute Live TV Commercials", "Playback & Catch-Up", SettingInputType.TOGGLE),
    OTA_GITHUB_REPO("otaGithubRepo", "GitHub Releases Repo", "Root Power Tools", SettingInputType.TEXT),
    OTA_GITHUB_TOKEN("otaGithubToken", "GitHub PAT (Private Repo)", "Root Power Tools", SettingInputType.PASSWORD),
    LIVE_TIMESHIFT_ENABLED("liveTimeshiftEnabled", "Live TV Timeshift Buffer", "Playback & Catch-Up", SettingInputType.TOGGLE),
    ASSISTANT_FEEDBACK_LOGGING("assistantFeedbackLogging", "Log Voice Turns for LFM2 Fine-Tune", "Voice Assistant (OpenAI API)", SettingInputType.TOGGLE),
    ASSISTANT_SMART_ROUTING("assistantSmartRouting", "Smart Hybrid Routing (System-1)", "Voice Assistant (OpenAI API)", SettingInputType.TOGGLE),
    SMART_AUDIO_PROFILE("smartAudioProfile", "Smart Audio Profile", "Playback & Catch-Up", SettingInputType.SINGLE_SELECT),
    WEB_SETTINGS_PIN("webSettingsPin", "Web Settings PIN (Hotel Wi-Fi Lock)", "Tailscale, Rows & Launcher", SettingInputType.PASSWORD),
    CAPTION_TEXT_COLOR("captionTextColor", "Caption Text Color", "Closed Captioning", SettingInputType.COLOR_SELECT),
    CAPTION_BACKGROUND_STYLE("captionBackgroundStyle", "Caption Background", "Closed Captioning", SettingInputType.COLOR_SELECT),
    CAPTION_POSITION("captionPosition", "Caption Position", "Closed Captioning", SettingInputType.SINGLE_SELECT),
    CAPTION_TEXT_SIZE("captionTextSize", "Caption Text Size", "Closed Captioning", SettingInputType.SINGLE_SELECT)
}

@Serializable
data class SettingOption(
    val value: String,
    val label: String,
    val colorHex: String? = null
)

@Serializable
data class SettingDescriptor(
    val key: String,
    val label: String,
    val section: String,
    val inputType: String,
    val options: List<SettingOption> = emptyList()
)

data class SettingsPatch(
    val serverUrl: String? = null,
    val username: String? = null,
    val password: String? = null,
    val streamFormat: StreamFormat? = null,
    val catchUpFormat: StreamFormat? = null,
    val bufferProfile: BufferProfile? = null,
    val aiCaptionModel: AiCaptionModel? = null,
    val preloadAiCaptionEngine: Boolean? = null,
    val aiCcAlwaysListen: Boolean? = null,
    val tintColor: AppTintColor? = null,
    val sidebarName: String? = null,
    val sidebarIcon: SidebarBrandIcon? = null,
    val previewDwellMs: Long? = null,
    val mutePreview: Boolean? = null,
    val demoMode: Boolean? = null,
    val autoStartTailscale: Boolean? = null,
    val bootToLastChannel: Boolean? = null,
    val travelWifiPriority: List<String>? = null,
    val rowOrder: List<String>? = null,
    val hiddenRowIds: Set<String>? = null,
    val favoriteChannelIds: Set<String>? = null,
    val assistantBaseUrl: String? = null,
    val assistantApiKey: String? = null,
    val assistantChatModel: String? = null,
    val assistantSttModel: String? = null,
    val assistantTtsModel: String? = null,
    val assistantTtsVoice: String? = null,
    val assistantLocalModelUrl: String? = null,
    val assistantVisionModel: String? = null,
    val privateDnsHost: String? = null,
    val swappinessProfile: SwappinessProfile? = null,
    val buttonRemapEnabled: Boolean? = null,
    val remapAlexaAction: RemapButtonAction? = null,
    val remapLiveTvAction: RemapButtonAction? = null,
    val remapApp1Action: RemapButtonAction? = null,
    val remapApp2Action: RemapButtonAction? = null,
    val remapApp3Action: RemapButtonAction? = null,
    val remapApp4Action: RemapButtonAction? = null,
    val assistantCustomPrompt: String? = null,
    val trimAmazonAppsOnBoot: Boolean? = null,
    val tailscaleRemoteAdb: Boolean? = null,
    val tailscaleExitNode: String? = null,
    val crunchTimeAlertsEnabled: Boolean? = null,
    val commercialDetectionEnabled: Boolean? = null,
    val autoSkipCommercials: Boolean? = null,
    val autoMuteCommercials: Boolean? = null,
    val otaGithubRepo: String? = null,
    val otaGithubToken: String? = null,
    val liveTimeshiftEnabled: Boolean? = null,
    val assistantFeedbackLogging: Boolean? = null,
    val assistantSmartRouting: Boolean? = null,
    val smartAudioProfile: SmartAudioProfile? = null,
    val webSettingsPin: String? = null,
    val captionTextColor: CaptionTextColor? = null,
    val captionBackgroundStyle: CaptionBackgroundStyle? = null,
    val captionPosition: CaptionPosition? = null,
    val captionTextSize: CaptionTextSize? = null
)

object SettingsSchema {

    val PREVIEW_DWELL_OPTIONS: List<Pair<Long, String>> = listOf(
        400L to "400ms",
        700L to "700ms",
        1200L to "1200ms",
        0L to "Off"
    )

    private val allowedDwellValues: Set<Long> = PREVIEW_DWELL_OPTIONS.map { it.first }.toSet()

    fun descriptors(): List<SettingDescriptor> = SettingKey.entries.map { key ->
        val options = when (key) {
            SettingKey.STREAM_FORMAT,
            SettingKey.CATCH_UP_FORMAT -> StreamFormat.entries.map {
                SettingOption(value = it.name, label = it.label)
            }

            SettingKey.BUFFER_PROFILE -> BufferProfile.entries.map {
                SettingOption(value = it.name, label = it.label)
            }

            SettingKey.AI_CAPTION_MODEL -> AiCaptionModel.entries.map {
                SettingOption(value = it.name, label = it.label)
            }

            SettingKey.TINT_COLOR -> AppTintColor.entries.map {
                SettingOption(
                    value = it.name,
                    label = it.label,
                    colorHex = formatHexColor(it.accentArgb)
                )
            }

            SettingKey.SIDEBAR_ICON -> SidebarBrandIcon.entries.map {
                SettingOption(value = it.name, label = it.label)
            }

            SettingKey.PREVIEW_DWELL_MS -> PREVIEW_DWELL_OPTIONS.map { (ms, label) ->
                SettingOption(value = ms.toString(), label = label)
            }

            SettingKey.SWAPPINESS_PROFILE -> SwappinessProfile.entries.map {
                SettingOption(value = it.name, label = it.label)
            }

            SettingKey.SMART_AUDIO_PROFILE -> SmartAudioProfile.entries.map {
                SettingOption(value = it.name, label = it.label)
            }

            SettingKey.CAPTION_TEXT_COLOR -> CaptionTextColor.entries.map {
                SettingOption(
                    value = it.name,
                    label = it.label,
                    colorHex = formatHexColor(it.argb)
                )
            }

            SettingKey.CAPTION_BACKGROUND_STYLE -> CaptionBackgroundStyle.entries.map {
                SettingOption(
                    value = it.name,
                    label = it.label,
                    colorHex = if (it.argb ushr 24 != 0L) formatHexColor(it.argb) else null
                )
            }

            SettingKey.CAPTION_POSITION -> CaptionPosition.entries.map {
                SettingOption(value = it.name, label = it.label)
            }

            SettingKey.CAPTION_TEXT_SIZE -> CaptionTextSize.entries.map {
                SettingOption(value = it.name, label = it.label)
            }

            SettingKey.REMAP_ALEXA_ACTION,
            SettingKey.REMAP_LIVE_TV_ACTION,
            SettingKey.REMAP_APP1_ACTION,
            SettingKey.REMAP_APP2_ACTION,
            SettingKey.REMAP_APP3_ACTION,
            SettingKey.REMAP_APP4_ACTION -> RemapButtonAction.entries.map {
                SettingOption(value = it.name, label = it.label)
            }

            else -> emptyList()
        }
        SettingDescriptor(
            key = key.jsonKey,
            label = key.label,
            section = key.section,
            inputType = key.inputType.name,
            options = options
        )
    }

    fun toJsonObject(settings: LauncherSettings): JsonObject = buildJsonObject {
        put(SettingKey.SERVER_URL.jsonKey, settings.serverUrl)
        put(SettingKey.USERNAME.jsonKey, settings.username)
        put(SettingKey.PASSWORD.jsonKey, settings.password)
        put(SettingKey.STREAM_FORMAT.jsonKey, settings.streamFormat.name)
        put(SettingKey.CATCH_UP_FORMAT.jsonKey, settings.catchUpFormat.name)
        put(SettingKey.BUFFER_PROFILE.jsonKey, settings.bufferProfile.name)
        put(SettingKey.AI_CAPTION_MODEL.jsonKey, settings.aiCaptionModel.name)
        put(SettingKey.PRELOAD_AI_CAPTION_ENGINE.jsonKey, settings.preloadAiCaptionEngine)
        put(SettingKey.AI_CC_ALWAYS_LISTEN.jsonKey, settings.aiCcAlwaysListen)
        put(SettingKey.TINT_COLOR.jsonKey, settings.tintColor.name)
        put(SettingKey.SIDEBAR_NAME.jsonKey, settings.sidebarName)
        put(SettingKey.SIDEBAR_ICON.jsonKey, settings.sidebarIcon.name)
        put(SettingKey.PREVIEW_DWELL_MS.jsonKey, settings.previewDwellMs)
        put(SettingKey.MUTE_PREVIEW.jsonKey, settings.mutePreview)
        put(SettingKey.DEMO_MODE.jsonKey, settings.demoMode)
        put(SettingKey.AUTO_START_TAILSCALE.jsonKey, settings.autoStartTailscale)
        put(SettingKey.BOOT_TO_LAST_CHANNEL.jsonKey, settings.bootToLastChannel)
        put(SettingKey.TRAVEL_WIFI_PRIORITY.jsonKey, buildJsonArray {
            settings.travelWifiPriority.forEach { add(JsonPrimitive(it)) }
        })
        put(SettingKey.ROW_ORDER.jsonKey, buildJsonArray {
            settings.rowOrder.forEach { add(JsonPrimitive(it)) }
        })
        put(SettingKey.HIDDEN_ROW_IDS.jsonKey, buildJsonArray {
            settings.hiddenRowIds.sorted().forEach { add(JsonPrimitive(it)) }
        })
        put(SettingKey.FAVORITE_CHANNEL_IDS.jsonKey, buildJsonArray {
            settings.favoriteChannelIds.sorted().forEach { add(JsonPrimitive(it)) }
        })
        put(SettingKey.ASSISTANT_BASE_URL.jsonKey, settings.assistantBaseUrl)
        put(SettingKey.ASSISTANT_API_KEY.jsonKey, settings.assistantApiKey)
        put(SettingKey.ASSISTANT_CHAT_MODEL.jsonKey, settings.assistantChatModel)
        put(SettingKey.ASSISTANT_STT_MODEL.jsonKey, settings.assistantSttModel)
        put(SettingKey.ASSISTANT_TTS_MODEL.jsonKey, settings.assistantTtsModel)
        put(SettingKey.ASSISTANT_TTS_VOICE.jsonKey, settings.assistantTtsVoice)
        put(SettingKey.ASSISTANT_LOCAL_MODEL_URL.jsonKey, settings.assistantLocalModelUrl)
        put(SettingKey.ASSISTANT_VISION_MODEL.jsonKey, settings.assistantVisionModel)
        put(SettingKey.PRIVATE_DNS_HOST.jsonKey, settings.privateDnsHost)
        put(SettingKey.SWAPPINESS_PROFILE.jsonKey, settings.swappinessProfile.name)
        put(SettingKey.BUTTON_REMAP_ENABLED.jsonKey, settings.buttonRemapEnabled)
        put(SettingKey.REMAP_ALEXA_ACTION.jsonKey, settings.remapAlexaAction.name)
        put(SettingKey.REMAP_LIVE_TV_ACTION.jsonKey, settings.remapLiveTvAction.name)
        put(SettingKey.REMAP_APP1_ACTION.jsonKey, settings.remapApp1Action.name)
        put(SettingKey.REMAP_APP2_ACTION.jsonKey, settings.remapApp2Action.name)
        put(SettingKey.REMAP_APP3_ACTION.jsonKey, settings.remapApp3Action.name)
        put(SettingKey.REMAP_APP4_ACTION.jsonKey, settings.remapApp4Action.name)
        put(SettingKey.ASSISTANT_CUSTOM_PROMPT.jsonKey, settings.assistantCustomPrompt)
        put(SettingKey.TRIM_AMAZON_APPS_ON_BOOT.jsonKey, settings.trimAmazonAppsOnBoot)
        put(SettingKey.TAILSCALE_REMOTE_ADB.jsonKey, settings.tailscaleRemoteAdb)
        put(SettingKey.TAILSCALE_EXIT_NODE.jsonKey, settings.tailscaleExitNode)
        put(SettingKey.CRUNCH_TIME_ALERTS_ENABLED.jsonKey, settings.crunchTimeAlertsEnabled)
        put(SettingKey.COMMERCIAL_DETECTION_ENABLED.jsonKey, settings.commercialDetectionEnabled)
        put(SettingKey.AUTO_SKIP_COMMERCIALS.jsonKey, settings.autoSkipCommercials)
        put(SettingKey.AUTO_MUTE_COMMERCIALS.jsonKey, settings.autoMuteCommercials)
        put(SettingKey.OTA_GITHUB_REPO.jsonKey, settings.otaGithubRepo)
        put(SettingKey.OTA_GITHUB_TOKEN.jsonKey, settings.otaGithubToken)
        put(SettingKey.LIVE_TIMESHIFT_ENABLED.jsonKey, settings.liveTimeshiftEnabled)
        put(SettingKey.ASSISTANT_FEEDBACK_LOGGING.jsonKey, settings.assistantFeedbackLogging)
        put(SettingKey.ASSISTANT_SMART_ROUTING.jsonKey, settings.assistantSmartRouting)
        put(SettingKey.SMART_AUDIO_PROFILE.jsonKey, settings.smartAudioProfile.name)
        put(SettingKey.WEB_SETTINGS_PIN.jsonKey, settings.webSettingsPin)
        put(SettingKey.CAPTION_TEXT_COLOR.jsonKey, settings.captionTextColor.name)
        put(SettingKey.CAPTION_BACKGROUND_STYLE.jsonKey, settings.captionBackgroundStyle.name)
        put(SettingKey.CAPTION_POSITION.jsonKey, settings.captionPosition.name)
        put(SettingKey.CAPTION_TEXT_SIZE.jsonKey, settings.captionTextSize.name)
    }

    fun parsePatch(body: JsonObject): SettingsPatch {
        val serverUrl = body[SettingKey.SERVER_URL.jsonKey]?.let {
            requireString(SettingKey.SERVER_URL, it)
        }
        val username = body[SettingKey.USERNAME.jsonKey]?.let {
            requireString(SettingKey.USERNAME, it)
        }
        val password = body[SettingKey.PASSWORD.jsonKey]?.let {
            requireString(SettingKey.PASSWORD, it)
        }
        val streamFormat = body[SettingKey.STREAM_FORMAT.jsonKey]?.let {
            requireEnum(SettingKey.STREAM_FORMAT, it, StreamFormat.entries)
        }
        val catchUpFormat = body[SettingKey.CATCH_UP_FORMAT.jsonKey]?.let {
            requireEnum(SettingKey.CATCH_UP_FORMAT, it, StreamFormat.entries)
        }
        val bufferProfile = body[SettingKey.BUFFER_PROFILE.jsonKey]?.let {
            requireEnum(SettingKey.BUFFER_PROFILE, it, BufferProfile.entries)
        }
        val aiCaptionModel = body[SettingKey.AI_CAPTION_MODEL.jsonKey]?.let {
            requireEnum(SettingKey.AI_CAPTION_MODEL, it, AiCaptionModel.entries)
        }
        val preloadAiCaptionEngine = body[SettingKey.PRELOAD_AI_CAPTION_ENGINE.jsonKey]?.let {
            requireBoolean(SettingKey.PRELOAD_AI_CAPTION_ENGINE, it)
        }
        val aiCcAlwaysListen = body[SettingKey.AI_CC_ALWAYS_LISTEN.jsonKey]?.let {
            requireBoolean(SettingKey.AI_CC_ALWAYS_LISTEN, it)
        }
        val tintColor = body[SettingKey.TINT_COLOR.jsonKey]?.let {
            requireEnum(SettingKey.TINT_COLOR, it, AppTintColor.entries)
        }
        val sidebarName = body[SettingKey.SIDEBAR_NAME.jsonKey]?.let {
            requireString(SettingKey.SIDEBAR_NAME, it)
        }
        val sidebarIcon = body[SettingKey.SIDEBAR_ICON.jsonKey]?.let {
            requireEnum(SettingKey.SIDEBAR_ICON, it, SidebarBrandIcon.entries)
        }
        val previewDwellMs = body[SettingKey.PREVIEW_DWELL_MS.jsonKey]?.let { elem ->
            val value = requireLong(SettingKey.PREVIEW_DWELL_MS, elem)
            if (value !in allowedDwellValues) {
                throw IllegalArgumentException(
                    "Invalid value '$value' for ${SettingKey.PREVIEW_DWELL_MS.jsonKey}. Allowed: ${allowedDwellValues.sorted()}"
                )
            }
            value
        }
        val mutePreview = body[SettingKey.MUTE_PREVIEW.jsonKey]?.let {
            requireBoolean(SettingKey.MUTE_PREVIEW, it)
        }
        val demoMode = body[SettingKey.DEMO_MODE.jsonKey]?.let {
            requireBoolean(SettingKey.DEMO_MODE, it)
        }
        val autoStartTailscale = body[SettingKey.AUTO_START_TAILSCALE.jsonKey]?.let {
            requireBoolean(SettingKey.AUTO_START_TAILSCALE, it)
        }
        val bootToLastChannel = body[SettingKey.BOOT_TO_LAST_CHANNEL.jsonKey]?.let {
            requireBoolean(SettingKey.BOOT_TO_LAST_CHANNEL, it)
        }
        val travelWifiPriority = body[SettingKey.TRAVEL_WIFI_PRIORITY.jsonKey]?.let {
            requireStringList(SettingKey.TRAVEL_WIFI_PRIORITY, it)
        }
        val rowOrder = body[SettingKey.ROW_ORDER.jsonKey]?.let {
            requireStringList(SettingKey.ROW_ORDER, it)
        }
        val hiddenRowIds = body[SettingKey.HIDDEN_ROW_IDS.jsonKey]?.let {
            requireStringList(SettingKey.HIDDEN_ROW_IDS, it).toSet()
        }
        val favoriteChannelIds = body[SettingKey.FAVORITE_CHANNEL_IDS.jsonKey]?.let {
            requireStringList(SettingKey.FAVORITE_CHANNEL_IDS, it).toSet()
        }
        val assistantBaseUrl = body[SettingKey.ASSISTANT_BASE_URL.jsonKey]?.let {
            requireString(SettingKey.ASSISTANT_BASE_URL, it)
        }
        val assistantApiKey = body[SettingKey.ASSISTANT_API_KEY.jsonKey]?.let {
            requireString(SettingKey.ASSISTANT_API_KEY, it)
        }
        val assistantChatModel = body[SettingKey.ASSISTANT_CHAT_MODEL.jsonKey]?.let {
            requireString(SettingKey.ASSISTANT_CHAT_MODEL, it)
        }
        val assistantSttModel = body[SettingKey.ASSISTANT_STT_MODEL.jsonKey]?.let {
            requireString(SettingKey.ASSISTANT_STT_MODEL, it)
        }
        val assistantTtsModel = body[SettingKey.ASSISTANT_TTS_MODEL.jsonKey]?.let {
            requireString(SettingKey.ASSISTANT_TTS_MODEL, it)
        }
        val assistantTtsVoice = body[SettingKey.ASSISTANT_TTS_VOICE.jsonKey]?.let {
            requireString(SettingKey.ASSISTANT_TTS_VOICE, it)
        }
        val assistantLocalModelUrl = body[SettingKey.ASSISTANT_LOCAL_MODEL_URL.jsonKey]?.let {
            requireString(SettingKey.ASSISTANT_LOCAL_MODEL_URL, it)
        }
        val assistantVisionModel = body[SettingKey.ASSISTANT_VISION_MODEL.jsonKey]?.let {
            requireString(SettingKey.ASSISTANT_VISION_MODEL, it)
        }
        val privateDnsHost = body[SettingKey.PRIVATE_DNS_HOST.jsonKey]?.let { elem ->
            val raw = requireString(SettingKey.PRIVATE_DNS_HOST, elem)
            RootToolsParsers.validatePrivateDnsHost(raw)
                ?: throw IllegalArgumentException("Invalid value '$raw' for '${SettingKey.PRIVATE_DNS_HOST.jsonKey}'")
        }
        val swappinessProfile = body[SettingKey.SWAPPINESS_PROFILE.jsonKey]?.let {
            requireEnum(SettingKey.SWAPPINESS_PROFILE, it, SwappinessProfile.entries)
        }
        val buttonRemapEnabled = body[SettingKey.BUTTON_REMAP_ENABLED.jsonKey]?.let {
            requireBoolean(SettingKey.BUTTON_REMAP_ENABLED, it)
        }
        val remapAlexaAction = body[SettingKey.REMAP_ALEXA_ACTION.jsonKey]?.let {
            requireEnum(SettingKey.REMAP_ALEXA_ACTION, it, RemapButtonAction.entries)
        }
        val remapLiveTvAction = body[SettingKey.REMAP_LIVE_TV_ACTION.jsonKey]?.let {
            requireEnum(SettingKey.REMAP_LIVE_TV_ACTION, it, RemapButtonAction.entries)
        }
        val remapApp1Action = body[SettingKey.REMAP_APP1_ACTION.jsonKey]?.let {
            requireEnum(SettingKey.REMAP_APP1_ACTION, it, RemapButtonAction.entries)
        }
        val remapApp2Action = body[SettingKey.REMAP_APP2_ACTION.jsonKey]?.let {
            requireEnum(SettingKey.REMAP_APP2_ACTION, it, RemapButtonAction.entries)
        }
        val remapApp3Action = body[SettingKey.REMAP_APP3_ACTION.jsonKey]?.let {
            requireEnum(SettingKey.REMAP_APP3_ACTION, it, RemapButtonAction.entries)
        }
        val remapApp4Action = body[SettingKey.REMAP_APP4_ACTION.jsonKey]?.let {
            requireEnum(SettingKey.REMAP_APP4_ACTION, it, RemapButtonAction.entries)
        }
        val assistantCustomPrompt = body[SettingKey.ASSISTANT_CUSTOM_PROMPT.jsonKey]?.let {
            requireString(SettingKey.ASSISTANT_CUSTOM_PROMPT, it)
        }
        val trimAmazonAppsOnBoot = body[SettingKey.TRIM_AMAZON_APPS_ON_BOOT.jsonKey]?.let {
            requireBoolean(SettingKey.TRIM_AMAZON_APPS_ON_BOOT, it)
        }
        val tailscaleRemoteAdb = body[SettingKey.TAILSCALE_REMOTE_ADB.jsonKey]?.let {
            requireBoolean(SettingKey.TAILSCALE_REMOTE_ADB, it)
        }
        val tailscaleExitNode = body[SettingKey.TAILSCALE_EXIT_NODE.jsonKey]?.let {
            requireString(SettingKey.TAILSCALE_EXIT_NODE, it)
        }
        val crunchTimeAlertsEnabled = body[SettingKey.CRUNCH_TIME_ALERTS_ENABLED.jsonKey]?.let {
            requireBoolean(SettingKey.CRUNCH_TIME_ALERTS_ENABLED, it)
        }
        val commercialDetectionEnabled = body[SettingKey.COMMERCIAL_DETECTION_ENABLED.jsonKey]?.let {
            requireBoolean(SettingKey.COMMERCIAL_DETECTION_ENABLED, it)
        }
        val autoSkipCommercials = body[SettingKey.AUTO_SKIP_COMMERCIALS.jsonKey]?.let {
            requireBoolean(SettingKey.AUTO_SKIP_COMMERCIALS, it)
        }
        val autoMuteCommercials = body[SettingKey.AUTO_MUTE_COMMERCIALS.jsonKey]?.let {
            requireBoolean(SettingKey.AUTO_MUTE_COMMERCIALS, it)
        }
        val otaGithubRepo = body[SettingKey.OTA_GITHUB_REPO.jsonKey]?.let {
            requireString(SettingKey.OTA_GITHUB_REPO, it)
        }
        val otaGithubToken = body[SettingKey.OTA_GITHUB_TOKEN.jsonKey]?.let {
            requireString(SettingKey.OTA_GITHUB_TOKEN, it)
        }
        val liveTimeshiftEnabled = body[SettingKey.LIVE_TIMESHIFT_ENABLED.jsonKey]?.let {
            requireBoolean(SettingKey.LIVE_TIMESHIFT_ENABLED, it)
        }
        val assistantFeedbackLogging = body[SettingKey.ASSISTANT_FEEDBACK_LOGGING.jsonKey]?.let {
            requireBoolean(SettingKey.ASSISTANT_FEEDBACK_LOGGING, it)
        }
        val assistantSmartRouting = body[SettingKey.ASSISTANT_SMART_ROUTING.jsonKey]?.let {
            requireBoolean(SettingKey.ASSISTANT_SMART_ROUTING, it)
        }
        val smartAudioProfile = body[SettingKey.SMART_AUDIO_PROFILE.jsonKey]?.let {
            requireEnum(SettingKey.SMART_AUDIO_PROFILE, it, SmartAudioProfile.entries)
        }
        val webSettingsPin = body[SettingKey.WEB_SETTINGS_PIN.jsonKey]?.let {
            requireString(SettingKey.WEB_SETTINGS_PIN, it)
        }
        val captionTextColor = body[SettingKey.CAPTION_TEXT_COLOR.jsonKey]?.let {
            requireEnum(SettingKey.CAPTION_TEXT_COLOR, it, CaptionTextColor.entries)
        }
        val captionBackgroundStyle = body[SettingKey.CAPTION_BACKGROUND_STYLE.jsonKey]?.let {
            requireEnum(SettingKey.CAPTION_BACKGROUND_STYLE, it, CaptionBackgroundStyle.entries)
        }
        val captionPosition = body[SettingKey.CAPTION_POSITION.jsonKey]?.let {
            requireEnum(SettingKey.CAPTION_POSITION, it, CaptionPosition.entries)
        }
        val captionTextSize = body[SettingKey.CAPTION_TEXT_SIZE.jsonKey]?.let {
            requireEnum(SettingKey.CAPTION_TEXT_SIZE, it, CaptionTextSize.entries)
        }

        return SettingsPatch(
            serverUrl = serverUrl,
            username = username,
            password = password,
            streamFormat = streamFormat,
            catchUpFormat = catchUpFormat,
            bufferProfile = bufferProfile,
            aiCaptionModel = aiCaptionModel,
            preloadAiCaptionEngine = preloadAiCaptionEngine,
            aiCcAlwaysListen = aiCcAlwaysListen,
            tintColor = tintColor,
            sidebarName = sidebarName,
            sidebarIcon = sidebarIcon,
            previewDwellMs = previewDwellMs,
            mutePreview = mutePreview,
            demoMode = demoMode,
            autoStartTailscale = autoStartTailscale,
            bootToLastChannel = bootToLastChannel,
            travelWifiPriority = travelWifiPriority,
            rowOrder = rowOrder,
            hiddenRowIds = hiddenRowIds,
            favoriteChannelIds = favoriteChannelIds,
            assistantBaseUrl = assistantBaseUrl,
            assistantApiKey = assistantApiKey,
            assistantChatModel = assistantChatModel,
            assistantSttModel = assistantSttModel,
            assistantTtsModel = assistantTtsModel,
            assistantTtsVoice = assistantTtsVoice,
            assistantLocalModelUrl = assistantLocalModelUrl,
            assistantVisionModel = assistantVisionModel,
            privateDnsHost = privateDnsHost,
            swappinessProfile = swappinessProfile,
            buttonRemapEnabled = buttonRemapEnabled,
            remapAlexaAction = remapAlexaAction,
            remapLiveTvAction = remapLiveTvAction,
            remapApp1Action = remapApp1Action,
            remapApp2Action = remapApp2Action,
            remapApp3Action = remapApp3Action,
            remapApp4Action = remapApp4Action,
            assistantCustomPrompt = assistantCustomPrompt,
            trimAmazonAppsOnBoot = trimAmazonAppsOnBoot,
            tailscaleRemoteAdb = tailscaleRemoteAdb,
            tailscaleExitNode = tailscaleExitNode,
            crunchTimeAlertsEnabled = crunchTimeAlertsEnabled,
            commercialDetectionEnabled = commercialDetectionEnabled,
            autoSkipCommercials = autoSkipCommercials,
            autoMuteCommercials = autoMuteCommercials,
            otaGithubRepo = otaGithubRepo,
            otaGithubToken = otaGithubToken,
            liveTimeshiftEnabled = liveTimeshiftEnabled,
            assistantFeedbackLogging = assistantFeedbackLogging,
            assistantSmartRouting = assistantSmartRouting,
            smartAudioProfile = smartAudioProfile,
            webSettingsPin = webSettingsPin,
            captionTextColor = captionTextColor,
            captionBackgroundStyle = captionBackgroundStyle,
            captionPosition = captionPosition,
            captionTextSize = captionTextSize
        )
    }

    fun applyPatch(current: LauncherSettings, patch: SettingsPatch): LauncherSettings {
        val nextServerUrl = patch.serverUrl?.let { XtreamUrlBuilder.normalizeServerUrl(it) } ?: current.serverUrl
        val nextUsername = patch.username?.trim() ?: current.username
        val nextPassword = patch.password?.trim() ?: current.password
        val credentialsPatched = patch.serverUrl != null || patch.username != null || patch.password != null
        val completeCredentials = nextServerUrl.isNotBlank() && nextUsername.isNotBlank() && nextPassword.isNotBlank()
        val nextDemoMode = patch.demoMode ?: if (credentialsPatched && completeCredentials) false else current.demoMode

        return current.copy(
            serverUrl = nextServerUrl,
            username = nextUsername,
            password = nextPassword,
            streamFormat = patch.streamFormat ?: current.streamFormat,
            catchUpFormat = patch.catchUpFormat ?: current.catchUpFormat,
            bufferProfile = patch.bufferProfile ?: current.bufferProfile,
            aiCaptionModel = patch.aiCaptionModel ?: current.aiCaptionModel,
            preloadAiCaptionEngine = patch.preloadAiCaptionEngine ?: current.preloadAiCaptionEngine,
            aiCcAlwaysListen = patch.aiCcAlwaysListen ?: current.aiCcAlwaysListen,
            tintColor = patch.tintColor ?: current.tintColor,
            sidebarName = patch.sidebarName?.trim()?.take(24)?.ifBlank { "xtream" } ?: current.sidebarName,
            sidebarIcon = patch.sidebarIcon ?: current.sidebarIcon,
            previewDwellMs = patch.previewDwellMs ?: current.previewDwellMs,
            mutePreview = patch.mutePreview ?: current.mutePreview,
            demoMode = nextDemoMode,
            autoStartTailscale = patch.autoStartTailscale ?: current.autoStartTailscale,
            bootToLastChannel = patch.bootToLastChannel ?: current.bootToLastChannel,
            travelWifiPriority = patch.travelWifiPriority?.map { it.trim() }?.filter { it.isNotBlank() }?.distinct()
                ?: current.travelWifiPriority,
            rowOrder = patch.rowOrder?.filter { it.isNotBlank() } ?: current.rowOrder,
            hiddenRowIds = patch.hiddenRowIds?.filter { it.isNotBlank() }?.toSet() ?: current.hiddenRowIds,
            favoriteChannelIds = patch.favoriteChannelIds?.filter { it.isNotBlank() }?.toSet() ?: current.favoriteChannelIds,
            assistantBaseUrl = patch.assistantBaseUrl?.trim()?.trimEnd('/') ?: current.assistantBaseUrl,
            assistantApiKey = patch.assistantApiKey?.trim() ?: current.assistantApiKey,
            assistantChatModel = patch.assistantChatModel?.trim() ?: current.assistantChatModel,
            assistantSttModel = patch.assistantSttModel?.trim() ?: current.assistantSttModel,
            assistantTtsModel = patch.assistantTtsModel?.trim() ?: current.assistantTtsModel,
            assistantTtsVoice = patch.assistantTtsVoice?.trim() ?: current.assistantTtsVoice,
            assistantLocalModelUrl = patch.assistantLocalModelUrl?.trim() ?: current.assistantLocalModelUrl,
            assistantVisionModel = patch.assistantVisionModel?.trim() ?: current.assistantVisionModel,
            privateDnsHost = patch.privateDnsHost?.let { RootToolsParsers.validatePrivateDnsHost(it) ?: current.privateDnsHost }
                ?: current.privateDnsHost,
            swappinessProfile = patch.swappinessProfile ?: current.swappinessProfile,
            buttonRemapEnabled = patch.buttonRemapEnabled ?: current.buttonRemapEnabled,
            remapAlexaAction = patch.remapAlexaAction ?: current.remapAlexaAction,
            remapLiveTvAction = patch.remapLiveTvAction ?: current.remapLiveTvAction,
            remapApp1Action = patch.remapApp1Action ?: current.remapApp1Action,
            remapApp2Action = patch.remapApp2Action ?: current.remapApp2Action,
            remapApp3Action = patch.remapApp3Action ?: current.remapApp3Action,
            remapApp4Action = patch.remapApp4Action ?: current.remapApp4Action,
            assistantCustomPrompt = patch.assistantCustomPrompt?.trim()?.take(1000) ?: current.assistantCustomPrompt,
            trimAmazonAppsOnBoot = patch.trimAmazonAppsOnBoot ?: current.trimAmazonAppsOnBoot,
            tailscaleRemoteAdb = patch.tailscaleRemoteAdb ?: current.tailscaleRemoteAdb,
            tailscaleExitNode = patch.tailscaleExitNode?.trim() ?: current.tailscaleExitNode,
            crunchTimeAlertsEnabled = patch.crunchTimeAlertsEnabled ?: current.crunchTimeAlertsEnabled,
            commercialDetectionEnabled = patch.commercialDetectionEnabled ?: current.commercialDetectionEnabled,
            autoSkipCommercials = patch.autoSkipCommercials ?: current.autoSkipCommercials,
            autoMuteCommercials = patch.autoMuteCommercials ?: current.autoMuteCommercials,
            otaGithubRepo = patch.otaGithubRepo?.trim()?.ifBlank { "kevingailey/xtream-tv-launcher" } ?: current.otaGithubRepo,
            otaGithubToken = patch.otaGithubToken?.trim() ?: current.otaGithubToken,
            liveTimeshiftEnabled = patch.liveTimeshiftEnabled ?: current.liveTimeshiftEnabled,
            assistantFeedbackLogging = patch.assistantFeedbackLogging ?: current.assistantFeedbackLogging,
            assistantSmartRouting = patch.assistantSmartRouting ?: current.assistantSmartRouting,
            smartAudioProfile = patch.smartAudioProfile ?: current.smartAudioProfile,
            webSettingsPin = patch.webSettingsPin?.trim()?.take(16) ?: current.webSettingsPin,
            captionTextColor = patch.captionTextColor ?: current.captionTextColor,
            captionBackgroundStyle = patch.captionBackgroundStyle ?: current.captionBackgroundStyle,
            captionPosition = patch.captionPosition ?: current.captionPosition,
            captionTextSize = patch.captionTextSize ?: current.captionTextSize
        )
    }

    fun formatHexColor(argb: Long): String = String.format("#%06X", argb and 0xFFFFFFL)

    private fun requireString(key: SettingKey, element: JsonElement): String {
        val prim = element as? JsonPrimitive
            ?: throw IllegalArgumentException("Expected string for '${key.jsonKey}'")
        if (!prim.isString) {
            throw IllegalArgumentException("Expected string for '${key.jsonKey}'")
        }
        return prim.content
    }

    private fun requireBoolean(key: SettingKey, element: JsonElement): Boolean {
        val prim = element as? JsonPrimitive
            ?: throw IllegalArgumentException("Expected boolean for '${key.jsonKey}'")
        if (prim.isString) {
            throw IllegalArgumentException("Expected boolean for '${key.jsonKey}'")
        }
        return prim.booleanOrNull
            ?: throw IllegalArgumentException("Expected boolean for '${key.jsonKey}'")
    }

    private fun requireLong(key: SettingKey, element: JsonElement): Long {
        val prim = element as? JsonPrimitive
            ?: throw IllegalArgumentException("Expected integer for '${key.jsonKey}'")
        if (prim.isString) {
            throw IllegalArgumentException("Expected integer for '${key.jsonKey}'")
        }
        return prim.longOrNull
            ?: throw IllegalArgumentException("Expected integer for '${key.jsonKey}'")
    }

    private fun requireStringList(key: SettingKey, element: JsonElement): List<String> {
        val arr = element as? JsonArray
            ?: throw IllegalArgumentException("Expected string array for '${key.jsonKey}'")
        return arr.mapIndexed { idx, item ->
            val prim = item as? JsonPrimitive
                ?: throw IllegalArgumentException("Expected string at '${key.jsonKey}[$idx]'")
            if (!prim.isString) {
                throw IllegalArgumentException("Expected string at '${key.jsonKey}[$idx]'")
            }
            prim.content
        }
    }

    private fun <T : Enum<T>> requireEnum(
        key: SettingKey,
        element: JsonElement,
        entries: List<T>
    ): T {
        val raw = requireString(key, element)
        return entries.firstOrNull { it.name == raw }
            ?: throw IllegalArgumentException(
                "Invalid value '$raw' for '${key.jsonKey}'. Allowed: ${entries.map { it.name }}"
            )
    }
}

interface SettingsStore {
    suspend fun readCurrent(): LauncherSettings
    suspend fun applyPatch(patch: SettingsPatch): LauncherSettings
}

class InMemorySettingsStore(initial: LauncherSettings = LauncherSettings()) : SettingsStore {
    private val mutex = Mutex()
    private var current: LauncherSettings = initial

    override suspend fun readCurrent(): LauncherSettings = mutex.withLock { current }

    override suspend fun applyPatch(patch: SettingsPatch): LauncherSettings = mutex.withLock {
        current = SettingsSchema.applyPatch(current, patch)
        current
    }
}

/**
 * Documents every TV UI surface exposing each [SettingKey].
 * Enforced by SettingsParityTest so new LauncherSettings fields cannot silently drift
 * from the TV UI, JSON API, or Web Settings SPA.
 */
object SettingsUiManifest {
    val TV_UI_SURFACE_BY_KEY: Map<SettingKey, String> = mapOf(
        SettingKey.SERVER_URL to "SettingsOverlay.kt",
        SettingKey.USERNAME to "SettingsOverlay.kt",
        SettingKey.PASSWORD to "SettingsOverlay.kt",
        SettingKey.STREAM_FORMAT to "SettingsOverlay.kt",
        SettingKey.CATCH_UP_FORMAT to "SettingsOverlay.kt",
        SettingKey.BUFFER_PROFILE to "SettingsOverlay.kt",
        SettingKey.AI_CAPTION_MODEL to "SettingsOverlay.kt",
        SettingKey.PRELOAD_AI_CAPTION_ENGINE to "SettingsOverlay.kt",
        SettingKey.AI_CC_ALWAYS_LISTEN to "SettingsOverlay.kt",
        SettingKey.TINT_COLOR to "SettingsOverlay.kt",
        SettingKey.SIDEBAR_NAME to "SettingsOverlay.kt",
        SettingKey.SIDEBAR_ICON to "SettingsOverlay.kt",
        SettingKey.PREVIEW_DWELL_MS to "SettingsOverlay.kt",
        SettingKey.MUTE_PREVIEW to "SettingsOverlay.kt",
        SettingKey.DEMO_MODE to "SettingsOverlay.kt",
        SettingKey.AUTO_START_TAILSCALE to "SettingsOverlay.kt",
        SettingKey.BOOT_TO_LAST_CHANNEL to "SettingsOverlay.kt",
        SettingKey.TRAVEL_WIFI_PRIORITY to "SettingsOverlay.kt",
        SettingKey.ROW_ORDER to "CustomizeRowsOverlay.kt",
        SettingKey.HIDDEN_ROW_IDS to "CustomizeRowsOverlay.kt",
        SettingKey.FAVORITE_CHANNEL_IDS to "SettingsOverlay.kt / HeroLivePreview.kt",
        SettingKey.ASSISTANT_BASE_URL to "SettingsOverlay.kt",
        SettingKey.ASSISTANT_API_KEY to "SettingsOverlay.kt",
        SettingKey.ASSISTANT_CHAT_MODEL to "SettingsOverlay.kt",
        SettingKey.ASSISTANT_STT_MODEL to "SettingsOverlay.kt",
        SettingKey.ASSISTANT_TTS_MODEL to "SettingsOverlay.kt",
        SettingKey.ASSISTANT_TTS_VOICE to "SettingsOverlay.kt",
        SettingKey.ASSISTANT_LOCAL_MODEL_URL to "SettingsOverlay.kt",
        SettingKey.ASSISTANT_VISION_MODEL to "SettingsOverlay.kt",
        SettingKey.PRIVATE_DNS_HOST to "SettingsOverlay.kt",
        SettingKey.SWAPPINESS_PROFILE to "SettingsOverlay.kt",
        SettingKey.BUTTON_REMAP_ENABLED to "SettingsOverlay.kt",
        SettingKey.REMAP_ALEXA_ACTION to "SettingsOverlay.kt",
        SettingKey.REMAP_LIVE_TV_ACTION to "SettingsOverlay.kt",
        SettingKey.REMAP_APP1_ACTION to "SettingsOverlay.kt",
        SettingKey.REMAP_APP2_ACTION to "SettingsOverlay.kt",
        SettingKey.REMAP_APP3_ACTION to "SettingsOverlay.kt",
        SettingKey.REMAP_APP4_ACTION to "SettingsOverlay.kt",
        SettingKey.ASSISTANT_CUSTOM_PROMPT to "SettingsOverlay.kt",
        SettingKey.TRIM_AMAZON_APPS_ON_BOOT to "SettingsOverlay.kt",
        SettingKey.TAILSCALE_REMOTE_ADB to "SettingsOverlay.kt",
        SettingKey.TAILSCALE_EXIT_NODE to "SettingsOverlay.kt",
        SettingKey.CRUNCH_TIME_ALERTS_ENABLED to "SettingsOverlay.kt",
        SettingKey.COMMERCIAL_DETECTION_ENABLED to "SettingsOverlay.kt",
        SettingKey.AUTO_SKIP_COMMERCIALS to "SettingsOverlay.kt",
        SettingKey.AUTO_MUTE_COMMERCIALS to "SettingsOverlay.kt",
        SettingKey.OTA_GITHUB_REPO to "SettingsOverlay.kt",
        SettingKey.OTA_GITHUB_TOKEN to "SettingsOverlay.kt",
        SettingKey.LIVE_TIMESHIFT_ENABLED to "SettingsOverlay.kt",
        SettingKey.ASSISTANT_FEEDBACK_LOGGING to "SettingsOverlay.kt",
        SettingKey.ASSISTANT_SMART_ROUTING to "SettingsOverlay.kt",
        SettingKey.SMART_AUDIO_PROFILE to "SettingsOverlay.kt",
        SettingKey.WEB_SETTINGS_PIN to "SettingsOverlay.kt",
        SettingKey.CAPTION_TEXT_COLOR to "SettingsOverlay.kt",
        SettingKey.CAPTION_BACKGROUND_STYLE to "SettingsOverlay.kt",
        SettingKey.CAPTION_POSITION to "SettingsOverlay.kt",
        SettingKey.CAPTION_TEXT_SIZE to "SettingsOverlay.kt"
    )

    val TV_UI_SETTING_KEYS: Set<SettingKey> = TV_UI_SURFACE_BY_KEY.keys
}
