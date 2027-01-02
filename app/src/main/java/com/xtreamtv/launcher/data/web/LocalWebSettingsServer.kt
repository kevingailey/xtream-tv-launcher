package com.xtreamtv.launcher.data.web

import com.xtreamtv.launcher.data.assistant.AssistantReply
import com.xtreamtv.launcher.data.assistant.AssistantUiState
import com.xtreamtv.launcher.data.assistant.FeedbackCounts
import com.xtreamtv.launcher.data.assistant.LocalLlmState
import com.xtreamtv.launcher.data.assistant.LocalLlmTestResult
import com.xtreamtv.launcher.data.assistant.LocalTtsState
import com.xtreamtv.launcher.data.assistant.ShowReminder
import com.xtreamtv.launcher.data.assistant.VoiceFeedbackEntry
import com.xtreamtv.launcher.data.audio.RemoteAudioFraming
import com.xtreamtv.launcher.data.audio.RemoteAudioStreamHub
import com.xtreamtv.launcher.data.cast.CachedCastMedia
import com.xtreamtv.launcher.data.cast.CastMediaCache
import com.xtreamtv.launcher.data.cast.DlnaSoapHandler
import com.xtreamtv.launcher.data.update.OtaReleaseInfo
import com.xtreamtv.launcher.data.update.OtaUpdateState
import com.xtreamtv.launcher.data.captions.CaptionSearchHit
import com.xtreamtv.launcher.data.captions.TimelineHighlight
import com.xtreamtv.launcher.data.harness.BuiltInAppDirectory
import com.xtreamtv.launcher.data.harness.CuratorPick
import com.xtreamtv.launcher.data.harness.CuratorResult
import com.xtreamtv.launcher.data.harness.DeepLinkLaunchResult
import com.xtreamtv.launcher.data.harness.DeepLinkShortcut
import com.xtreamtv.launcher.data.harness.CatchMeUpResult
import com.xtreamtv.launcher.data.harness.CrunchTimeAlert
import com.xtreamtv.launcher.data.harness.GameStatsSummary
import com.xtreamtv.launcher.data.harness.LiveSportsGame
import com.xtreamtv.launcher.data.harness.RoutineRunResult
import com.xtreamtv.launcher.data.harness.RoutineStep
import com.xtreamtv.launcher.data.harness.SoulProfile
import com.xtreamtv.launcher.data.harness.SportsMatchSuggestion
import com.xtreamtv.launcher.data.harness.TvRoutine
import com.xtreamtv.launcher.data.harness.TvWebhook
import com.xtreamtv.launcher.data.harness.WatchAutomationRule
import com.xtreamtv.launcher.data.harness.WebLookupResult
import com.xtreamtv.launcher.data.harness.WebhookExecutionResult
import com.xtreamtv.launcher.data.harness.XRayContextResult
import com.xtreamtv.launcher.data.model.ConnectionTestResult
import java.util.Base64
import com.xtreamtv.launcher.data.model.EmbeddedTailscaleState
import com.xtreamtv.launcher.data.model.HomeRowConfig
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.model.MediaCategory
import com.xtreamtv.launcher.data.model.ResolvedXtreamAccount
import com.xtreamtv.launcher.data.model.TaildropWaitingFile
import com.xtreamtv.launcher.data.model.TailscaleServicePeer
import com.xtreamtv.launcher.data.model.TvAppInfo
import com.xtreamtv.launcher.data.model.XtreamAccount
import com.xtreamtv.launcher.data.network.ConnectionDiagnosticsReport
import com.xtreamtv.launcher.data.network.WifiNetworkParser
import com.xtreamtv.launcher.data.network.WifiSecurityType
import com.xtreamtv.launcher.data.player.VideoFrameGrabber
import com.xtreamtv.launcher.data.player.VideoFrameRingBuffer
import com.xtreamtv.launcher.data.network.WifiUiState
import com.xtreamtv.launcher.data.root.AmazonBloatApp
import com.xtreamtv.launcher.data.root.RootToolsParsers
import com.xtreamtv.launcher.data.root.RootUnavailableException
import com.xtreamtv.launcher.data.root.SavedWifiCredential
import com.xtreamtv.launcher.data.root.SystemHealthSnapshot
import com.xtreamtv.launcher.data.settings.SettingsSchema
import com.xtreamtv.launcher.data.settings.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class CastReceiversStatus(
    val airplayEnabled: Boolean = false,
    val airplayRunning: Boolean = false,
    val airplayPort: Int = 7000,
    val dlnaEnabled: Boolean = false,
    val dlnaRunning: Boolean = false,
    val deviceName: String = "Xtream TV"
)

data class CastActionResult(
    val ok: Boolean,
    val mode: String = "error",
    val title: String = "",
    val app: String = "",
    val message: String = ""
)

data class BounceStatusSnapshot(
    val channelAId: String = "",
    val channelAName: String = "",
    val channelBId: String = "",
    val channelBName: String = "",
    val autoFlipEnabled: Boolean = false,
    val activeChannelId: String = "",
    val inCommercial: Boolean = false
)

data class LiveTranscriptLine(
    val timestampMs: Long,
    val text: String,
    val streamId: String = "",
    val channelName: String = "",
    val showTitle: String = "",
    val mediaPosMs: Long = -1L
)

data class LiveTranscriptSnapshot(
    val aiCcListening: Boolean = false,
    val partial: String = "",
    val activeStreamId: String = "",
    val activeChannelName: String = "",
    val lines: List<LiveTranscriptLine> = emptyList()
)

data class WebSettingsSnapshot(
    val rows: List<HomeRowConfig> = emptyList(),
    val tailscale: EmbeddedTailscaleState = EmbeddedTailscaleState(),
    val connectionLabel: String = "",
    val activeBaseUrl: String = "",
    val favoriteChannelNames: Map<String, String> = emptyMap(),
    val nowPlaying: RemoteNowPlaying = RemoteNowPlaying(),
    val wifiState: WifiUiState = WifiUiState(),
    val diagnostics: ConnectionDiagnosticsReport? = null,
    val liveCategories: List<MediaCategory> = emptyList(),
    val liveChannels: List<WebChannelSummary> = emptyList(),
    val assistantState: AssistantUiState = AssistantUiState(),
    val reminders: List<ShowReminder> = emptyList(),
    val otaUpdateState: OtaUpdateState = OtaUpdateState.Idle("1.0.0"),
    val feedbackCounts: FeedbackCounts = FeedbackCounts(0, 0, 0),
    val systemHealth: SystemHealthSnapshot = SystemHealthSnapshot(),
    val accounts: List<ResolvedXtreamAccount> = emptyList()
)

class LocalWebSettingsServer(
    private val settingsStore: SettingsStore,
    private val preferredPorts: IntRange = 8765..8775,
    private val snapshotProvider: () -> WebSettingsSnapshot = { WebSettingsSnapshot() },
    private val nowPlayingProvider: (() -> RemoteNowPlaying)? = null,
    private val onTestConnection: suspend (serverUrl: String, username: String, password: String) -> ConnectionTestResult = { url, _, _ ->
        ConnectionTestResult(
            success = false,
            normalizedUrl = url,
            message = "Connection testing unavailable"
        )
    },
    private val onRefreshCatalog: () -> Unit = {},
    private val onListAccounts: () -> List<ResolvedXtreamAccount> = { emptyList() },
    private val onUpsertAccount: suspend (id: String?, label: String, serverUrl: String, username: String, password: String, enabled: Boolean) -> Result<XtreamAccount> = { _, _, _, _, _, _ ->
        Result.failure(IllegalStateException("Account management unavailable"))
    },
    private val onToggleAccount: suspend (id: String, enabled: Boolean) -> Result<XtreamAccount> = { _, _ ->
        Result.failure(IllegalStateException("Account management unavailable"))
    },
    private val onDeleteAccount: suspend (id: String) -> Boolean = { false },
    private val onRestoreAccounts: suspend (List<XtreamAccount>) -> Unit = {},
    private val onTailscaleAction: (action: String, authKey: String?) -> Unit = { _, _ -> },
    private val onRemoteCommand: (RemoteCommand) -> Unit = {},
    private val onChannelAction: (streamId: String, action: String) -> Boolean = { _, _ -> false },
    private val onWifiAction: suspend (
        action: String,
        ssid: String?,
        security: WifiSecurityType?,
        passphrase: String?,
        networkId: Int?
    ) -> Result<String> = { _, _, _, _, _ -> Result.failure(UnsupportedOperationException("Wi-Fi control unavailable")) },
    private val onRunDiagnostics: suspend () -> ConnectionDiagnosticsReport = {
        ConnectionDiagnosticsReport(summary = "Diagnostics unavailable")
    },
    private val onAssistantAsk: suspend (
        text: String?,
        audioBytes: ByteArray?,
        filename: String,
        mimeType: String,
        speakOnTv: Boolean,
        returnAudio: Boolean,
        includeScreen: Boolean
    ) -> AssistantReply = { _, _, _, _, _, _, _ ->
        AssistantReply(transcript = "", reply = "Assistant unavailable", error = "Assistant unavailable")
    },
    private val onAssistantListModels: suspend () -> Result<List<String>> = {
        Result.failure(UnsupportedOperationException("Model listing unavailable"))
    },
    private val onAssistantClear: () -> Unit = {},
    private val onReminderAdd: (
        streamId: String,
        channelName: String,
        showTitle: String,
        startTimeMs: Long,
        leadMinutes: Int
    ) -> ShowReminder = { sid, ch, title, startMs, lead ->
        ShowReminder(id = "mem", streamId = sid, channelName = ch, showTitle = title, startTimeMs = startMs, leadMinutes = lead)
    },
    private val onReminderDelete: (id: String) -> Boolean = { false },
    private val onLocalTtsDownload: suspend () -> Result<Unit> = {
        Result.failure(UnsupportedOperationException("Local TTS unavailable"))
    },
    private val onLocalTtsDelete: suspend () -> Unit = {},
    private val onLocalTtsTest: suspend (engine: String) -> Result<Pair<Int, Long>> = {
        Result.failure(UnsupportedOperationException("TTS test unavailable"))
    },
    private val onLocalLlmDownload: suspend (urlOverride: String?) -> Result<Unit> = {
        Result.failure(UnsupportedOperationException("Local LLM unavailable"))
    },
    private val onLocalLlmDelete: suspend () -> Unit = {},
    private val onLocalLlmStop: suspend () -> Unit = {},
    private val onLocalLlmTest: suspend () -> Result<LocalLlmTestResult> = {
        Result.failure(UnsupportedOperationException("Local LLM test unavailable"))
    },
    private val onLocalLlmDownloadMmproj: suspend (url: String) -> Result<Unit> = {
        Result.failure(UnsupportedOperationException("mmproj download unavailable"))
    },
    private val onLocalLlmDeleteMmproj: suspend () -> Unit = {},
    private val onGetSoul: () -> SoulProfile = { SoulProfile() },
    private val onSaveSoul: (markdown: String) -> Result<SoulProfile> = {
        Result.failure(UnsupportedOperationException("SOUL.md unavailable"))
    },
    private val onResetSoul: () -> SoulProfile = { SoulProfile() },
    private val onRecallHistory: (kind: String, query: String, minutes: Int) -> Result<JsonObject> = { _, _, _ ->
        Result.failure(UnsupportedOperationException("Session history unavailable"))
    },
    private val onOtaCheck: suspend () -> Result<OtaReleaseInfo> = {
        Result.failure(UnsupportedOperationException("OTA updates unavailable"))
    },
    private val onOtaInstall: suspend () -> Result<String> = {
        Result.failure(UnsupportedOperationException("OTA install unavailable"))
    },
    private val onListFeedback: () -> List<VoiceFeedbackEntry> = { emptyList() },
    private val onRateFeedback: (id: String, rating: String, tool: String, argsJson: String, reply: String) -> Result<VoiceFeedbackEntry> = { _, _, _, _, _ ->
        Result.failure(UnsupportedOperationException("Feedback store unavailable"))
    },
    private val onExportFeedbackJsonl: () -> String = { "" },
    private val onClearFeedback: () -> Unit = {},
    private val onRootHealth: suspend () -> SystemHealthSnapshot = { SystemHealthSnapshot() },
    private val onRootScreenshot: suspend () -> Result<ByteArray> = {
        Result.failure(UnsupportedOperationException("Screenshot unavailable"))
    },
    private val onRootScreenshotJpeg: suspend () -> Result<ByteArray> = {
        Result.failure(UnsupportedOperationException("JPEG screenshot unavailable"))
    },
    private val onFetchChannelLogo: suspend (streamId: String) -> Pair<ByteArray, String>? = { null },
    private val onRootCec: suspend (action: String) -> Result<String> = {
        Result.failure(UnsupportedOperationException("HDMI-CEC unavailable"))
    },
    private val onRootMaintenance: suspend (action: String, value: Int?) -> Result<String> = { _, _ ->
        Result.failure(UnsupportedOperationException("Root maintenance unavailable"))
    },
    private val onRootDns: suspend (hostname: String) -> Result<String> = {
        Result.failure(UnsupportedOperationException("Private DNS unavailable"))
    },
    private val onRootWifiCredentials: suspend () -> Result<List<SavedWifiCredential>> = {
        Result.failure(UnsupportedOperationException("Wi-Fi credentials unavailable"))
    },
    private val onRootMac: suspend (action: String, mac: String?) -> Result<String> = { _, _ ->
        Result.failure(UnsupportedOperationException("MAC spoofing unavailable"))
    },
    private val onListApps: () -> List<TvAppInfo> = { emptyList() },
    private val onLaunchApp: suspend (query: String) -> DeepLinkLaunchResult = {
        DeepLinkLaunchResult(ok = false, message = "App launching unavailable")
    },
    private val onOpenDeepLink: suspend (uri: String, packageName: String, action: String) -> DeepLinkLaunchResult = { _, _, _ ->
        DeepLinkLaunchResult(ok = false, message = "Deep links unavailable")
    },
    private val onListShortcuts: () -> List<DeepLinkShortcut> = { BuiltInAppDirectory.defaultShortcuts() },
    private val onUpsertShortcut: (name: String, uriTemplate: String, packageName: String, description: String, id: String?) -> Result<DeepLinkShortcut> = { _, _, _, _, _ ->
        Result.failure(UnsupportedOperationException("Shortcut store unavailable"))
    },
    private val onDeleteShortcut: (id: String) -> Boolean = { false },
    private val onRunShortcut: suspend (idOrName: String, params: Map<String, String>) -> DeepLinkLaunchResult = { _, _ ->
        DeepLinkLaunchResult(ok = false, message = "Shortcut execution unavailable")
    },
    private val onInspectAmazonBloat: suspend () -> Result<List<AmazonBloatApp>> = {
        Result.failure(UnsupportedOperationException("Amazon bloat inspection unavailable"))
    },
    private val onAmazonBloatAction: suspend (action: String) -> Result<String> = {
        Result.failure(UnsupportedOperationException("Amazon bloat trim unavailable"))
    },
    private val onTailscaleExitNode: suspend (nodeIdOrIp: String) -> Result<String> = {
        Result.failure(UnsupportedOperationException("Exit node control unavailable"))
    },
    private val onTailscaleDiscover: suspend () -> List<TailscaleServicePeer> = { emptyList() },
    private val onTailscaleRemoteAdb: suspend (enabled: Boolean) -> Result<String> = {
        Result.failure(UnsupportedOperationException("Remote ADB bridge unavailable"))
    },
    private val onTailscalePeerControl: suspend (peer: String, action: String, arg: String) -> Result<String> = { _, _, _ ->
        Result.failure(UnsupportedOperationException("Peer control unavailable"))
    },
    private val onTaildropList: suspend () -> List<TaildropWaitingFile> = { emptyList() },
    private val onTaildropReceive: suspend (name: String, autoApply: Boolean, installApk: Boolean) -> Result<String> = { _, _, _ ->
        Result.failure(UnsupportedOperationException("Taildrop unavailable"))
    },
    private val onTaildropDelete: suspend (name: String) -> Result<Unit> = {
        Result.failure(UnsupportedOperationException("Taildrop unavailable"))
    },
    private val onFindLiveSports: suspend (league: String, team: String, liveOnly: Boolean) -> List<SportsMatchSuggestion> = { _, _, _ -> emptyList() },
    private val onGetGameStats: suspend (query: String, league: String, eventId: String) -> GameStatsSummary? = { _, _, _ -> null },
    private val onSportsUpdatedAtMs: () -> Long = { 0L },
    private val onRefreshLiveSports: suspend () -> Int = { 0 },
    private val onCatchMeUp: suspend (query: String, minutes: Int, forceCloud: Boolean, localOnly: Boolean) -> CatchMeUpResult? = { _, _, _, _ -> null },
    private val onCrunchTimeAlerts: () -> List<CrunchTimeAlert> = { emptyList() },
    private val onListRoutines: () -> List<TvRoutine> = { emptyList() },
    private val onUpsertRoutine: (name: String, description: String, steps: List<RoutineStep>, id: String?) -> Result<TvRoutine> = { _, _, _, _ ->
        Result.failure(UnsupportedOperationException("Routines unavailable"))
    },
    private val onDeleteRoutine: (id: String) -> Boolean = { false },
    private val onRunRoutine: suspend (query: String) -> RoutineRunResult = { q ->
        RoutineRunResult(ok = false, routineId = "", routineName = q, stepSummaries = emptyList(), message = "Routines unavailable")
    },
    private val onPinnedScoreGames: () -> List<LiveSportsGame> = { emptyList() },
    private val onPinGameScore: suspend (query: String, action: String) -> Result<String> = { _, _ ->
        Result.failure(UnsupportedOperationException("Score pinning unavailable"))
    },
    private val onGetRecentCaptions: (seconds: Int) -> Pair<Boolean, String> = { false to "" },
    private val onSleepTimer: suspend (action: String, minutes: Int?, whenShowEnds: Boolean) -> Result<String> = { _, _, _ ->
        Result.failure(UnsupportedOperationException("Sleep timer unavailable"))
    },
    private val onSleepTimerInfo: () -> Pair<Long?, String> = { null to "" },
    private val onLoadLiveXRay: suspend (forceCloud: Boolean, localOnly: Boolean) -> XRayContextResult? = { _, _ -> null },
    private val onCurateTonight: suspend (mood: String, force: Boolean) -> CuratorResult? = { _, _ -> null },
    private val onPlayCuratorPick: (kind: String, targetId: String) -> Boolean = { _, _ -> false },
    private val onSearchCaptions: (query: String) -> Triple<List<CaptionSearchHit>, List<TimelineHighlight>, Pair<Int, Boolean>> = {
        Triple(emptyList(), emptyList(), 0 to false)
    },
    private val onJumpToCaptionPosition: (positionMs: Long, label: String?) -> Boolean = { _, _ -> false },
    private val onSeekPlayback: (positionMs: Long?, deltaMs: Long?, label: String?) -> Boolean = { pos, _, lbl ->
        if (pos != null) onJumpToCaptionPosition(pos, lbl) else false
    },
    private val onListWebhooks: (maskSecrets: Boolean) -> List<TvWebhook> = { emptyList() },
    private val onUpsertWebhook: (
        name: String,
        url: String,
        method: String,
        headers: Map<String, String>,
        bodyTemplate: String,
        description: String,
        id: String?
    ) -> Result<TvWebhook> = { _, _, _, _, _, _, _ ->
        Result.failure(UnsupportedOperationException("Webhooks unavailable"))
    },
    private val onDeleteWebhook: (id: String) -> Boolean = { false },
    private val onRunWebhook: suspend (nameOrId: String, payload: String) -> WebhookExecutionResult = { n, _ ->
        WebhookExecutionResult(ok = false, webhookId = "", webhookName = n, message = "Webhooks unavailable")
    },
    private val onListAutomations: () -> List<WatchAutomationRule> = { emptyList() },
    private val onUpsertAutomation: (
        name: String,
        triggerType: String,
        actionType: String,
        actionArg: String,
        cronExpr: String,
        intervalMinutes: Int,
        teamOrLeague: String,
        pointMargin: Int,
        oneShot: Boolean,
        enabled: Boolean,
        id: String?
    ) -> Result<WatchAutomationRule> = { _, _, _, _, _, _, _, _, _, _, _ ->
        Result.failure(UnsupportedOperationException("Automations unavailable"))
    },
    private val onToggleAutomation: (idOrName: String, enabled: Boolean) -> WatchAutomationRule? = { _, _ -> null },
    private val onDeleteAutomation: (idOrName: String) -> Boolean = { false },
    private val onRunAutomation: suspend (idOrName: String) -> Result<String> = {
        Result.failure(UnsupportedOperationException("Automations unavailable"))
    },
    private val onWebLookup: suspend (query: String, kind: String) -> WebLookupResult = { q, k ->
        WebLookupResult(ok = false, kind = k, title = q, summary = "Web lookup unavailable", source = "none")
    },
    private val onCastStatus: () -> CastReceiversStatus = { CastReceiversStatus() },
    private val onCastUrl: suspend (url: String, title: String, positionSec: Double, forcePlayer: Boolean) -> CastActionResult = { _, _, _, _ ->
        CastActionResult(ok = false, message = "Casting unavailable")
    },
    private val onCastUploadStream: (input: InputStream, contentLength: Long, fileName: String, contentType: String) -> CastActionResult = { _, _, _, _ ->
        CastActionResult(ok = false, message = "Cast upload unavailable")
    },
    private val onCastStop: () -> Unit = {},
    private val onSetCastReceivers: (airplayEnabled: Boolean?, dlnaEnabled: Boolean?) -> CastReceiversStatus = { _, _ ->
        CastReceiversStatus()
    },
    private val onServeCastMedia: (token: String) -> CachedCastMedia? = { null },
    private val dlnaHandlerProvider: () -> DlnaSoapHandler? = { null },
    private val onInstantReplay: (rewindSeconds: Int, captionSeconds: Int) -> Pair<Boolean, String> = { _, _ ->
        false to "Instant replay unavailable"
    },
    private val onLiveTranscript: (minutes: Int, limit: Int) -> LiveTranscriptSnapshot = { _, _ ->
        LiveTranscriptSnapshot()
    },
    private val onBounceStatus: () -> BounceStatusSnapshot = { BounceStatusSnapshot() },
    private val onBounceAction: (action: String, channelAId: String?, channelBId: String?, slot: String?, autoFlip: Boolean?) -> Pair<Boolean, String> = { _, _, _, _, _ ->
        false to "Commercial bounce unavailable"
    },
    private val onGetSpeedDial: () -> List<WebChannelSummary> = { emptyList() },
    private val onSetSpeedDial: (streamIds: List<String>) -> List<WebChannelSummary> = { emptyList() },
    private val onTuneChannelNumber: (number: String) -> Pair<Boolean, String> = {
        false to "Channel tuning unavailable"
    },
    private val onRemoteAudioControl: (action: String) -> Pair<Boolean, String> = {
        false to "Remote audio unavailable"
    }
) {
    private val json = Json { ignoreUnknownKeys = true }
    private var scope: CoroutineScope? = null
    private var acceptJob: Job? = null
    private var serverSocket: ServerSocket? = null
    private val activeSockets = ConcurrentHashMap.newKeySet<Socket>()

    @Volatile
    var port: Int = -1
        private set

    fun start(): Int {
        if (serverSocket != null && serverSocket?.isClosed == false && port > 0) {
            return port
        }
        val socket = bindSocket(preferredPorts)
            ?: throw IOException("Could not bind web settings server on ports $preferredPorts")
        serverSocket = socket
        port = socket.localPort

        val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val concurrencyGate = Semaphore(4)
        val audioStreamGate = Semaphore(2)
        val pendingGate = Semaphore(12)
        scope = serverScope
        acceptJob = serverScope.launch {
            while (isActive && !socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: SocketException) {
                    break
                } catch (e: IOException) {
                    if (socket.isClosed) break else continue
                }
                if (!pendingGate.tryAcquire()) {
                    runCatching { client.close() }
                    continue
                }
                launch {
                    activeSockets.add(client)
                    try {
                        handleClient(client, concurrencyGate, audioStreamGate)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: IOException) {
                        // Client closed or reset the socket (common on mobile Safari)
                    } catch (_: Exception) {
                        // Keep the server process alive on malformed/aborted connections
                    } finally {
                        activeSockets.remove(client)
                        runCatching { client.close() }
                        pendingGate.release()
                    }
                }
            }
        }
        return port
    }

    fun stop() {
        port = -1
        runCatching { serverSocket?.close() }
        serverSocket = null
        activeSockets.forEach { runCatching { it.close() } }
        activeSockets.clear()
        acceptJob?.cancel()
        acceptJob = null
        scope?.cancel()
        scope = null
    }

    private val webAssetCache = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()

    private fun loadWebResourceBytes(resourcePath: String): ByteArray? {
        webAssetCache[resourcePath]?.let { return it }
        val bytes = LocalWebSettingsServer::class.java.getResourceAsStream(resourcePath)?.use { it.readBytes() }
            ?: return null
        webAssetCache[resourcePath] = bytes
        return bytes
    }

    private fun buildManifestJson(appName: String): String = buildJsonObject {
        put("name", appName)
        put("short_name", appName.take(16))
        put("start_url", "/#remote")
        put("scope", "/")
        put("display", "standalone")
        put("background_color", "#0B0C0F")
        put("theme_color", "#0B0C0F")
        put("orientation", "any")
        put("icons", buildJsonArray {
            add(buildJsonObject {
                put("src", "/icon-192.png")
                put("sizes", "192x192")
                put("type", "image/png")
                put("purpose", "any maskable")
            })
            add(buildJsonObject {
                put("src", "/icon-512.png")
                put("sizes", "512x512")
                put("type", "image/png")
                put("purpose", "any maskable")
            })
        })
    }.toString()

    private fun bindSocket(range: IntRange): ServerSocket? {
        for (candidate in range) {
            val socket = runCatching {
                ServerSocket(candidate).apply { reuseAddress = true }
            }.getOrNull()
            if (socket != null) return socket
        }
        return null
    }

    private suspend fun handleClient(
        socket: Socket,
        concurrencyGate: Semaphore,
        audioStreamGate: Semaphore
    ) {
        concurrencyGate.acquire()
        var holdingConcurrency = true
        try {
        socket.use { client ->
            runCatching { client.soTimeout = 10_000 }
            val input = BufferedInputStream(client.getInputStream())
            val output = client.getOutputStream()

            val head = readHttpHeaders(input, output) ?: return
            val path = head.path.substringBefore('?')
            val isHead = head.method == "HEAD"
            val routeMethod = if (isHead) "GET" else head.method
            val originHeader = head.headers["origin"]
            val hostHeader = head.headers["host"]
            val allowedOrigin = sameOriginOrNull(originHeader, hostHeader)
            val configuredPin = settingsStore.readCurrent().webSettingsPin.trim()
            val providedPin = head.headers["x-xtream-pin"]?.trim()
                ?: parseQueryParams(head.path)["pin"]?.trim().orEmpty()
            val isAuthenticated = configuredPin.isEmpty() || providedPin == configuredPin

            if (path.startsWith("/api/") && path != "/api/auth/status" && routeMethod != "OPTIONS" && !isAuthenticated) {
                val errBody = buildJsonObject {
                    put("error", "PIN required")
                    put("pinRequired", true)
                }.toString()
                writeJson(output, 401, "Unauthorized", errBody, headOnly = isHead, allowOrigin = allowedOrigin)
                return
            }

            if (path.startsWith("/api/") && routeMethod != "OPTIONS" && !originHeader.isNullOrBlank() && allowedOrigin == null) {
                writeError(output, 403, "Forbidden", "Cross-origin API request rejected")
                return
            }

            // Long-lived raw ADTS AAC stream (Chrome / Firefox / Android fallback).
            // Release concurrencyGate immediately so Remote UI polling is never starved!
            if (routeMethod == "GET" && path == "/api/audio/live.aac") {
                if (isHead) {
                    writeResponse(
                        output = output,
                        code = 200,
                        reason = "OK",
                        contentType = "audio/aac",
                        body = ByteArray(0),
                        headOnly = true,
                        extraHeaders = mapOf("Cache-Control" to "no-store, no-cache"),
                        allowOrigin = allowedOrigin
                    )
                    return
                }
                if (!audioStreamGate.tryAcquire()) {
                    writeError(output, 503, "Service Unavailable", "Maximum audio stream listeners reached")
                    return
                }
                holdingConcurrency = false
                concurrencyGate.release()
                val queue = RemoteAudioStreamHub.subscribeRawAdts()
                try {
                    runCatching { client.soTimeout = 0 }
                    val hdr = buildString {
                        append("HTTP/1.1 200 OK\r\n")
                        append("Content-Type: audio/aac\r\n")
                        append("Cache-Control: no-store, no-cache\r\n")
                        append("Connection: close\r\n")
                        if (allowedOrigin != null) {
                            append("Access-Control-Allow-Origin: ").append(allowedOrigin).append("\r\n")
                        }
                        append("\r\n")
                    }
                    output.write(hdr.toByteArray(StandardCharsets.US_ASCII))
                    output.flush()
                    while (RemoteAudioStreamHub.isActive && RemoteAudioStreamHub.isRawSubscribed(queue)) {
                        val packet = queue.poll(500L, TimeUnit.MILLISECONDS) ?: continue
                        output.write(packet)
                        output.flush()
                    }
                } catch (_: Exception) {
                    // Client disconnected
                } finally {
                    RemoteAudioStreamHub.unsubscribeRawAdts(queue)
                    audioStreamGate.release()
                }
                return
            }

            // Streaming upload endpoint for phone videos (zero full-file RAM buffering)
            if (head.method == "POST" && path == "/api/cast/upload") {
                val contentLength = head.headers["content-length"]?.toLongOrNull() ?: 0L
                if (contentLength <= 0L || contentLength > CastMediaCache.MAX_UPLOAD_BYTES) {
                    writeError(
                        output,
                        if (contentLength > CastMediaCache.MAX_UPLOAD_BYTES) 413 else 400,
                        if (contentLength > CastMediaCache.MAX_UPLOAD_BYTES) "Payload Too Large" else "Bad Request",
                        "Upload must be between 1 byte and ${CastMediaCache.MAX_UPLOAD_BYTES / (1024L * 1024L)} MB"
                    )
                    return
                }
                runCatching { client.soTimeout = 60_000 }
                if (head.headers["expect"]?.equals("100-continue", ignoreCase = true) == true) {
                    output.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray(StandardCharsets.ISO_8859_1))
                    output.flush()
                }
                val rawName = head.headers["x-cast-filename"]
                    ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
                    ?.ifBlank { "Cast Video.mp4" }
                    ?: "Cast Video.mp4"
                val contentType = head.headers["content-type"].orEmpty()
                val res = onCastUploadStream(input, contentLength, rawName, contentType)
                val body = buildJsonObject {
                    put("ok", res.ok)
                    put("mode", res.mode)
                    put("title", res.title)
                    put("app", res.app)
                    put("message", res.message)
                }.toString()
                writeJson(output, if (res.ok) 200 else 400, if (res.ok) "OK" else "Bad Request", body, allowOrigin = allowedOrigin)
                return
            }

            // Token-protected loopback media server with HTTP Range (206) support for ExoPlayer
            if (routeMethod == "GET" && path.startsWith("/cast-media/")) {
                val token = path.removePrefix("/cast-media/").substringBefore('/').trim()
                val media = onServeCastMedia(token)
                if (media == null) {
                    writeError(output, 404, "Not Found", "Cast media not found")
                    return
                }
                serveCastMediaFile(output, media, head.headers["range"], headOnly = isHead)
                return
            }

            val request = readHttpBody(head, input, output) ?: return

            if (path.startsWith("/api/") &&
                (head.method == "POST" || head.method == "PATCH") &&
                request.body.isNotBlank() &&
                head.headers["content-type"]?.contains("application/json", ignoreCase = true) != true
            ) {
                writeError(output, 415, "Unsupported Media Type", "Expected Content-Type: application/json")
                return
            }

            try {
                when {
                    routeMethod == "OPTIONS" -> {
                        writeResponse(output, 204, "No Content", "text/plain; charset=utf-8", ByteArray(0), headOnly = isHead, allowOrigin = allowedOrigin)
                    }

                    routeMethod == "GET" && path == "/api/auth/status" -> {
                        val body = buildJsonObject {
                            put("pinRequired", configuredPin.isNotEmpty())
                            put("authenticated", isAuthenticated)
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead, allowOrigin = allowedOrigin)
                    }

                    routeMethod == "GET" && path == "/manifest.webmanifest" -> {
                        val appName = settingsStore.readCurrent().sidebarName.trim().ifBlank { "Xtream TV" }
                        val body = buildManifestJson(appName).toByteArray(StandardCharsets.UTF_8)
                        writeResponse(
                            output = output,
                            code = 200,
                            reason = "OK",
                            contentType = "application/manifest+json; charset=utf-8",
                            body = body,
                            headOnly = isHead,
                            extraHeaders = mapOf("Cache-Control" to "public, max-age=3600"),
                            allowOrigin = allowedOrigin
                        )
                    }

                    routeMethod == "GET" && (path == "/apple-touch-icon.png" || path == "/apple-touch-icon-precomposed.png") -> {
                        val bytes = loadWebResourceBytes("/web/apple-touch-icon.png")
                        if (bytes != null) {
                            writeResponse(output, 200, "OK", "image/png", bytes, headOnly = isHead, extraHeaders = mapOf("Cache-Control" to "public, max-age=604800"))
                        } else {
                            writeError(output, 404, "Not Found", "Icon missing")
                        }
                    }

                    routeMethod == "GET" && (path == "/icon-192.png" || path == "/favicon.ico") -> {
                        val bytes = loadWebResourceBytes("/web/icon-192.png")
                        if (bytes != null) {
                            writeResponse(output, 200, "OK", "image/png", bytes, headOnly = isHead, extraHeaders = mapOf("Cache-Control" to "public, max-age=604800"))
                        } else {
                            writeError(output, 404, "Not Found", "Icon missing")
                        }
                    }

                    routeMethod == "GET" && path == "/icon-512.png" -> {
                        val bytes = loadWebResourceBytes("/web/icon-512.png")
                        if (bytes != null) {
                            writeResponse(output, 200, "OK", "image/png", bytes, headOnly = isHead, extraHeaders = mapOf("Cache-Control" to "public, max-age=604800"))
                        } else {
                            writeError(output, 404, "Not Found", "Icon missing")
                        }
                    }

                    routeMethod == "GET" && (path == "/" || path == "/index.html") -> {
                        val settings = settingsStore.readCurrent()
                        val schemaJson = json.encodeToString(SettingsSchema.descriptors())
                        val stateObj = if (isAuthenticated) {
                            buildStateJson(settings, snapshotProvider())
                        } else {
                            buildJsonObject {
                                put("pinRequired", true)
                                put("settings", buildJsonObject {})
                            }
                        }
                        val html = WebSettingsHtml.render(schemaJson, stateObj.toString())
                        writeResponse(output, 200, "OK", "text/html; charset=utf-8", html.toByteArray(StandardCharsets.UTF_8), headOnly = isHead, allowOrigin = allowedOrigin)
                    }

                    routeMethod == "GET" && path == "/api/schema" -> {
                        val body = json.encodeToString(SettingsSchema.descriptors())
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    routeMethod == "GET" && path == "/api/settings" -> {
                        val settings = settingsStore.readCurrent()
                        writeJson(output, 200, "OK", buildStateJson(settings, snapshotProvider()).toString(), headOnly = isHead)
                    }

                    (routeMethod == "POST" || routeMethod == "PATCH") && path == "/api/settings" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val patch = try {
                            SettingsSchema.parsePatch(parsedObj)
                        } catch (e: IllegalArgumentException) {
                            writeError(output, 400, "Bad Request", e.message ?: "Invalid settings payload")
                            return
                        }
                        val updated = settingsStore.applyPatch(patch)
                        val accountsArr = parsedObj["accounts"] as? JsonArray
                        if (accountsArr != null) {
                            val parsedAccounts = accountsArr.mapNotNull { elem ->
                                runCatching { json.decodeFromJsonElement(XtreamAccount.serializer(), elem) }.getOrNull()
                            }
                            if (parsedAccounts.isNotEmpty()) {
                                onRestoreAccounts(parsedAccounts)
                            }
                        }
                        writeJson(output, 200, "OK", buildStateJson(updated, snapshotProvider()).toString())
                    }

                    request.method == "POST" && path == "/api/test-connection" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val current = settingsStore.readCurrent()
                        val serverUrl = parsedObj.stringOrNull("serverUrl") ?: current.serverUrl
                        val username = parsedObj.stringOrNull("username") ?: current.username
                        val password = parsedObj.stringOrNull("password") ?: current.password
                        val result = onTestConnection(serverUrl, username, password)
                        val body = buildJsonObject {
                            put("success", result.success)
                            put("normalizedUrl", result.normalizedUrl)
                            put("liveChannelCount", result.liveChannelCount)
                            put("vodMovieCount", result.vodMovieCount)
                            put("seriesCount", result.seriesCount)
                            put("message", result.message)
                        }.toString()
                        writeJson(output, 200, "OK", body)
                    }

                    request.method == "POST" && path == "/api/refresh" -> {
                        onRefreshCatalog()
                        writeJson(output, 200, "OK", buildJsonObject { put("ok", true) }.toString())
                    }

                    request.method == "POST" && path == "/api/tailscale" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val action = parsedObj.stringOrNull("action").orEmpty().lowercase()
                        if (action !in setOf("connect", "disconnect", "logout", "auth_key")) {
                            writeError(output, 400, "Bad Request", "Invalid tailscale action '$action'")
                            return
                        }
                        val authKey = parsedObj.stringOrNull("authKey")
                        onTailscaleAction(action, authKey)
                        val body = buildJsonObject {
                            put("ok", true)
                            put("tailscale", tailscaleToJson(snapshotProvider().tailscale))
                        }.toString()
                        writeJson(output, 200, "OK", body)
                    }

                    routeMethod == "GET" && path == "/api/tailscale/status" -> {
                        writeJson(output, 200, "OK", buildJsonObject {
                            put("ok", true)
                            put("tailscale", tailscaleToJson(snapshotProvider().tailscale))
                        }.toString(), headOnly = isHead)
                    }

                    request.method == "POST" && path == "/api/tailscale/exit-node" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val node = parsedObj.stringOrNull("exitNode").orEmpty()
                        onTailscaleExitNode(node).onSuccess { msg ->
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("message", msg)
                                put("tailscale", tailscaleToJson(snapshotProvider().tailscale))
                            }.toString())
                        }.onFailure { err ->
                            writeError(output, 500, "Internal Server Error", err.message ?: "Exit node update failed")
                        }
                    }

                    request.method == "POST" && path == "/api/tailscale/discover" -> {
                        val services = onTailscaleDiscover()
                        writeJson(output, 200, "OK", buildJsonObject {
                            put("ok", true)
                            put("count", services.size)
                            put("services", servicesToJsonArray(services))
                            put("tailscale", tailscaleToJson(snapshotProvider().tailscale))
                        }.toString())
                    }

                    request.method == "POST" && path == "/api/tailscale/remote-adb" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val enabled = (parsedObj["enabled"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull()
                        if (enabled == null) {
                            writeError(output, 400, "Bad Request", "Boolean field 'enabled' is required")
                            return
                        }
                        onTailscaleRemoteAdb(enabled).onSuccess { msg ->
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("message", msg)
                                put("tailscale", tailscaleToJson(snapshotProvider().tailscale))
                            }.toString())
                        }.onFailure { err ->
                            writeError(output, 500, "Internal Server Error", err.message ?: "Remote ADB toggle failed")
                        }
                    }

                    request.method == "POST" && path == "/api/tailscale/peers/control" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val peer = parsedObj.stringOrNull("peer").orEmpty().trim()
                        val action = parsedObj.stringOrNull("action").orEmpty().trim().lowercase()
                        val arg = parsedObj.stringOrNull("arg").orEmpty()
                        if (peer.isBlank() || action.isBlank()) {
                            writeError(output, 400, "Bad Request", "'peer' and 'action' are required")
                            return
                        }
                        onTailscalePeerControl(peer, action, arg).onSuccess { msg ->
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("message", msg)
                            }.toString())
                        }.onFailure { err ->
                            val code = if (err is IllegalArgumentException) 400 else 502
                            writeError(output, code, if (code == 400) "Bad Request" else "Bad Gateway", err.message ?: "Peer control failed")
                        }
                    }

                    routeMethod == "GET" && path == "/api/tailscale/taildrop" -> {
                        val files = onTaildropList()
                        writeJson(output, 200, "OK", buildJsonObject {
                            put("ok", true)
                            put("files", taildropToJsonArray(files))
                        }.toString(), headOnly = isHead)
                    }

                    request.method == "POST" && path == "/api/tailscale/taildrop/receive" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val name = parsedObj.stringOrNull("name").orEmpty().trim()
                        if (name.isBlank()) {
                            writeError(output, 400, "Bad Request", "Field 'name' is required")
                            return
                        }
                        val autoApply = (parsedObj["autoApply"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false
                        val installApk = (parsedObj["installApk"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false
                        onTaildropReceive(name, autoApply, installApk).onSuccess { msg ->
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("message", msg)
                                put("tailscale", tailscaleToJson(snapshotProvider().tailscale))
                            }.toString())
                        }.onFailure { err ->
                            writeError(output, 500, "Internal Server Error", err.message ?: "Taildrop receive failed")
                        }
                    }

                    request.method == "POST" && path == "/api/tailscale/taildrop/delete" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val name = parsedObj.stringOrNull("name").orEmpty().trim()
                        if (name.isBlank()) {
                            writeError(output, 400, "Bad Request", "Field 'name' is required")
                            return
                        }
                        onTaildropDelete(name).onSuccess {
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("tailscale", tailscaleToJson(snapshotProvider().tailscale))
                            }.toString())
                        }.onFailure { err ->
                            writeError(output, 500, "Internal Server Error", err.message ?: "Taildrop delete failed")
                        }
                    }

                    routeMethod == "GET" && path == "/api/remote/status" -> {
                        val np = currentNowPlaying()
                        val body = buildJsonObject {
                            put("nowPlaying", nowPlayingToJson(np))
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead, allowOrigin = allowedOrigin)
                    }

                    request.method == "POST" && path == "/api/remote" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val rawAction = parsedObj.stringOrNull("action").orEmpty()
                        val action = RemoteAction.fromApiName(rawAction)
                        if (action == null) {
                            writeError(output, 400, "Bad Request", "Invalid remote action '$rawAction'")
                            return
                        }
                        val text = parsedObj.stringOrNull("text")
                        if (action == RemoteAction.TYPE_TEXT && text.isNullOrEmpty()) {
                            writeError(output, 400, "Bad Request", "Field 'text' is required for type_text")
                            return
                        }
                        onRemoteCommand(RemoteCommand(action = action, text = text))
                        val body = buildJsonObject {
                            put("ok", true)
                            put("action", action.apiName)
                            put("nowPlaying", nowPlayingToJson(currentNowPlaying()))
                        }.toString()
                        writeJson(output, 200, "OK", body)
                    }

                    request.method == "POST" && path == "/api/remote/seek" -> {
                        val parsedObj = runCatching { json.parseToJsonElement(request.body).jsonObject }.getOrNull()
                        val posMs = parsedObj?.get("positionMs")?.let { elem ->
                            runCatching { (elem as? JsonPrimitive)?.content?.toLongOrNull() }.getOrNull()
                        }
                        val deltaMs = parsedObj?.get("deltaMs")?.let { elem ->
                            runCatching { (elem as? JsonPrimitive)?.content?.toLongOrNull() }.getOrNull()
                        }
                        val label = parsedObj?.stringOrNull("label")
                        if ((posMs == null || posMs < 0L) && deltaMs == null) {
                            writeError(output, 400, "Bad Request", "Provide non-negative positionMs or deltaMs")
                        } else if (onSeekPlayback(posMs, deltaMs, label)) {
                            val body = buildJsonObject {
                                put("ok", true)
                                put("nowPlaying", nowPlayingToJson(currentNowPlaying()))
                            }.toString()
                            writeJson(output, 200, "OK", body)
                        } else {
                            writeError(output, 409, "Conflict", "No active seekable player")
                        }
                    }

                    routeMethod == "GET" && path == "/api/channels" -> {
                        val params = parseQueryParams(request.path)
                        val query = params["q"].orEmpty().trim()
                        val categoryFilter = params["category"].orEmpty().trim()
                        val favOnly = params["favorites"] == "1" || params["favorites"].equals("true", ignoreCase = true)
                        val catchUpOnly = params["catchup"] == "1" || params["catchup"].equals("true", ignoreCase = true)
                        val snap = snapshotProvider()
                        val matched = snap.liveChannels.filter { ch ->
                            val matchesCat = categoryFilter.isBlank() || categoryFilter == "all" || ch.categoryId == categoryFilter
                            val matchesFav = !favOnly || ch.isFavorite
                            val matchesCu = !catchUpOnly || ch.hasCatchUp
                            val matchesQ = query.isBlank() ||
                                ch.name.contains(query, ignoreCase = true) ||
                                ch.number.contains(query, ignoreCase = true) ||
                                ch.currentProgramTitle.contains(query, ignoreCase = true)
                            matchesCat && matchesFav && matchesCu && matchesQ
                        }
                        val body = buildJsonObject {
                            put("total", matched.size)
                            put("categories", buildJsonArray {
                                snap.liveCategories.forEach { cat ->
                                    add(buildJsonObject {
                                        put("id", cat.id)
                                        put("name", cat.name)
                                    })
                                }
                            })
                            put("channels", buildJsonArray {
                                matched.take(MAX_CHANNEL_RESULTS).forEach { ch ->
                                    add(buildJsonObject {
                                        put("streamId", ch.streamId)
                                        put("number", ch.number)
                                        put("name", ch.name)
                                        put("categoryId", ch.categoryId)
                                        put("categoryName", ch.categoryName)
                                        put("hasCatchUp", ch.hasCatchUp)
                                        put("isFavorite", ch.isFavorite)
                                        put("currentProgramTitle", ch.currentProgramTitle)
                                        put("remainingMinutes", ch.remainingMinutes ?: -1)
                                        put("logoUrl", if (ch.hasLogo) "/api/channels/logo?streamId=${ch.streamId}" else "")
                                        put("accountId", ch.accountId)
                                        put("accountLabel", ch.accountLabel)
                                    })
                                }
                            })
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    routeMethod == "GET" && path == "/api/channels/logo" -> {
                        val streamId = parseQueryParams(request.path)["streamId"].orEmpty().trim()
                        if (streamId.isBlank()) {
                            writeError(output, 400, "Bad Request", "Query parameter 'streamId' is required")
                            return
                        }
                        val logo = onFetchChannelLogo(streamId)
                        if (logo == null) {
                            writeError(output, 404, "Not Found", "Logo not available for stream '$streamId'")
                            return
                        }
                        writeResponse(
                            output = output,
                            code = 200,
                            reason = "OK",
                            contentType = logo.second,
                            body = logo.first,
                            headOnly = isHead,
                            extraHeaders = mapOf("Cache-Control" to "public, max-age=86400")
                        )
                    }

                    request.method == "POST" && path == "/api/channels/tune" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val streamId = parsedObj.stringOrNull("streamId").orEmpty().trim()
                        val action = parsedObj.stringOrNull("action").orEmpty().trim().lowercase().ifBlank { "live" }
                        if (streamId.isBlank()) {
                            writeError(output, 400, "Bad Request", "Field 'streamId' is required")
                            return
                        }
                        if (action !in setOf("live", "restart", "favorite")) {
                            writeError(output, 400, "Bad Request", "Invalid channel action '$action'")
                            return
                        }
                        val ok = onChannelAction(streamId, action)
                        if (!ok) {
                            writeError(output, 404, "Not Found", "Channel '$streamId' not found")
                            return
                        }
                        val body = buildJsonObject {
                            put("ok", true)
                            put("streamId", streamId)
                            put("action", action)
                            put("nowPlaying", nowPlayingToJson(currentNowPlaying()))
                        }.toString()
                        writeJson(output, 200, "OK", body)
                    }

                    routeMethod == "GET" && path == "/api/wifi" -> {
                        val body = wifiToJson(snapshotProvider().wifiState).toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    request.method == "POST" && path == "/api/wifi" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val action = parsedObj.stringOrNull("action").orEmpty().trim().lowercase()
                        if (action !in setOf("scan", "connect", "forget", "open_portal", "open_system", "try_travel_fallback")) {
                            writeError(output, 400, "Bad Request", "Invalid wifi action '$action'")
                            return
                        }
                        val ssid = parsedObj.stringOrNull("ssid")
                        val secRaw = parsedObj.stringOrNull("security").orEmpty().uppercase()
                        val security = WifiSecurityType.entries.firstOrNull { it.name == secRaw } ?: WifiSecurityType.WPA2
                        val passphrase = parsedObj.stringOrNull("passphrase")
                        val networkId = (parsedObj["networkId"] as? JsonPrimitive)?.content?.toIntOrNull()
                        val result = onWifiAction(action, ssid, security, passphrase, networkId)
                        result.onSuccess { msg ->
                            val body = buildJsonObject {
                                put("ok", true)
                                put("message", msg)
                                put("wifi", wifiToJson(snapshotProvider().wifiState))
                            }.toString()
                            writeJson(output, 200, "OK", body)
                        }.onFailure { err ->
                            val code = if (err is IllegalArgumentException) 400 else 500
                            val reason = if (code == 400) "Bad Request" else "Internal Server Error"
                            writeError(output, code, reason, err.message ?: "Wi-Fi action failed")
                        }
                    }

                    routeMethod == "GET" && path == "/api/diagnostics" -> {
                        val report = snapshotProvider().diagnostics
                        val body = if (report != null) {
                            diagnosticsToJson(report).toString()
                        } else {
                            buildJsonObject {
                                put("summary", "Not run yet")
                                put("timestampMs", 0L)
                                put("steps", buildJsonArray {})
                            }.toString()
                        }
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    request.method == "POST" && path == "/api/diagnostics" -> {
                        val report = onRunDiagnostics()
                        writeJson(output, 200, "OK", diagnosticsToJson(report).toString())
                    }

                    routeMethod == "GET" && path == "/api/assistant/status" -> {
                        val snap = snapshotProvider()
                        val body = buildJsonObject {
                            put("assistant", assistantStateToJson(snap.assistantState))
                            put("reminders", remindersToJsonArray(snap.reminders))
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    routeMethod == "GET" && path == "/api/assistant/models" -> {
                        onAssistantListModels().onSuccess { models ->
                            val body = buildJsonObject {
                                put("ok", true)
                                put("models", buildJsonArray { models.forEach { add(JsonPrimitive(it)) } })
                            }.toString()
                            writeJson(output, 200, "OK", body, headOnly = isHead)
                        }.onFailure { err ->
                            writeError(output, 502, "Bad Gateway", err.message ?: "Failed to fetch models")
                        }
                    }

                    request.method == "POST" && path == "/api/assistant/ask" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val text = parsedObj.stringOrNull("text")?.trim().orEmpty()
                        val audioB64 = parsedObj.stringOrNull("audioBase64")?.trim().orEmpty()
                        if (text.isBlank() && audioB64.isBlank()) {
                            writeError(output, 400, "Bad Request", "Provide either 'text' or 'audioBase64'")
                            return
                        }
                        val audioBytes = if (audioB64.isNotBlank()) {
                            try {
                                Base64.getDecoder().decode(audioB64)
                            } catch (_: Exception) {
                                writeError(output, 400, "Bad Request", "Invalid base64 in 'audioBase64'")
                                return
                            }
                        } else null
                        val filename = parsedObj.stringOrNull("filename")?.ifBlank { "voice.wav" } ?: "voice.wav"
                        val mimeType = parsedObj.stringOrNull("mimeType")?.ifBlank { "audio/wav" } ?: "audio/wav"
                        val speakOnTv = (parsedObj["speakOnTv"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: true
                        val returnAudio = (parsedObj["returnAudio"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false
                        val includeScreen = (parsedObj["includeScreen"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false
                        val reply = onAssistantAsk(
                            text.ifBlank { null },
                            audioBytes,
                            filename,
                            mimeType,
                            speakOnTv,
                            returnAudio,
                            includeScreen
                        )
                        val body = buildJsonObject {
                            put("ok", reply.error == null)
                            put("transcript", reply.transcript)
                            put("reply", reply.reply)
                            reply.error?.let { put("error", it) }
                            if (reply.routingSource.isNotBlank()) put("routingSource", reply.routingSource)
                            if (reply.routingReason.isNotBlank()) put("routingReason", reply.routingReason)
                            put("actions", buildJsonArray {
                                reply.actions.forEach { a ->
                                    add(buildJsonObject {
                                        put("tool", a.tool)
                                        put("summary", a.summary)
                                    })
                                }
                            })
                            if (returnAudio && reply.audioMp3 != null) {
                                put("audioBase64", Base64.getEncoder().encodeToString(reply.audioMp3))
                                put("audioMimeType", reply.audioMimeType)
                            }
                            put("reminders", remindersToJsonArray(snapshotProvider().reminders))
                        }.toString()
                        writeJson(output, if (reply.error == null) 200 else 502, if (reply.error == null) "OK" else "Bad Gateway", body)
                    }

                    request.method == "POST" && path == "/api/assistant/clear" -> {
                        onAssistantClear()
                        writeJson(output, 200, "OK", buildJsonObject { put("ok", true) }.toString())
                    }

                    request.method == "POST" && path == "/api/assistant/tts/download" -> {
                        onLocalTtsDownload().onSuccess {
                            val body = buildJsonObject {
                                put("ok", true)
                                put("localTts", localTtsStateToJson(snapshotProvider().assistantState.localTtsState))
                            }.toString()
                            writeJson(output, 200, "OK", body)
                        }.onFailure { err ->
                            writeError(output, 500, "Internal Server Error", err.message ?: "Failed to download Piper TTS")
                        }
                    }

                    request.method == "POST" && path == "/api/assistant/tts/delete" -> {
                        onLocalTtsDelete()
                        val body = buildJsonObject {
                            put("ok", true)
                            put("localTts", localTtsStateToJson(snapshotProvider().assistantState.localTtsState))
                        }.toString()
                        writeJson(output, 200, "OK", body)
                    }

                    request.method == "POST" && path == "/api/assistant/tts/test" -> {
                        val parsedObj = runCatching { json.parseToJsonElement(request.body).jsonObject }.getOrNull()
                        val engine = parsedObj?.stringOrNull("engine")?.trim()?.ifBlank { "on-device" } ?: "on-device"
                        onLocalTtsTest(engine).onSuccess { (bytes, durationMs) ->
                            val body = buildJsonObject {
                                put("ok", true)
                                put("engine", engine)
                                put("bytes", bytes)
                                put("durationMs", durationMs)
                            }.toString()
                            writeJson(output, 200, "OK", body)
                        }.onFailure { err ->
                            writeError(output, 500, "Internal Server Error", err.message ?: "TTS synthesis failed")
                        }
                    }

                    request.method == "POST" && path == "/api/assistant/llm/download" -> {
                        val parsedObj = runCatching { json.parseToJsonElement(request.body).jsonObject }.getOrNull()
                        val urlOverride = parsedObj?.stringOrNull("url")
                        onLocalLlmDownload(urlOverride).onSuccess {
                            val body = buildJsonObject {
                                put("ok", true)
                                put("localLlm", localLlmStateToJson(snapshotProvider().assistantState.localLlmState))
                            }.toString()
                            writeJson(output, 200, "OK", body)
                        }.onFailure { err ->
                            writeError(output, 500, "Internal Server Error", err.message ?: "Failed to download local LLM GGUF")
                        }
                    }

                    request.method == "POST" && path == "/api/assistant/llm/delete" -> {
                        onLocalLlmDelete()
                        val body = buildJsonObject {
                            put("ok", true)
                            put("localLlm", localLlmStateToJson(snapshotProvider().assistantState.localLlmState))
                        }.toString()
                        writeJson(output, 200, "OK", body)
                    }

                    request.method == "POST" && path == "/api/assistant/local-llm/mmproj-download" -> {
                        val parsedObj = runCatching { json.parseToJsonElement(request.body).jsonObject }.getOrNull()
                        val url = parsedObj?.stringOrNull("url").orEmpty()
                        onLocalLlmDownloadMmproj(url).onSuccess {
                            val body = buildJsonObject {
                                put("ok", true)
                                put("localLlm", localLlmStateToJson(snapshotProvider().assistantState.localLlmState))
                            }.toString()
                            writeJson(output, 200, "OK", body)
                        }.onFailure { err ->
                            writeError(output, 400, "Bad Request", err.message ?: "Failed to download mmproj")
                        }
                    }

                    request.method == "POST" && path == "/api/assistant/local-llm/mmproj-delete" -> {
                        onLocalLlmDeleteMmproj()
                        val body = buildJsonObject {
                            put("ok", true)
                            put("localLlm", localLlmStateToJson(snapshotProvider().assistantState.localLlmState))
                        }.toString()
                        writeJson(output, 200, "OK", body)
                    }

                    routeMethod == "GET" && path == "/api/harness/soul" -> {
                        val profile = onGetSoul()
                        val raw = profile.rawMarkdown
                        val body = buildJsonObject {
                            put("ok", true)
                            put("markdown", raw)
                            put("charCount", raw.length)
                            put("approxTokens", (raw.length + 3) / 4)
                            put("compactDigest", profile.toCompactDigest(340))
                            put("parsed", buildJsonObject {
                                put("vibe", profile.vibe)
                                put("favoriteTeams", buildJsonArray { profile.favoriteTeams.forEach { add(JsonPrimitive(it)) } })
                                put("favoriteLeagues", buildJsonArray { profile.favoriteLeagues.forEach { add(JsonPrimitive(it)) } })
                                put("preferredChannels", buildJsonArray { profile.preferredChannels.forEach { add(JsonPrimitive(it)) } })
                                put("viewingTaste", buildJsonArray { profile.viewingTaste.forEach { add(JsonPrimitive(it)) } })
                                put("dislikes", buildJsonArray { profile.dislikes.forEach { add(JsonPrimitive(it)) } })
                                put("spoilerNotes", buildJsonArray { profile.spoilerNotes.forEach { add(JsonPrimitive(it)) } })
                                put("curatorGuidance", buildJsonArray { profile.curatorGuidance.forEach { add(JsonPrimitive(it)) } })
                            })
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    request.method == "POST" && path == "/api/harness/soul" -> {
                        val obj = runCatching { json.parseToJsonElement(request.body).jsonObject }.getOrNull()
                        val doReset = (obj?.get("reset") as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false
                        val res = if (doReset) {
                            Result.success(onResetSoul())
                        } else {
                            onSaveSoul(obj?.stringOrNull("markdown").orEmpty())
                        }
                        res.onSuccess { profile ->
                            val raw = profile.rawMarkdown
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("markdown", raw)
                                put("charCount", raw.length)
                                put("approxTokens", (raw.length + 3) / 4)
                                put("compactDigest", profile.toCompactDigest(340))
                                put("favoriteTeams", buildJsonArray { profile.favoriteTeams.forEach { add(JsonPrimitive(it)) } })
                                put("favoriteLeagues", buildJsonArray { profile.favoriteLeagues.forEach { add(JsonPrimitive(it)) } })
                                put("curatorGuidance", buildJsonArray { profile.curatorGuidance.forEach { add(JsonPrimitive(it)) } })
                            }.toString())
                        }.onFailure { err ->
                            writeError(output, 400, "Bad Request", err.message ?: "Failed to save SOUL.md")
                        }
                    }

                    request.method == "POST" && path == "/api/assistant/llm/stop" -> {
                        onLocalLlmStop()
                        val body = buildJsonObject {
                            put("ok", true)
                            put("localLlm", localLlmStateToJson(snapshotProvider().assistantState.localLlmState))
                        }.toString()
                        writeJson(output, 200, "OK", body)
                    }

                    request.method == "POST" && path == "/api/assistant/llm/test" -> {
                        onLocalLlmTest().onSuccess { res ->
                            val body = buildJsonObject {
                                put("ok", true)
                                put("reply", res.reply)
                                put("toolCalls", buildJsonArray { res.toolCalls.forEach { add(JsonPrimitive(it)) } })
                                put("durationMs", res.durationMs)
                                if (res.telemetry.isNotBlank()) put("telemetry", res.telemetry)
                            }.toString()
                            writeJson(output, 200, "OK", body)
                        }.onFailure { err ->
                            writeError(output, 500, "Internal Server Error", err.message ?: "Local LLM test failed")
                        }
                    }

                    request.method == "POST" && path == "/api/ai/smart-recap" -> {
                        val parsedObj = runCatching { json.parseToJsonElement(request.body).jsonObject }.getOrNull()
                        val localOnly = parsedObj?.get("localOnly")?.let { elem ->
                            runCatching { (elem as? JsonPrimitive)?.content?.toBooleanStrictOrNull() }.getOrNull()
                        } ?: false
                        val forceCloud = !localOnly && (parsedObj?.get("force")?.let { elem ->
                            runCatching { (elem as? JsonPrimitive)?.content?.toBooleanStrictOrNull() }.getOrNull()
                        } ?: false)
                        val query = parsedObj?.get("query")?.let { elem ->
                            runCatching { (elem as? JsonPrimitive)?.content }.getOrNull()
                        }.orEmpty()
                        val minutes = (parsedObj?.get("minutes")?.let { elem ->
                            runCatching { (elem as? JsonPrimitive)?.content?.toIntOrNull() }.getOrNull()
                        } ?: 5).coerceIn(1, 10)
                        val recap = onCatchMeUp(query, minutes, forceCloud, localOnly)
                        if (recap == null) {
                            writeError(output, 503, "Service Unavailable", "Smart Recap unavailable")
                        } else {
                            val body = buildJsonObject {
                                put("ok", true)
                                put("headline", recap.headline)
                                put("subtitle", recap.subtitle)
                                put("summary", recap.summary)
                                put("source", recap.source)
                                put("usedLlm", recap.usedLlm)
                                put("generatedAtMs", recap.generatedAtMs)
                                put("hasFrame", recap.hasFrame)
                                recap.thumbnailDataUrl?.let { put("thumbnailDataUrl", it) }
                                put("bullets", buildJsonArray { recap.bullets.forEach { add(JsonPrimitive(it)) } })
                                put("entities", buildJsonArray {
                                    recap.entities.forEach { e ->
                                        add(buildJsonObject {
                                            put("name", e.name)
                                            put("detail", e.detail)
                                        })
                                    }
                                })
                            }.toString()
                            writeJson(output, 200, "OK", body)
                        }
                    }

                    request.method == "POST" && path == "/api/ai/xray" -> {
                        val parsedObj = runCatching { json.parseToJsonElement(request.body).jsonObject }.getOrNull()
                        val localOnly = parsedObj?.get("localOnly")?.let { elem ->
                            runCatching { (elem as? JsonPrimitive)?.content?.toBooleanStrictOrNull() }.getOrNull()
                        } ?: false
                        val forceCloud = !localOnly && (parsedObj?.get("force")?.let { elem ->
                            runCatching { (elem as? JsonPrimitive)?.content?.toBooleanStrictOrNull() }.getOrNull()
                        } ?: false)
                        val res = onLoadLiveXRay(forceCloud, localOnly)
                        if (res == null) {
                            writeError(output, 503, "Service Unavailable", "X-Ray unavailable")
                        } else {
                            val body = buildJsonObject {
                                put("ok", true)
                                put("title", res.title)
                                put("subtitle", res.subtitle)
                                put("summary", res.summary)
                                put("source", res.source)
                                put("usedLlm", res.usedLlm)
                                put("generatedAtMs", res.generatedAtMs)
                                put("hasFrame", res.hasFrame)
                                res.thumbnailDataUrl?.let { put("thumbnailDataUrl", it) }
                                put("entities", buildJsonArray {
                                    res.entities.forEach { e ->
                                        add(buildJsonObject {
                                            put("name", e.name)
                                            put("detail", e.detail)
                                        })
                                    }
                                })
                            }.toString()
                            writeJson(output, 200, "OK", body)
                        }
                    }

                    request.method == "POST" && path == "/api/ai/curate" -> {
                        val parsedObj = runCatching { json.parseToJsonElement(request.body).jsonObject }.getOrNull()
                        val mood = parsedObj?.stringOrNull("mood").orEmpty()
                        val force = parsedObj?.get("force")?.let { elem ->
                            runCatching { (elem as? JsonPrimitive)?.content?.toBooleanStrictOrNull() }.getOrNull()
                        } ?: false
                        val res = onCurateTonight(mood, force)
                        if (res == null) {
                            writeError(output, 503, "Service Unavailable", "Curator unavailable")
                        } else {
                            val body = buildJsonObject {
                                put("ok", true)
                                put("headline", res.headline)
                                put("mood", res.mood)
                                put("source", res.source)
                                put("usedLlm", res.usedLlm)
                                put("generatedAtMs", res.generatedAtMs)
                                put("picks", buildJsonArray {
                                    res.picks.forEach { p ->
                                        add(buildJsonObject {
                                            put("title", p.title)
                                            put("subtitle", p.subtitle)
                                            put("reason", p.reason)
                                            put("kind", p.kind)
                                            put("targetId", p.targetId)
                                            put("badge", p.badge)
                                        })
                                    }
                                })
                            }.toString()
                            writeJson(output, 200, "OK", body)
                        }
                    }

                    request.method == "POST" && path == "/api/ai/curate/play" -> {
                        val parsedObj = runCatching { json.parseToJsonElement(request.body).jsonObject }.getOrNull()
                        val kind = parsedObj?.stringOrNull("kind").orEmpty()
                        val targetId = parsedObj?.stringOrNull("targetId").orEmpty()
                        if (kind.isBlank() || targetId.isBlank()) {
                            writeError(output, 400, "Bad Request", "Missing kind or targetId")
                        } else if (onPlayCuratorPick(kind, targetId)) {
                            writeJson(output, 200, "OK", """{"ok":true}""")
                        } else {
                            writeError(output, 404, "Not Found", "Item not found: $kind/$targetId")
                        }
                    }

                    routeMethod == "GET" && path == "/api/captions/search" -> {
                        val q = parseQueryParams(request.path)["q"].orEmpty()
                        val (hits, highlights, meta) = onSearchCaptions(q)
                        val body = buildJsonObject {
                            put("ok", true)
                            put("query", q)
                            put("cueCount", meta.first)
                            put("seekable", meta.second)
                            put("hits", buildJsonArray {
                                hits.forEach { h ->
                                    add(buildJsonObject {
                                        put("startMs", h.startMs)
                                        put("endMs", h.endMs)
                                        put("text", h.text)
                                        put("score", h.score)
                                        put("seekable", h.seekable)
                                        if (h.timestampMs > 0L) put("timestampMs", h.timestampMs)
                                        if (h.channelName.isNotBlank()) put("channelName", h.channelName)
                                        if (h.streamId.isNotBlank()) put("streamId", h.streamId)
                                    })
                                }
                            })
                            put("highlights", buildJsonArray {
                                highlights.forEach { hl ->
                                    add(buildJsonObject {
                                        put("timestampMs", hl.timestampMs)
                                        put("label", hl.label)
                                        put("kind", hl.kind.name)
                                    })
                                }
                            })
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    request.method == "POST" && path == "/api/captions/jump" -> {
                        val parsedObj = runCatching { json.parseToJsonElement(request.body).jsonObject }.getOrNull()
                        val posMs = parsedObj?.get("positionMs")?.let { elem ->
                            runCatching { (elem as? JsonPrimitive)?.content?.toLongOrNull() }.getOrNull()
                        }
                        val label = parsedObj?.stringOrNull("label")
                        if (posMs == null || posMs < 0L) {
                            writeError(output, 400, "Bad Request", "Missing valid positionMs")
                        } else if (onJumpToCaptionPosition(posMs, label)) {
                            writeJson(output, 200, "OK", """{"ok":true,"positionMs":$posMs}""")
                        } else {
                            writeError(output, 409, "Conflict", "No active seekable player")
                        }
                    }

                    routeMethod == "GET" && path == "/api/harness/webhooks" -> {
                        val list = onListWebhooks(true)
                        val body = buildJsonObject {
                            put("ok", true)
                            put("count", list.size)
                            put("webhooks", buildJsonArray {
                                list.forEach { wh ->
                                    add(buildJsonObject {
                                        put("id", wh.id)
                                        put("name", wh.name)
                                        put("url", wh.url)
                                        put("method", wh.method)
                                        put("bodyTemplate", wh.bodyTemplate)
                                        put("description", wh.description)
                                        put("headers", buildJsonObject {
                                            wh.headers.forEach { (k, v) -> put(k, v) }
                                        })
                                    })
                                }
                            })
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    request.method == "POST" && path == "/api/harness/webhooks" -> {
                        val parsedObj = runCatching { json.parseToJsonElement(request.body).jsonObject }.getOrNull()
                        val name = parsedObj?.stringOrNull("name").orEmpty()
                        val url = parsedObj?.stringOrNull("url").orEmpty()
                        val method = parsedObj?.stringOrNull("method").orEmpty().ifBlank { "POST" }
                        val bodyTemplate = parsedObj?.stringOrNull("bodyTemplate").orEmpty()
                        val description = parsedObj?.stringOrNull("description").orEmpty()
                        val id = parsedObj?.stringOrNull("id")
                        val headers = parsedObj?.get("headers")?.let { hElem ->
                            runCatching {
                                hElem.jsonObject.entries.associate { (k, v) ->
                                    k to ((v as? JsonPrimitive)?.content.orEmpty())
                                }
                            }.getOrDefault(emptyMap())
                        } ?: emptyMap()
                        onUpsertWebhook(name, url, method, headers, bodyTemplate, description, id).onSuccess { wh ->
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("id", wh.id)
                                put("name", wh.name)
                            }.toString())
                        }.onFailure { err ->
                            writeError(output, 400, "Bad Request", err.message ?: "Failed to save webhook")
                        }
                    }

                    request.method == "POST" && path == "/api/harness/webhooks/delete" -> {
                        val parsedObj = runCatching { json.parseToJsonElement(request.body).jsonObject }.getOrNull()
                        val id = parsedObj?.stringOrNull("id").orEmpty().ifBlank { parsedObj?.stringOrNull("name").orEmpty() }
                        val removed = onDeleteWebhook(id)
                        if (removed) {
                            writeJson(output, 200, "OK", """{"ok":true}""")
                        } else {
                            writeError(output, 404, "Not Found", "Webhook not found")
                        }
                    }

                    request.method == "POST" && path == "/api/harness/webhooks/run" -> {
                        val parsedObj = runCatching { json.parseToJsonElement(request.body).jsonObject }.getOrNull()
                        val target = parsedObj?.stringOrNull("name").orEmpty().ifBlank { parsedObj?.stringOrNull("id").orEmpty() }
                        val payload = parsedObj?.stringOrNull("payload").orEmpty()
                        val res = onRunWebhook(target, payload)
                        val body = buildJsonObject {
                            put("ok", res.ok)
                            put("webhookId", res.webhookId)
                            put("webhookName", res.webhookName)
                            put("httpCode", res.httpCode)
                            put("message", res.message)
                            put("response", res.responsePreview)
                        }.toString()
                        writeJson(output, if (res.ok) 200 else 502, if (res.ok) "OK" else "Bad Gateway", body)
                    }

                    routeMethod == "GET" && path == "/api/harness/automations" -> {
                        val list = onListAutomations()
                        val body = buildJsonObject {
                            put("ok", true)
                            put("count", list.size)
                            put("automations", buildJsonArray {
                                list.forEach { r ->
                                    add(buildJsonObject {
                                        put("id", r.id)
                                        put("name", r.name)
                                        put("enabled", r.enabled)
                                        put("oneShot", r.oneShot)
                                        put("triggerType", r.triggerType)
                                        put("cronExpr", r.cronExpr)
                                        put("intervalMinutes", r.intervalMinutes)
                                        put("teamOrLeague", r.teamOrLeague)
                                        put("pointMargin", r.pointMargin)
                                        put("actionType", r.actionType)
                                        put("actionArg", r.actionArg)
                                        put("triggerCount", r.triggerCount)
                                        put("lastTriggeredAtMs", r.lastTriggeredAtMs)
                                        put("lastResult", r.lastResult)
                                    })
                                }
                            })
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    request.method == "POST" && path == "/api/harness/automations" -> {
                        val obj = runCatching { json.parseToJsonElement(request.body).jsonObject }.getOrNull()
                        val name = obj?.stringOrNull("name").orEmpty()
                        val triggerType = obj?.stringOrNull("triggerType").orEmpty()
                        val actionType = obj?.stringOrNull("actionType").orEmpty().ifBlank { "notify" }
                        val actionArg = obj?.stringOrNull("actionArg").orEmpty()
                        val cronExpr = obj?.stringOrNull("cronExpr").orEmpty()
                        val intervalMinutes = (obj?.get("intervalMinutes") as? JsonPrimitive)?.content?.toIntOrNull() ?: 30
                        val teamOrLeague = obj?.stringOrNull("teamOrLeague").orEmpty()
                        val pointMargin = (obj?.get("pointMargin") as? JsonPrimitive)?.content?.toIntOrNull() ?: 6
                        val oneShot = (obj?.get("oneShot") as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false
                        val enabled = (obj?.get("enabled") as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: true
                        val id = obj?.stringOrNull("id")
                        onUpsertAutomation(
                            name, triggerType, actionType, actionArg, cronExpr, intervalMinutes,
                            teamOrLeague, pointMargin, oneShot, enabled, id
                        ).onSuccess { r ->
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("id", r.id)
                                put("name", r.name)
                            }.toString())
                        }.onFailure { err ->
                            writeError(output, 400, "Bad Request", err.message ?: "Invalid automation")
                        }
                    }

                    request.method == "POST" && path == "/api/harness/automations/toggle" -> {
                        val obj = runCatching { json.parseToJsonElement(request.body).jsonObject }.getOrNull()
                        val id = obj?.stringOrNull("id").orEmpty().ifBlank { obj?.stringOrNull("name").orEmpty() }
                        val enabled = (obj?.get("enabled") as? JsonPrimitive)?.content?.toBooleanStrictOrNull()
                        if (id.isBlank() || enabled == null) {
                            writeError(output, 400, "Bad Request", "Missing id or enabled boolean")
                        } else {
                            val updated = onToggleAutomation(id, enabled)
                            if (updated != null) {
                                writeJson(output, 200, "OK", buildJsonObject {
                                    put("ok", true)
                                    put("id", updated.id)
                                    put("enabled", updated.enabled)
                                }.toString())
                            } else {
                                writeError(output, 404, "Not Found", "Automation not found")
                            }
                        }
                    }

                    request.method == "POST" && path == "/api/harness/automations/delete" -> {
                        val obj = runCatching { json.parseToJsonElement(request.body).jsonObject }.getOrNull()
                        val id = obj?.stringOrNull("id").orEmpty().ifBlank { obj?.stringOrNull("name").orEmpty() }
                        if (onDeleteAutomation(id)) {
                            writeJson(output, 200, "OK", """{"ok":true}""")
                        } else {
                            writeError(output, 404, "Not Found", "Automation not found")
                        }
                    }

                    request.method == "POST" && path == "/api/harness/automations/run" -> {
                        val obj = runCatching { json.parseToJsonElement(request.body).jsonObject }.getOrNull()
                        val id = obj?.stringOrNull("id").orEmpty().ifBlank { obj?.stringOrNull("name").orEmpty() }
                        onRunAutomation(id).onSuccess { msg ->
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("message", msg)
                            }.toString())
                        }.onFailure { err ->
                            writeError(output, 404, "Not Found", err.message ?: "Automation failed")
                        }
                    }

                    routeMethod == "GET" && path == "/api/harness/lookup" -> {
                        val params = parseQueryParams(request.path)
                        val q = params["q"].orEmpty().ifBlank { params["query"].orEmpty() }
                        val kind = params["kind"].orEmpty().ifBlank { "auto" }
                        if (q.isBlank()) {
                            writeError(output, 400, "Bad Request", "Missing query param 'q'")
                        } else {
                            val res = onWebLookup(q, kind)
                            val body = buildJsonObject {
                                put("ok", res.ok)
                                put("kind", res.kind)
                                put("title", res.title)
                                put("summary", res.summary)
                                put("source", res.source)
                                put("details", buildJsonObject {
                                    res.details.forEach { (k, v) -> put(k, v) }
                                })
                            }.toString()
                            writeJson(output, 200, "OK", body, headOnly = isHead)
                        }
                    }

                    routeMethod == "GET" && path == "/api/harness/history" -> {
                        val params = parseQueryParams(request.path)
                        val kind = params["kind"].orEmpty().ifBlank { "channels" }
                        val q = params["q"].orEmpty().ifBlank { params["query"].orEmpty() }
                        val mins = params["minutes"]?.toIntOrNull() ?: 60
                        onRecallHistory(kind, q, mins).onSuccess { obj ->
                            writeJson(output, 200, "OK", obj.toString(), headOnly = isHead)
                        }.onFailure { err ->
                            writeError(output, 400, "Bad Request", err.message ?: "History lookup failed")
                        }
                    }

                    routeMethod == "GET" && path == "/api/harness/frames" -> {
                        val params = parseQueryParams(request.path)
                        val includeLatest = params["includeLatest"] == "1" || params["includeLatest"].equals("true", ignoreCase = true)
                        val nowMs = System.currentTimeMillis()
                        val ringStats = VideoFrameRingBuffer.stats(nowMs)
                        val snapshot = VideoFrameRingBuffer.snapshotFrames(nowMs)
                        val body = buildJsonObject {
                            put("ok", true)
                            put("frameCount", ringStats.frameCount)
                            put("totalBytes", ringStats.totalBytes)
                            put("maxBytes", ringStats.maxBytes)
                            put("oldestAgeSec", ringStats.oldestAgeSec)
                            put("newestAgeSec", ringStats.newestAgeSec)
                            put("activeMediaKey", ringStats.activeMediaKey)
                            put("frames", buildJsonArray {
                                snapshot.forEach { f ->
                                    add(buildJsonObject {
                                        put("ageSec", ((nowMs - f.timestampMs).coerceAtLeast(0L) / 1_000L))
                                        put("mediaKey", f.mediaKey)
                                        put("channelOrTitle", f.channelOrTitle)
                                        put("mediaPosMs", f.mediaPosMs)
                                        put("width", f.width)
                                        put("height", f.height)
                                        put("bytes", f.jpegBytes.size)
                                    })
                                }
                            })
                            if (includeLatest && snapshot.isNotEmpty()) {
                                put("latestDataUrl", VideoFrameGrabber.encodeJpegDataUrl(snapshot.last().jpegBytes))
                            }
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    routeMethod == "GET" && path == "/api/ota/status" -> {
                        val body = otaStateToJson(snapshotProvider().otaUpdateState).toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    request.method == "POST" && path == "/api/ota/check" -> {
                        onOtaCheck().onSuccess {
                            val body = buildJsonObject {
                                put("ok", true)
                                put("ota", otaStateToJson(snapshotProvider().otaUpdateState))
                            }.toString()
                            writeJson(output, 200, "OK", body)
                        }.onFailure { err ->
                            writeError(output, 502, "Bad Gateway", err.message ?: "OTA check failed")
                        }
                    }

                    request.method == "POST" && path == "/api/ota/install" -> {
                        onOtaInstall().onSuccess { msg ->
                            val body = buildJsonObject {
                                put("ok", true)
                                put("message", msg)
                                put("ota", otaStateToJson(snapshotProvider().otaUpdateState))
                            }.toString()
                            writeJson(output, 200, "OK", body)
                        }.onFailure { err ->
                            writeError(output, 500, "Internal Server Error", err.message ?: "OTA install failed")
                        }
                    }

                    routeMethod == "GET" && path == "/api/assistant/feedback" -> {
                        val items = onListFeedback()
                        val body = buildJsonObject {
                            put("total", items.size)
                            put("good", items.count { it.rating == "good" })
                            put("corrected", items.count { it.rating == "corrected" })
                            put("entries", buildJsonArray {
                                items.forEach { e ->
                                    add(buildJsonObject {
                                        put("id", e.id)
                                        put("timestampMs", e.timestampMs)
                                        put("userText", e.userText)
                                        put("assistantReply", e.assistantReply)
                                        put("source", e.source)
                                        put("rating", e.rating)
                                        put("correctedTool", e.correctedTool)
                                        put("correctedArgsJson", e.correctedArgsJson)
                                        put("correctedReply", e.correctedReply)
                                        put("toolCalls", buildJsonArray {
                                            e.toolCalls.forEach { tc ->
                                                add(buildJsonObject {
                                                    put("name", tc.name)
                                                    put("argumentsJson", tc.argumentsJson)
                                                })
                                            }
                                        })
                                    })
                                }
                            })
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    request.method == "POST" && path == "/api/assistant/feedback/rate" -> {
                        val obj = runCatching { json.parseToJsonElement(request.body).jsonObject }.getOrNull()
                            ?: run {
                                writeError(output, 400, "Bad Request", "Invalid JSON object")
                                return
                            }
                        val id = obj.stringOrNull("id").orEmpty()
                        val rating = obj.stringOrNull("rating").orEmpty()
                        val tool = obj.stringOrNull("correctedTool").orEmpty()
                        val argsJson = obj.stringOrNull("correctedArgsJson").orEmpty()
                        val reply = obj.stringOrNull("correctedReply").orEmpty()
                        onRateFeedback(id, rating, tool, argsJson, reply).onSuccess { updated ->
                            val body = buildJsonObject {
                                put("ok", true)
                                put("id", updated.id)
                                put("rating", updated.rating)
                            }.toString()
                            writeJson(output, 200, "OK", body)
                        }.onFailure { err ->
                            writeError(output, 400, "Bad Request", err.message ?: "Failed to rate feedback entry")
                        }
                    }

                    routeMethod == "GET" && path == "/api/assistant/feedback/export.jsonl" -> {
                        val jsonl = onExportFeedbackJsonl().toByteArray(StandardCharsets.UTF_8)
                        writeResponse(
                            output = output,
                            code = 200,
                            reason = "OK",
                            contentType = "application/x-ndjson; charset=utf-8",
                            body = jsonl,
                            headOnly = isHead,
                            extraHeaders = mapOf("Content-Disposition" to "attachment; filename=\"real_examples.jsonl\"")
                        )
                    }

                    request.method == "POST" && path == "/api/assistant/feedback/clear" -> {
                        onClearFeedback()
                        writeJson(output, 200, "OK", buildJsonObject { put("ok", true) }.toString())
                    }

                    routeMethod == "GET" && path == "/api/reminders" -> {
                        val body = buildJsonObject {
                            put("reminders", remindersToJsonArray(snapshotProvider().reminders))
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    request.method == "POST" && path == "/api/reminders" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val showTitle = parsedObj.stringOrNull("showTitle")?.trim().orEmpty()
                        val channelName = parsedObj.stringOrNull("channelName")?.trim().orEmpty()
                        val streamId = parsedObj.stringOrNull("streamId")?.trim().orEmpty()
                        val startTimeMs = (parsedObj["startTimeMs"] as? JsonPrimitive)?.content?.toLongOrNull() ?: 0L
                        val leadMinutes = (parsedObj["leadMinutes"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 2
                        if (showTitle.isBlank() || startTimeMs <= 0L) {
                            writeError(output, 400, "Bad Request", "'showTitle' and positive 'startTimeMs' are required")
                            return
                        }
                        val created = onReminderAdd(streamId, channelName.ifBlank { streamId }, showTitle, startTimeMs, leadMinutes)
                        val body = buildJsonObject {
                            put("ok", true)
                            put("reminder", reminderToJson(created))
                            put("reminders", remindersToJsonArray(snapshotProvider().reminders))
                        }.toString()
                        writeJson(output, 200, "OK", body)
                    }

                    request.method == "POST" && path == "/api/reminders/delete" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val id = parsedObj.stringOrNull("id")?.trim().orEmpty()
                        if (id.isBlank()) {
                            writeError(output, 400, "Bad Request", "Field 'id' is required")
                            return
                        }
                        val removed = onReminderDelete(id)
                        val body = buildJsonObject {
                            put("ok", removed)
                            put("reminders", remindersToJsonArray(snapshotProvider().reminders))
                        }.toString()
                        writeJson(output, if (removed) 200 else 404, if (removed) "OK" else "Not Found", body)
                    }

                    routeMethod == "GET" && path == "/api/root/health" -> {
                        val health = onRootHealth()
                        writeJson(output, 200, "OK", systemHealthToJson(health).toString(), headOnly = isHead)
                    }

                    routeMethod == "GET" && path == "/api/root/screenshot" -> {
                        val wantJpeg = parseQueryParams(request.path)["format"].equals("jpg", ignoreCase = true)
                        if (wantJpeg) {
                            val jpeg = onRootScreenshotJpeg().getOrNull()
                            if (jpeg != null) {
                                writeResponse(output, 200, "OK", "image/jpeg", jpeg, headOnly = isHead)
                                return
                            }
                        }
                        onRootScreenshot().onSuccess { png ->
                            writeResponse(output, 200, "OK", "image/png", png, headOnly = isHead)
                        }.onFailure { err ->
                            writeError(output, 503, "Service Unavailable", err.message ?: "Screenshot failed")
                        }
                    }

                    request.method == "POST" && path == "/api/root/cec" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val action = parsedObj.stringOrNull("action").orEmpty().trim().lowercase()
                        if (action !in setOf("wake", "sleep", "toggle")) {
                            writeError(output, 400, "Bad Request", "Invalid CEC action '$action'")
                            return
                        }
                        onRootCec(action).onSuccess { msg ->
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("action", action)
                                put("message", msg)
                            }.toString())
                        }.onFailure { err ->
                            writeRootError(output, err, "HDMI-CEC failed")
                        }
                    }

                    request.method == "POST" && path == "/api/root/maintenance" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val action = parsedObj.stringOrNull("action").orEmpty().trim().lowercase()
                        if (action !in setOf("kill_background", "restart_audio", "apply_swappiness", "resize_zram", "aot_compile", "animation_scale", "kernel_vm_tune", "turbo_optimize", "reboot")) {
                            writeError(output, 400, "Bad Request", "Invalid maintenance action '$action'")
                            return
                        }
                        val value = (parsedObj["value"] as? JsonPrimitive)?.content?.toIntOrNull()
                        onRootMaintenance(action, value).onSuccess { msg ->
                            val health = if (action == "reboot") SystemHealthSnapshot(hasRoot = true) else onRootHealth()
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("action", action)
                                put("message", msg)
                                put("health", systemHealthToJson(health))
                            }.toString())
                        }.onFailure { err ->
                            writeRootError(output, err, "Maintenance failed")
                        }
                    }

                    request.method == "POST" && path == "/api/root/dns" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val rawHost = parsedObj.stringOrNull("hostname").orEmpty()
                        val clean = RootToolsParsers.validatePrivateDnsHost(rawHost)
                        if (clean == null) {
                            writeError(output, 400, "Bad Request", "Invalid Private DNS hostname '$rawHost'")
                            return
                        }
                        onRootDns(clean).onSuccess { msg ->
                            val health = onRootHealth()
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("hostname", clean)
                                put("message", msg)
                                put("health", systemHealthToJson(health))
                            }.toString())
                        }.onFailure { err ->
                            writeRootError(output, err, "DNS update failed")
                        }
                    }

                    routeMethod == "GET" && path == "/api/root/wifi-credentials" -> {
                        onRootWifiCredentials().onSuccess { creds ->
                            val body = buildJsonObject {
                                put("ok", true)
                                put("count", creds.size)
                                put("credentials", buildJsonArray {
                                    creds.forEach { c ->
                                        add(buildJsonObject {
                                            put("ssid", c.ssid)
                                            put("security", c.security)
                                            put("passphrase", c.passphrase)
                                            put("randomizedMac", c.randomizedMac)
                                        })
                                    }
                                })
                            }.toString()
                            writeJson(output, 200, "OK", body, headOnly = isHead)
                        }.onFailure { err ->
                            writeRootError(output, err, "Failed to read Wi-Fi credentials")
                        }
                    }

                    request.method == "POST" && path == "/api/root/mac" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val action = parsedObj.stringOrNull("action").orEmpty().trim().lowercase()
                        if (action !in setOf("spoof", "random", "restore")) {
                            writeError(output, 400, "Bad Request", "Invalid MAC action '$action'")
                            return
                        }
                        val mac = parsedObj.stringOrNull("mac")
                        if (action == "spoof" && RootToolsParsers.normalizeMacAddress(mac.orEmpty()) == null) {
                            writeError(output, 400, "Bad Request", "Invalid unicast MAC address '${mac.orEmpty()}'")
                            return
                        }
                        onRootMac(action, mac).onSuccess { msg ->
                            val health = onRootHealth()
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("action", action)
                                put("message", msg)
                                put("health", systemHealthToJson(health))
                            }.toString())
                        }.onFailure { err ->
                            writeRootError(output, err, "MAC update failed")
                        }
                    }

                    routeMethod == "GET" && path == "/api/apps" -> {
                        val apps = onListApps()
                        val body = buildJsonObject {
                            put("ok", true)
                            put("count", apps.size)
                            put("apps", buildJsonArray {
                                apps.forEach { app ->
                                    add(buildJsonObject {
                                        put("packageName", app.packageName)
                                        put("label", app.label)
                                        put("isLeanback", app.isLeanback)
                                    })
                                }
                            })
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    request.method == "POST" && path == "/api/apps/launch" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val query = parsedObj.stringOrNull("app")?.ifBlank { null }
                            ?: parsedObj.stringOrNull("packageName").orEmpty().trim()
                        if (query.isBlank()) {
                            writeError(output, 400, "Bad Request", "Provide 'app' or 'packageName'")
                            return
                        }
                        val res = onLaunchApp(query)
                        val body = deepLinkResultToJson(res).toString()
                        writeJson(output, if (res.ok) 200 else 404, if (res.ok) "OK" else "Not Found", body)
                    }

                    request.method == "POST" && path == "/api/deeplink" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val rawUri = parsedObj.stringOrNull("uri").orEmpty()
                        if (BuiltInAppDirectory.validateDeepLinkUri(rawUri) == null) {
                            writeError(output, 400, "Bad Request", "Invalid or unsafe deep-link URI '$rawUri'")
                            return
                        }
                        val pkg = parsedObj.stringOrNull("packageName").orEmpty().trim()
                        val action = parsedObj.stringOrNull("action").orEmpty().trim().ifBlank { "android.intent.action.VIEW" }
                        val res = onOpenDeepLink(rawUri, pkg, action)
                        val body = deepLinkResultToJson(res).toString()
                        writeJson(output, if (res.ok) 200 else 500, if (res.ok) "OK" else "Internal Server Error", body)
                    }

                    routeMethod == "GET" && path == "/api/harness/shortcuts" -> {
                        val list = onListShortcuts()
                        val body = buildJsonObject {
                            put("ok", true)
                            put("count", list.size)
                            put("shortcuts", shortcutsToJsonArray(list))
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    request.method == "POST" && path == "/api/harness/shortcuts" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val name = parsedObj.stringOrNull("name").orEmpty()
                        val uriTemplate = parsedObj.stringOrNull("uriTemplate").orEmpty()
                        val pkg = parsedObj.stringOrNull("packageName").orEmpty()
                        val desc = parsedObj.stringOrNull("description").orEmpty()
                        val id = parsedObj.stringOrNull("id")
                        onUpsertShortcut(name, uriTemplate, pkg, desc, id).onSuccess { saved ->
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("shortcut", shortcutToJson(saved))
                                put("shortcuts", shortcutsToJsonArray(onListShortcuts()))
                            }.toString())
                        }.onFailure { err ->
                            writeError(output, 400, "Bad Request", err.message ?: "Invalid shortcut")
                        }
                    }

                    request.method == "POST" && path == "/api/harness/shortcuts/delete" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val id = parsedObj.stringOrNull("id").orEmpty().trim()
                        if (id.isBlank()) {
                            writeError(output, 400, "Bad Request", "Field 'id' is required")
                            return
                        }
                        val removed = onDeleteShortcut(id)
                        writeJson(output, if (removed) 200 else 404, if (removed) "OK" else "Not Found", buildJsonObject {
                            put("ok", removed)
                            put("shortcuts", shortcutsToJsonArray(onListShortcuts()))
                        }.toString())
                    }

                    request.method == "POST" && path == "/api/harness/shortcuts/run" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val idOrName = parsedObj.stringOrNull("id")?.ifBlank { null }
                            ?: parsedObj.stringOrNull("shortcut").orEmpty().trim()
                        if (idOrName.isBlank()) {
                            writeError(output, 400, "Bad Request", "Provide 'id' or 'shortcut'")
                            return
                        }
                        val paramsMap = mutableMapOf<String, String>()
                        parsedObj.stringOrNull("param")?.takeIf { it.isNotBlank() }?.let { paramsMap["param"] = it }
                        (parsedObj["params"] as? JsonObject)?.forEach { (k, v) ->
                            (v as? JsonPrimitive)?.content?.let { paramsMap[k] = it }
                        }
                        val res = onRunShortcut(idOrName, paramsMap)
                        writeJson(output, if (res.ok) 200 else 400, if (res.ok) "OK" else "Bad Request", deepLinkResultToJson(res).toString())
                    }

                    routeMethod == "GET" && path == "/api/harness/sports" -> {
                        val params = parseQueryParams(request.path)
                        val league = params["league"].orEmpty().ifBlank { "all" }
                        val team = params["team"].orEmpty()
                        val liveOnly = params["liveOnly"] == "1" || params["liveOnly"].equals("true", ignoreCase = true)
                        val matches = onFindLiveSports(league, team, liveOnly)
                        val body = buildJsonObject {
                            put("ok", true)
                            put("count", matches.size)
                            put("cachedAtMs", onSportsUpdatedAtMs())
                            put("games", buildJsonArray {
                                matches.forEach { s ->
                                    val g = s.game
                                    add(buildJsonObject {
                                        put("league", g.league)
                                        put("id", g.id)
                                        put("shortName", g.shortName)
                                        put("name", g.name)
                                        put("state", g.state)
                                        put("status", g.statusDetail)
                                        put("homeTeam", g.homeTeam)
                                        put("homeScore", g.homeScore)
                                        put("awayTeam", g.awayTeam)
                                        put("awayScore", g.awayScore)
                                        put("broadcasts", buildJsonArray { g.broadcasts.forEach { add(JsonPrimitive(it)) } })
                                        put("matchedChannels", buildJsonArray {
                                            s.matchedChannels.forEach { (sid, cname) ->
                                                add(buildJsonObject {
                                                    put("streamId", sid)
                                                    put("name", cname)
                                                })
                                            }
                                        })
                                        put("suggestedApps", buildJsonArray { s.suggestedApps.forEach { add(JsonPrimitive(it)) } })
                                    })
                                }
                            })
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    routeMethod == "GET" && path == "/api/harness/sports/stats" -> {
                        val params = parseQueryParams(request.path)
                        val eventId = params["eventId"].orEmpty().ifBlank { params["event_id"].orEmpty() }
                        val league = params["league"].orEmpty()
                        val team = params["team"].orEmpty().ifBlank { params["query"].orEmpty() }
                        val summary = onGetGameStats(team, league, eventId)
                        if (summary == null) {
                            writeError(output, 404, "Not Found", "No active or matching sports game found")
                        } else {
                            val body = buildJsonObject {
                                put("ok", true)
                                put("eventId", summary.eventId)
                                put("league", summary.league)
                                put("state", summary.state)
                                put("status", summary.statusDetail)
                                put("awayTeam", summary.awayTeam)
                                put("awayAbbrev", summary.awayAbbrev)
                                put("awayScore", summary.awayScore)
                                put("homeTeam", summary.homeTeam)
                                put("homeAbbrev", summary.homeAbbrev)
                                put("homeScore", summary.homeScore)
                                put("situation", summary.situationText)
                                put("awayLinescores", buildJsonArray { summary.awayLinescores.forEach { add(JsonPrimitive(it)) } })
                                put("homeLinescores", buildJsonArray { summary.homeLinescores.forEach { add(JsonPrimitive(it)) } })
                                if (summary.awayWinPct != null && summary.homeWinPct != null) {
                                    put("winProbability", buildJsonObject {
                                        put("awayPct", summary.awayWinPct)
                                        put("homePct", summary.homeWinPct)
                                    })
                                }
                                put("teamStats", buildJsonArray {
                                    summary.teamStats.forEach { ts ->
                                        add(buildJsonObject {
                                            put("label", ts.label)
                                            put("away", ts.awayValue)
                                            put("home", ts.homeValue)
                                        })
                                    }
                                })
                                put("leaders", buildJsonArray {
                                    summary.leaders.forEach { l ->
                                        add(buildJsonObject {
                                            put("team", l.teamAbbrev)
                                            put("category", l.category)
                                            put("player", l.playerName)
                                            put("value", l.displayValue)
                                        })
                                    }
                                })
                                put("topPlayers", buildJsonArray {
                                    summary.topPlayers.forEach { p ->
                                        add(buildJsonObject {
                                            put("team", p.teamAbbrev)
                                            put("player", p.playerName)
                                            put("line", p.summaryLine)
                                        })
                                    }
                                })
                                put("recentPlays", buildJsonArray {
                                    summary.recentPlays.forEach { play ->
                                        add(buildJsonObject {
                                            put("clock", play.clock)
                                            put("period", play.period)
                                            put("text", play.text)
                                        })
                                    }
                                })
                                put("fetchedAtMs", summary.fetchedAtMs)
                            }.toString()
                            writeJson(output, 200, "OK", body, headOnly = isHead)
                        }
                    }

                    request.method == "POST" && path == "/api/harness/sports/refresh" -> {
                        val count = onRefreshLiveSports()
                        val body = buildJsonObject {
                            put("ok", true)
                            put("count", count)
                            put("cachedAtMs", onSportsUpdatedAtMs())
                        }.toString()
                        writeJson(output, 200, "OK", body)
                    }

                    routeMethod == "GET" && path == "/api/harness/sports/crunch-time" -> {
                        val alerts = onCrunchTimeAlerts()
                        val body = buildJsonObject {
                            put("ok", true)
                            put("count", alerts.size)
                            put("alerts", buildJsonArray {
                                alerts.forEach { a ->
                                    add(buildJsonObject {
                                        put("eventId", a.game.id)
                                        put("league", a.game.league)
                                        put("scoreText", a.scoreText)
                                        put("reason", a.reason)
                                        put("status", a.game.statusDetail)
                                        put("channelId", a.channelId ?: "")
                                        put("channelName", a.channelName ?: "")
                                    })
                                }
                            })
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    routeMethod == "GET" && path == "/api/harness/sports/pinned" -> {
                        val pinned = onPinnedScoreGames()
                        val body = buildJsonObject {
                            put("ok", true)
                            put("count", pinned.size)
                            put("games", buildJsonArray {
                                pinned.forEach { g ->
                                    add(buildJsonObject {
                                        put("id", g.id)
                                        put("league", g.league)
                                        put("shortName", g.shortName)
                                        put("state", g.state)
                                        put("status", g.statusDetail)
                                        put("awayScore", g.awayScore)
                                        put("homeScore", g.homeScore)
                                    })
                                }
                            })
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    request.method == "POST" && path == "/api/harness/sports/pin" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val query = parsedObj.stringOrNull("eventId").orEmpty()
                            .ifBlank { parsedObj.stringOrNull("query").orEmpty() }
                            .ifBlank { parsedObj.stringOrNull("team").orEmpty() }
                        val action = parsedObj.stringOrNull("action").orEmpty().ifBlank { "toggle" }
                        onPinGameScore(query, action).onSuccess { msg ->
                            val pinned = onPinnedScoreGames()
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("message", msg)
                                put("count", pinned.size)
                            }.toString())
                        }.onFailure { err ->
                            writeError(output, 400, "Bad Request", err.message ?: "Failed to pin score")
                        }
                    }

                    routeMethod == "GET" && path == "/api/harness/routines" -> {
                        val routines = onListRoutines()
                        val body = buildJsonObject {
                            put("ok", true)
                            put("routines", buildJsonArray {
                                routines.forEach { r ->
                                    add(buildJsonObject {
                                        put("id", r.id)
                                        put("name", r.name)
                                        put("description", r.description)
                                        put("builtIn", r.builtIn)
                                        put("steps", buildJsonArray {
                                            r.steps.forEach { st ->
                                                add(buildJsonObject {
                                                    put("action", st.action)
                                                    put("arg", st.arg)
                                                    put("intArg", st.intArg)
                                                    put("boolArg", st.boolArg)
                                                })
                                            }
                                        })
                                    })
                                }
                            })
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    request.method == "POST" && path == "/api/harness/routines" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val name = parsedObj.stringOrNull("name").orEmpty()
                        val desc = parsedObj.stringOrNull("description").orEmpty()
                        val id = parsedObj.stringOrNull("id")
                        val stepsArr = (parsedObj["steps"] as? JsonArray).orEmpty()
                        val steps = stepsArr.mapNotNull { elem ->
                            val o = elem as? JsonObject ?: return@mapNotNull null
                            val act = o.stringOrNull("action").orEmpty()
                            if (act.isBlank()) return@mapNotNull null
                            RoutineStep(
                                action = act,
                                arg = o.stringOrNull("arg").orEmpty(),
                                intArg = (o["intArg"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0,
                                boolArg = (o["boolArg"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false
                            )
                        }
                        onUpsertRoutine(name, desc, steps, id).onSuccess { r ->
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("id", r.id)
                                put("name", r.name)
                            }.toString())
                        }.onFailure { err ->
                            writeError(output, 400, "Bad Request", err.message ?: "Invalid routine")
                        }
                    }

                    request.method == "POST" && path == "/api/harness/routines/run" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val query = parsedObj.stringOrNull("routine").orEmpty()
                            .ifBlank { parsedObj.stringOrNull("id").orEmpty() }
                            .ifBlank { parsedObj.stringOrNull("name").orEmpty() }
                        val res = onRunRoutine(query)
                        writeJson(
                            output,
                            if (res.ok) 200 else 404,
                            if (res.ok) "OK" else "Not Found",
                            buildJsonObject {
                                put("ok", res.ok)
                                put("routineId", res.routineId)
                                put("routineName", res.routineName)
                                put("message", res.message)
                                put("stepSummaries", buildJsonArray { res.stepSummaries.forEach { add(JsonPrimitive(it)) } })
                            }.toString()
                        )
                    }

                    request.method == "POST" && path == "/api/harness/routines/delete" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val id = parsedObj.stringOrNull("id").orEmpty()
                        val deleted = onDeleteRoutine(id)
                        writeJson(output, if (deleted) 200 else 404, if (deleted) "OK" else "Not Found", buildJsonObject {
                            put("ok", deleted)
                            put("id", id)
                        }.toString())
                    }

                    routeMethod == "GET" && path == "/api/harness/catch-me-up" -> {
                        val params = parseQueryParams(request.path)
                        val query = params["query"].orEmpty().ifBlank { params["team"].orEmpty() }
                        val minutes = (params["minutes"]?.toIntOrNull() ?: 5).coerceIn(1, 10)
                        val localOnly = params["localOnly"]?.toBooleanStrictOrNull() ?: false
                        val forceCloud = !localOnly && (params["force"]?.toBooleanStrictOrNull() ?: false)
                        val recap = onCatchMeUp(query, minutes, forceCloud, localOnly)
                        if (recap == null) {
                            writeError(output, 404, "Not Found", "Catch me up unavailable")
                        } else {
                            val body = buildJsonObject {
                                put("ok", true)
                                put("headline", recap.headline)
                                put("subtitle", recap.subtitle)
                                put("summary", recap.summary)
                                put("source", recap.source)
                                put("usedLlm", recap.usedLlm)
                                put("generatedAtMs", recap.generatedAtMs)
                                put("hasFrame", recap.hasFrame)
                                put("bullets", buildJsonArray { recap.bullets.forEach { add(JsonPrimitive(it)) } })
                                put("entities", buildJsonArray {
                                    recap.entities.forEach { e ->
                                        add(buildJsonObject {
                                            put("name", e.name)
                                            put("detail", e.detail)
                                        })
                                    }
                                })
                            }.toString()
                            writeJson(output, 200, "OK", body, headOnly = isHead)
                        }
                    }

                    routeMethod == "GET" && path == "/api/harness/captions" -> {
                        val params = parseQueryParams(request.path)
                        val seconds = (params["seconds"]?.toIntOrNull() ?: 60).coerceIn(10, 90)
                        val (enabled, transcript) = onGetRecentCaptions(seconds)
                        val body = buildJsonObject {
                            put("ok", true)
                            put("aiCcEnabled", enabled)
                            put("windowSeconds", seconds)
                            put("transcript", transcript)
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    routeMethod == "GET" && path == "/api/harness/sleep-timer" -> {
                        val (endsAtMs, label) = onSleepTimerInfo()
                        val now = System.currentTimeMillis()
                        val active = endsAtMs != null && endsAtMs > now
                        val body = buildJsonObject {
                            put("ok", true)
                            put("active", active)
                            put("endsAtMs", if (active) endsAtMs!! else 0L)
                            put("remainingMinutes", if (active) ((endsAtMs!! - now) + 59_999L) / 60_000L else 0L)
                            put("label", if (active) label else "")
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    request.method == "POST" && path == "/api/harness/sleep-timer" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val action = parsedObj.stringOrNull("action").orEmpty().trim().lowercase()
                        if (action !in setOf("set", "cancel", "status")) {
                            writeError(output, 400, "Bad Request", "Invalid sleep timer action '$action'")
                            return
                        }
                        val minutes = (parsedObj["minutes"] as? JsonPrimitive)?.content?.toIntOrNull()
                        val whenShowEnds = (parsedObj["whenShowEnds"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false
                        onSleepTimer(action, minutes, whenShowEnds).onSuccess { msg ->
                            val (endsAtMs, label) = onSleepTimerInfo()
                            val now = System.currentTimeMillis()
                            val active = endsAtMs != null && endsAtMs > now
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("message", msg)
                                put("active", active)
                                put("endsAtMs", if (active) endsAtMs!! else 0L)
                                put("label", if (active) label else "")
                            }.toString())
                        }.onFailure { err ->
                            writeError(output, 400, "Bad Request", err.message ?: "Sleep timer failed")
                        }
                    }

                    routeMethod == "GET" && path == "/api/harness/manifest" -> {
                        val snap = snapshotProvider()
                        val apps = onListApps()
                        val shortcuts = onListShortcuts()
                        val body = buildJsonObject {
                            put("version", 6)
                            put("toolCount", 36)
                            put("tools", buildJsonArray {
                                listOf(
                                    "change_channel",
                                    "search_guide",
                                    "set_reminder",
                                    "list_reminders",
                                    "cancel_reminder",
                                    "toggle_ai_cc",
                                    "tv_power",
                                    "list_apps",
                                    "launch_app",
                                    "open_deep_link",
                                    "run_shortcut",
                                    "control_other_tv",
                                    "playback_control",
                                    "restart_show",
                                    "sleep_timer",
                                    "whats_on_favorites",
                                    "previous_channel",
                                    "toggle_favorite",
                                    "search_vod",
                                    "play_vod",
                                    "find_live_sports",
                                    "get_game_stats",
                                    "catch_me_up",
                                    "what_did_they_say",
                                    "run_routine",
                                    "pin_game_score",
                                    "jump_to_moment",
                                    "player_settings",
                                    "tv_intelligence",
                                    "device_network",
                                    "play_in_app",
                                    "watch_automation",
                                    "call_webhook",
                                    "web_lookup",
                                    "update_soul",
                                    "recall_history"
                                ).forEach { add(JsonPrimitive(it)) }
                            })
                            put("endpoints", buildJsonArray {
                                listOf(
                                    "GET /api/harness/manifest",
                                    "POST /api/assistant/ask",
                                    "GET /api/harness/sports",
                                    "GET /api/harness/sports/stats",
                                    "GET /api/harness/sports/crunch-time",
                                    "GET /api/harness/sports/pinned",
                                    "POST /api/harness/sports/pin",
                                    "POST /api/harness/sports/refresh",
                                    "POST /api/ai/smart-recap",
                                    "GET /api/harness/catch-me-up",
                                    "GET /api/harness/routines",
                                    "POST /api/harness/routines",
                                    "POST /api/harness/routines/run",
                                    "POST /api/harness/routines/delete",
                                    "GET /api/harness/automations",
                                    "POST /api/harness/automations",
                                    "POST /api/harness/automations/toggle",
                                    "POST /api/harness/automations/run",
                                    "POST /api/harness/automations/delete",
                                    "GET /api/harness/webhooks",
                                    "POST /api/harness/webhooks",
                                    "POST /api/harness/webhooks/run",
                                    "POST /api/harness/webhooks/delete",
                                    "GET /api/harness/lookup",
                                    "GET /api/harness/history",
                                    "GET /api/harness/frames",
                                    "GET /api/harness/soul",
                                    "POST /api/harness/soul",
                                    "GET /api/harness/captions",
                                    "GET /api/harness/sleep-timer",
                                    "POST /api/harness/sleep-timer",
                                    "GET /api/apps",
                                    "POST /api/apps/launch",
                                    "POST /api/deeplink",
                                    "GET /api/harness/shortcuts",
                                    "POST /api/harness/shortcuts",
                                    "POST /api/harness/shortcuts/run",
                                    "POST /api/harness/shortcuts/delete",
                                    "GET /api/channels",
                                    "POST /api/channels/tune",
                                    "GET /api/reminders",
                                    "POST /api/reminders",
                                    "GET /api/root/health",
                                    "GET /api/root/amazon-bloat",
                                    "POST /api/root/amazon-bloat"
                                ).forEach { add(JsonPrimitive(it)) }
                            })
                            put("nowPlaying", nowPlayingToJson(snap.nowPlaying))
                            put("apps", buildJsonArray {
                                apps.forEach { app ->
                                    add(buildJsonObject {
                                        put("label", app.label)
                                        put("packageName", app.packageName)
                                    })
                                }
                            })
                            put("shortcuts", shortcutsToJsonArray(shortcuts))
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead)
                    }

                    routeMethod == "GET" && path == "/api/root/amazon-bloat" -> {
                        onInspectAmazonBloat().onSuccess { apps ->
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("hasRoot", true)
                                put("apps", amazonBloatToJsonArray(apps))
                            }.toString(), headOnly = isHead)
                        }.onFailure { err ->
                            if (err is RootUnavailableException) {
                                writeJson(output, 200, "OK", buildJsonObject {
                                    put("ok", true)
                                    put("hasRoot", false)
                                    put("apps", buildJsonArray {})
                                }.toString(), headOnly = isHead)
                            } else {
                                writeError(output, 500, "Internal Server Error", err.message ?: "Failed to inspect Amazon apps")
                            }
                        }
                    }

                    request.method == "POST" && path == "/api/root/amazon-bloat" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val action = parsedObj.stringOrNull("action").orEmpty().trim().lowercase()
                        if (action !in setOf("trim_now", "disable_bloat", "enable_bloat")) {
                            writeError(output, 400, "Bad Request", "Invalid action '$action'")
                            return
                        }
                        onAmazonBloatAction(action).onSuccess { msg ->
                            val list = onInspectAmazonBloat().getOrDefault(emptyList())
                            writeJson(output, 200, "OK", buildJsonObject {
                                put("ok", true)
                                put("action", action)
                                put("message", msg)
                                put("apps", amazonBloatToJsonArray(list))
                            }.toString())
                        }.onFailure { err ->
                            writeRootError(output, err, "Amazon trim failed")
                        }
                    }

                    routeMethod == "GET" && path == "/api/backup" -> {
                        val current = settingsStore.readCurrent()
                        val body = buildJsonObject {
                            put("formatVersion", 1)
                            put("exportedAtMs", System.currentTimeMillis())
                            put("settings", SettingsSchema.toJsonObject(current))
                            put("accounts", buildJsonArray {
                                onListAccounts().forEach { r ->
                                    add(buildJsonObject {
                                        put("id", r.account.id)
                                        put("label", r.account.label)
                                        put("serverUrl", r.account.serverUrl)
                                        put("username", r.account.username)
                                        put("password", r.account.password)
                                        put("enabled", r.account.enabled)
                                        put("isPrimary", r.account.isPrimary)
                                    })
                                }
                            })
                        }.toString()
                        writeResponse(
                            output = output,
                            code = 200,
                            reason = "OK",
                            contentType = "application/json; charset=utf-8",
                            body = body.toByteArray(StandardCharsets.UTF_8),
                            headOnly = isHead,
                            extraHeaders = mapOf(
                                "Content-Disposition" to "attachment; filename=\"xtream-tv-settings-backup.json\""
                            )
                        )
                    }

                    request.method == "POST" && path == "/api/restore" -> {
                        val parsedObj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Backup file must be a valid JSON object")
                            return
                        }
                        val settingsObj = (parsedObj["settings"] as? JsonObject) ?: parsedObj
                        val patch = try {
                            SettingsSchema.parsePatch(settingsObj)
                        } catch (e: IllegalArgumentException) {
                            writeError(output, 400, "Bad Request", e.message ?: "Invalid backup settings")
                            return
                        }
                        val updated = settingsStore.applyPatch(patch)
                        val accountsArr = parsedObj["accounts"] as? JsonArray
                        if (accountsArr != null) {
                            val parsedAccounts = accountsArr.mapNotNull { elem ->
                                runCatching { json.decodeFromJsonElement(XtreamAccount.serializer(), elem) }.getOrNull()
                            }
                            if (parsedAccounts.isNotEmpty()) {
                                onRestoreAccounts(parsedAccounts)
                            }
                        }
                        writeJson(output, 200, "OK", buildStateJson(updated, snapshotProvider()).toString())
                    }

                    routeMethod == "GET" && path == "/api/cast/status" -> {
                        val st = onCastStatus()
                        val body = buildJsonObject {
                            put("ok", true)
                            put("airplayEnabled", st.airplayEnabled)
                            put("airplayRunning", st.airplayRunning)
                            put("airplayPort", st.airplayPort)
                            put("dlnaEnabled", st.dlnaEnabled)
                            put("dlnaRunning", st.dlnaRunning)
                            put("deviceName", st.deviceName)
                            put("nowPlaying", nowPlayingToJson(currentNowPlaying()))
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead, allowOrigin = allowedOrigin)
                    }

                    request.method == "POST" && path == "/api/cast" -> {
                        val obj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val url = obj.stringOrNull("url").orEmpty().trim()
                        if (url.isBlank()) {
                            writeError(output, 400, "Bad Request", "Missing url")
                            return
                        }
                        val title = obj.stringOrNull("title").orEmpty().trim()
                        val posSec = obj["positionSec"]?.let { runCatching { (it as? JsonPrimitive)?.content?.toDoubleOrNull() }.getOrNull() } ?: 0.0
                        val forcePlayer = (obj["forcePlayer"] as? JsonPrimitive)?.content?.equals("true", ignoreCase = true) == true
                        val res = onCastUrl(url, title, posSec, forcePlayer)
                        val body = buildJsonObject {
                            put("ok", res.ok)
                            put("mode", res.mode)
                            put("title", res.title)
                            put("app", res.app)
                            put("message", res.message)
                        }.toString()
                        writeJson(output, if (res.ok) 200 else 400, if (res.ok) "OK" else "Bad Request", body, allowOrigin = allowedOrigin)
                    }

                    request.method == "POST" && path == "/api/cast/stop" -> {
                        onCastStop()
                        writeJson(output, 200, "OK", buildJsonObject { put("ok", true) }.toString(), allowOrigin = allowedOrigin)
                    }

                    request.method == "POST" && path == "/api/cast/receivers" -> {
                        val obj = try {
                            json.parseToJsonElement(request.body).jsonObject
                        } catch (_: Exception) {
                            writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                            return
                        }
                        val airplay = (obj["airplayEnabled"] as? JsonPrimitive)?.content?.let {
                            when {
                                it.equals("true", ignoreCase = true) -> true
                                it.equals("false", ignoreCase = true) -> false
                                else -> null
                            }
                        }
                        val dlna = (obj["dlnaEnabled"] as? JsonPrimitive)?.content?.let {
                            when {
                                it.equals("true", ignoreCase = true) -> true
                                it.equals("false", ignoreCase = true) -> false
                                else -> null
                            }
                        }
                        val st = onSetCastReceivers(airplay, dlna)
                        val body = buildJsonObject {
                            put("ok", true)
                            put("airplayEnabled", st.airplayEnabled)
                            put("airplayRunning", st.airplayRunning)
                            put("airplayPort", st.airplayPort)
                            put("dlnaEnabled", st.dlnaEnabled)
                            put("dlnaRunning", st.dlnaRunning)
                            put("deviceName", st.deviceName)
                        }.toString()
                        writeJson(output, 200, "OK", body, allowOrigin = allowedOrigin)
                    }

                    request.method == "POST" && path == "/api/remote/instant-replay" -> {
                        val obj = runCatching { json.parseToJsonElement(request.body).jsonObject }.getOrNull()
                        val sec = (obj?.get("seconds") as? JsonPrimitive)?.content?.toIntOrNull() ?: 15
                        val capSec = (obj?.get("captionSeconds") as? JsonPrimitive)?.content?.toIntOrNull() ?: 20
                        val (ok, msg) = onInstantReplay(sec, capSec)
                        writeJson(
                            output,
                            if (ok) 200 else 400,
                            if (ok) "OK" else "Bad Request",
                            buildJsonObject {
                                put("ok", ok)
                                put("message", msg)
                                put("nowPlaying", nowPlayingToJson(currentNowPlaying()))
                            }.toString(),
                            allowOrigin = allowedOrigin
                        )
                    }

                    routeMethod == "GET" && path == "/api/captions/live" -> {
                        val params = parseQueryParams(request.path)
                        val minutes = (params["minutes"]?.toIntOrNull() ?: 30).coerceIn(1, 60)
                        val limit = (params["limit"]?.toIntOrNull() ?: 120).coerceIn(10, 200)
                        val snap = onLiveTranscript(minutes, limit)
                        val body = buildJsonObject {
                            put("ok", true)
                            put("aiCcListening", snap.aiCcListening)
                            put("partial", snap.partial)
                            put("activeStreamId", snap.activeStreamId)
                            put("activeChannelName", snap.activeChannelName)
                            put("lines", buildJsonArray {
                                snap.lines.forEach { ln ->
                                    add(buildJsonObject {
                                        put("timestampMs", ln.timestampMs)
                                        put("text", ln.text)
                                        put("streamId", ln.streamId)
                                        put("channelName", ln.channelName)
                                        put("showTitle", ln.showTitle)
                                        put("mediaPosMs", ln.mediaPosMs)
                                    })
                                }
                            })
                        }.toString()
                        writeJson(output, 200, "OK", body, headOnly = isHead, allowOrigin = allowedOrigin)
                    }

                    tryHandleAccountsRoute(
                        routeMethod = routeMethod,
                        request = request,
                        path = path,
                        isHead = isHead,
                        output = output
                    ) -> Unit

                    tryHandleMediaAndDlnaRoute(
                        routeMethod = routeMethod,
                        request = request,
                        path = path,
                        isHead = isHead,
                        output = output,
                        allowedOrigin = allowedOrigin,
                        configuredPin = configuredPin,
                        providedPin = providedPin
                    ) -> Unit

                    else -> {
                        writeError(output, 404, "Not Found", "Unknown endpoint: ${request.method} $path")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                runCatching {
                    writeError(output, 500, "Internal Server Error", e.message ?: "Server error")
                }
            }
        }
        } finally {
            if (holdingConcurrency) {
                concurrencyGate.release()
            }
        }
    }

    private suspend fun tryHandleMediaAndDlnaRoute(
        routeMethod: String,
        request: HttpRequest,
        path: String,
        isHead: Boolean,
        output: OutputStream,
        allowedOrigin: String?,
        configuredPin: String,
        providedPin: String
    ): Boolean {
        when {
            routeMethod == "GET" && path == "/api/audio/status" -> {
                val np = currentNowPlaying()
                val body = buildJsonObject {
                    put("ok", true)
                    put("active", RemoteAudioStreamHub.isActive)
                    put("listenerCount", RemoteAudioStreamHub.listenerCount())
                    put("tvMuted", np.tvMutedForListen)
                    put("isPlaying", np.isPlaying)
                    put("title", np.title)
                    put("subtitle", np.subtitle)
                    put("codec", "aac-lc")
                    put("sampleRate", RemoteAudioFraming.SAMPLE_RATE_HZ)
                    put("bitrateKbps", RemoteAudioStreamHub.BITRATE_BPS / 1000)
                    put("hlsUrl", "/api/audio/live.m3u8")
                    put("streamUrl", "/api/audio/live.aac")
                }.toString()
                writeJson(output, 200, "OK", body, headOnly = isHead, allowOrigin = allowedOrigin)
                return true
            }

            request.method == "POST" && path == "/api/audio/control" -> {
                val obj = try {
                    json.parseToJsonElement(request.body).jsonObject
                } catch (_: Exception) {
                    writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                    return true
                }
                val action = obj.stringOrNull("action").orEmpty().trim().lowercase()
                val (ok, msg) = onRemoteAudioControl(action)
                val np = currentNowPlaying()
                writeJson(
                    output,
                    if (ok) 200 else 400,
                    if (ok) "OK" else "Bad Request",
                    buildJsonObject {
                        put("ok", ok)
                        put("message", msg)
                        put("active", RemoteAudioStreamHub.isActive)
                        put("tvMuted", np.tvMutedForListen)
                        put("nowPlaying", nowPlayingToJson(np))
                    }.toString(),
                    allowOrigin = allowedOrigin
                )
                return true
            }

            routeMethod == "GET" && path == "/api/audio/live.m3u8" -> {
                val querySuffix = if (configuredPin.isNotEmpty() && providedPin.isNotEmpty()) {
                    "?pin=${URLEncoder.encode(providedPin, "UTF-8")}"
                } else ""
                val playlist = RemoteAudioStreamHub.awaitPlaylist(querySuffix = querySuffix, waitUpToMs = 4_500L)
                if (playlist == null) {
                    writeError(output, 503, "Service Unavailable", "Audio stream starting, try again")
                    return true
                }
                writeResponse(
                    output = output,
                    code = 200,
                    reason = "OK",
                    contentType = "application/vnd.apple.mpegurl; charset=utf-8",
                    body = playlist.toByteArray(StandardCharsets.UTF_8),
                    headOnly = isHead,
                    extraHeaders = mapOf("Cache-Control" to "no-store, no-cache, must-revalidate"),
                    allowOrigin = allowedOrigin
                )
                return true
            }

            routeMethod == "GET" && path.startsWith("/api/audio/seg/") && path.endsWith(".aac") -> {
                val seq = path.removePrefix("/api/audio/seg/").removeSuffix(".aac").toLongOrNull()
                val bytes = seq?.let { RemoteAudioStreamHub.getSegment(it) }
                if (bytes == null) {
                    writeError(output, 404, "Not Found", "Audio segment not found")
                    return true
                }
                val total = bytes.size
                val rangeHdr = request.headers["range"]?.trim().orEmpty()
                if (rangeHdr.startsWith("bytes=", ignoreCase = true)) {
                    val spec = rangeHdr.substringAfter('=').substringBefore(',').trim()
                    val dashIdx = spec.indexOf('-')
                    if (dashIdx >= 0 && total > 0) {
                        val sPart = spec.substring(0, dashIdx).trim()
                        val ePart = spec.substring(dashIdx + 1).trim()
                        val rangePair: Pair<Int, Int>? = when {
                            sPart.isNotEmpty() -> {
                                val s = sPart.toIntOrNull()
                                val e = if (ePart.isNotEmpty()) ePart.toIntOrNull() else total - 1
                                if (s != null && e != null && s >= 0 && s < total && e >= s) {
                                    s to e.coerceAtMost(total - 1)
                                } else null
                            }
                            ePart.isNotEmpty() -> {
                                val suffix = ePart.toIntOrNull()
                                if (suffix != null && suffix > 0) {
                                    (total - suffix).coerceAtLeast(0) to (total - 1)
                                } else null
                            }
                            else -> null
                        }
                        if (rangePair == null) {
                            val errHeaders = buildString {
                                append("HTTP/1.1 416 Range Not Satisfiable\r\n")
                                append("Content-Range: bytes */").append(total).append("\r\n")
                                append("Accept-Ranges: bytes\r\n")
                                append("Content-Length: 0\r\n")
                                append("Connection: close\r\n\r\n")
                            }
                            output.write(errHeaders.toByteArray(StandardCharsets.US_ASCII))
                            output.flush()
                            return true
                        }
                        val (start, end) = rangePair
                        val slice = bytes.copyOfRange(start, end + 1)
                        writeResponse(
                            output = output,
                            code = 206,
                            reason = "Partial Content",
                            contentType = "audio/aac",
                            body = slice,
                            headOnly = isHead,
                            extraHeaders = mapOf(
                                "Accept-Ranges" to "bytes",
                                "Content-Range" to "bytes $start-$end/$total",
                                "Cache-Control" to "public, max-age=15"
                            ),
                            allowOrigin = allowedOrigin
                        )
                        return true
                    }
                }
                writeResponse(
                    output = output,
                    code = 200,
                    reason = "OK",
                    contentType = "audio/aac",
                    body = bytes,
                    headOnly = isHead,
                    extraHeaders = mapOf(
                        "Accept-Ranges" to "bytes",
                        "Cache-Control" to "public, max-age=15"
                    ),
                    allowOrigin = allowedOrigin
                )
                return true
            }

            routeMethod == "GET" && path == "/api/remote/bounce" -> {
                val st = onBounceStatus()
                val body = buildJsonObject {
                    put("ok", true)
                    put("channelAId", st.channelAId)
                    put("channelAName", st.channelAName)
                    put("channelBId", st.channelBId)
                    put("channelBName", st.channelBName)
                    put("autoFlipEnabled", st.autoFlipEnabled)
                    put("activeChannelId", st.activeChannelId)
                    put("inCommercial", st.inCommercial)
                }.toString()
                writeJson(output, 200, "OK", body, headOnly = isHead, allowOrigin = allowedOrigin)
                return true
            }

            request.method == "POST" && path == "/api/remote/bounce" -> {
                val obj = try {
                    json.parseToJsonElement(request.body).jsonObject
                } catch (_: Exception) {
                    writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                    return true
                }
                val action = obj.stringOrNull("action").orEmpty().trim().lowercase()
                val chA = obj.stringOrNull("channelAId")
                val chB = obj.stringOrNull("channelBId")
                val slot = obj.stringOrNull("slot")
                val autoFlip = (obj["autoFlip"] as? JsonPrimitive)?.content?.let {
                    when {
                        it.equals("true", ignoreCase = true) -> true
                        it.equals("false", ignoreCase = true) -> false
                        else -> null
                    }
                }
                val (ok, msg) = onBounceAction(action, chA, chB, slot, autoFlip)
                val st = onBounceStatus()
                writeJson(
                    output,
                    if (ok) 200 else 400,
                    if (ok) "OK" else "Bad Request",
                    buildJsonObject {
                        put("ok", ok)
                        put("message", msg)
                        put("channelAId", st.channelAId)
                        put("channelAName", st.channelAName)
                        put("channelBId", st.channelBId)
                        put("channelBName", st.channelBName)
                        put("autoFlipEnabled", st.autoFlipEnabled)
                        put("activeChannelId", st.activeChannelId)
                        put("inCommercial", st.inCommercial)
                    }.toString(),
                    allowOrigin = allowedOrigin
                )
                return true
            }

            routeMethod == "GET" && path == "/api/channels/speed-dial" -> {
                val list = onGetSpeedDial()
                val body = buildJsonObject {
                    put("ok", true)
                    put("channels", buildJsonArray {
                        list.forEach { ch ->
                            add(buildJsonObject {
                                put("streamId", ch.streamId)
                                put("number", ch.number)
                                put("name", ch.name)
                                put("categoryId", ch.categoryId)
                                put("categoryName", ch.categoryName)
                                put("hasCatchUp", ch.hasCatchUp)
                                put("isFavorite", ch.isFavorite)
                                put("currentProgramTitle", ch.currentProgramTitle)
                                put("logoUrl", if (ch.hasLogo) "/api/channels/logo?streamId=${ch.streamId}" else "")
                            })
                        }
                    })
                }.toString()
                writeJson(output, 200, "OK", body, headOnly = isHead, allowOrigin = allowedOrigin)
                return true
            }

            request.method == "POST" && path == "/api/channels/speed-dial" -> {
                val obj = try {
                    json.parseToJsonElement(request.body).jsonObject
                } catch (_: Exception) {
                    writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                    return true
                }
                val ids = (obj["streamIds"] as? JsonArray).orEmpty().mapNotNull {
                    (it as? JsonPrimitive)?.content?.trim()?.takeIf { s -> s.isNotEmpty() }
                }
                val updated = onSetSpeedDial(ids)
                val body = buildJsonObject {
                    put("ok", true)
                    put("channels", buildJsonArray {
                        updated.forEach { ch ->
                            add(buildJsonObject {
                                put("streamId", ch.streamId)
                                put("number", ch.number)
                                put("name", ch.name)
                                put("currentProgramTitle", ch.currentProgramTitle)
                                put("isFavorite", ch.isFavorite)
                                put("logoUrl", if (ch.hasLogo) "/api/channels/logo?streamId=${ch.streamId}" else "")
                            })
                        }
                    })
                }.toString()
                writeJson(output, 200, "OK", body, allowOrigin = allowedOrigin)
                return true
            }

            request.method == "POST" && path == "/api/channels/tune-number" -> {
                val obj = try {
                    json.parseToJsonElement(request.body).jsonObject
                } catch (_: Exception) {
                    writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                    return true
                }
                val num = obj.stringOrNull("number").orEmpty().trim()
                if (num.isBlank()) {
                    writeError(output, 400, "Bad Request", "Missing channel number")
                    return true
                }
                val (ok, msg) = onTuneChannelNumber(num)
                writeJson(
                    output,
                    if (ok) 200 else 404,
                    if (ok) "OK" else "Not Found",
                    buildJsonObject {
                        put("ok", ok)
                        put("message", msg)
                        put("nowPlaying", nowPlayingToJson(currentNowPlaying()))
                    }.toString(),
                    allowOrigin = allowedOrigin
                )
                return true
            }

            routeMethod == "GET" && path == "/dlna/description.xml" -> {
                val h = dlnaHandlerProvider()
                if (h == null) writeError(output, 404, "Not Found", "DLNA disabled")
                else writeResponse(output, 200, "OK", "text/xml; charset=\"utf-8\"", h.deviceDescriptionXml().toByteArray(StandardCharsets.UTF_8), headOnly = isHead)
                return true
            }

            routeMethod == "GET" && path == "/dlna/avtransport.xml" -> {
                val h = dlnaHandlerProvider()
                if (h == null) writeError(output, 404, "Not Found", "DLNA disabled")
                else writeResponse(output, 200, "OK", "text/xml; charset=\"utf-8\"", h.avTransportScpdXml().toByteArray(StandardCharsets.UTF_8), headOnly = isHead)
                return true
            }

            routeMethod == "GET" && path == "/dlna/rendering.xml" -> {
                val h = dlnaHandlerProvider()
                if (h == null) writeError(output, 404, "Not Found", "DLNA disabled")
                else writeResponse(output, 200, "OK", "text/xml; charset=\"utf-8\"", h.renderingControlScpdXml().toByteArray(StandardCharsets.UTF_8), headOnly = isHead)
                return true
            }

            routeMethod == "GET" && path == "/dlna/connection.xml" -> {
                val h = dlnaHandlerProvider()
                if (h == null) writeError(output, 404, "Not Found", "DLNA disabled")
                else writeResponse(output, 200, "OK", "text/xml; charset=\"utf-8\"", h.connectionManagerScpdXml().toByteArray(StandardCharsets.UTF_8), headOnly = isHead)
                return true
            }

            request.method == "POST" && path == "/dlna/avtransport/control" -> {
                val h = dlnaHandlerProvider()
                if (h == null) writeError(output, 404, "Not Found", "DLNA disabled")
                else {
                    val (code, xml) = h.handleAvTransportAction(request.headers["soapaction"].orEmpty(), request.body)
                    writeResponse(output, code, if (code == 200) "OK" else "Internal Server Error", "text/xml; charset=\"utf-8\"", xml.toByteArray(StandardCharsets.UTF_8))
                }
                return true
            }

            request.method == "POST" && path == "/dlna/rendering/control" -> {
                val h = dlnaHandlerProvider()
                if (h == null) writeError(output, 404, "Not Found", "DLNA disabled")
                else {
                    val (code, xml) = h.handleRenderingControlAction(request.headers["soapaction"].orEmpty(), request.body)
                    writeResponse(output, code, if (code == 200) "OK" else "Internal Server Error", "text/xml; charset=\"utf-8\"", xml.toByteArray(StandardCharsets.UTF_8))
                }
                return true
            }

            request.method == "POST" && path == "/dlna/connection/control" -> {
                val h = dlnaHandlerProvider()
                if (h == null) writeError(output, 404, "Not Found", "DLNA disabled")
                else {
                    val (code, xml) = h.handleConnectionManagerAction(request.headers["soapaction"].orEmpty(), request.body)
                    writeResponse(output, code, if (code == 200) "OK" else "Internal Server Error", "text/xml; charset=\"utf-8\"", xml.toByteArray(StandardCharsets.UTF_8))
                }
                return true
            }

            else -> return false
        }
    }

    private suspend fun tryHandleAccountsRoute(
        routeMethod: String,
        request: HttpRequest,
        path: String,
        isHead: Boolean,
        output: OutputStream
    ): Boolean {
        when {
            routeMethod == "GET" && path == "/api/accounts" -> {
                val list = onListAccounts()
                writeJson(output, 200, "OK", buildJsonObject {
                    put("ok", true)
                    put("accounts", accountsToJsonArray(list))
                }.toString(), headOnly = isHead)
                return true
            }

            request.method == "POST" && path == "/api/accounts" -> {
                val obj = try {
                    json.parseToJsonElement(request.body).jsonObject
                } catch (_: Exception) {
                    writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                    return true
                }
                val id = obj.stringOrNull("id")?.trim()?.takeIf { it.isNotEmpty() }
                val label = obj.stringOrNull("label").orEmpty()
                val serverUrl = obj.stringOrNull("serverUrl").orEmpty()
                val username = obj.stringOrNull("username").orEmpty()
                val password = obj.stringOrNull("password").orEmpty()
                val enabled = (obj["enabled"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: true
                onUpsertAccount(id, label, serverUrl, username, password, enabled).onSuccess { saved ->
                    val list = onListAccounts()
                    writeJson(output, 200, "OK", buildJsonObject {
                        put("ok", true)
                        put("account", buildJsonObject {
                            put("id", saved.id)
                            put("label", saved.label)
                            put("displayLabel", saved.displayLabel)
                            put("serverUrl", saved.serverUrl)
                            put("username", saved.username)
                            put("enabled", saved.enabled)
                            put("isPrimary", saved.isPrimary)
                        })
                        put("accounts", accountsToJsonArray(list))
                    }.toString())
                }.onFailure { err ->
                    val code = if (err is IllegalArgumentException) 400 else 500
                    val reason = if (code == 400) "Bad Request" else "Internal Server Error"
                    writeError(output, code, reason, err.message ?: "Failed to save account")
                }
                return true
            }

            request.method == "POST" && path == "/api/accounts/toggle" -> {
                val obj = try {
                    json.parseToJsonElement(request.body).jsonObject
                } catch (_: Exception) {
                    writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                    return true
                }
                val id = obj.stringOrNull("id").orEmpty().trim()
                val enabled = (obj["enabled"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull()
                if (id.isBlank() || enabled == null) {
                    writeError(output, 400, "Bad Request", "id and enabled (boolean) are required")
                    return true
                }
                onToggleAccount(id, enabled).onSuccess {
                    writeJson(output, 200, "OK", buildJsonObject {
                        put("ok", true)
                        put("accounts", accountsToJsonArray(onListAccounts()))
                    }.toString())
                }.onFailure { err ->
                    writeError(output, 400, "Bad Request", err.message ?: "Failed to toggle account")
                }
                return true
            }

            request.method == "POST" && path == "/api/accounts/delete" -> {
                val obj = try {
                    json.parseToJsonElement(request.body).jsonObject
                } catch (_: Exception) {
                    writeError(output, 400, "Bad Request", "Request body must be a valid JSON object")
                    return true
                }
                val id = obj.stringOrNull("id").orEmpty().trim()
                if (id.isBlank()) {
                    writeError(output, 400, "Bad Request", "id is required")
                    return true
                }
                val deleted = onDeleteAccount(id)
                writeJson(output, if (deleted) 200 else 404, if (deleted) "OK" else "Not Found", buildJsonObject {
                    put("ok", deleted)
                    put("deleted", deleted)
                    put("accounts", accountsToJsonArray(onListAccounts()))
                }.toString())
                return true
            }

            else -> return false
        }
    }

    private fun accountsToJsonArray(list: List<ResolvedXtreamAccount>) = buildJsonArray {
        list.forEach { r ->
            val a = r.account
            add(buildJsonObject {
                put("id", a.id)
                put("label", a.label)
                put("displayLabel", a.displayLabel)
                put("serverUrl", a.serverUrl)
                put("username", a.username)
                put("enabled", a.enabled)
                put("isPrimary", a.isPrimary)
                put("status", r.status)
                put("liveCount", r.liveCount)
                put("vodCount", r.vodCount)
                put("seriesCount", r.seriesCount)
            })
        }
    }

    private fun buildStateJson(settings: LauncherSettings, snapshot: WebSettingsSnapshot): JsonObject = buildJsonObject {
        put("settings", SettingsSchema.toJsonObject(settings))
        put("accounts", accountsToJsonArray(snapshot.accounts))
        put("capabilities", buildJsonObject {
            put("hasRoot", snapshot.systemHealth.hasRoot)
            put("platform", snapshot.systemHealth.platform)
            put("platformLabel", snapshot.systemHealth.platformLabel)
            put("isFireOs", snapshot.systemHealth.isFireOs)
        })
        val (s1Loaded, s1Source, s1Path) = com.xtreamtv.launcher.data.assistant.System1Router.statusSnapshot()
        put("system1Router", buildJsonObject {
            put("loaded", s1Loaded)
            put("source", s1Source)
            put("path", s1Path)
        })
        put("rows", buildJsonArray {
            snapshot.rows.forEach { row ->
                add(buildJsonObject {
                    put("id", row.id)
                    put("title", row.title)
                    put("kind", row.kind.name)
                    put("itemCount", row.itemCount)
                    put("isHidden", row.isHidden)
                })
            }
        })
        put("tailscale", tailscaleToJson(snapshot.tailscale))
        put("connection", buildJsonObject {
            put("label", snapshot.connectionLabel)
            put("activeBaseUrl", snapshot.activeBaseUrl)
        })
        put("favoriteChannelNames", buildJsonObject {
            snapshot.favoriteChannelNames.forEach { (id, name) -> put(id, name) }
        })
        put("nowPlaying", nowPlayingToJson(snapshot.nowPlaying))
        put("wifi", wifiToJson(snapshot.wifiState))
        snapshot.diagnostics?.let { put("diagnostics", diagnosticsToJson(it)) }
    }

    private fun wifiToJson(wifi: WifiUiState): JsonObject = buildJsonObject {
        put("hasRootWifiControl", wifi.hasRootWifiControl)
        put("hasLocationPermission", wifi.hasLocationPermission)
        put("isScanning", wifi.isScanning)
        put("isConnecting", wifi.isConnecting)
        put("status", buildJsonObject {
            put("isWifiEnabled", wifi.status.isWifiEnabled)
            put("isConnected", wifi.status.isConnected)
            put("connectedSsid", wifi.status.connectedSsid)
            put("ipAddress", wifi.status.ipAddress)
            put("rssi", wifi.status.rssi)
            put("signalBars", WifiNetworkParser.signalBars(wifi.status.rssi))
            put("linkSpeedMbps", wifi.status.linkSpeedMbps)
            put("frequencyMhz", wifi.status.frequencyMhz)
            put("captivePortalDetected", wifi.status.captivePortalDetected)
            put("captivePortalUrl", wifi.status.captivePortalUrl)
        })
        put("savedNetworks", buildJsonArray {
            wifi.savedNetworks.forEach { n ->
                add(buildJsonObject {
                    put("networkId", n.networkId)
                    put("ssid", n.ssid)
                    put("security", n.security.name)
                })
            }
        })
        put("scannedNetworks", buildJsonArray {
            wifi.scannedNetworks.forEach { n ->
                add(buildJsonObject {
                    put("ssid", n.ssid)
                    put("rssi", n.rssi)
                    put("signalBars", WifiNetworkParser.signalBars(n.rssi))
                    put("frequencyMhz", n.frequencyMhz)
                    put("security", n.security.name)
                    put("isSaved", n.isSaved)
                    put("isConnected", n.isConnected)
                })
            }
        })
    }

    private fun diagnosticsToJson(report: ConnectionDiagnosticsReport): JsonObject = buildJsonObject {
        put("timestampMs", report.timestampMs)
        put("summary", report.summary)
        put("steps", buildJsonArray {
            report.steps.forEach { step ->
                add(buildJsonObject {
                    put("name", step.name)
                    put("status", step.status.name)
                    put("detail", step.detail)
                    step.latencyMs?.let { put("latencyMs", it) }
                })
            }
        })
    }

    private fun parseQueryParams(rawPath: String): Map<String, String> {
        val qIdx = rawPath.indexOf('?')
        if (qIdx == -1 || qIdx == rawPath.lastIndex) return emptyMap()
        val query = rawPath.substring(qIdx + 1)
        val out = mutableMapOf<String, String>()
        query.split('&').forEach { pair ->
            if (pair.isBlank()) return@forEach
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val k = runCatching { URLDecoder.decode(pair.substring(0, eq), "UTF-8") }.getOrDefault(pair.substring(0, eq))
                val v = runCatching { URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrDefault(pair.substring(eq + 1))
                out[k] = v
            }
        }
        return out
    }

    private fun currentNowPlaying(): RemoteNowPlaying =
        nowPlayingProvider?.invoke() ?: snapshotProvider().nowPlaying

    private fun nowPlayingToJson(np: RemoteNowPlaying): JsonObject = buildJsonObject {
        put("screen", np.screen)
        put("title", np.title)
        put("subtitle", np.subtitle)
        put("isPlaying", np.isPlaying)
        put("isLive", np.isLive)
        put("canRestart", np.canRestart)
        put("aiCcEnabled", np.aiCcEnabled)
        put("aiCcListening", np.aiCcListening)
        put("nativeCcEnabled", np.nativeCcEnabled)
        put("inCommercial", np.inCommercial)
        put("commercialSpanCount", np.commercialSpanCount)
        if (np.streamId.isNotBlank()) put("streamId", np.streamId)
        put("logoUrl", if (np.hasLogo && np.streamId.isNotBlank()) "/api/channels/logo?streamId=${np.streamId}" else "")
        put("mediaKind", np.mediaKind)
        put("positionMs", np.positionMs)
        put("durationMs", np.durationMs)
        put("seekable", np.seekable)
        put("isPaused", np.isPaused)
        put("programRemainingMinutes", np.programRemainingMinutes)
        put("tvMutedForListen", np.tvMutedForListen)
        put("remoteAudioActive", np.remoteAudioActive)
    }

    private fun servicesToJsonArray(list: List<TailscaleServicePeer>) = buildJsonArray {
        list.forEach { s ->
            add(buildJsonObject {
                put("kind", s.kind)
                put("name", s.name)
                put("url", s.url)
                put("hostName", s.hostName)
                put("dnsName", s.dnsName)
                s.version?.let { put("version", it) }
            })
        }
    }

    private fun taildropToJsonArray(list: List<TaildropWaitingFile>) = buildJsonArray {
        list.forEach { f ->
            add(buildJsonObject {
                put("name", f.name)
                put("sizeBytes", f.sizeBytes)
            })
        }
    }

    private fun tailscaleToJson(ts: EmbeddedTailscaleState): JsonObject = buildJsonObject {
        put("status", ts.status.name)
        put("statusLabel", ts.status.label)
        put("isConnected", ts.isConnected)
        put("selfIp", ts.selfIp)
        put("selfDnsName", ts.selfDnsName)
        put("tailnetName", ts.tailnetName)
        put("tailnetWebUrl", ts.tailnetWebUrl)
        put("forwardProxyAddr", ts.forwardProxyAddr)
        put("remoteAdbEnabled", ts.remoteAdbEnabled)
        put("remoteAdbAddress", ts.remoteAdbAddress)
        put("activeExitNodeId", ts.activeExitNodeId)
        put("authUrl", ts.authUrl)
        put("errorMessage", ts.errorMessage ?: "")
        put("exitNodes", buildJsonArray {
            ts.exitNodes.forEach { e ->
                add(buildJsonObject {
                    put("id", e.id)
                    put("hostName", e.hostName)
                    put("dnsName", e.dnsName)
                    put("ip", e.ip)
                    put("os", e.os)
                    put("online", e.online)
                    put("active", e.active)
                })
            }
        })
        put("tvPeers", buildJsonArray {
            ts.tvPeers.forEach { p ->
                add(buildJsonObject {
                    put("id", p.id)
                    put("hostName", p.hostName)
                    put("dnsName", p.dnsName)
                    put("ip", p.ip)
                    put("online", p.online)
                    put("webUrl", p.webUrl)
                })
            }
        })
        put("discoveredServices", servicesToJsonArray(ts.discoveredServices))
        put("waitingTaildropFiles", taildropToJsonArray(ts.waitingTaildropFiles))
    }

    private fun assistantStateToJson(state: AssistantUiState): JsonObject = buildJsonObject {
        put("phase", state.phase.name)
        put("lastTranscript", state.lastTranscript)
        put("lastReply", state.lastReply)
        put("errorMessage", state.errorMessage ?: "")
        put("isLoadingModels", state.isLoadingModels)
        put("localTts", localTtsStateToJson(state.localTtsState))
        put("localLlm", localLlmStateToJson(state.localLlmState))
        put("availableModels", buildJsonArray { state.availableModels.forEach { add(JsonPrimitive(it)) } })
        put("history", buildJsonArray {
            state.history.forEach { turn ->
                add(buildJsonObject {
                    put("role", turn.role)
                    put("text", turn.text)
                    put("timestampMs", turn.timestampMs)
                    put("actions", buildJsonArray {
                        turn.actions.forEach { a ->
                            add(buildJsonObject {
                                put("tool", a.tool)
                                put("summary", a.summary)
                            })
                        }
                    })
                })
            }
        })
    }

    private fun localTtsStateToJson(state: LocalTtsState): JsonObject = buildJsonObject {
        when (state) {
            LocalTtsState.NotDownloaded -> put("status", "NOT_DOWNLOADED")
            is LocalTtsState.Downloading -> {
                put("status", "DOWNLOADING")
                put("progressPercent", state.progressPercent)
                put("stage", state.stage)
            }
            is LocalTtsState.Ready -> {
                put("status", "READY")
                put("totalBytes", state.totalBytes)
            }
            is LocalTtsState.Error -> {
                put("status", "ERROR")
                put("message", state.message)
            }
        }
    }

    private fun localLlmStateToJson(state: LocalLlmState): JsonObject = buildJsonObject {
        when (state) {
            LocalLlmState.NotDownloaded -> put("status", "NOT_DOWNLOADED")
            is LocalLlmState.Downloading -> {
                put("status", "DOWNLOADING")
                put("progressPercent", state.progressPercent)
                put("stage", state.stage)
            }
            is LocalLlmState.Ready -> {
                put("status", "READY")
                put("totalBytes", state.totalBytes)
                put("fileName", state.fileName)
                put("serverRunning", state.serverRunning)
                put("hasMmproj", state.hasMmproj)
                put("mmprojFileName", state.mmprojFileName)
            }
            is LocalLlmState.Error -> {
                put("status", "ERROR")
                put("message", state.message)
            }
        }
    }

    private fun otaStateToJson(state: OtaUpdateState): JsonObject = buildJsonObject {
        put("currentVersion", state.currentVersion)
        when (state) {
            is OtaUpdateState.Idle -> put("status", "IDLE")
            is OtaUpdateState.Checking -> put("status", "CHECKING")
            is OtaUpdateState.UpToDate -> {
                put("status", "UP_TO_DATE")
                put("latestTag", state.latestTag)
            }
            is OtaUpdateState.Available -> {
                put("status", "AVAILABLE")
                put("tagName", state.release.tagName)
                put("title", state.release.title)
                put("apkName", state.release.apkName)
                put("apkSizeBytes", state.release.apkSizeBytes)
                put("notes", state.release.notes.take(400))
            }
            is OtaUpdateState.Downloading -> {
                put("status", "DOWNLOADING")
                put("progressPercent", state.progressPercent)
                put("stage", state.stage)
            }
            is OtaUpdateState.Installing -> {
                put("status", "INSTALLING")
                put("tagName", state.tagName)
            }
            is OtaUpdateState.Installed -> {
                put("status", "INSTALLED")
                put("tagName", state.tagName)
            }
            is OtaUpdateState.Error -> {
                put("status", "ERROR")
                put("message", state.message)
            }
        }
    }

    private fun reminderToJson(r: ShowReminder): JsonObject = buildJsonObject {
        put("id", r.id)
        put("streamId", r.streamId)
        put("channelName", r.channelName)
        put("showTitle", r.showTitle)
        put("startTimeMs", r.startTimeMs)
        put("leadMinutes", r.leadMinutes)
        put("triggerTimeMs", r.triggerTimeMs)
        put("fired", r.fired)
    }

    private fun deepLinkResultToJson(res: DeepLinkLaunchResult): JsonObject = buildJsonObject {
        put("ok", res.ok)
        put("resolvedUri", res.resolvedUri)
        put("packageName", res.packageName)
        put("usedRootFallback", res.usedRootFallback)
        put("message", res.message)
    }

    private fun shortcutToJson(sc: DeepLinkShortcut): JsonObject = buildJsonObject {
        put("id", sc.id)
        put("name", sc.name)
        put("description", sc.description)
        put("uriTemplate", sc.uriTemplate)
        put("packageName", sc.packageName)
        put("action", sc.action)
        put("builtIn", sc.builtIn)
    }

    private fun shortcutsToJsonArray(list: List<DeepLinkShortcut>) = buildJsonArray {
        list.forEach { add(shortcutToJson(it)) }
    }

    private fun amazonBloatToJsonArray(list: List<AmazonBloatApp>) = buildJsonArray {
        list.forEach { app ->
            add(buildJsonObject {
                put("packageName", app.packageName)
                put("label", app.label)
                put("permanentDisableSafe", app.permanentDisableSafe)
                put("installed", app.installed)
                put("enabled", app.enabled)
                put("running", app.running)
            })
        }
    }

    private fun systemHealthToJson(h: SystemHealthSnapshot): JsonObject = buildJsonObject {
        put("hasRoot", h.hasRoot)
        put("platform", h.platform)
        put("platformLabel", h.platformLabel)
        put("isFireOs", h.isFireOs)
        h.socTempC?.let { put("socTempC", it) }
        put("thermalZones", buildJsonArray {
            h.thermalZones.forEach { z ->
                add(buildJsonObject {
                    put("zone", z.zone)
                    put("type", z.type)
                    put("tempC", z.tempC)
                })
            }
        })
        put("memTotalMb", h.memTotalMb)
        put("memAvailableMb", h.memAvailableMb)
        put("memUsedMb", h.memUsedMb)
        put("zramTotalMb", h.zramTotalMb)
        put("zramUsedMb", h.zramUsedMb)
        put("zramCompressedMb", h.zramCompressedMb)
        put("zramAlgorithm", h.zramAlgorithm)
        put("swappiness", h.swappiness)
        put("uptimeSec", h.uptimeSec)
        put("loadAvg", h.loadAvg)
        put("hdmiCecEnabled", h.hdmiCecEnabled)
        put("hdmiAutoOffEnabled", h.hdmiAutoOffEnabled)
        put("privateDnsMode", h.privateDnsMode)
        put("privateDnsSpecifier", h.privateDnsSpecifier)
        put("wifiMacCurrent", h.wifiMacCurrent)
        put("wifiMacFactory", h.wifiMacFactory)
        put("remapperRunning", h.remapperRunning)
        put("remapperDevice", h.remapperDevice)
        put("lastCapturedKey", h.lastCapturedKey)
        put("timestampMs", h.timestampMs)
    }

    private fun remindersToJsonArray(list: List<ShowReminder>) = buildJsonArray {
        list.forEach { add(reminderToJson(it)) }
    }

    private fun readHttpHeaders(input: BufferedInputStream, output: OutputStream): HttpRequestHead? {
        val headerBytes = ByteArrayOutputStream()
        var matched = 0
        while (headerBytes.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b == -1) return null
            headerBytes.write(b)
            matched = when {
                (matched == 0 || matched == 2) && b == '\r'.code -> matched + 1
                (matched == 1 || matched == 3) && b == '\n'.code -> matched + 1
                b == '\r'.code -> 1
                else -> 0
            }
            if (matched == 4) break
        }
        if (matched != 4) {
            runCatching { writeError(output, 431, "Request Header Fields Too Large", "Header exceeds limit") }
            return null
        }
        val headerText = headerBytes.toString(StandardCharsets.ISO_8859_1.name())
        val lines = headerText.split("\r\n").filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null

        val requestParts = lines.first().split(' ')
        if (requestParts.size < 2) return null
        val method = requestParts[0].uppercase()
        val path = requestParts[1]

        val headers = mutableMapOf<String, String>()
        for (i in 1 until lines.size) {
            val idx = lines[i].indexOf(':')
            if (idx > 0) {
                val k = lines[i].substring(0, idx).trim().lowercase()
                val v = lines[i].substring(idx + 1).trim()
                headers[k] = v
            }
        }

        return HttpRequestHead(method = method, path = path, headers = headers)
    }

    private fun readHttpBody(head: HttpRequestHead, input: BufferedInputStream, output: OutputStream): HttpRequest? {
        val rawLen = head.headers["content-length"]?.toLongOrNull() ?: 0L
        if (rawLen < 0L || rawLen > MAX_BODY_BYTES.toLong()) {
            writeError(output, 413, "Payload Too Large", "Request body exceeds maximum size")
            return null
        }
        val contentLength = rawLen.toInt()
        if (head.headers["expect"]?.equals("100-continue", ignoreCase = true) == true) {
            output.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray(StandardCharsets.ISO_8859_1))
            output.flush()
        }

        val bodyBytes = ByteArray(contentLength)
        var readTotal = 0
        while (readTotal < contentLength) {
            val read = input.read(bodyBytes, readTotal, contentLength - readTotal)
            if (read == -1) break
            readTotal += read
        }
        if (readTotal < contentLength) {
            writeError(output, 400, "Bad Request", "Incomplete request body")
            return null
        }

        return HttpRequest(
            method = head.method,
            path = head.path,
            headers = head.headers,
            body = String(bodyBytes, 0, readTotal, StandardCharsets.UTF_8)
        )
    }

    private fun serveCastMediaFile(
        output: OutputStream,
        media: CachedCastMedia,
        rangeHeader: String?,
        headOnly: Boolean
    ) {
        val total = media.file.length()
        if (total <= 0L) {
            writeError(output, 404, "Not Found", "Cast media empty")
            return
        }
        var start = 0L
        var end = total - 1L
        var isPartial = false
        if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=", ignoreCase = true)) {
            val spec = rangeHeader.substringAfter('=').substringBefore(',').trim()
            val dash = spec.indexOf('-')
            if (dash >= 0) {
                val sPart = spec.substring(0, dash).trim()
                val ePart = spec.substring(dash + 1).trim()
                if (sPart.isNotEmpty()) {
                    start = sPart.toLongOrNull() ?: 0L
                    end = ePart.toLongOrNull() ?: (total - 1L)
                } else if (ePart.isNotEmpty()) {
                    val suffix = ePart.toLongOrNull() ?: 0L
                    start = (total - suffix).coerceAtLeast(0L)
                    end = total - 1L
                }
                if (start < 0L || start >= total || start > end) {
                    val hdr416 = (
                        "HTTP/1.1 416 Range Not Satisfiable\r\n" +
                            "Content-Range: bytes */$total\r\n" +
                            "Content-Length: 0\r\n" +
                            "Connection: close\r\n\r\n"
                        ).toByteArray(StandardCharsets.ISO_8859_1)
                    output.write(hdr416)
                    output.flush()
                    return
                }
                end = end.coerceAtMost(total - 1L)
                isPartial = true
            }
        }
        val contentLen = (end - start + 1L).coerceAtLeast(0L)
        val headers = buildString {
            append(if (isPartial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
            append("Content-Type: ").append(media.mimeType).append("\r\n")
            append("Content-Length: ").append(contentLen).append("\r\n")
            append("Accept-Ranges: bytes\r\n")
            if (isPartial) {
                append("Content-Range: bytes ").append(start).append('-').append(end).append('/').append(total).append("\r\n")
            }
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(StandardCharsets.ISO_8859_1)
        output.write(headers)
        if (!headOnly && contentLen > 0L) {
            RandomAccessFile(media.file, "r").use { raf ->
                raf.seek(start)
                val buf = ByteArray(64 * 1024)
                var remaining = contentLen
                while (remaining > 0L) {
                    val toRead = minOf(buf.size.toLong(), remaining).toInt()
                    val n = raf.read(buf, 0, toRead)
                    if (n <= 0) break
                    output.write(buf, 0, n)
                    remaining -= n
                }
            }
        }
        output.flush()
    }

    private fun writeJson(
        output: OutputStream,
        code: Int,
        reason: String,
        jsonBody: String,
        headOnly: Boolean = false,
        allowOrigin: String? = null
    ) {
        writeResponse(
            output,
            code,
            reason,
            "application/json; charset=utf-8",
            jsonBody.toByteArray(StandardCharsets.UTF_8),
            headOnly = headOnly,
            allowOrigin = allowOrigin
        )
    }

    private fun writeError(output: OutputStream, code: Int, reason: String, message: String) {
        val body = buildJsonObject { put("error", message) }.toString()
        writeJson(output, code, reason, body)
    }

    private fun writeRootError(output: OutputStream, err: Throwable, fallbackMsg: String) {
        if (err is RootUnavailableException) {
            val body = buildJsonObject {
                put("error", err.message ?: fallbackMsg)
                put("requiresRoot", true)
            }.toString()
            writeJson(output, 501, "Not Implemented", body)
        } else {
            val code = if (err is IllegalArgumentException) 400 else 500
            val reason = if (code == 400) "Bad Request" else "Internal Server Error"
            writeError(output, code, reason, err.message ?: fallbackMsg)
        }
    }

    private fun writeResponse(
        output: OutputStream,
        code: Int,
        reason: String,
        contentType: String,
        body: ByteArray,
        headOnly: Boolean = false,
        extraHeaders: Map<String, String> = emptyMap(),
        allowOrigin: String? = null
    ) {
        val headers = buildString {
            append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            val hasCustomCacheControl = extraHeaders.keys.any { it.equals("Cache-Control", ignoreCase = true) }
            if (!hasCustomCacheControl) {
                append("Cache-Control: no-store\r\n")
            }
            if (allowOrigin != null) {
                append("Access-Control-Allow-Origin: ").append(allowOrigin).append("\r\n")
                append("Vary: Origin\r\n")
            }
            append("Access-Control-Allow-Methods: GET, HEAD, POST, PATCH, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Content-Type, X-Xtream-Pin\r\n")
            extraHeaders.forEach { (k, v) ->
                append(k).append(": ").append(v).append("\r\n")
            }
            append("Connection: close\r\n")
            append("\r\n")
        }.toByteArray(StandardCharsets.ISO_8859_1)
        output.write(headers)
        if (!headOnly && body.isNotEmpty()) output.write(body)
        output.flush()
    }

    private fun sameOriginOrNull(origin: String?, host: String?): String? {
        val cleanOrigin = origin?.trim().orEmpty()
        val cleanHost = host?.trim().orEmpty()
        if (cleanOrigin.isBlank() || cleanHost.isBlank()) return null
        val originHostPort = cleanOrigin.substringAfter("://", "").substringBefore('/')
        return if (originHostPort.equals(cleanHost, ignoreCase = true)) cleanOrigin else null
    }

    private fun JsonObject.stringOrNull(key: String): String? {
        val prim = this[key] as? JsonPrimitive ?: return null
        return if (prim.isString) prim.content else null
    }

    private data class HttpRequestHead(
        val method: String,
        val path: String,
        val headers: Map<String, String>
    )

    private data class HttpRequest(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val body: String
    )

    companion object {
        private const val MAX_HEADER_BYTES = 16 * 1024
        private const val MAX_BODY_BYTES = 8 * 1024 * 1024
        private const val MAX_CHANNEL_RESULTS = 250

        fun resolveLocalUrls(port: Int, tailscaleIp: String? = null): List<String> {
            if (port <= 0) return emptyList()
            val urls = linkedSetOf<String>()
            val lanIps = mutableListOf<String>()
            val otherIps = mutableListOf<String>()

            runCatching {
                val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
                while (ifaces.hasMoreElements()) {
                    val iface = ifaces.nextElement()
                    if (!iface.isUp || iface.isLoopback) continue
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                            val ip = addr.hostAddress ?: continue
                            if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                                lanIps.add(ip)
                            } else {
                                otherIps.add(ip)
                            }
                        }
                    }
                }
            }

            lanIps.forEach { urls.add("http://$it:$port") }
            otherIps.forEach { urls.add("http://$it:$port") }
            if (!tailscaleIp.isNullOrBlank()) {
                urls.add("http://${tailscaleIp.trim()}:$port")
            }
            return urls.toList()
        }
    }
}
