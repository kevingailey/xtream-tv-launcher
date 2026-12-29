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
import com.xtreamtv.launcher.data.model.AiCaptionModel
import com.xtreamtv.launcher.data.model.AppTintColor
import com.xtreamtv.launcher.data.model.BufferProfile
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.model.SidebarBrandIcon
import com.xtreamtv.launcher.data.model.StreamFormat
import com.xtreamtv.launcher.data.xtream.XtreamUrlBuilder
import kotlinx.coroutines.flow.Flow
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
    }

    val settingsFlow: Flow<LauncherSettings> = context.dataStore.data.map(::mapPrefsToSettings)

    val lastWatchedChannelIdFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.LAST_WATCHED_CHANNEL_ID].orEmpty()
    }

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
            assistantTtsVoice = prefs[Keys.ASSISTANT_TTS_VOICE] ?: "alloy"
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

    suspend fun updateSidebarName(name: String) {
        applyPatch(SettingsPatch(sidebarName = name))
    }

    suspend fun updateSidebarIcon(icon: SidebarBrandIcon) {
        applyPatch(SettingsPatch(sidebarIcon = icon))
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
        context.dataStore.edit { it[Keys.LAST_WATCHED_CHANNEL_ID] = streamId.trim() }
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
