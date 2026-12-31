package com.xtreamtv.launcher.data.settings

import com.xtreamtv.launcher.data.model.AiCaptionModel
import com.xtreamtv.launcher.data.model.AppTintColor
import com.xtreamtv.launcher.data.model.BufferProfile
import com.xtreamtv.launcher.data.model.CaptionBackgroundStyle
import com.xtreamtv.launcher.data.model.CaptionPosition
import com.xtreamtv.launcher.data.model.CaptionTextColor
import com.xtreamtv.launcher.data.model.CaptionTextSize
import com.xtreamtv.launcher.data.model.EmbeddedTailscaleState
import com.xtreamtv.launcher.data.model.EmbeddedTailscaleStatus
import com.xtreamtv.launcher.data.model.HomeRowConfig
import com.xtreamtv.launcher.data.model.HomeRowKind
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.model.SidebarBrandIcon
import com.xtreamtv.launcher.data.model.SmartAudioProfile
import com.xtreamtv.launcher.data.model.StreamFormat
import com.xtreamtv.launcher.data.root.RemapButtonAction
import com.xtreamtv.launcher.data.root.SwappinessProfile
import com.xtreamtv.launcher.data.web.LocalWebSettingsServer
import com.xtreamtv.launcher.data.web.WebSettingsSnapshot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Modifier
import java.net.HttpURLConnection
import java.net.URL

class SettingsParityTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `every LauncherSettings and SettingsPatch field is in SettingKey`() {
        val modelFields = LauncherSettings::class.java.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) && !it.isSynthetic }
            .map { it.name }
            .toSet()

        val patchFields = SettingsPatch::class.java.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) && !it.isSynthetic }
            .map { it.name }
            .toSet()

        val schemaKeys = SettingKey.entries.map { it.jsonKey }.toSet()
        val descriptorKeys = SettingsSchema.descriptors().map { it.key }.toSet()

        assertEquals("LauncherSettings fields drifted from SettingKey", modelFields, schemaKeys)
        assertEquals("SettingsPatch fields drifted from SettingKey", patchFields, schemaKeys)
        assertEquals("SettingsSchema.descriptors() drifted from SettingKey", schemaKeys, descriptorKeys)
    }

    @Test
    fun `schema descriptor options match enum entries and dwell options`() {
        val descriptors = SettingsSchema.descriptors().associateBy { it.key }

        val tintDesc = descriptors.getValue(SettingKey.TINT_COLOR.jsonKey)
        assertEquals(
            AppTintColor.entries.map { it.name },
            tintDesc.options.map { it.value }
        )
        assertEquals(
            AppTintColor.entries.map { SettingsSchema.formatHexColor(it.accentArgb) },
            tintDesc.options.map { it.colorHex }
        )

        val sidebarIconDesc = descriptors.getValue(SettingKey.SIDEBAR_ICON.jsonKey)
        assertEquals(
            SidebarBrandIcon.entries.map { it.name },
            sidebarIconDesc.options.map { it.value }
        )

        val streamDesc = descriptors.getValue(SettingKey.STREAM_FORMAT.jsonKey)
        assertEquals(StreamFormat.entries.map { it.name }, streamDesc.options.map { it.value })

        val catchUpDesc = descriptors.getValue(SettingKey.CATCH_UP_FORMAT.jsonKey)
        assertEquals(StreamFormat.entries.map { it.name }, catchUpDesc.options.map { it.value })

        val bufferDesc = descriptors.getValue(SettingKey.BUFFER_PROFILE.jsonKey)
        assertEquals(BufferProfile.entries.map { it.name }, bufferDesc.options.map { it.value })

        val aiModelDesc = descriptors.getValue(SettingKey.AI_CAPTION_MODEL.jsonKey)
        assertEquals(AiCaptionModel.entries.map { it.name }, aiModelDesc.options.map { it.value })

        val dwellDesc = descriptors.getValue(SettingKey.PREVIEW_DWELL_MS.jsonKey)
        assertEquals(
            SettingsSchema.PREVIEW_DWELL_OPTIONS.map { it.first.toString() },
            dwellDesc.options.map { it.value }
        )

        val swapDesc = descriptors.getValue(SettingKey.SWAPPINESS_PROFILE.jsonKey)
        assertEquals(SwappinessProfile.entries.map { it.name }, swapDesc.options.map { it.value })

        val smartAudioDesc = descriptors.getValue(SettingKey.SMART_AUDIO_PROFILE.jsonKey)
        assertEquals(SmartAudioProfile.entries.map { it.name }, smartAudioDesc.options.map { it.value })

        listOf(
            SettingKey.REMAP_ALEXA_ACTION,
            SettingKey.REMAP_LIVE_TV_ACTION,
            SettingKey.REMAP_APP1_ACTION,
            SettingKey.REMAP_APP2_ACTION,
            SettingKey.REMAP_APP3_ACTION,
            SettingKey.REMAP_APP4_ACTION
        ).forEach { key ->
            val remapDesc = descriptors.getValue(key.jsonKey)
            assertEquals(RemapButtonAction.entries.map { it.name }, remapDesc.options.map { it.value })
        }
    }

    @Test
    fun `every SettingKey is declared in SettingsUiManifest and wired in TV UI sources`() {
        assertEquals(
            "SettingsUiManifest drifted from SettingKey",
            SettingKey.entries.toSet(),
            SettingsUiManifest.TV_UI_SETTING_KEYS
        )

        val settingsOverlay = readMainSource("ui/screens/SettingsOverlay.kt")
        val customizeRows = readMainSource("ui/screens/CustomizeRowsOverlay.kt")
        val heroPreview = readMainSource("ui/components/HeroLivePreview.kt")

        val checks = mapOf(
            SettingKey.SERVER_URL to (settingsOverlay.contains("state.settings.serverUrl") && settingsOverlay.contains("onSaveCredentials")),
            SettingKey.USERNAME to (settingsOverlay.contains("state.settings.username") && settingsOverlay.contains("onSaveCredentials")),
            SettingKey.PASSWORD to (settingsOverlay.contains("state.settings.password") && settingsOverlay.contains("onSaveCredentials")),
            SettingKey.STREAM_FORMAT to (settingsOverlay.contains("state.settings.streamFormat") && settingsOverlay.contains("onSelectStreamFormat") && settingsOverlay.contains("StreamFormat.entries")),
            SettingKey.CATCH_UP_FORMAT to (settingsOverlay.contains("state.settings.catchUpFormat") && settingsOverlay.contains("onSelectCatchUpFormat")),
            SettingKey.BUFFER_PROFILE to (settingsOverlay.contains("state.settings.bufferProfile") && settingsOverlay.contains("BufferProfile.entries") && settingsOverlay.contains("onSelectBufferProfile")),
            SettingKey.AI_CAPTION_MODEL to (settingsOverlay.contains("state.settings.aiCaptionModel") && settingsOverlay.contains("AiCaptionModel.entries") && settingsOverlay.contains("onSelectAiCaptionModel")),
            SettingKey.PRELOAD_AI_CAPTION_ENGINE to (settingsOverlay.contains("state.settings.preloadAiCaptionEngine") && settingsOverlay.contains("onTogglePreloadAiCaptionEngine")),
            SettingKey.AI_CC_ALWAYS_LISTEN to (settingsOverlay.contains("state.settings.aiCcAlwaysListen") && settingsOverlay.contains("onToggleAiCcAlwaysListen")),
            SettingKey.TINT_COLOR to (settingsOverlay.contains("state.settings.tintColor") && settingsOverlay.contains("AppTintColor.entries") && settingsOverlay.contains("onSelectTintColor")),
            SettingKey.SIDEBAR_NAME to (settingsOverlay.contains("state.settings.sidebarName") && settingsOverlay.contains("onSaveSidebarName")),
            SettingKey.SIDEBAR_ICON to (settingsOverlay.contains("state.settings.sidebarIcon") && settingsOverlay.contains("SidebarBrandIcon.entries") && settingsOverlay.contains("onSelectSidebarIcon")),
            SettingKey.PREVIEW_DWELL_MS to (settingsOverlay.contains("state.settings.previewDwellMs") && settingsOverlay.contains("SettingsSchema.PREVIEW_DWELL_OPTIONS") && settingsOverlay.contains("onSelectPreviewDwellMs")),
            SettingKey.MUTE_PREVIEW to (settingsOverlay.contains("state.settings.mutePreview") && settingsOverlay.contains("onToggleMutePreview")),
            SettingKey.DEMO_MODE to (settingsOverlay.contains("state.settings.demoMode") && settingsOverlay.contains("onToggleDemoMode")),
            SettingKey.AUTO_START_TAILSCALE to (settingsOverlay.contains("state.settings.autoStartTailscale") && settingsOverlay.contains("onToggleAutoStartTailscale")),
            SettingKey.BOOT_TO_LAST_CHANNEL to (settingsOverlay.contains("state.settings.bootToLastChannel") && settingsOverlay.contains("onToggleBootToLastChannel")),
            SettingKey.TRAVEL_WIFI_PRIORITY to (settingsOverlay.contains("state.settings.travelWifiPriority") && settingsOverlay.contains("onAddTravelWifiSsid") && settingsOverlay.contains("onClearTravelWifiPriority")),
            SettingKey.ROW_ORDER to (customizeRows.contains("onMoveUp") && customizeRows.contains("onMoveDown")),
            SettingKey.HIDDEN_ROW_IDS to customizeRows.contains("onToggleVisibility"),
            SettingKey.FAVORITE_CHANNEL_IDS to (settingsOverlay.contains("favoriteChannelIds") && settingsOverlay.contains("onClearFavorites") && heroPreview.contains("onToggleFavorite")),
            SettingKey.ASSISTANT_BASE_URL to (settingsOverlay.contains("state.settings.assistantBaseUrl") && settingsOverlay.contains("onSaveAssistantSettings")),
            SettingKey.ASSISTANT_API_KEY to (settingsOverlay.contains("state.settings.assistantApiKey") && settingsOverlay.contains("onSaveAssistantSettings")),
            SettingKey.ASSISTANT_CHAT_MODEL to (settingsOverlay.contains("state.settings.assistantChatModel") && settingsOverlay.contains("onSaveAssistantSettings")),
            SettingKey.ASSISTANT_STT_MODEL to (settingsOverlay.contains("state.settings.assistantSttModel") && settingsOverlay.contains("onSaveAssistantSettings")),
            SettingKey.ASSISTANT_TTS_MODEL to (settingsOverlay.contains("state.settings.assistantTtsModel") && settingsOverlay.contains("onSaveAssistantSettings")),
            SettingKey.ASSISTANT_TTS_VOICE to (settingsOverlay.contains("state.settings.assistantTtsVoice") && settingsOverlay.contains("onSaveAssistantSettings")),
            SettingKey.ASSISTANT_LOCAL_MODEL_URL to (settingsOverlay.contains("state.settings.assistantLocalModelUrl") && settingsOverlay.contains("onSaveAssistantLocalModelUrl")),
            SettingKey.ASSISTANT_VISION_MODEL to (settingsOverlay.contains("state.settings.assistantVisionModel") && settingsOverlay.contains("onSaveAssistantVisionModel")),
            SettingKey.PRIVATE_DNS_HOST to (settingsOverlay.contains("state.settings.privateDnsHost") && settingsOverlay.contains("onApplyPrivateDns")),
            SettingKey.SWAPPINESS_PROFILE to (settingsOverlay.contains("state.settings.swappinessProfile") && settingsOverlay.contains("SwappinessProfile.entries") && settingsOverlay.contains("onSelectSwappinessProfile")),
            SettingKey.BUTTON_REMAP_ENABLED to (settingsOverlay.contains("state.settings.buttonRemapEnabled") && settingsOverlay.contains("onToggleButtonRemapEnabled")),
            SettingKey.REMAP_ALEXA_ACTION to (settingsOverlay.contains("state.settings.remapAlexaAction") && settingsOverlay.contains("RemapButtonAction.entries") && settingsOverlay.contains("onSelectRemapAction")),
            SettingKey.REMAP_LIVE_TV_ACTION to (settingsOverlay.contains("state.settings.remapLiveTvAction") && settingsOverlay.contains("onSelectRemapAction")),
            SettingKey.REMAP_APP1_ACTION to (settingsOverlay.contains("state.settings.remapApp1Action") && settingsOverlay.contains("onSelectRemapAction")),
            SettingKey.REMAP_APP2_ACTION to (settingsOverlay.contains("state.settings.remapApp2Action") && settingsOverlay.contains("onSelectRemapAction")),
            SettingKey.REMAP_APP3_ACTION to (settingsOverlay.contains("state.settings.remapApp3Action") && settingsOverlay.contains("onSelectRemapAction")),
            SettingKey.REMAP_APP4_ACTION to (settingsOverlay.contains("state.settings.remapApp4Action") && settingsOverlay.contains("onSelectRemapAction")),
            SettingKey.ASSISTANT_CUSTOM_PROMPT to (settingsOverlay.contains("state.settings.assistantCustomPrompt") && settingsOverlay.contains("onSaveAssistantCustomPrompt")),
            SettingKey.TRIM_AMAZON_APPS_ON_BOOT to (settingsOverlay.contains("state.settings.trimAmazonAppsOnBoot") && settingsOverlay.contains("onToggleTrimAmazonAppsOnBoot")),
            SettingKey.TAILSCALE_REMOTE_ADB to (settingsOverlay.contains("state.settings.tailscaleRemoteAdb") && settingsOverlay.contains("onToggleTailscaleRemoteAdb")),
            SettingKey.TAILSCALE_EXIT_NODE to (settingsOverlay.contains("state.settings.tailscaleExitNode") && settingsOverlay.contains("onSaveTailscaleExitNode")),
            SettingKey.CRUNCH_TIME_ALERTS_ENABLED to (settingsOverlay.contains("state.settings.crunchTimeAlertsEnabled") && settingsOverlay.contains("onToggleCrunchTimeAlertsEnabled")),
            SettingKey.COMMERCIAL_DETECTION_ENABLED to (settingsOverlay.contains("state.settings.commercialDetectionEnabled") && settingsOverlay.contains("onToggleCommercialDetectionEnabled")),
            SettingKey.AUTO_SKIP_COMMERCIALS to (settingsOverlay.contains("state.settings.autoSkipCommercials") && settingsOverlay.contains("onToggleAutoSkipCommercials")),
            SettingKey.AUTO_MUTE_COMMERCIALS to (settingsOverlay.contains("state.settings.autoMuteCommercials") && settingsOverlay.contains("onToggleAutoMuteCommercials")),
            SettingKey.OTA_GITHUB_REPO to (settingsOverlay.contains("state.settings.otaGithubRepo") && settingsOverlay.contains("onSaveOtaConfig")),
            SettingKey.OTA_GITHUB_TOKEN to (settingsOverlay.contains("state.settings.otaGithubToken") && settingsOverlay.contains("onSaveOtaConfig")),
            SettingKey.LIVE_TIMESHIFT_ENABLED to (settingsOverlay.contains("state.settings.liveTimeshiftEnabled") && settingsOverlay.contains("onToggleLiveTimeshiftEnabled")),
            SettingKey.ASSISTANT_FEEDBACK_LOGGING to (settingsOverlay.contains("state.settings.assistantFeedbackLogging") && settingsOverlay.contains("onToggleAssistantFeedbackLogging")),
            SettingKey.ASSISTANT_SMART_ROUTING to (settingsOverlay.contains("state.settings.assistantSmartRouting") && settingsOverlay.contains("onToggleAssistantSmartRouting")),
            SettingKey.SMART_AUDIO_PROFILE to (settingsOverlay.contains("state.settings.smartAudioProfile") && settingsOverlay.contains("SmartAudioProfile.entries") && settingsOverlay.contains("onSelectSmartAudioProfile")),
            SettingKey.WEB_SETTINGS_PIN to (settingsOverlay.contains("state.settings.webSettingsPin") && settingsOverlay.contains("onSaveWebSettingsPin")),
            SettingKey.CAPTION_TEXT_COLOR to (settingsOverlay.contains("state.settings.captionTextColor") && settingsOverlay.contains("CaptionTextColor.entries") && settingsOverlay.contains("onSelectCaptionTextColor")),
            SettingKey.CAPTION_BACKGROUND_STYLE to (settingsOverlay.contains("state.settings.captionBackgroundStyle") && settingsOverlay.contains("CaptionBackgroundStyle.entries") && settingsOverlay.contains("onSelectCaptionBackgroundStyle")),
            SettingKey.CAPTION_POSITION to (settingsOverlay.contains("state.settings.captionPosition") && settingsOverlay.contains("CaptionPosition.entries") && settingsOverlay.contains("onSelectCaptionPosition")),
            SettingKey.CAPTION_TEXT_SIZE to (settingsOverlay.contains("state.settings.captionTextSize") && settingsOverlay.contains("CaptionTextSize.entries") && settingsOverlay.contains("onSelectCaptionTextSize"))
        )

        checks.forEach { (key, present) ->
            assertTrue("TV UI missing wiring for SettingKey.$key", present)
        }
    }

    @Test
    fun `web server schema HTML and API support round-trip updates for all 12 settings`() = runTest {
        val store = InMemorySettingsStore()
        val server = LocalWebSettingsServer(
            settingsStore = store,
            preferredPorts = 0..0,
            snapshotProvider = {
                WebSettingsSnapshot(
                    rows = listOf(
                        HomeRowConfig("favorites", "Favorites", HomeRowKind.FAVORITES, itemCount = 2),
                        HomeRowConfig("live_sports", "Sports", HomeRowKind.LIVE_CATEGORY, categoryId = "10", itemCount = 12)
                    ),
                    tailscale = EmbeddedTailscaleState(
                        status = EmbeddedTailscaleStatus.RUNNING,
                        selfIp = "100.64.0.99",
                        tailnetName = "example.ts.net"
                    ),
                    connectionLabel = "Connected",
                    activeBaseUrl = "http://xtream.local:8080",
                    favoriteChannelNames = mapOf("101" to "News HD", "202" to "Sports 1")
                )
            }
        )

        val port = server.start()
        try {
            val base = "http://127.0.0.1:$port"

            // 1. HEAD / and /api/schema include every key
            val headConn = (URL("$base/").openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = 5_000
                readTimeout = 5_000
            }
            assertEquals(200, headConn.responseCode)

            val schemaResp = httpGet("$base/api/schema")
            assertEquals(200, schemaResp.code)
            val schemaKeys = json.parseToJsonElement(schemaResp.body).jsonArray
                .map { it.jsonObject.getValue("key").jsonPrimitive.content }
                .toSet()
            assertEquals(SettingKey.entries.map { it.jsonKey }.toSet(), schemaKeys)

            // 2. / serves offline HTML with a control marker for every key
            val htmlResp = httpGet("$base/")
            assertEquals(200, htmlResp.code)
            assertTrue(htmlResp.contentType.contains("text/html"))
            SettingKey.entries.forEach { key ->
                assertTrue(
                    "HTML missing data-setting-key=\"${key.jsonKey}\"",
                    htmlResp.body.contains("data-setting-key=\"${key.jsonKey}\"")
                )
            }

            // 3. Initial GET /api/settings includes every key
            val initialResp = httpGet("$base/api/settings")
            assertEquals(200, initialResp.code)
            val initialSettingsJson = json.parseToJsonElement(initialResp.body).jsonObject.getValue("settings").jsonObject
            assertEquals(SettingKey.entries.map { it.jsonKey }.toSet(), initialSettingsJson.keys)

            // 4. POST /api/settings updates all 12 fields to non-default values
            val payload = buildJsonObject {
                put(SettingKey.SERVER_URL.jsonKey, "http://my-iptv.example:8080/")
                put(SettingKey.USERNAME.jsonKey, "  alice  ")
                put(SettingKey.PASSWORD.jsonKey, "  s3cr3t  ")
                put(SettingKey.STREAM_FORMAT.jsonKey, StreamFormat.MPEG_TS.name)
                put(SettingKey.CATCH_UP_FORMAT.jsonKey, StreamFormat.HLS.name)
                put(SettingKey.BUFFER_PROFILE.jsonKey, BufferProfile.TRAVEL_HIGH.name)
                put(SettingKey.AI_CAPTION_MODEL.jsonKey, AiCaptionModel.ZIPFORMER_20M.name)
                put(SettingKey.PRELOAD_AI_CAPTION_ENGINE.jsonKey, true)
                put(SettingKey.AI_CC_ALWAYS_LISTEN.jsonKey, false)
                put(SettingKey.TINT_COLOR.jsonKey, AppTintColor.ELECTRIC_BLUE.name)
                put(SettingKey.SIDEBAR_NAME.jsonKey, "  KG TV  ")
                put(SettingKey.SIDEBAR_ICON.jsonKey, SidebarBrandIcon.ROCKET.name)
                put(SettingKey.PREVIEW_DWELL_MS.jsonKey, 1200L)
                put(SettingKey.MUTE_PREVIEW.jsonKey, false)
                put(SettingKey.DEMO_MODE.jsonKey, true)
                put(SettingKey.AUTO_START_TAILSCALE.jsonKey, false)
                put(SettingKey.BOOT_TO_LAST_CHANNEL.jsonKey, true)
                put(SettingKey.TRAVEL_WIFI_PRIORITY.jsonKey, buildJsonArray {
                    add(JsonPrimitive("GL-MT3000-Travel"))
                    add(JsonPrimitive("iPhone Hotspot"))
                })
                put(SettingKey.ROW_ORDER.jsonKey, buildJsonArray {
                    add(JsonPrimitive("live_sports"))
                    add(JsonPrimitive("favorites"))
                })
                put(SettingKey.HIDDEN_ROW_IDS.jsonKey, buildJsonArray {
                    add(JsonPrimitive("live_sports"))
                })
                put(SettingKey.FAVORITE_CHANNEL_IDS.jsonKey, buildJsonArray {
                    add(JsonPrimitive("101"))
                    add(JsonPrimitive("202"))
                })
                put(SettingKey.ASSISTANT_BASE_URL.jsonKey, "http://100.64.0.10:8000/v1/")
                put(SettingKey.ASSISTANT_API_KEY.jsonKey, "  sk-test-123  ")
                put(SettingKey.ASSISTANT_CHAT_MODEL.jsonKey, "llama-3.3-70b")
                put(SettingKey.ASSISTANT_STT_MODEL.jsonKey, "whisper-large-v3")
                put(SettingKey.ASSISTANT_TTS_MODEL.jsonKey, "kokoro-tts")
                put(SettingKey.ASSISTANT_TTS_VOICE.jsonKey, "nova")
                put(SettingKey.ASSISTANT_LOCAL_MODEL_URL.jsonKey, "http://100.64.0.10:9000/lfm2-350m-xtream.gguf")
                put(SettingKey.ASSISTANT_VISION_MODEL.jsonKey, "gemini-2.5-flash")
                put(SettingKey.PRIVATE_DNS_HOST.jsonKey, "dns.adguard-dns.com")
                put(SettingKey.SWAPPINESS_PROFILE.jsonKey, SwappinessProfile.AI_OPTIMIZED.name)
                put(SettingKey.BUTTON_REMAP_ENABLED.jsonKey, true)
                put(SettingKey.REMAP_ALEXA_ACTION.jsonKey, RemapButtonAction.LIVE_GUIDE.name)
                put(SettingKey.REMAP_LIVE_TV_ACTION.jsonKey, RemapButtonAction.TOGGLE_AI_CC.name)
                put(SettingKey.REMAP_APP1_ACTION.jsonKey, RemapButtonAction.HOME.name)
                put(SettingKey.REMAP_APP2_ACTION.jsonKey, RemapButtonAction.WIFI.name)
                put(SettingKey.REMAP_APP3_ACTION.jsonKey, RemapButtonAction.SETTINGS.name)
                put(SettingKey.REMAP_APP4_ACTION.jsonKey, RemapButtonAction.TV_POWER_SLEEP.name)
                put(SettingKey.ASSISTANT_CUSTOM_PROMPT.jsonKey, "Prefer MLB or ESPN for live sports.")
                put(SettingKey.TRIM_AMAZON_APPS_ON_BOOT.jsonKey, true)
                put(SettingKey.TAILSCALE_REMOTE_ADB.jsonKey, true)
                put(SettingKey.TAILSCALE_EXIT_NODE.jsonKey, "home-exit.ts.net")
                put(SettingKey.CRUNCH_TIME_ALERTS_ENABLED.jsonKey, false)
                put(SettingKey.COMMERCIAL_DETECTION_ENABLED.jsonKey, false)
                put(SettingKey.AUTO_SKIP_COMMERCIALS.jsonKey, true)
                put(SettingKey.AUTO_MUTE_COMMERCIALS.jsonKey, true)
                put(SettingKey.OTA_GITHUB_REPO.jsonKey, "acme/my-tv-fork")
                put(SettingKey.OTA_GITHUB_TOKEN.jsonKey, "ghp_test123")
                put(SettingKey.LIVE_TIMESHIFT_ENABLED.jsonKey, true)
                put(SettingKey.ASSISTANT_FEEDBACK_LOGGING.jsonKey, false)
                put(SettingKey.ASSISTANT_SMART_ROUTING.jsonKey, true)
                put(SettingKey.SMART_AUDIO_PROFILE.jsonKey, SmartAudioProfile.NIGHT_MODE.name)
                put(SettingKey.WEB_SETTINGS_PIN.jsonKey, "4321")
                put(SettingKey.CAPTION_TEXT_COLOR.jsonKey, CaptionTextColor.YELLOW.name)
                put(SettingKey.CAPTION_BACKGROUND_STYLE.jsonKey, CaptionBackgroundStyle.NAVY_GLASS.name)
                put(SettingKey.CAPTION_POSITION.jsonKey, CaptionPosition.TOP.name)
                put(SettingKey.CAPTION_TEXT_SIZE.jsonKey, CaptionTextSize.LARGE.name)
            }

            val postResp = httpPostJson("$base/api/settings", payload.toString())
            assertEquals(200, postResp.code)

            val expected = LauncherSettings(
                serverUrl = "http://my-iptv.example:8080",
                username = "alice",
                password = "s3cr3t",
                streamFormat = StreamFormat.MPEG_TS,
                catchUpFormat = StreamFormat.HLS,
                bufferProfile = BufferProfile.TRAVEL_HIGH,
                aiCaptionModel = AiCaptionModel.ZIPFORMER_20M,
                preloadAiCaptionEngine = true,
                aiCcAlwaysListen = false,
                tintColor = AppTintColor.ELECTRIC_BLUE,
                sidebarName = "KG TV",
                sidebarIcon = SidebarBrandIcon.ROCKET,
                previewDwellMs = 1200L,
                mutePreview = false,
                demoMode = true,
                autoStartTailscale = false,
                bootToLastChannel = true,
                travelWifiPriority = listOf("GL-MT3000-Travel", "iPhone Hotspot"),
                rowOrder = listOf("live_sports", "favorites"),
                hiddenRowIds = setOf("live_sports"),
                favoriteChannelIds = setOf("101", "202"),
                assistantBaseUrl = "http://100.64.0.10:8000/v1",
                assistantApiKey = "sk-test-123",
                assistantChatModel = "llama-3.3-70b",
                assistantSttModel = "whisper-large-v3",
                assistantTtsModel = "kokoro-tts",
                assistantTtsVoice = "nova",
                assistantLocalModelUrl = "http://100.64.0.10:9000/lfm2-350m-xtream.gguf",
                assistantVisionModel = "gemini-2.5-flash",
                privateDnsHost = "dns.adguard-dns.com",
                swappinessProfile = SwappinessProfile.AI_OPTIMIZED,
                buttonRemapEnabled = true,
                remapAlexaAction = RemapButtonAction.LIVE_GUIDE,
                remapLiveTvAction = RemapButtonAction.TOGGLE_AI_CC,
                remapApp1Action = RemapButtonAction.HOME,
                remapApp2Action = RemapButtonAction.WIFI,
                remapApp3Action = RemapButtonAction.SETTINGS,
                remapApp4Action = RemapButtonAction.TV_POWER_SLEEP,
                assistantCustomPrompt = "Prefer MLB or ESPN for live sports.",
                trimAmazonAppsOnBoot = true,
                tailscaleRemoteAdb = true,
                tailscaleExitNode = "home-exit.ts.net",
                crunchTimeAlertsEnabled = false,
                commercialDetectionEnabled = false,
                autoSkipCommercials = true,
                autoMuteCommercials = true,
                otaGithubRepo = "acme/my-tv-fork",
                otaGithubToken = "ghp_test123",
                liveTimeshiftEnabled = true,
                assistantFeedbackLogging = false,
                assistantSmartRouting = true,
                smartAudioProfile = SmartAudioProfile.NIGHT_MODE,
                webSettingsPin = "4321",
                captionTextColor = CaptionTextColor.YELLOW,
                captionBackgroundStyle = CaptionBackgroundStyle.NAVY_GLASS,
                captionPosition = CaptionPosition.TOP,
                captionTextSize = CaptionTextSize.LARGE
            )
            assertEquals(expected, store.readCurrent())

            // Once webSettingsPin is set, unauthenticated GET is rejected
            val unauthResp = httpGet("$base/api/settings")
            assertEquals(401, unauthResp.code)

            // Follow-up GET with X-Xtream-Pin echoes all 50 updated values
            val pinHeaders = mapOf("X-Xtream-Pin" to "4321")
            val afterResp = httpGet("$base/api/settings", pinHeaders)
            assertEquals(200, afterResp.code)
            val afterSettings = json.parseToJsonElement(afterResp.body).jsonObject.getValue("settings").jsonObject
            assertEquals(expected.serverUrl, afterSettings.getValue("serverUrl").jsonPrimitive.content)
            assertEquals(expected.username, afterSettings.getValue("username").jsonPrimitive.content)
            assertEquals(expected.password, afterSettings.getValue("password").jsonPrimitive.content)
            assertEquals(expected.streamFormat.name, afterSettings.getValue("streamFormat").jsonPrimitive.content)
            assertEquals(expected.catchUpFormat.name, afterSettings.getValue("catchUpFormat").jsonPrimitive.content)
            assertEquals(expected.bufferProfile.name, afterSettings.getValue("bufferProfile").jsonPrimitive.content)
            assertEquals(expected.aiCaptionModel.name, afterSettings.getValue("aiCaptionModel").jsonPrimitive.content)
            assertEquals(expected.preloadAiCaptionEngine, afterSettings.getValue("preloadAiCaptionEngine").jsonPrimitive.boolean)
            assertEquals(expected.aiCcAlwaysListen, afterSettings.getValue("aiCcAlwaysListen").jsonPrimitive.boolean)
            assertEquals(expected.tintColor.name, afterSettings.getValue("tintColor").jsonPrimitive.content)
            assertEquals(expected.sidebarName, afterSettings.getValue("sidebarName").jsonPrimitive.content)
            assertEquals(expected.sidebarIcon.name, afterSettings.getValue("sidebarIcon").jsonPrimitive.content)
            assertEquals(expected.previewDwellMs, afterSettings.getValue("previewDwellMs").jsonPrimitive.long)
            assertEquals(expected.mutePreview, afterSettings.getValue("mutePreview").jsonPrimitive.boolean)
            assertEquals(expected.demoMode, afterSettings.getValue("demoMode").jsonPrimitive.boolean)
            assertEquals(expected.autoStartTailscale, afterSettings.getValue("autoStartTailscale").jsonPrimitive.boolean)
            assertEquals(expected.bootToLastChannel, afterSettings.getValue("bootToLastChannel").jsonPrimitive.boolean)
            assertEquals(expected.travelWifiPriority, afterSettings.getValue("travelWifiPriority").jsonArray.map { it.jsonPrimitive.content })
            assertEquals(expected.rowOrder, afterSettings.getValue("rowOrder").jsonArray.map { it.jsonPrimitive.content })
            assertEquals(expected.hiddenRowIds, afterSettings.getValue("hiddenRowIds").jsonArray.map { it.jsonPrimitive.content }.toSet())
            assertEquals(expected.favoriteChannelIds, afterSettings.getValue("favoriteChannelIds").jsonArray.map { it.jsonPrimitive.content }.toSet())
            assertEquals(expected.assistantBaseUrl, afterSettings.getValue("assistantBaseUrl").jsonPrimitive.content)
            assertEquals(expected.assistantApiKey, afterSettings.getValue("assistantApiKey").jsonPrimitive.content)
            assertEquals(expected.assistantChatModel, afterSettings.getValue("assistantChatModel").jsonPrimitive.content)
            assertEquals(expected.assistantSttModel, afterSettings.getValue("assistantSttModel").jsonPrimitive.content)
            assertEquals(expected.assistantTtsModel, afterSettings.getValue("assistantTtsModel").jsonPrimitive.content)
            assertEquals(expected.assistantTtsVoice, afterSettings.getValue("assistantTtsVoice").jsonPrimitive.content)
            assertEquals(expected.assistantLocalModelUrl, afterSettings.getValue("assistantLocalModelUrl").jsonPrimitive.content)
            assertEquals(expected.assistantVisionModel, afterSettings.getValue("assistantVisionModel").jsonPrimitive.content)
            assertEquals(expected.privateDnsHost, afterSettings.getValue("privateDnsHost").jsonPrimitive.content)
            assertEquals(expected.swappinessProfile.name, afterSettings.getValue("swappinessProfile").jsonPrimitive.content)
            assertEquals(expected.buttonRemapEnabled, afterSettings.getValue("buttonRemapEnabled").jsonPrimitive.boolean)
            assertEquals(expected.remapAlexaAction.name, afterSettings.getValue("remapAlexaAction").jsonPrimitive.content)
            assertEquals(expected.remapLiveTvAction.name, afterSettings.getValue("remapLiveTvAction").jsonPrimitive.content)
            assertEquals(expected.remapApp1Action.name, afterSettings.getValue("remapApp1Action").jsonPrimitive.content)
            assertEquals(expected.remapApp2Action.name, afterSettings.getValue("remapApp2Action").jsonPrimitive.content)
            assertEquals(expected.remapApp3Action.name, afterSettings.getValue("remapApp3Action").jsonPrimitive.content)
            assertEquals(expected.remapApp4Action.name, afterSettings.getValue("remapApp4Action").jsonPrimitive.content)
            assertEquals(expected.assistantCustomPrompt, afterSettings.getValue("assistantCustomPrompt").jsonPrimitive.content)
            assertEquals(expected.trimAmazonAppsOnBoot, afterSettings.getValue("trimAmazonAppsOnBoot").jsonPrimitive.boolean)
            assertEquals(expected.tailscaleRemoteAdb, afterSettings.getValue("tailscaleRemoteAdb").jsonPrimitive.boolean)
            assertEquals(expected.tailscaleExitNode, afterSettings.getValue("tailscaleExitNode").jsonPrimitive.content)
            assertEquals(expected.crunchTimeAlertsEnabled, afterSettings.getValue("crunchTimeAlertsEnabled").jsonPrimitive.boolean)
            assertEquals(expected.commercialDetectionEnabled, afterSettings.getValue("commercialDetectionEnabled").jsonPrimitive.boolean)
            assertEquals(expected.autoSkipCommercials, afterSettings.getValue("autoSkipCommercials").jsonPrimitive.boolean)
            assertEquals(expected.autoMuteCommercials, afterSettings.getValue("autoMuteCommercials").jsonPrimitive.boolean)
            assertEquals(expected.otaGithubRepo, afterSettings.getValue("otaGithubRepo").jsonPrimitive.content)
            assertEquals(expected.otaGithubToken, afterSettings.getValue("otaGithubToken").jsonPrimitive.content)
            assertEquals(expected.liveTimeshiftEnabled, afterSettings.getValue("liveTimeshiftEnabled").jsonPrimitive.boolean)
            assertEquals(expected.assistantFeedbackLogging, afterSettings.getValue("assistantFeedbackLogging").jsonPrimitive.boolean)
            assertEquals(expected.assistantSmartRouting, afterSettings.getValue("assistantSmartRouting").jsonPrimitive.boolean)
            assertEquals(expected.smartAudioProfile.name, afterSettings.getValue("smartAudioProfile").jsonPrimitive.content)
            assertEquals(expected.webSettingsPin, afterSettings.getValue("webSettingsPin").jsonPrimitive.content)
            assertEquals(expected.captionTextColor.name, afterSettings.getValue("captionTextColor").jsonPrimitive.content)
            assertEquals(expected.captionBackgroundStyle.name, afterSettings.getValue("captionBackgroundStyle").jsonPrimitive.content)
            assertEquals(expected.captionPosition.name, afterSettings.getValue("captionPosition").jsonPrimitive.content)
            assertEquals(expected.captionTextSize.name, afterSettings.getValue("captionTextSize").jsonPrimitive.content)

            // 5. Invalid enum value returns 400 and does NOT mutate store
            val badTintResp = httpPostJson("$base/api/settings", """{"tintColor":"NOT_A_COLOR"}""", pinHeaders)
            assertEquals(400, badTintResp.code)
            assertEquals(expected, store.readCurrent())

            // 6. Invalid dwell value returns 400 and does NOT mutate store
            val badDwellResp = httpPostJson("$base/api/settings", """{"previewDwellMs":9999}""", pinHeaders)
            assertEquals(400, badDwellResp.code)
            assertEquals(expected, store.readCurrent())

            // 7. Wrong JSON type returns 400 and does NOT mutate store
            val badTypeResp = httpPostJson("$base/api/settings", """{"mutePreview":"yes"}""", pinHeaders)
            assertEquals(400, badTypeResp.code)
            assertEquals(expected, store.readCurrent())
        } finally {
            server.stop()
        }
    }

    private fun readMainSource(relativePath: String): String {
        val candidates = listOf(
            File("src/main/java/com/xtreamtv/launcher/$relativePath"),
            File("app/src/main/java/com/xtreamtv/launcher/$relativePath")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate source file $relativePath from cwd=${File(".").absolutePath}")
        return file.readText()
    }

    private data class HttpResp(val code: Int, val contentType: String, val body: String)

    private fun httpGet(url: String, headers: Map<String, String> = emptyMap()): HttpResp {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5_000
            readTimeout = 5_000
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        return HttpResp(code, conn.contentType.orEmpty(), body)
    }

    private fun httpPostJson(url: String, jsonBody: String, headers: Map<String, String> = emptyMap()): HttpResp {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 5_000
            readTimeout = 5_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        return HttpResp(code, conn.contentType.orEmpty(), body)
    }
}
