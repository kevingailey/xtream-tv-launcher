package com.xtreamtv.launcher.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.xtreamtv.launcher.data.assistant.LocalLlmManager
import com.xtreamtv.launcher.data.assistant.LocalLlmPreset
import com.xtreamtv.launcher.data.assistant.LocalLlmState
import com.xtreamtv.launcher.data.assistant.LocalTtsManager
import com.xtreamtv.launcher.data.assistant.LocalTtsState
import com.xtreamtv.launcher.data.assistant.SYSTEM_MODEL_ID
import com.xtreamtv.launcher.data.captions.ModelDownloadState
import com.xtreamtv.launcher.data.model.AiCaptionModel
import com.xtreamtv.launcher.data.model.AppTintColor
import com.xtreamtv.launcher.data.model.BufferProfile
import com.xtreamtv.launcher.data.model.CaptionBackgroundStyle
import com.xtreamtv.launcher.data.model.CaptionPosition
import com.xtreamtv.launcher.data.model.CaptionTextColor
import com.xtreamtv.launcher.data.model.CaptionTextSize
import com.xtreamtv.launcher.data.model.SidebarBrandIcon
import com.xtreamtv.launcher.data.model.SmartAudioProfile
import com.xtreamtv.launcher.data.model.StreamFormat
import com.xtreamtv.launcher.data.update.OtaUpdateState
import com.xtreamtv.launcher.data.root.FireTvRemoteButton
import com.xtreamtv.launcher.data.root.RemapButtonAction
import com.xtreamtv.launcher.data.root.SwappinessProfile
import com.xtreamtv.launcher.data.settings.SettingsSchema
import com.xtreamtv.launcher.ui.LauncherUiState
import com.xtreamtv.launcher.ui.components.QrCodeImage
import com.xtreamtv.launcher.ui.components.toImageVector
import com.xtreamtv.launcher.ui.theme.TvColors

@kotlin.OptIn(ExperimentalLayoutApi::class, ExperimentalTvMaterial3Api::class)
@Composable
fun SettingsOverlay(
    state: LauncherUiState,
    onSaveCredentials: (serverUrl: String, username: String, password: String) -> Unit,
    onTestConnection: (serverUrl: String, username: String, password: String) -> Unit,
    onRefreshNow: () -> Unit,
    onSaveAccount: (id: String?, label: String, serverUrl: String, username: String, password: String, enabled: Boolean) -> Unit = { _, _, _, _, _, _ -> },
    onToggleAccountEnabled: (id: String, enabled: Boolean) -> Unit = { _, _ -> },
    onDeleteAccount: (id: String) -> Unit = {},
    onSelectStreamFormat: (StreamFormat) -> Unit,
    onSelectCatchUpFormat: (StreamFormat) -> Unit,
    onSelectBufferProfile: (BufferProfile) -> Unit,
    onSelectTintColor: (AppTintColor) -> Unit,
    onSaveSidebarName: (String) -> Unit = {},
    onSelectSidebarIcon: (SidebarBrandIcon) -> Unit = {},
    onSelectPreviewDwellMs: (Long) -> Unit,
    onToggleMutePreview: (Boolean) -> Unit,
    onToggleDemoMode: (Boolean) -> Unit,
    onToggleAutoStartTailscale: (Boolean) -> Unit,
    onToggleBootToLastChannel: (Boolean) -> Unit,
    onAddTravelWifiSsid: (String) -> Unit,
    onClearTravelWifiPriority: () -> Unit,
    onRunDiagnostics: () -> Unit,
    onClearFavorites: () -> Unit,
    onSaveAssistantSettings: (
        baseUrl: String,
        apiKey: String,
        chatModel: String,
        sttModel: String,
        ttsModel: String,
        ttsVoice: String
    ) -> Unit = { _, _, _, _, _, _ -> },
    onFetchAssistantModels: () -> Unit = {},
    onDownloadLocalTts: () -> Unit = {},
    onDeleteLocalTts: () -> Unit = {},
    onTestLocalTts: () -> Unit = {},
    onTestSystemTts: () -> Unit = {},
    onSaveAssistantLocalModelUrl: (String) -> Unit = {},
    onSaveAssistantVisionModel: (String) -> Unit = {},
    onDownloadLocalLlm: () -> Unit = {},
    onDeleteLocalLlm: () -> Unit = {},
    onStopLocalLlm: () -> Unit = {},
    onTestLocalLlm: () -> Unit = {},
    aiCaptionModelState: ModelDownloadState = ModelDownloadState.NotDownloaded,
    onSelectAiCaptionModel: (AiCaptionModel) -> Unit = {},
    onTogglePreloadAiCaptionEngine: (Boolean) -> Unit = {},
    onToggleAiCcAlwaysListen: (Boolean) -> Unit = {},
    onToggleCommercialDetectionEnabled: (Boolean) -> Unit = {},
    onToggleAutoSkipCommercials: (Boolean) -> Unit = {},
    onToggleAutoMuteCommercials: (Boolean) -> Unit = {},
    onToggleLiveTimeshiftEnabled: (Boolean) -> Unit = {},
    onSelectSmartAudioProfile: (SmartAudioProfile) -> Unit = {},
    onToggleAssistantFeedbackLogging: (Boolean) -> Unit = {},
    onToggleAssistantSmartRouting: (Boolean) -> Unit = {},
    onSaveOtaConfig: (repo: String, token: String) -> Unit = { _, _ -> },
    onCheckOtaUpdate: () -> Unit = {},
    onInstallOtaUpdate: () -> Unit = {},
    onSaveWebSettingsPin: (String) -> Unit = {},
    onSelectCaptionTextColor: (CaptionTextColor) -> Unit = {},
    onSelectCaptionBackgroundStyle: (CaptionBackgroundStyle) -> Unit = {},
    onSelectCaptionPosition: (CaptionPosition) -> Unit = {},
    onSelectCaptionTextSize: (CaptionTextSize) -> Unit = {},
    onDownloadAiCaptionModel: () -> Unit = {},
    onDeleteAiCaptionModel: () -> Unit = {},
    onOpenTailscaleLogin: () -> Unit,
    onOpenCustomizeRows: () -> Unit,
    onOpenHomeLauncherSettings: () -> Unit,
    onApplyPrivateDns: (String) -> Unit = {},
    onSelectSwappinessProfile: (SwappinessProfile) -> Unit = {},
    onToggleButtonRemapEnabled: (Boolean) -> Unit = {},
    onSelectRemapAction: (FireTvRemoteButton, RemapButtonAction) -> Unit = { _, _ -> },
    onKillBackgroundApps: () -> Unit = {},
    onHdmiCecPower: (String) -> Unit = {},
    onRefreshSystemHealth: () -> Unit = {},
    onSaveAssistantCustomPrompt: (String) -> Unit = {},
    onToggleTrimAmazonAppsOnBoot: (Boolean) -> Unit = {},
    onTrimAmazonNow: () -> Unit = {},
    onDisableAmazonBloat: () -> Unit = {},
    onEnableAmazonBloat: () -> Unit = {},
    onTurboOptimize: () -> Unit = {},
    onToggleTailscaleRemoteAdb: (Boolean) -> Unit = {},
    onSaveTailscaleExitNode: (String) -> Unit = {},
    onToggleCrunchTimeAlertsEnabled: (Boolean) -> Unit = {},
    onClose: () -> Unit
) {
    var serverInput by remember(state.settings.serverUrl) { mutableStateOf(state.settings.serverUrl) }
    var userInput by remember(state.settings.username) { mutableStateOf(state.settings.username) }
    var passInput by remember(state.settings.password) { mutableStateOf(state.settings.password) }
    var sidebarNameInput by remember(state.settings.sidebarName) { mutableStateOf(state.settings.sidebarName) }
    var asstBaseUrlInput by remember(state.settings.assistantBaseUrl) { mutableStateOf(state.settings.assistantBaseUrl) }
    var asstApiKeyInput by remember(state.settings.assistantApiKey) { mutableStateOf(state.settings.assistantApiKey) }
    var asstChatModelInput by remember(state.settings.assistantChatModel) { mutableStateOf(state.settings.assistantChatModel) }
    var asstSttModelInput by remember(state.settings.assistantSttModel) { mutableStateOf(state.settings.assistantSttModel) }
    var asstTtsModelInput by remember(state.settings.assistantTtsModel) { mutableStateOf(state.settings.assistantTtsModel) }
    var asstTtsVoiceInput by remember(state.settings.assistantTtsVoice) { mutableStateOf(state.settings.assistantTtsVoice) }
    var asstLocalModelUrlInput by remember(state.settings.assistantLocalModelUrl) { mutableStateOf(state.settings.assistantLocalModelUrl) }
    var asstVisionModelInput by remember(state.settings.assistantVisionModel) { mutableStateOf(state.settings.assistantVisionModel) }
    var asstCustomPromptInput by remember(state.settings.assistantCustomPrompt) { mutableStateOf(state.settings.assistantCustomPrompt) }
    var tsExitNodeInput by remember(state.settings.tailscaleExitNode) { mutableStateOf(state.settings.tailscaleExitNode) }
    var dnsHostInput by remember(state.settings.privateDnsHost) { mutableStateOf(state.settings.privateDnsHost) }
    var otaRepoInput by remember(state.settings.otaGithubRepo) { mutableStateOf(state.settings.otaGithubRepo) }
    var otaTokenInput by remember(state.settings.otaGithubToken) { mutableStateOf(state.settings.otaGithubToken) }
    var webPinInput by remember(state.settings.webSettingsPin) { mutableStateOf(state.settings.webSettingsPin) }
    val initialFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) { runCatching { initialFocus.requestFocus() } }
    BackHandler { onClose() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(TvColors.Background.copy(alpha = 0.96f))
            .padding(horizontal = 48.dp, vertical = 28.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .clip(RoundedCornerShape(16.dp))
                .background(TvColors.Surface)
                .border(1.dp, TvColors.CardBorder, RoundedCornerShape(16.dp))
                .padding(28.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text("Settings", color = TvColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("Xtream Codes API login, Catch-Up, playback, and built-in Tailscale", color = TvColors.TextMuted, fontSize = 13.sp)
                }
                Button(
                    onClick = onClose,
                    colors = ButtonDefaults.colors(
                        containerColor = TvColors.SurfaceElevated,
                        contentColor = TvColors.TextPrimary,
                        focusedContainerColor = TvColors.HuluGreen,
                        focusedContentColor = TvColors.OnAccent
                    ),
                    modifier = Modifier.focusRequester(initialFocus)
                ) { Text("Done") }
            }

            if (state.webSettingsUrl.isNotBlank()) {
                SettingsCard("Web Remote Settings") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        QrCodeImage(content = state.webSettingsUrl, size = 96.dp)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Configure everything from your phone or computer",
                                color = TvColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = state.webSettingsUrl,
                                color = TvColors.Accent,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Scan the QR code or open this URL on your local network to use the web remote control or edit all app settings.",
                                color = TvColors.TextMuted,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            SettingsCard("Xtream Codes Account") {
                OutlinedTextField(
                    value = serverInput,
                    onValueChange = { serverInput = it },
                    singleLine = true,
                    label = { Text("Server URL (e.g. http://provider.com:8080)", color = TvColors.TextMuted) },
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = userInput,
                        onValueChange = { userInput = it },
                        singleLine = true,
                        label = { Text("Username", color = TvColors.TextMuted) },
                        colors = fieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = passInput,
                        onValueChange = { passInput = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        label = { Text("Password", color = TvColors.TextMuted) },
                        colors = fieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsBtn("Save & Connect", primary = true) { onSaveCredentials(serverInput, userInput, passInput) }
                    SettingsBtn("Test Login") { onTestConnection(serverInput, userInput, passInput) }
                    SettingsBtn(if (state.isRefreshing) "Refreshing..." else "Refresh Catalog", onClick = onRefreshNow)
                }
                state.connectionTestResult?.let { result ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = result.message,
                        color = if (result.success) TvColors.HuluGreen else TvColors.ErrorRed,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            SettingsCard("Multi-Account Servers (Merged Guide)") {
                var newAcctLabel by remember { mutableStateOf("") }
                var newAcctUrl by remember { mutableStateOf("") }
                var newAcctUser by remember { mutableStateOf("") }
                var newAcctPass by remember { mutableStateOf("") }

                Text(
                    "Combine multiple servers or different logins on the same server into one guide. Favorites stay shared.",
                    color = TvColors.TextMuted,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                if (state.xtreamAccounts.isEmpty()) {
                    Text("No accounts saved yet.", color = TvColors.TextSecondary, fontSize = 12.sp)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.xtreamAccounts.forEach { acct ->
                            val resolved = state.resolvedAccountsById[acct.id]
                            val statusText = when {
                                !acct.enabled -> "Disabled"
                                resolved != null && resolved.liveCount > 0 -> "${resolved.status} · ${resolved.liveCount} live"
                                resolved != null -> resolved.status
                                else -> "Idle"
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(TvColors.SurfaceElevated)
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = acct.displayLabel + if (acct.isPrimary) " (Primary)" else "",
                                        color = TvColors.TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "${acct.username} @ ${acct.serverUrl} · $statusText",
                                        color = TvColors.TextMuted,
                                        fontSize = 11.sp
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SettingsPill(
                                        label = if (acct.enabled) "ON" else "OFF",
                                        selected = acct.enabled
                                    ) {
                                        onToggleAccountEnabled(acct.id, !acct.enabled)
                                    }
                                    if (state.xtreamAccounts.size > 1 || !acct.isPrimary) {
                                        SettingsBtn("Remove") { onDeleteAccount(acct.id) }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Add Another Account", color = TvColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = newAcctLabel,
                        onValueChange = { newAcctLabel = it },
                        singleLine = true,
                        label = { Text("Label (e.g. Backup)", color = TvColors.TextMuted) },
                        colors = fieldColors(),
                        modifier = Modifier.weight(0.4f)
                    )
                    OutlinedTextField(
                        value = newAcctUrl,
                        onValueChange = { newAcctUrl = it },
                        singleLine = true,
                        label = { Text("Server URL", color = TvColors.TextMuted) },
                        colors = fieldColors(),
                        modifier = Modifier.weight(0.6f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = newAcctUser,
                        onValueChange = { newAcctUser = it },
                        singleLine = true,
                        label = { Text("Username", color = TvColors.TextMuted) },
                        colors = fieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = newAcctPass,
                        onValueChange = { newAcctPass = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        label = { Text("Password", color = TvColors.TextMuted) },
                        colors = fieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsBtn("Add & Connect", primary = true) {
                        onSaveAccount(null, newAcctLabel, newAcctUrl, newAcctUser, newAcctPass, true)
                        if (newAcctUrl.isNotBlank() && newAcctUser.isNotBlank() && newAcctPass.isNotBlank()) {
                            newAcctLabel = ""
                            newAcctUrl = ""
                            newAcctUser = ""
                            newAcctPass = ""
                        }
                    }
                    SettingsBtn("Test Login") {
                        onTestConnection(newAcctUrl, newAcctUser, newAcctPass)
                    }
                }
            }

            SettingsCard("Playback & Catch-Up") {
                Text("Live TV Stream Format", color = TvColors.TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StreamFormat.entries.forEach { fmt ->
                        SettingsPill(fmt.label, state.settings.streamFormat == fmt) { onSelectStreamFormat(fmt) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Catch-Up / Restart Format (auto-falls back on error)", color = TvColors.TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StreamFormat.entries.forEach { fmt ->
                        SettingsPill(fmt.label, state.settings.catchUpFormat == fmt) { onSelectCatchUpFormat(fmt) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Stream Buffer Profile (use Travel Mode on flaky hotel Wi-Fi)", color = TvColors.TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BufferProfile.entries.forEach { profile ->
                        SettingsPill(profile.label, state.settings.bufferProfile == profile) { onSelectBufferProfile(profile) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Hero Preview Dwell Delay", color = TvColors.TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsSchema.PREVIEW_DWELL_OPTIONS.forEach { (ms, label) ->
                        SettingsPill(label, state.settings.previewDwellMs == ms) { onSelectPreviewDwellMs(ms) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsPill("Preview Muted", state.settings.mutePreview) { onToggleMutePreview(true) }
                    SettingsPill("Preview Unmuted", !state.settings.mutePreview) { onToggleMutePreview(false) }
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsPill("Crunch-Time Alerts: ON", state.settings.crunchTimeAlertsEnabled) { onToggleCrunchTimeAlertsEnabled(true) }
                    SettingsPill("Crunch-Time Alerts: OFF", !state.settings.crunchTimeAlertsEnabled) { onToggleCrunchTimeAlertsEnabled(false) }
                }
                Spacer(Modifier.height(12.dp))
                val selectedAiModel = state.settings.aiCaptionModel
                Text("AI Caption Model (On-Device + Silero VAD)", color = TvColors.TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AiCaptionModel.entries.forEach { model ->
                        SettingsPill(model.label, selectedAiModel == model) { onSelectAiCaptionModel(model) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (aiCaptionModelState) {
                        is ModelDownloadState.NotDownloaded -> {
                            SettingsBtn("Download AI CC Model (~${selectedAiModel.approxSizeMb} MB)", primary = false, onClick = onDownloadAiCaptionModel)
                        }
                        is ModelDownloadState.Downloading -> {
                            SettingsPill("Downloading AI CC… ${aiCaptionModelState.progressPercent}%", true) {}
                        }
                        is ModelDownloadState.Ready -> {
                            val mb = (aiCaptionModelState.totalBytes / (1024L * 1024L)).coerceAtLeast(1L)
                            SettingsPill("AI CC Ready (${mb} MB)", true) {}
                            SettingsBtn("Delete AI CC Model", onClick = onDeleteAiCaptionModel)
                        }
                        is ModelDownloadState.Error -> {
                            SettingsBtn("Retry AI CC Download", onClick = onDownloadAiCaptionModel)
                            Text(aiCaptionModelState.message, color = TvColors.ErrorRed, fontSize = 11.sp)
                        }
                    }
                    SettingsPill(
                        if (state.settings.preloadAiCaptionEngine) "Preload on Launch: ON" else "Preload on Launch: OFF",
                        state.settings.preloadAiCaptionEngine
                    ) { onTogglePreloadAiCaptionEngine(!state.settings.preloadAiCaptionEngine) }
                    SettingsPill(
                        if (state.settings.aiCcAlwaysListen) "Always-On AI Engine: ON" else "Always-On AI Engine: OFF",
                        state.settings.aiCcAlwaysListen
                    ) { onToggleAiCcAlwaysListen(!state.settings.aiCcAlwaysListen) }
                }
                Spacer(Modifier.height(10.dp))
                Text("Commercial Detection & Skipping (uses AI CC + Audio + SCTE-35)", color = TvColors.TextMuted, fontSize = 11.sp)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SettingsPill(
                        if (state.settings.commercialDetectionEnabled) "Commercial Detection: ON" else "Commercial Detection: OFF",
                        state.settings.commercialDetectionEnabled
                    ) { onToggleCommercialDetectionEnabled(!state.settings.commercialDetectionEnabled) }
                    SettingsPill(
                        if (state.settings.autoSkipCommercials) "Auto-Skip Ads (Catch-Up): ON" else "Auto-Skip Ads (Catch-Up): OFF",
                        state.settings.autoSkipCommercials
                    ) { onToggleAutoSkipCommercials(!state.settings.autoSkipCommercials) }
                    SettingsPill(
                        if (state.settings.autoMuteCommercials) "Auto-Mute Ads (Live TV): ON" else "Auto-Mute Ads (Live TV): OFF",
                        state.settings.autoMuteCommercials
                    ) { onToggleAutoMuteCommercials(!state.settings.autoMuteCommercials) }
                    SettingsPill(
                        if (state.settings.liveTimeshiftEnabled) "Live TV Timeshift: ON" else "Live TV Timeshift: OFF",
                        state.settings.liveTimeshiftEnabled
                    ) { onToggleLiveTimeshiftEnabled(!state.settings.liveTimeshiftEnabled) }
                }
                Spacer(Modifier.height(10.dp))
                Text("Smart Audio (5.1 → 2.1 Dialogue Boost & Hotel Night Mode)", color = TvColors.TextMuted, fontSize = 11.sp)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SmartAudioProfile.entries.forEach { profile ->
                        SettingsPill(profile.label, state.settings.smartAudioProfile == profile) {
                            onSelectSmartAudioProfile(profile)
                        }
                    }
                }
            }

            SettingsCard("Closed Captioning Style & Position") {
                val ccColor = state.settings.captionTextColor
                val ccBg = state.settings.captionBackgroundStyle
                val ccPos = state.settings.captionPosition
                val ccSize = state.settings.captionTextSize
                Text(
                    "Applies to both on-device AI captions and native broadcast subtitles.",
                    color = TvColors.TextMuted,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(10.dp))
                // Mini 16:9 TV preview box
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(92.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(Color(0xFF1A1D26), Color(0xFF0E1016))
                            )
                        )
                        .border(1.dp, TvColors.HairlineStrong, RoundedCornerShape(8.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .align(if (ccPos.isTop) Alignment.TopCenter else Alignment.BottomCenter)
                            .padding(
                                top = if (ccPos == CaptionPosition.TOP) 8.dp else if (ccPos == CaptionPosition.TOP_LOWER) 26.dp else 0.dp,
                                bottom = if (ccPos == CaptionPosition.BOTTOM) 8.dp else if (ccPos == CaptionPosition.BOTTOM_HIGH) 26.dp else 0.dp,
                                start = 16.dp,
                                end = 16.dp
                            )
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(ccBg.argb))
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "Live captions appear right here.",
                            color = Color(ccColor.argb),
                            fontSize = (ccSize.spSize * 0.78f).sp,
                            fontWeight = FontWeight.SemiBold,
                            style = if (ccBg.useTextOutline) {
                                TextStyle(shadow = Shadow(color = Color.Black, offset = Offset(1.5f, 1.5f), blurRadius = 4f))
                            } else {
                                TextStyle(shadow = Shadow(color = Color.Black.copy(alpha = 0.6f), offset = Offset(0.5f, 1f), blurRadius = 2f))
                            }
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Text Color", color = TvColors.TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CaptionTextColor.entries.forEach { option ->
                        val selected = ccColor == option
                        Surface(
                            onClick = { onSelectCaptionTextColor(option) },
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = if (selected) TvColors.Accent.copy(alpha = 0.16f) else TvColors.SurfaceElevated,
                                contentColor = if (selected) TvColors.TextPrimary else TvColors.TextSecondary,
                                focusedContainerColor = TvColors.FocusRing,
                                focusedContentColor = TvColors.Background
                            ),
                            border = ClickableSurfaceDefaults.border(
                                border = Border(BorderStroke(1.dp, if (selected) Color(option.argb).copy(alpha = 0.8f) else TvColors.Hairline)),
                                focusedBorder = Border(BorderStroke(1.5.dp, TvColors.FocusRing))
                            )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(11.dp)
                                        .clip(CircleShape)
                                        .background(Color(option.argb))
                                        .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    text = option.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Background Style", color = TvColors.TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CaptionBackgroundStyle.entries.forEach { style ->
                        val selected = ccBg == style
                        Surface(
                            onClick = { onSelectCaptionBackgroundStyle(style) },
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = if (selected) TvColors.Accent.copy(alpha = 0.16f) else TvColors.SurfaceElevated,
                                contentColor = if (selected) TvColors.Accent else TvColors.TextSecondary,
                                focusedContainerColor = TvColors.FocusRing,
                                focusedContentColor = TvColors.Background
                            ),
                            border = ClickableSurfaceDefaults.border(
                                border = Border(BorderStroke(1.dp, if (selected) TvColors.Accent.copy(alpha = 0.45f) else TvColors.Hairline)),
                                focusedBorder = Border(BorderStroke(1.5.dp, TvColors.FocusRing))
                            )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                if (style.argb ushr 24 != 0L) {
                                    Box(
                                        modifier = Modifier
                                            .size(11.dp)
                                            .clip(CircleShape)
                                            .background(Color(style.argb))
                                            .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                                    )
                                    Spacer(Modifier.width(7.dp))
                                }
                                Text(
                                    text = style.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Screen Position", color = TvColors.TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CaptionPosition.entries.forEach { pos ->
                        SettingsPill(pos.label, ccPos == pos) {
                            onSelectCaptionPosition(pos)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Text Size", color = TvColors.TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CaptionTextSize.entries.forEach { sz ->
                        SettingsPill(sz.label, ccSize == sz) {
                            onSelectCaptionTextSize(sz)
                        }
                    }
                }
            }

            SettingsCard("Appearance & Tint Color") {
                Text("Accent color across focus rings, progress bars, badges, and menus", color = TvColors.TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppTintColor.entries.forEach { tint ->
                        val selected = state.settings.tintColor == tint
                        Surface(
                            onClick = { onSelectTintColor(tint) },
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(999.dp)),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = if (selected) Color(tint.accentArgb).copy(alpha = 0.22f) else TvColors.SurfaceElevated,
                                contentColor = if (selected) Color(tint.accentArgb) else TvColors.TextSecondary,
                                focusedContainerColor = TvColors.FocusRing,
                                focusedContentColor = TvColors.Background
                            ),
                            border = ClickableSurfaceDefaults.border(
                                border = Border(
                                    BorderStroke(
                                        1.dp,
                                        if (selected) Color(tint.accentArgb).copy(alpha = 0.75f) else TvColors.CardBorder
                                    )
                                ),
                                focusedBorder = Border(BorderStroke(2.dp, TvColors.FocusRing))
                            )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(Color(tint.accentArgb))
                                        .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = tint.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("Sidebar Name", color = TvColors.TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = sidebarNameInput,
                        onValueChange = { sidebarNameInput = it.take(24) },
                        singleLine = true,
                        label = { Text("Brand Name (default: xtream)", color = TvColors.TextMuted) },
                        colors = fieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                    SettingsBtn("Save Name", primary = false) { onSaveSidebarName(sidebarNameInput) }
                }
                Spacer(Modifier.height(12.dp))
                Text("Sidebar Icon", color = TvColors.TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val previewInitial = state.settings.sidebarName.trim().ifBlank { "xtream" }.first().uppercaseChar().toString()
                    SidebarBrandIcon.entries.forEach { icon ->
                        val selected = state.settings.sidebarIcon == icon
                        val vector = icon.toImageVector()
                        Surface(
                            onClick = { onSelectSidebarIcon(icon) },
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(999.dp)),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = if (selected) TvColors.HuluGreen.copy(alpha = 0.22f) else TvColors.SurfaceElevated,
                                contentColor = if (selected) TvColors.HuluGreen else TvColors.TextSecondary,
                                focusedContainerColor = TvColors.FocusRing,
                                focusedContentColor = TvColors.Background
                            ),
                            border = ClickableSurfaceDefaults.border(
                                border = Border(
                                    BorderStroke(
                                        1.dp,
                                        if (selected) TvColors.HuluGreen.copy(alpha = 0.75f) else TvColors.CardBorder
                                    )
                                ),
                                focusedBorder = Border(BorderStroke(2.dp, TvColors.FocusRing))
                            )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                if (vector != null) {
                                    Icon(
                                        imageVector = vector,
                                        contentDescription = null,
                                        tint = if (selected) TvColors.HuluGreen else TvColors.TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Text(
                                        text = previewInitial,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Black
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = icon.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }

            SettingsCard("Travel & Startup") {
                val lastChName = state.liveChannels.firstOrNull { it.streamId == state.lastWatchedChannelId }?.name
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsPill(
                        if (state.settings.autoStartTailscale) "Auto-Connect Tailscale: ON" else "Auto-Connect Tailscale: OFF",
                        state.settings.autoStartTailscale
                    ) { onToggleAutoStartTailscale(!state.settings.autoStartTailscale) }
                    SettingsPill(
                        if (state.settings.bootToLastChannel) {
                            "Boot to Last Channel: ON${if (!lastChName.isNullOrBlank()) " ($lastChName)" else ""}"
                        } else {
                            "Boot to Last Channel: OFF"
                        },
                        state.settings.bootToLastChannel
                    ) { onToggleBootToLastChannel(!state.settings.bootToLastChannel) }
                    SettingsBtn(
                        if (state.isRunningDiagnostics) "Checking Health…" else "Run Health Check",
                        onClick = onRunDiagnostics
                    )
                }
                Spacer(Modifier.height(10.dp))
                val priorityText = if (state.settings.travelWifiPriority.isEmpty()) {
                    "No travel Wi-Fi priority SSIDs set (edit from the Web Settings page or add current Wi-Fi)"
                } else {
                    "Travel Wi-Fi Priority: ${state.settings.travelWifiPriority.joinToString(" → ")}"
                }
                Text(priorityText, color = TvColors.TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val currentSsid = state.wifiState.status.connectedSsid
                    if (currentSsid.isNotBlank() && currentSsid !in state.settings.travelWifiPriority) {
                        SettingsBtn("Add '$currentSsid'") { onAddTravelWifiSsid(currentSsid) }
                    }
                    if (state.settings.travelWifiPriority.isNotEmpty()) {
                        SettingsBtn("Clear Priority", onClick = onClearTravelWifiPriority)
                    }
                }
                state.diagnosticsReport?.let { report ->
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Health Check: ${report.summary} · " + report.steps.joinToString(" | ") { "${it.name}: ${it.status.name}" },
                        color = TvColors.TextSecondary,
                        fontSize = 11.sp
                    )
                }
            }

            SettingsCard("Tailscale, Rows & Launcher") {
                val ts = state.embeddedTailscaleState
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsBtn(
                        "Built-in Tailscale: ${ts.status.label}${if (ts.selfIp.isNotBlank()) " (${ts.selfIp})" else ""}",
                        primary = !ts.isConnected,
                        onClick = onOpenTailscaleLogin
                    )
                    SettingsBtn("Customize Home Rows", onClick = onOpenCustomizeRows)
                    SettingsBtn(
                        "Clear Favorites (${state.settings.favoriteChannelIds.size})",
                        onClick = onClearFavorites
                    )
                    SettingsPill(if (state.settings.demoMode) "Demo Mode: ON" else "Demo Mode: OFF", state.settings.demoMode) {
                        onToggleDemoMode(!state.settings.demoMode)
                    }
                    SettingsBtn("Set as Default Home Launcher", onClick = onOpenHomeLauncherSettings)
                }
            }

            SettingsCard("Voice Assistant (OpenAI API)") {
                Text(
                    "Connect any OpenAI-compatible API for voice commands, guide search, and show reminders.",
                    color = TvColors.TextMuted,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = asstBaseUrlInput,
                    onValueChange = { asstBaseUrlInput = it },
                    singleLine = true,
                    label = { Text("API Base URL (e.g. https://api.openai.com/v1)", color = TvColors.TextMuted) },
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = asstApiKeyInput,
                    onValueChange = { asstApiKeyInput = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    label = { Text("API Key (optional for local servers)", color = TvColors.TextMuted) },
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = asstChatModelInput,
                        onValueChange = { asstChatModelInput = it },
                        singleLine = true,
                        label = { Text("Conversation Model", color = TvColors.TextMuted) },
                        colors = fieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = asstSttModelInput,
                        onValueChange = { asstSttModelInput = it },
                        singleLine = true,
                        label = { Text("STT Model", color = TvColors.TextMuted) },
                        colors = fieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = asstTtsModelInput,
                        onValueChange = { asstTtsModelInput = it },
                        singleLine = true,
                        label = { Text("TTS Model", color = TvColors.TextMuted) },
                        colors = fieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = asstTtsVoiceInput,
                        onValueChange = { asstTtsVoiceInput = it },
                        singleLine = true,
                        label = { Text("TTS Voice", color = TvColors.TextMuted) },
                        colors = fieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = asstVisionModelInput,
                    onValueChange = { asstVisionModelInput = it },
                    singleLine = true,
                    label = { Text("Vision Model (optional · blank = use Conversation Model)", color = TvColors.TextMuted) },
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsBtn("Save Assistant", primary = true) {
                        onSaveAssistantSettings(
                            asstBaseUrlInput,
                            asstApiKeyInput,
                            asstChatModelInput,
                            asstSttModelInput,
                            asstTtsModelInput,
                            asstTtsVoiceInput
                        )
                        onSaveAssistantVisionModel(asstVisionModelInput)
                    }
                    SettingsBtn(
                        if (state.assistantState.isLoadingModels) "Fetching…" else "Fetch Models",
                        onClick = {
                            onSaveAssistantSettings(
                                asstBaseUrlInput,
                                asstApiKeyInput,
                                asstChatModelInput,
                                asstSttModelInput,
                                asstTtsModelInput,
                                asstTtsVoiceInput
                            )
                            onFetchAssistantModels()
                        }
                    )
                    SettingsPill(
                        "Chat: On-Device (LFM2)",
                        asstChatModelInput.equals(LocalLlmManager.LOCAL_MODEL_ID, ignoreCase = true)
                    ) {
                        asstChatModelInput = LocalLlmManager.LOCAL_MODEL_ID
                        onSaveAssistantSettings(
                            asstBaseUrlInput,
                            asstApiKeyInput,
                            asstChatModelInput,
                            asstSttModelInput,
                            asstTtsModelInput,
                            asstTtsVoiceInput
                        )
                    }
                    SettingsPill(
                        "TTS: Piper (On-Device)",
                        asstTtsModelInput.equals(LocalTtsManager.LOCAL_MODEL_ID, ignoreCase = true)
                    ) {
                        asstTtsModelInput = LocalTtsManager.LOCAL_MODEL_ID
                        onSaveAssistantSettings(
                            asstBaseUrlInput,
                            asstApiKeyInput,
                            asstChatModelInput,
                            asstSttModelInput,
                            asstTtsModelInput,
                            asstTtsVoiceInput
                        )
                        if (state.assistantState.localTtsState !is LocalTtsState.Ready) {
                            onDownloadLocalTts()
                        }
                    }
                    SettingsPill(
                        "TTS: System (Android)",
                        asstTtsModelInput.equals(SYSTEM_MODEL_ID, ignoreCase = true)
                    ) {
                        asstTtsModelInput = SYSTEM_MODEL_ID
                        onSaveAssistantSettings(
                            asstBaseUrlInput,
                            asstApiKeyInput,
                            asstChatModelInput,
                            asstSttModelInput,
                            asstTtsModelInput,
                            asstTtsVoiceInput
                        )
                    }
                    SettingsPill(
                        "STT: AI CC (On-Device)",
                        asstSttModelInput.equals(LocalTtsManager.LOCAL_MODEL_ID, ignoreCase = true)
                    ) {
                        asstSttModelInput = LocalTtsManager.LOCAL_MODEL_ID
                        onSaveAssistantSettings(
                            asstBaseUrlInput,
                            asstApiKeyInput,
                            asstChatModelInput,
                            asstSttModelInput,
                            asstTtsModelInput,
                            asstTtsVoiceInput
                        )
                    }
                    SettingsPill(
                        "STT: System (Android)",
                        asstSttModelInput.equals(SYSTEM_MODEL_ID, ignoreCase = true)
                    ) {
                        asstSttModelInput = SYSTEM_MODEL_ID
                        onSaveAssistantSettings(
                            asstBaseUrlInput,
                            asstApiKeyInput,
                            asstChatModelInput,
                            asstSttModelInput,
                            asstTtsModelInput,
                            asstTtsVoiceInput
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsBtn("Test System Voice", onClick = onTestSystemTts)
                    when (val ttsState = state.assistantState.localTtsState) {
                        LocalTtsState.NotDownloaded -> {
                            SettingsBtn("Download Piper TTS (~20 MB)", onClick = onDownloadLocalTts)
                        }
                        is LocalTtsState.Downloading -> {
                            SettingsPill("${ttsState.stage} ${ttsState.progressPercent}%", true) {}
                        }
                        is LocalTtsState.Ready -> {
                            val mb = (ttsState.totalBytes / (1024L * 1024L)).coerceAtLeast(1L)
                            SettingsPill("Piper TTS Ready (${mb} MB)", true) {}
                            SettingsBtn("Test Voice", onClick = onTestLocalTts)
                            SettingsBtn("Delete Piper TTS", onClick = onDeleteLocalTts)
                        }
                        is LocalTtsState.Error -> {
                            SettingsBtn("Retry Piper Download", onClick = onDownloadLocalTts)
                            Text(ttsState.message, color = TvColors.ErrorRed, fontSize = 11.sp)
                        }
                    }
                }
                if (state.assistantState.availableModels.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Available models (click to assign):", color = TvColors.TextMuted, fontSize = 11.sp)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.assistantState.availableModels.take(18).forEach { model ->
                            SettingsPill(model, false) {
                                val lower = model.lowercase()
                                when {
                                    lower.contains("whisper") || lower.contains("stt") || lower.contains("transcrib") ->
                                        asstSttModelInput = model
                                    lower.contains("tts") || lower.contains("speech") || lower.contains("kokoro") ->
                                        asstTtsModelInput = model
                                    else ->
                                        asstChatModelInput = model
                                }
                            }
                        }
                    }
                }
                state.assistantState.errorMessage?.let { err ->
                    Spacer(Modifier.height(6.dp))
                    Text(err, color = TvColors.ErrorRed, fontSize = 11.sp)
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = asstLocalModelUrlInput,
                    onValueChange = { asstLocalModelUrlInput = it },
                    singleLine = true,
                    label = { Text("On-Device LLM GGUF URL (LFM2-350M / 700M)", color = TvColors.TextMuted) },
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsBtn("Save LLM URL") { onSaveAssistantLocalModelUrl(asstLocalModelUrlInput) }
                    SettingsPill(
                        "LFM2-350M · Stick (~230 MB)",
                        asstLocalModelUrlInput.trim() == LocalLlmPreset.LFM2_350M_Q4.url
                    ) {
                        asstLocalModelUrlInput = LocalLlmPreset.LFM2_350M_Q4.url
                        onSaveAssistantLocalModelUrl(asstLocalModelUrlInput)
                    }
                    SettingsPill(
                        "LFM2-700M · 64-bit (~450 MB)",
                        asstLocalModelUrlInput.trim() == LocalLlmPreset.LFM2_700M_Q4.url
                    ) {
                        asstLocalModelUrlInput = LocalLlmPreset.LFM2_700M_Q4.url
                        onSaveAssistantLocalModelUrl(asstLocalModelUrlInput)
                    }
                }
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (val llmState = state.assistantState.localLlmState) {
                        LocalLlmState.NotDownloaded -> {
                            SettingsBtn("Download GGUF", onClick = {
                                onSaveAssistantLocalModelUrl(asstLocalModelUrlInput)
                                onDownloadLocalLlm()
                            })
                        }
                        is LocalLlmState.Downloading -> {
                            SettingsPill("${llmState.stage} ${llmState.progressPercent}%", true) {}
                        }
                        is LocalLlmState.Ready -> {
                            val mb = (llmState.totalBytes / (1024L * 1024L)).coerceAtLeast(1L)
                            val runTag = if (llmState.serverRunning) " · Running" else " · Idle"
                            SettingsPill("LLM Ready: ${llmState.fileName} (${mb} MB$runTag)", true) {}
                            SettingsBtn("Test Local LLM", onClick = onTestLocalLlm)
                            if (llmState.serverRunning) {
                                SettingsBtn("Unload RAM", onClick = onStopLocalLlm)
                            }
                            SettingsBtn("Delete GGUF", onClick = onDeleteLocalLlm)
                        }
                        is LocalLlmState.Error -> {
                            SettingsBtn("Retry GGUF Download", onClick = onDownloadLocalLlm)
                            Text(llmState.message, color = TvColors.ErrorRed, fontSize = 11.sp)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = asstCustomPromptInput,
                    onValueChange = { asstCustomPromptInput = it },
                    singleLine = false,
                    maxLines = 3,
                    label = { Text("Custom Instructions (e.g. 'When I say the game, check MLB or ESPN')", color = TvColors.TextMuted) },
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                SettingsBtn("Save Instructions") { onSaveAssistantCustomPrompt(asstCustomPromptInput) }
                Spacer(Modifier.height(8.dp))
                SettingsPill(
                    if (state.settings.assistantFeedbackLogging) {
                        "Training Feedback Log: ON (${state.feedbackRatedCount}/${state.feedbackTotalCount} rated)"
                    } else {
                        "Training Feedback Log: OFF"
                    },
                    state.settings.assistantFeedbackLogging
                ) { onToggleAssistantFeedbackLogging(!state.settings.assistantFeedbackLogging) }
                Spacer(Modifier.height(6.dp))
                val s1Status = remember(state.settings.assistantSmartRouting) {
                    com.xtreamtv.launcher.data.assistant.System1Router.statusSnapshot().second
                }
                SettingsPill(
                    if (state.settings.assistantSmartRouting) {
                        val label = if (s1Status == "neural_int8") "INT8 Neural" else "Heuristic"
                        "Smart Hybrid Routing (System-1): ON ($label)"
                    } else {
                        "Smart Hybrid Routing (System-1): OFF"
                    },
                    state.settings.assistantSmartRouting
                ) { onToggleAssistantSmartRouting(!state.settings.assistantSmartRouting) }
            }

            SettingsCard("System Health & Power Tools") {
                val health = state.systemHealth
                val tempText = health.socTempC?.let { "%.1f°C".format(it) } ?: "—"
                val modeLabel = if (health.hasRoot) "Root Active" else "Standard Mode (No Root)"
                val zramSegment = if (health.zramTotalMb > 0) " · ZRAM ${health.zramUsedMb}/${health.zramTotalMb} MB" else ""
                Text(
                    "${health.platformLabel} · $modeLabel · SoC $tempText · RAM ${health.memUsedMb}/${health.memTotalMb} MB$zramSegment",
                    color = TvColors.TextSecondary,
                    fontSize = 12.sp
                )
                if (!health.hasRoot) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Non-root device detected — OTA updates use the Android installer; root-only tools below require su/Magisk/KernelSU.",
                        color = TvColors.TextMuted,
                        fontSize = 11.sp
                    )
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsBtn("Refresh Health", onClick = onRefreshSystemHealth)
                    SettingsBtn("Kill Background Apps", onClick = onKillBackgroundApps)
                    SettingsBtn("Wake TV (CEC)") { onHdmiCecPower("wake") }
                    SettingsBtn("Sleep TV (CEC)") { onHdmiCecPower("sleep") }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "OTA Self-Updater (GitHub Releases · ${if (health.hasRoot) "Silent Root" else "Android Installer"})",
                    color = TvColors.TextMuted,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = otaRepoInput,
                    onValueChange = { otaRepoInput = it },
                    singleLine = true,
                    label = { Text("GitHub Repo (owner/repo)", color = TvColors.TextMuted) },
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = otaTokenInput,
                    onValueChange = { otaTokenInput = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    label = { Text("GitHub PAT (required for private repo)", color = TvColors.TextMuted) },
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsBtn("Save OTA Config") { onSaveOtaConfig(otaRepoInput, otaTokenInput) }
                    SettingsBtn("Check for Update") {
                        onSaveOtaConfig(otaRepoInput, otaTokenInput)
                        onCheckOtaUpdate()
                    }
                    when (val ota = state.otaUpdateState) {
                        is OtaUpdateState.Idle -> SettingsPill("v${ota.currentVersion}", false) {}
                        is OtaUpdateState.Checking -> SettingsPill("Checking…", true) {}
                        is OtaUpdateState.UpToDate -> SettingsPill("Up to date (${ota.latestTag})", true) {}
                        is OtaUpdateState.Available -> SettingsBtn("Install ${ota.release.tagName}", primary = true, onClick = onInstallOtaUpdate)
                        is OtaUpdateState.Downloading -> SettingsPill("${ota.stage} ${ota.progressPercent}%", true) {}
                        is OtaUpdateState.Installing -> SettingsPill("Installing ${ota.tagName}…", true) {}
                        is OtaUpdateState.Installed -> SettingsPill("Installed ${ota.tagName}!", true) {}
                        is OtaUpdateState.Error -> Text(ota.message, color = TvColors.ErrorRed, fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = webPinInput,
                    onValueChange = { webPinInput = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    label = { Text("Web Settings PIN (hotel Wi-Fi lock, blank = open)", color = TvColors.TextMuted) },
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsBtn("Save Web PIN") { onSaveWebSettingsPin(webPinInput) }
                    if (state.settings.webSettingsPin.isNotBlank()) {
                        SettingsPill("Web PIN Enabled", true) {}
                        SettingsBtn("Clear PIN") {
                            webPinInput = ""
                            onSaveWebSettingsPin("")
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("Memory Swappiness Profile (lower keeps AI CC/TTS in RAM)", color = TvColors.TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SwappinessProfile.entries.forEach { profile ->
                        SettingsPill(profile.label, state.settings.swappinessProfile == profile) {
                            onSelectSwappinessProfile(profile)
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = dnsHostInput,
                    onValueChange = { dnsHostInput = it },
                    singleLine = true,
                    label = { Text("Private DNS / Ad Blocker Hostname (blank = off)", color = TvColors.TextMuted) },
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsBtn("Apply DNS", primary = true) { onApplyPrivateDns(dnsHostInput) }
                    SettingsPill("Off", state.settings.privateDnsHost.isBlank()) {
                        dnsHostInput = ""
                        onApplyPrivateDns("")
                    }
                    SettingsPill("AdGuard", state.settings.privateDnsHost == "dns.adguard-dns.com") {
                        dnsHostInput = "dns.adguard-dns.com"
                        onApplyPrivateDns("dns.adguard-dns.com")
                    }
                    SettingsPill("Cloudflare", state.settings.privateDnsHost == "one.one.one.one") {
                        dnsHostInput = "one.one.one.one"
                        onApplyPrivateDns("one.one.one.one")
                    }
                    SettingsPill("Quad9", state.settings.privateDnsHost == "dns.quad9.net") {
                        dnsHostInput = "dns.quad9.net"
                        onApplyPrivateDns("dns.quad9.net")
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("Remote Button Remapper (Root)", color = TvColors.TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsPill("Remapper: ON", state.settings.buttonRemapEnabled) { onToggleButtonRemapEnabled(true) }
                    SettingsPill("Remapper: OFF", !state.settings.buttonRemapEnabled) { onToggleButtonRemapEnabled(false) }
                }
                Spacer(Modifier.height(8.dp))
                val remapEntries = listOf(
                    FireTvRemoteButton.ALEXA to state.settings.remapAlexaAction,
                    FireTvRemoteButton.LIVE_TV to state.settings.remapLiveTvAction,
                    FireTvRemoteButton.APP_1 to state.settings.remapApp1Action,
                    FireTvRemoteButton.APP_2 to state.settings.remapApp2Action,
                    FireTvRemoteButton.APP_3 to state.settings.remapApp3Action,
                    FireTvRemoteButton.APP_4 to state.settings.remapApp4Action
                )
                val allActions = RemapButtonAction.entries
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    remapEntries.forEach { (btn, currentAction) ->
                        val nextIdx = (allActions.indexOf(currentAction) + 1) % allActions.size
                        SettingsPill("${btn.label}: ${currentAction.label}", currentAction != RemapButtonAction.NONE) {
                            onSelectRemapAction(btn, allActions[nextIdx])
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("Amazon Background Trim & Bloat (Root)", color = TvColors.TextMuted, fontSize = 12.sp)
                if (!state.systemHealth.isFireOs) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Fire TV only — not applicable on ${state.systemHealth.platformLabel}",
                        color = TvColors.TextMuted,
                        fontSize = 11.sp
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsPill("Trim on Boot: ON", state.settings.trimAmazonAppsOnBoot) { onToggleTrimAmazonAppsOnBoot(true) }
                    SettingsPill("Trim on Boot: OFF", !state.settings.trimAmazonAppsOnBoot) { onToggleTrimAmazonAppsOnBoot(false) }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsBtn("Trim Amazon Now", onClick = onTrimAmazonNow)
                    SettingsBtn("Disable Safe Bloat", onClick = onDisableAmazonBloat)
                    SettingsBtn("Re-enable Bloat", onClick = onEnableAmazonBloat)
                    SettingsBtn("Turbo Optimize (AOT + 0.25x)", primary = true, onClick = onTurboOptimize)
                }

                Spacer(Modifier.height(12.dp))
                Text("Tailscale Power Options (tsnet)", color = TvColors.TextMuted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsPill("Remote ADB: ON", state.settings.tailscaleRemoteAdb) { onToggleTailscaleRemoteAdb(true) }
                    SettingsPill("Remote ADB: OFF", !state.settings.tailscaleRemoteAdb) { onToggleTailscaleRemoteAdb(false) }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = tsExitNodeInput,
                    onValueChange = { tsExitNodeInput = it },
                    singleLine = true,
                    label = { Text("Tailscale Exit Node (hostname/IP/ID, blank = off)", color = TvColors.TextMuted) },
                    colors = fieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsBtn("Set Exit Node") { onSaveTailscaleExitNode(tsExitNodeInput) }
                    SettingsPill("Off", state.settings.tailscaleExitNode.isBlank()) {
                        tsExitNodeInput = ""
                        onSaveTailscaleExitNode("")
                    }
                }
            }
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = TvColors.TextPrimary,
    unfocusedTextColor = TvColors.TextPrimary,
    focusedBorderColor = TvColors.HuluGreen,
    unfocusedBorderColor = TvColors.CardBorder,
    cursorColor = TvColors.HuluGreen
)

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(TvColors.Surface)
            .border(1.dp, TvColors.Hairline, RoundedCornerShape(10.dp))
            .padding(16.dp)
    ) {
        Text(
            title,
            color = TvColors.TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.2).sp
        )
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SettingsBtn(label: String, primary: Boolean = false, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = ButtonDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ButtonDefaults.colors(
            containerColor = if (primary) TvColors.Accent else Color.White.copy(alpha = 0.08f),
            contentColor = if (primary) TvColors.OnAccent else TvColors.TextPrimary,
            focusedContainerColor = TvColors.FocusRing,
            focusedContentColor = TvColors.Background
        ),
        border = ButtonDefaults.border(
            border = if (primary) Border.None else Border(BorderStroke(1.dp, TvColors.HairlineStrong)),
            focusedBorder = Border(BorderStroke(1.5.dp, TvColors.FocusRing))
        )
    ) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SettingsPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) TvColors.Accent.copy(alpha = 0.16f) else TvColors.SurfaceElevated,
            contentColor = if (selected) TvColors.Accent else TvColors.TextSecondary,
            focusedContainerColor = TvColors.FocusRing,
            focusedContentColor = TvColors.Background
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, if (selected) TvColors.Accent.copy(alpha = 0.45f) else TvColors.Hairline)),
            focusedBorder = Border(BorderStroke(1.5.dp, TvColors.FocusRing))
        )
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
        )
    }
}
