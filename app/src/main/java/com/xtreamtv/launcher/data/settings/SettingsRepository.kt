package com.xtreamtv.launcher.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.xtreamtv.launcher.data.assistant.LocalLlmPreset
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
import com.xtreamtv.launcher.data.root.FireTvRemoteButton
import com.xtreamtv.launcher.data.root.RemapButtonAction
import com.xtreamtv.launcher.data.root.SwappinessProfile
import com.xtreamtv.launcher.data.xtream.XtreamUrlBuilder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "xtream_launcher_settings")

class SettingsRepository(private val context: Context) : SettingsStore {

    private object Keys {
        val SERVER_URL = stringPreferencesKey("server_url")
        val USERNAME = stringPreferencesKey("username")
        val PASSWORD = stringPreferencesKey("password")
        val STREAM_FORMAT = stringPreferencesKey("stream_format")
        val CATCHUP_FORMAT = stringPreferencesKey("catchup_format")
        val BUFFER_PROFILE = stringPreferencesKey("buffer_profile")
        val AI_CAPTION_MODEL = stringPreferencesKey("ai_caption_model")
        val PRELOAD_AI_CAPTION_ENGINE = booleanPreferencesKey("preload_ai_caption_engine")
        val AI_CC_ALWAYS_LISTEN = booleanPreferencesKey("ai_cc_always_listen")
        val TINT_COLOR = stringPreferencesKey("tint_color")
        val SIDEBAR_NAME = stringPreferencesKey("sidebar_name")
        val SIDEBAR_ICON = stringPreferencesKey("sidebar_icon")
        val PREVIEW_DWELL_MS = longPreferencesKey("preview_dwell_ms")
        val MUTE_PREVIEW = booleanPreferencesKey("mute_preview")
        val DEMO_MODE = booleanPreferencesKey("demo_mode")
        val AUTO_START_TAILSCALE = booleanPreferencesKey("auto_start_tailscale")
        val BOOT_TO_LAST_CHANNEL = booleanPreferencesKey("boot_to_last_channel")
        val TRAVEL_WIFI_PRIORITY = stringPreferencesKey("travel_wifi_priority")
        val LAST_WATCHED_CHANNEL_ID = stringPreferencesKey("last_watched_channel_id")
        val ROW_ORDER = stringPreferencesKey("row_order")
        val HIDDEN_ROWS = stringSetPreferencesKey("hidden_rows")
        val FAVORITE_CHANNELS = stringSetPreferencesKey("favorite_channels")
        val ASSISTANT_BASE_URL = stringPreferencesKey("assistant_base_url")
        val ASSISTANT_API_KEY = stringPreferencesKey("assistant_api_key")
        val ASSISTANT_CHAT_MODEL = stringPreferencesKey("assistant_chat_model")
        val ASSISTANT_STT_MODEL = stringPreferencesKey("assistant_stt_model")
        val ASSISTANT_TTS_MODEL = stringPreferencesKey("assistant_tts_model")
        val ASSISTANT_TTS_VOICE = stringPreferencesKey("assistant_tts_voice")
        val ASSISTANT_LOCAL_MODEL_URL = stringPreferencesKey("assistant_local_model_url")
        val ASSISTANT_VISION_MODEL = stringPreferencesKey("assistant_vision_model")
        val PRIVATE_DNS_HOST = stringPreferencesKey("private_dns_host")
        val SWAPPINESS_PROFILE = stringPreferencesKey("swappiness_profile")
        val BUTTON_REMAP_ENABLED = booleanPreferencesKey("button_remap_enabled")
        val REMAP_ALEXA_ACTION = stringPreferencesKey("remap_alexa_action")
        val REMAP_LIVE_TV_ACTION = stringPreferencesKey("remap_live_tv_action")
        val REMAP_APP1_ACTION = stringPreferencesKey("remap_app1_action")
        val REMAP_APP2_ACTION = stringPreferencesKey("remap_app2_action")
        val REMAP_APP3_ACTION = stringPreferencesKey("remap_app3_action")
        val REMAP_APP4_ACTION = stringPreferencesKey("remap_app4_action")
        val ASSISTANT_CUSTOM_PROMPT = stringPreferencesKey("assistant_custom_prompt")
        val TRIM_AMAZON_APPS_ON_BOOT = booleanPreferencesKey("trim_amazon_apps_on_boot")
        val TAILSCALE_REMOTE_ADB = booleanPreferencesKey("tailscale_remote_adb")
        val TAILSCALE_EXIT_NODE = stringPreferencesKey("tailscale_exit_node")
        val CRUNCH_TIME_ALERTS_ENABLED = booleanPreferencesKey("crunch_time_alerts_enabled")
        val COMMERCIAL_DETECTION_ENABLED = booleanPreferencesKey("commercial_detection_enabled")
        val AUTO_SKIP_COMMERCIALS = booleanPreferencesKey("auto_skip_commercials")
        val AUTO_MUTE_COMMERCIALS = booleanPreferencesKey("auto_mute_commercials")
        val OTA_GITHUB_REPO = stringPreferencesKey("ota_github_repo")
        val OTA_GITHUB_TOKEN = stringPreferencesKey("ota_github_token")
        val LIVE_TIMESHIFT_ENABLED = booleanPreferencesKey("live_timeshift_enabled")
        val ASSISTANT_FEEDBACK_LOGGING = booleanPreferencesKey("assistant_feedback_logging")
        val ASSISTANT_SMART_ROUTING = booleanPreferencesKey("assistant_smart_routing")
        val SMART_AUDIO_PROFILE = stringPreferencesKey("smart_audio_profile")
        val WEB_SETTINGS_PIN = stringPreferencesKey("web_settings_pin")
        val CAPTION_TEXT_COLOR = stringPreferencesKey("caption_text_color")
        val CAPTION_BACKGROUND_STYLE = stringPreferencesKey("caption_background_style")
        val CAPTION_POSITION = stringPreferencesKey("caption_position")
        val CAPTION_TEXT_SIZE = stringPreferencesKey("caption_text_size")
    }

    private val lastChannelPrefs by lazy {
        context.applicationContext.getSharedPreferences("xtream_last_channel", Context.MODE_PRIVATE)
    }
    private val _lastWatchedChannelId = MutableStateFlow(
        lastChannelPrefs.getString("stream_id", "").orEmpty()
    )

    val settingsFlow: Flow<LauncherSettings> = context.dataStore.data.map(::mapPrefsToSettings)

    val lastWatchedChannelIdFlow: Flow<String> = _lastWatchedChannelId.asStateFlow()

    private fun mapPrefsToSettings(prefs: Preferences): LauncherSettings {
        val rowOrderRaw = prefs[Keys.ROW_ORDER].orEmpty()
        val rowOrder = if (rowOrderRaw.isBlank()) {
            emptyList()
        } else {
            rowOrderRaw.split(ROW_ORDER_DELIMITER).filter { it.isNotBlank() }
        }
        val travelWifiRaw = prefs[Keys.TRAVEL_WIFI_PRIORITY].orEmpty()
        val travelWifi = if (travelWifiRaw.isBlank()) {
            emptyList()
        } else {
            travelWifiRaw.split(ROW_ORDER_DELIMITER).filter { it.isNotBlank() }
        }

        return LauncherSettings(
            serverUrl = prefs[Keys.SERVER_URL].orEmpty(),
            username = prefs[Keys.USERNAME].orEmpty(),
            password = prefs[Keys.PASSWORD].orEmpty(),
            streamFormat = enumOrDefault(prefs[Keys.STREAM_FORMAT], StreamFormat.HLS),
            catchUpFormat = enumOrDefault(prefs[Keys.CATCHUP_FORMAT], StreamFormat.MPEG_TS),
            bufferProfile = enumOrDefault(prefs[Keys.BUFFER_PROFILE], BufferProfile.FAST_ZAP),
            aiCaptionModel = enumOrDefault(prefs[Keys.AI_CAPTION_MODEL], AiCaptionModel.KROKO_65M),
            preloadAiCaptionEngine = prefs[Keys.PRELOAD_AI_CAPTION_ENGINE] ?: false,
            aiCcAlwaysListen = prefs[Keys.AI_CC_ALWAYS_LISTEN] ?: true,
            tintColor = enumOrDefault(prefs[Keys.TINT_COLOR], AppTintColor.MAGENTA),
            sidebarName = prefs[Keys.SIDEBAR_NAME]?.trim()?.take(24)?.ifBlank { "xtream" } ?: "xtream",
            sidebarIcon = enumOrDefault(prefs[Keys.SIDEBAR_ICON], SidebarBrandIcon.LETTER),
            previewDwellMs = prefs[Keys.PREVIEW_DWELL_MS] ?: 700L,
            mutePreview = prefs[Keys.MUTE_PREVIEW] ?: true,
            demoMode = prefs[Keys.DEMO_MODE] ?: false,
            autoStartTailscale = prefs[Keys.AUTO_START_TAILSCALE] ?: true,
            bootToLastChannel = prefs[Keys.BOOT_TO_LAST_CHANNEL] ?: false,
            travelWifiPriority = travelWifi,
            rowOrder = rowOrder,
            hiddenRowIds = prefs[Keys.HIDDEN_ROWS] ?: emptySet(),
            favoriteChannelIds = prefs[Keys.FAVORITE_CHANNELS] ?: emptySet(),
            assistantBaseUrl = prefs[Keys.ASSISTANT_BASE_URL] ?: "https://api.openai.com/v1",
            assistantApiKey = prefs[Keys.ASSISTANT_API_KEY].orEmpty(),
            assistantChatModel = prefs[Keys.ASSISTANT_CHAT_MODEL] ?: "gpt-4o-mini",
            assistantSttModel = prefs[Keys.ASSISTANT_STT_MODEL] ?: "whisper-1",
            assistantTtsModel = prefs[Keys.ASSISTANT_TTS_MODEL] ?: "tts-1",
            assistantTtsVoice = prefs[Keys.ASSISTANT_TTS_VOICE] ?: "alloy",
            assistantLocalModelUrl = prefs[Keys.ASSISTANT_LOCAL_MODEL_URL] ?: LocalLlmPreset.LFM2_350M_Q4.url,
            assistantVisionModel = prefs[Keys.ASSISTANT_VISION_MODEL].orEmpty(),
            privateDnsHost = prefs[Keys.PRIVATE_DNS_HOST].orEmpty(),
            swappinessProfile = enumOrDefault(prefs[Keys.SWAPPINESS_PROFILE], SwappinessProfile.DEFAULT),
            buttonRemapEnabled = prefs[Keys.BUTTON_REMAP_ENABLED] ?: false,
            remapAlexaAction = enumOrDefault(prefs[Keys.REMAP_ALEXA_ACTION], RemapButtonAction.VOICE_ASSISTANT),
            remapLiveTvAction = enumOrDefault(prefs[Keys.REMAP_LIVE_TV_ACTION], RemapButtonAction.LIVE_GUIDE),
            remapApp1Action = enumOrDefault(prefs[Keys.REMAP_APP1_ACTION], RemapButtonAction.NONE),
            remapApp2Action = enumOrDefault(prefs[Keys.REMAP_APP2_ACTION], RemapButtonAction.NONE),
            remapApp3Action = enumOrDefault(prefs[Keys.REMAP_APP3_ACTION], RemapButtonAction.NONE),
            remapApp4Action = enumOrDefault(prefs[Keys.REMAP_APP4_ACTION], RemapButtonAction.NONE),
            assistantCustomPrompt = prefs[Keys.ASSISTANT_CUSTOM_PROMPT].orEmpty(),
            trimAmazonAppsOnBoot = prefs[Keys.TRIM_AMAZON_APPS_ON_BOOT] ?: false,
            tailscaleRemoteAdb = prefs[Keys.TAILSCALE_REMOTE_ADB] ?: false,
            tailscaleExitNode = prefs[Keys.TAILSCALE_EXIT_NODE].orEmpty(),
            crunchTimeAlertsEnabled = prefs[Keys.CRUNCH_TIME_ALERTS_ENABLED] ?: true,
            commercialDetectionEnabled = prefs[Keys.COMMERCIAL_DETECTION_ENABLED] ?: true,
            autoSkipCommercials = prefs[Keys.AUTO_SKIP_COMMERCIALS] ?: false,
            autoMuteCommercials = prefs[Keys.AUTO_MUTE_COMMERCIALS] ?: false,
            otaGithubRepo = prefs[Keys.OTA_GITHUB_REPO]?.ifBlank { "kevingailey/xtream-tv-launcher" } ?: "kevingailey/xtream-tv-launcher",
            otaGithubToken = prefs[Keys.OTA_GITHUB_TOKEN].orEmpty(),
            liveTimeshiftEnabled = prefs[Keys.LIVE_TIMESHIFT_ENABLED] ?: false,
            assistantFeedbackLogging = prefs[Keys.ASSISTANT_FEEDBACK_LOGGING] ?: true,
            assistantSmartRouting = prefs[Keys.ASSISTANT_SMART_ROUTING] ?: false,
            smartAudioProfile = enumOrDefault(prefs[Keys.SMART_AUDIO_PROFILE], SmartAudioProfile.SMART_TV_2_1),
            webSettingsPin = prefs[Keys.WEB_SETTINGS_PIN].orEmpty(),
            captionTextColor = enumOrDefault(prefs[Keys.CAPTION_TEXT_COLOR], CaptionTextColor.WHITE),
            captionBackgroundStyle = enumOrDefault(prefs[Keys.CAPTION_BACKGROUND_STYLE], CaptionBackgroundStyle.SEMI_BLACK),
            captionPosition = enumOrDefault(prefs[Keys.CAPTION_POSITION], CaptionPosition.BOTTOM),
            captionTextSize = enumOrDefault(prefs[Keys.CAPTION_TEXT_SIZE], CaptionTextSize.MEDIUM)
        )
    }

    override suspend fun readCurrent(): LauncherSettings = settingsFlow.first()

    override suspend fun applyPatch(patch: SettingsPatch): LauncherSettings {
        var result = LauncherSettings()
        context.dataStore.edit { prefs ->
            val current = mapPrefsToSettings(prefs)
            val updated = SettingsSchema.applyPatch(current, patch)
            result = updated

            if (patch.serverUrl != null) prefs[Keys.SERVER_URL] = updated.serverUrl
            if (patch.username != null) prefs[Keys.USERNAME] = updated.username
            if (patch.password != null) prefs[Keys.PASSWORD] = updated.password
            if (patch.streamFormat != null) prefs[Keys.STREAM_FORMAT] = updated.streamFormat.name
            if (patch.catchUpFormat != null) prefs[Keys.CATCHUP_FORMAT] = updated.catchUpFormat.name
            if (patch.bufferProfile != null) prefs[Keys.BUFFER_PROFILE] = updated.bufferProfile.name
            if (patch.aiCaptionModel != null) prefs[Keys.AI_CAPTION_MODEL] = updated.aiCaptionModel.name
            if (patch.preloadAiCaptionEngine != null) prefs[Keys.PRELOAD_AI_CAPTION_ENGINE] = updated.preloadAiCaptionEngine
            if (patch.aiCcAlwaysListen != null) prefs[Keys.AI_CC_ALWAYS_LISTEN] = updated.aiCcAlwaysListen
            if (patch.tintColor != null) prefs[Keys.TINT_COLOR] = updated.tintColor.name
            if (patch.sidebarName != null) prefs[Keys.SIDEBAR_NAME] = updated.sidebarName
            if (patch.sidebarIcon != null) prefs[Keys.SIDEBAR_ICON] = updated.sidebarIcon.name
            if (patch.previewDwellMs != null) prefs[Keys.PREVIEW_DWELL_MS] = updated.previewDwellMs
            if (patch.mutePreview != null) prefs[Keys.MUTE_PREVIEW] = updated.mutePreview
            if (patch.demoMode != null || (patch.serverUrl != null || patch.username != null || patch.password != null)) {
                prefs[Keys.DEMO_MODE] = updated.demoMode
            }
            if (patch.autoStartTailscale != null) prefs[Keys.AUTO_START_TAILSCALE] = updated.autoStartTailscale
            if (patch.bootToLastChannel != null) prefs[Keys.BOOT_TO_LAST_CHANNEL] = updated.bootToLastChannel
            if (patch.travelWifiPriority != null) {
                prefs[Keys.TRAVEL_WIFI_PRIORITY] = updated.travelWifiPriority.joinToString(ROW_ORDER_DELIMITER)
            }
            if (patch.rowOrder != null) {
                prefs[Keys.ROW_ORDER] = updated.rowOrder.joinToString(ROW_ORDER_DELIMITER)
            }
            if (patch.hiddenRowIds != null) {
                prefs[Keys.HIDDEN_ROWS] = updated.hiddenRowIds
            }
            if (patch.favoriteChannelIds != null) {
                prefs[Keys.FAVORITE_CHANNELS] = updated.favoriteChannelIds
            }
            if (patch.assistantBaseUrl != null) prefs[Keys.ASSISTANT_BASE_URL] = updated.assistantBaseUrl
            if (patch.assistantApiKey != null) prefs[Keys.ASSISTANT_API_KEY] = updated.assistantApiKey
            if (patch.assistantChatModel != null) prefs[Keys.ASSISTANT_CHAT_MODEL] = updated.assistantChatModel
            if (patch.assistantSttModel != null) prefs[Keys.ASSISTANT_STT_MODEL] = updated.assistantSttModel
            if (patch.assistantTtsModel != null) prefs[Keys.ASSISTANT_TTS_MODEL] = updated.assistantTtsModel
            if (patch.assistantTtsVoice != null) prefs[Keys.ASSISTANT_TTS_VOICE] = updated.assistantTtsVoice
            if (patch.assistantLocalModelUrl != null) prefs[Keys.ASSISTANT_LOCAL_MODEL_URL] = updated.assistantLocalModelUrl
            if (patch.assistantVisionModel != null) prefs[Keys.ASSISTANT_VISION_MODEL] = updated.assistantVisionModel
            if (patch.privateDnsHost != null) prefs[Keys.PRIVATE_DNS_HOST] = updated.privateDnsHost
            if (patch.swappinessProfile != null) prefs[Keys.SWAPPINESS_PROFILE] = updated.swappinessProfile.name
            if (patch.buttonRemapEnabled != null) prefs[Keys.BUTTON_REMAP_ENABLED] = updated.buttonRemapEnabled
            if (patch.remapAlexaAction != null) prefs[Keys.REMAP_ALEXA_ACTION] = updated.remapAlexaAction.name
            if (patch.remapLiveTvAction != null) prefs[Keys.REMAP_LIVE_TV_ACTION] = updated.remapLiveTvAction.name
            if (patch.remapApp1Action != null) prefs[Keys.REMAP_APP1_ACTION] = updated.remapApp1Action.name
            if (patch.remapApp2Action != null) prefs[Keys.REMAP_APP2_ACTION] = updated.remapApp2Action.name
            if (patch.remapApp3Action != null) prefs[Keys.REMAP_APP3_ACTION] = updated.remapApp3Action.name
            if (patch.remapApp4Action != null) prefs[Keys.REMAP_APP4_ACTION] = updated.remapApp4Action.name
            if (patch.assistantCustomPrompt != null) prefs[Keys.ASSISTANT_CUSTOM_PROMPT] = updated.assistantCustomPrompt
            if (patch.trimAmazonAppsOnBoot != null) prefs[Keys.TRIM_AMAZON_APPS_ON_BOOT] = updated.trimAmazonAppsOnBoot
            if (patch.tailscaleRemoteAdb != null) prefs[Keys.TAILSCALE_REMOTE_ADB] = updated.tailscaleRemoteAdb
            if (patch.tailscaleExitNode != null) prefs[Keys.TAILSCALE_EXIT_NODE] = updated.tailscaleExitNode
            if (patch.crunchTimeAlertsEnabled != null) prefs[Keys.CRUNCH_TIME_ALERTS_ENABLED] = updated.crunchTimeAlertsEnabled
            if (patch.commercialDetectionEnabled != null) prefs[Keys.COMMERCIAL_DETECTION_ENABLED] = updated.commercialDetectionEnabled
            if (patch.autoSkipCommercials != null) prefs[Keys.AUTO_SKIP_COMMERCIALS] = updated.autoSkipCommercials
            if (patch.autoMuteCommercials != null) prefs[Keys.AUTO_MUTE_COMMERCIALS] = updated.autoMuteCommercials
            if (patch.otaGithubRepo != null) prefs[Keys.OTA_GITHUB_REPO] = updated.otaGithubRepo
            if (patch.otaGithubToken != null) prefs[Keys.OTA_GITHUB_TOKEN] = updated.otaGithubToken
            if (patch.liveTimeshiftEnabled != null) prefs[Keys.LIVE_TIMESHIFT_ENABLED] = updated.liveTimeshiftEnabled
            if (patch.assistantFeedbackLogging != null) prefs[Keys.ASSISTANT_FEEDBACK_LOGGING] = updated.assistantFeedbackLogging
            if (patch.assistantSmartRouting != null) prefs[Keys.ASSISTANT_SMART_ROUTING] = updated.assistantSmartRouting
            if (patch.smartAudioProfile != null) prefs[Keys.SMART_AUDIO_PROFILE] = updated.smartAudioProfile.name
            if (patch.webSettingsPin != null) prefs[Keys.WEB_SETTINGS_PIN] = updated.webSettingsPin
            if (patch.captionTextColor != null) prefs[Keys.CAPTION_TEXT_COLOR] = updated.captionTextColor.name
            if (patch.captionBackgroundStyle != null) prefs[Keys.CAPTION_BACKGROUND_STYLE] = updated.captionBackgroundStyle.name
            if (patch.captionPosition != null) prefs[Keys.CAPTION_POSITION] = updated.captionPosition.name
            if (patch.captionTextSize != null) prefs[Keys.CAPTION_TEXT_SIZE] = updated.captionTextSize.name
        }
        return result
    }

    suspend fun clearFavoriteChannels() {
        applyPatch(SettingsPatch(favoriteChannelIds = emptySet()))
    }

    suspend fun updateBufferProfile(profile: BufferProfile) {
        applyPatch(SettingsPatch(bufferProfile = profile))
    }

    suspend fun updateAiCaptionModel(model: AiCaptionModel) {
        applyPatch(SettingsPatch(aiCaptionModel = model))
    }

    suspend fun updatePreloadAiCaptionEngine(enabled: Boolean) {
        applyPatch(SettingsPatch(preloadAiCaptionEngine = enabled))
    }

    suspend fun updateAiCcAlwaysListen(enabled: Boolean) {
        applyPatch(SettingsPatch(aiCcAlwaysListen = enabled))
    }

    suspend fun updateSidebarName(name: String) {
        applyPatch(SettingsPatch(sidebarName = name))
    }

    suspend fun updateSidebarIcon(icon: SidebarBrandIcon) {
        applyPatch(SettingsPatch(sidebarIcon = icon))
    }

    suspend fun updatePrivateDnsHost(host: String) {
        applyPatch(SettingsPatch(privateDnsHost = host))
    }

    suspend fun updateSwappinessProfile(profile: SwappinessProfile) {
        applyPatch(SettingsPatch(swappinessProfile = profile))
    }

    suspend fun updateButtonRemapEnabled(enabled: Boolean) {
        applyPatch(SettingsPatch(buttonRemapEnabled = enabled))
    }

    suspend fun updateAssistantCustomPrompt(prompt: String) {
        applyPatch(SettingsPatch(assistantCustomPrompt = prompt))
    }

    suspend fun updateAssistantLocalModelUrl(url: String) {
        applyPatch(SettingsPatch(assistantLocalModelUrl = url))
    }

    suspend fun updateTrimAmazonAppsOnBoot(enabled: Boolean) {
        applyPatch(SettingsPatch(trimAmazonAppsOnBoot = enabled))
    }

    suspend fun updateTailscaleRemoteAdb(enabled: Boolean) {
        applyPatch(SettingsPatch(tailscaleRemoteAdb = enabled))
    }

    suspend fun updateCrunchTimeAlertsEnabled(enabled: Boolean) {
        applyPatch(SettingsPatch(crunchTimeAlertsEnabled = enabled))
    }

    suspend fun updateCommercialDetectionEnabled(enabled: Boolean) {
        applyPatch(SettingsPatch(commercialDetectionEnabled = enabled))
    }

    suspend fun updateAutoSkipCommercials(enabled: Boolean) {
        applyPatch(SettingsPatch(autoSkipCommercials = enabled))
    }

    suspend fun updateAutoMuteCommercials(enabled: Boolean) {
        applyPatch(SettingsPatch(autoMuteCommercials = enabled))
    }

    suspend fun updateOtaConfig(repo: String, token: String) {
        applyPatch(SettingsPatch(otaGithubRepo = repo, otaGithubToken = token))
    }

    suspend fun updateLiveTimeshiftEnabled(enabled: Boolean) {
        applyPatch(SettingsPatch(liveTimeshiftEnabled = enabled))
    }

    suspend fun updateAssistantFeedbackLogging(enabled: Boolean) {
        applyPatch(SettingsPatch(assistantFeedbackLogging = enabled))
    }

    suspend fun updateAssistantSmartRouting(enabled: Boolean) {
        applyPatch(SettingsPatch(assistantSmartRouting = enabled))
    }

    suspend fun updateSmartAudioProfile(profile: SmartAudioProfile) {
        applyPatch(SettingsPatch(smartAudioProfile = profile))
    }

    suspend fun updateWebSettingsPin(pin: String) {
        applyPatch(SettingsPatch(webSettingsPin = pin))
    }

    suspend fun updateAssistantVisionModel(model: String) {
        applyPatch(SettingsPatch(assistantVisionModel = model))
    }

    suspend fun updateCaptionTextColor(color: CaptionTextColor) {
        applyPatch(SettingsPatch(captionTextColor = color))
    }

    suspend fun updateCaptionBackgroundStyle(style: CaptionBackgroundStyle) {
        applyPatch(SettingsPatch(captionBackgroundStyle = style))
    }

    suspend fun updateCaptionPosition(position: CaptionPosition) {
        applyPatch(SettingsPatch(captionPosition = position))
    }

    suspend fun updateCaptionTextSize(size: CaptionTextSize) {
        applyPatch(SettingsPatch(captionTextSize = size))
    }

    suspend fun updateTailscaleExitNode(exitNode: String) {
        applyPatch(SettingsPatch(tailscaleExitNode = exitNode))
    }

    suspend fun updateRemapAction(button: FireTvRemoteButton, action: RemapButtonAction) {
        val patch = when (button) {
            FireTvRemoteButton.ALEXA -> SettingsPatch(remapAlexaAction = action)
            FireTvRemoteButton.LIVE_TV -> SettingsPatch(remapLiveTvAction = action)
            FireTvRemoteButton.APP_1 -> SettingsPatch(remapApp1Action = action)
            FireTvRemoteButton.APP_2 -> SettingsPatch(remapApp2Action = action)
            FireTvRemoteButton.APP_3 -> SettingsPatch(remapApp3Action = action)
            FireTvRemoteButton.APP_4 -> SettingsPatch(remapApp4Action = action)
        }
        applyPatch(patch)
    }

    suspend fun updateAssistantSettings(
        baseUrl: String,
        apiKey: String,
        chatModel: String,
        sttModel: String,
        ttsModel: String,
        ttsVoice: String
    ) {
        applyPatch(
            SettingsPatch(
                assistantBaseUrl = baseUrl,
                assistantApiKey = apiKey,
                assistantChatModel = chatModel,
                assistantSttModel = sttModel,
                assistantTtsModel = ttsModel,
                assistantTtsVoice = ttsVoice
            )
        )
    }

    suspend fun updateAutoStartTailscale(enabled: Boolean) {
        applyPatch(SettingsPatch(autoStartTailscale = enabled))
    }

    suspend fun updateBootToLastChannel(enabled: Boolean) {
        applyPatch(SettingsPatch(bootToLastChannel = enabled))
    }

    suspend fun updateTravelWifiPriority(ssids: List<String>) {
        applyPatch(SettingsPatch(travelWifiPriority = ssids))
    }

    suspend fun updateLastWatchedChannelId(streamId: String) {
        val clean = streamId.trim()
        if (_lastWatchedChannelId.value != clean) {
            _lastWatchedChannelId.value = clean
            lastChannelPrefs.edit().putString("stream_id", clean).apply()
        }
    }

    suspend fun updateCredentials(serverUrl: String, username: String, password: String) {
        val normalized = XtreamUrlBuilder.normalizeServerUrl(serverUrl)
        context.dataStore.edit { prefs ->
            prefs[Keys.SERVER_URL] = normalized
            prefs[Keys.USERNAME] = username.trim()
            prefs[Keys.PASSWORD] = password.trim()
            if (normalized.isNotBlank() && username.isNotBlank() && password.isNotBlank()) {
                prefs[Keys.DEMO_MODE] = false
            }
        }
    }

    suspend fun updateStreamFormat(format: StreamFormat) {
        context.dataStore.edit { it[Keys.STREAM_FORMAT] = format.name }
    }

    suspend fun updateCatchUpFormat(format: StreamFormat) {
        context.dataStore.edit { it[Keys.CATCHUP_FORMAT] = format.name }
    }

    suspend fun updateTintColor(color: AppTintColor) {
        context.dataStore.edit { it[Keys.TINT_COLOR] = color.name }
    }

    suspend fun updatePreviewDwellMs(dwellMs: Long) {
        context.dataStore.edit { it[Keys.PREVIEW_DWELL_MS] = dwellMs }
    }

    suspend fun updateMutePreview(muted: Boolean) {
        context.dataStore.edit { it[Keys.MUTE_PREVIEW] = muted }
    }

    suspend fun updateDemoMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DEMO_MODE] = enabled }
    }

    suspend fun toggleFavoriteChannel(streamId: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.FAVORITE_CHANNELS]?.toMutableSet() ?: mutableSetOf()
            if (!current.add(streamId)) {
                current.remove(streamId)
            }
            prefs[Keys.FAVORITE_CHANNELS] = current
        }
    }

    suspend fun updateRowOrder(order: List<String>) {
        context.dataStore.edit { it[Keys.ROW_ORDER] = order.joinToString(ROW_ORDER_DELIMITER) }
    }

    suspend fun setRowHidden(rowId: String, hidden: Boolean) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.HIDDEN_ROWS]?.toMutableSet() ?: mutableSetOf()
            if (hidden) current.add(rowId) else current.remove(rowId)
            prefs[Keys.HIDDEN_ROWS] = current
        }
    }

    suspend fun resetRowCustomization() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.ROW_ORDER)
            prefs.remove(Keys.HIDDEN_ROWS)
        }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T {
        if (raw.isNullOrBlank()) return default
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(default)
    }

    companion object {
        private const val ROW_ORDER_DELIMITER = "|"
    }
}
