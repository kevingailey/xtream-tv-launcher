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
import com.xtreamtv.launcher.data.model.AppTintColor
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.model.StreamFormat
import com.xtreamtv.launcher.data.xtream.XtreamUrlBuilder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "xtream_launcher_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val SERVER_URL = stringPreferencesKey("server_url")
        val USERNAME = stringPreferencesKey("username")
        val PASSWORD = stringPreferencesKey("password")
        val STREAM_FORMAT = stringPreferencesKey("stream_format")
        val CATCHUP_FORMAT = stringPreferencesKey("catchup_format")
        val TINT_COLOR = stringPreferencesKey("tint_color")
        val PREVIEW_DWELL_MS = longPreferencesKey("preview_dwell_ms")
        val MUTE_PREVIEW = booleanPreferencesKey("mute_preview")
        val DEMO_MODE = booleanPreferencesKey("demo_mode")
        val ROW_ORDER = stringPreferencesKey("row_order")
        val HIDDEN_ROWS = stringSetPreferencesKey("hidden_rows")
        val FAVORITE_CHANNELS = stringSetPreferencesKey("favorite_channels")
    }

    val settingsFlow: Flow<LauncherSettings> = context.dataStore.data.map { prefs ->
        val rowOrderRaw = prefs[Keys.ROW_ORDER].orEmpty()
        val rowOrder = if (rowOrderRaw.isBlank()) emptyList() else rowOrderRaw.split(ROW_ORDER_DELIMITER).filter { it.isNotBlank() }

        LauncherSettings(
            serverUrl = prefs[Keys.SERVER_URL].orEmpty(),
            username = prefs[Keys.USERNAME].orEmpty(),
            password = prefs[Keys.PASSWORD].orEmpty(),
            streamFormat = enumOrDefault(prefs[Keys.STREAM_FORMAT], StreamFormat.HLS),
            catchUpFormat = enumOrDefault(prefs[Keys.CATCHUP_FORMAT], StreamFormat.MPEG_TS),
            tintColor = enumOrDefault(prefs[Keys.TINT_COLOR], AppTintColor.MAGENTA),
            previewDwellMs = prefs[Keys.PREVIEW_DWELL_MS] ?: 700L,
            mutePreview = prefs[Keys.MUTE_PREVIEW] ?: true,
            demoMode = prefs[Keys.DEMO_MODE] ?: false,
            rowOrder = rowOrder,
            hiddenRowIds = prefs[Keys.HIDDEN_ROWS] ?: emptySet(),
            favoriteChannelIds = prefs[Keys.FAVORITE_CHANNELS] ?: emptySet()
        )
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
