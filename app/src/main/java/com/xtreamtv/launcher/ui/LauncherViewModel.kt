package com.xtreamtv.launcher.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.wifi.WifiManager
import android.provider.Settings
import com.xtreamtv.launcher.data.cast.AirPlayPlaybackState
import com.xtreamtv.launcher.data.cast.AirPlayReceiver
import com.xtreamtv.launcher.data.cast.CastMediaCache
import com.xtreamtv.launcher.data.cast.CastRouteDecision
import com.xtreamtv.launcher.data.cast.CastUrlRouter
import com.xtreamtv.launcher.data.cast.DlnaPlaybackState
import com.xtreamtv.launcher.data.cast.DlnaSoapHandler
import com.xtreamtv.launcher.data.cast.DlnaSsdpResponder
import com.xtreamtv.launcher.data.web.BounceStatusSnapshot
import com.xtreamtv.launcher.data.web.CastActionResult
import com.xtreamtv.launcher.data.web.CastReceiversStatus
import com.xtreamtv.launcher.data.web.LiveTranscriptLine
import com.xtreamtv.launcher.data.web.LiveTranscriptSnapshot
import android.util.Log
import android.view.KeyEvent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xtreamtv.launcher.data.apps.AppArtwork
import com.xtreamtv.launcher.data.apps.InstalledAppsRepository
import com.xtreamtv.launcher.data.assistant.AssistantAudioPlayer
import com.xtreamtv.launcher.data.assistant.AssistantHarness
import com.xtreamtv.launcher.data.assistant.AssistantPhase
import com.xtreamtv.launcher.data.assistant.AssistantReply
import com.xtreamtv.launcher.data.assistant.AssistantUiState
import com.xtreamtv.launcher.data.assistant.InferencePriority
import com.xtreamtv.launcher.data.assistant.LocalLlmManager
import com.xtreamtv.launcher.data.assistant.LocalLlmState
import com.xtreamtv.launcher.data.assistant.LocalLlmTestResult
import com.xtreamtv.launcher.data.assistant.LocalSttTranscriber
import com.xtreamtv.launcher.data.assistant.LocalTtsManager
import com.xtreamtv.launcher.data.assistant.LocalTtsState
import com.xtreamtv.launcher.data.assistant.OpenAiAssistantClient
import com.xtreamtv.launcher.data.assistant.SYSTEM_MODEL_ID
import com.xtreamtv.launcher.data.assistant.SystemSttRecognizer
import com.xtreamtv.launcher.data.assistant.SystemTtsEngine
import com.xtreamtv.launcher.data.assistant.VoiceFeedbackStore
import com.xtreamtv.launcher.data.player.LiveTimeshiftServer
import com.xtreamtv.launcher.data.player.VideoFrameGrabber
import com.xtreamtv.launcher.data.player.VideoFrameRingBuffer
import com.xtreamtv.launcher.data.update.OtaUpdateManager
import com.xtreamtv.launcher.data.update.OtaUpdateState
import com.xtreamtv.launcher.data.model.CaptionBackgroundStyle
import com.xtreamtv.launcher.data.model.CaptionPosition
import com.xtreamtv.launcher.data.model.CaptionTextColor
import com.xtreamtv.launcher.data.model.CaptionTextSize
import com.xtreamtv.launcher.data.captions.CaptionSearchHit
import com.xtreamtv.launcher.data.captions.HighlightKind
import com.xtreamtv.launcher.data.captions.HighlightTimelineCache
import com.xtreamtv.launcher.data.captions.TimelineHighlight
import com.xtreamtv.launcher.data.harness.AiTvIntelligenceService
import com.xtreamtv.launcher.data.harness.ChannelSportsBadge
import com.xtreamtv.launcher.data.harness.CuratorPick
import com.xtreamtv.launcher.data.harness.SessionHistoryStore
import com.xtreamtv.launcher.data.harness.SoulProfileStore
import com.xtreamtv.launcher.data.harness.WatchAutomationRule
import com.xtreamtv.launcher.data.harness.WatchAutomationStore
import com.xtreamtv.launcher.data.harness.WatchTriggerEvaluator
import com.xtreamtv.launcher.data.harness.WebLookupService
import com.xtreamtv.launcher.data.harness.WebhookStore
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Collections
import com.xtreamtv.launcher.data.audio.RemoteAudioStreamHub
import com.xtreamtv.launcher.data.harness.CuratorResult
import com.xtreamtv.launcher.data.harness.XRayContextResult
import com.xtreamtv.launcher.data.model.SmartAudioProfile
import com.xtreamtv.launcher.data.captions.AiCaptionModelManager
import com.xtreamtv.launcher.data.captions.CaptionEnginePool
import com.xtreamtv.launcher.data.captions.CaptionTranscriptBuffer
import com.xtreamtv.launcher.data.captions.ModelDownloadState
import com.xtreamtv.launcher.data.harness.BuiltInAppDirectory
import com.xtreamtv.launcher.data.harness.DeepLinkExecutor
import com.xtreamtv.launcher.data.harness.DeepLinkLaunchResult
import com.xtreamtv.launcher.data.harness.HarnessShortcutStore
import com.xtreamtv.launcher.data.captions.CaptionTimelineCache
import com.xtreamtv.launcher.data.harness.CatchMeUpResult
import com.xtreamtv.launcher.data.harness.CatchMeUpService
import com.xtreamtv.launcher.data.harness.CrunchTimeAlert
import com.xtreamtv.launcher.data.harness.GameStatsSummary
import com.xtreamtv.launcher.data.harness.LiveSportsChannelEntry
import com.xtreamtv.launcher.data.harness.LiveSportsClient
import com.xtreamtv.launcher.data.harness.LiveSportsGame
import com.xtreamtv.launcher.data.harness.LiveSportsRepository
import com.xtreamtv.launcher.data.harness.MatchedPlayingGame
import com.xtreamtv.launcher.data.harness.RoutineRunResult
import com.xtreamtv.launcher.data.harness.RoutineStep
import com.xtreamtv.launcher.data.harness.SportsEpgEnricher
import com.xtreamtv.launcher.data.harness.SportsMatchSuggestion
import com.xtreamtv.launcher.data.harness.TvRoutineStore
import com.xtreamtv.launcher.data.assistant.ShowReminder
import com.xtreamtv.launcher.data.assistant.ShowReminderStore
import com.xtreamtv.launcher.data.assistant.System1Router
import com.xtreamtv.launcher.data.assistant.VoiceRecorder
import com.xtreamtv.launcher.data.model.AppTintColor
import java.io.File
import com.xtreamtv.launcher.data.model.BufferProfile
import com.xtreamtv.launcher.data.model.ChannelEpgData
import com.xtreamtv.launcher.data.model.EmbeddedTailscaleStatus
import com.xtreamtv.launcher.data.model.EpgProgram
import com.xtreamtv.launcher.data.model.FullscreenPlaybackTarget
import com.xtreamtv.launcher.data.model.HomeNavSection
import com.xtreamtv.launcher.data.model.HomeRowConfig
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.MediaCategory
import com.xtreamtv.launcher.data.model.ResolvedXtreamAccount
import com.xtreamtv.launcher.data.model.SeriesEpisode
import com.xtreamtv.launcher.data.model.StreamFormat
import com.xtreamtv.launcher.data.model.TvAppInfo
import com.xtreamtv.launcher.data.model.VodMovie
import com.xtreamtv.launcher.data.model.VodSeries
import com.xtreamtv.launcher.data.model.WatchHistoryItem
import com.xtreamtv.launcher.data.model.WatchHistoryKind
import com.xtreamtv.launcher.data.model.XtreamAccount
import com.xtreamtv.launcher.data.model.XtreamCatalogPayload
import com.xtreamtv.launcher.data.network.ConnectionDiagnosticsRunner
import com.xtreamtv.launcher.data.network.WifiNetworkManager
import com.xtreamtv.launcher.data.network.WifiSecurityType
import com.xtreamtv.launcher.data.root.CapturedRemoteKey
import com.xtreamtv.launcher.data.root.FireTvRemoteButton
import com.xtreamtv.launcher.data.root.RemapButtonAction
import com.xtreamtv.launcher.data.root.RemoteButtonRemapper
import com.xtreamtv.launcher.data.root.RootToolsManager
import com.xtreamtv.launcher.data.root.RootToolsParsers
import com.xtreamtv.launcher.data.root.RootUnavailableException
import com.xtreamtv.launcher.data.root.SavedWifiCredential
import com.xtreamtv.launcher.data.root.SwappinessProfile
import com.xtreamtv.launcher.data.root.SystemHealthSnapshot
import com.xtreamtv.launcher.data.settings.SettingsRepository
import com.xtreamtv.launcher.data.settings.WatchHistoryReducer
import com.xtreamtv.launcher.data.settings.WatchHistoryRepository
import com.xtreamtv.launcher.data.vpn.EmbeddedTailscaleManager
import com.xtreamtv.launcher.data.vpn.TailscaleController
import com.xtreamtv.launcher.data.web.LocalWebSettingsServer
import com.xtreamtv.launcher.data.web.RemoteAction
import com.xtreamtv.launcher.data.web.RemoteCommand
import com.xtreamtv.launcher.data.web.RemoteNowPlaying
import com.xtreamtv.launcher.data.web.WebChannelSummary
import com.xtreamtv.launcher.data.web.WebSettingsSnapshot
import com.xtreamtv.launcher.data.xtream.CatalogCacheRepository
import com.xtreamtv.launcher.data.xtream.ChannelLogoRepository
import com.xtreamtv.launcher.data.xtream.XtreamAccountStore
import com.xtreamtv.launcher.data.xtream.XtreamApi
import com.xtreamtv.launcher.data.xtream.XtreamCatalogMerger
import com.xtreamtv.launcher.ui.coordinators.CastPlaybackCoordinator
import com.xtreamtv.launcher.ui.coordinators.ChannelQuickSwitchCoordinator
import com.xtreamtv.launcher.ui.coordinators.EpgCacheCoordinator
import com.xtreamtv.launcher.data.xtream.XtreamDemoDataProvider
import com.xtreamtv.launcher.data.xtream.XtreamUrlBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URI
import java.util.concurrent.atomic.AtomicLong

sealed interface RemoteUiEvent {
    data class KeyCode(val keyCode: Int) : RemoteUiEvent
    data object Back : RemoteUiEvent
    data class TypeText(val text: String) : RemoteUiEvent
}

class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepository = SettingsRepository(application)
    private val watchHistoryRepository = WatchHistoryRepository(application)
    private val appsRepository = InstalledAppsRepository(application)
    private val api = XtreamApi()
    private val catalogCache = CatalogCacheRepository.forContext(application)
    private val accountStore = XtreamAccountStore(File(application.filesDir, "xtream_accounts.json"))
    private val embeddedTailscale = EmbeddedTailscaleManager.forContext(application)
    private val rootTools = RootToolsManager(application)
    private val wifiManager = WifiNetworkManager(application, rootTools)
    private val buttonRemapper = RemoteButtonRemapper(rootTools)
    private val shortcutStore = HarnessShortcutStore(File(application.filesDir, "harness_shortcuts.json"))
    private val routineStore = TvRoutineStore(File(application.filesDir, "tv_routines.json"))
    private val watchAutomationStore = WatchAutomationStore(File(application.filesDir, "watch_automations.json"))
    private val soulStore = SoulProfileStore(File(application.filesDir, "SOUL.md"))
    private val sessionHistory = SessionHistoryStore()
    private val webhookStore = WebhookStore(
        storageFile = File(application.filesDir, "tv_webhooks.json"),
        tailnetProxyProvider = { embeddedTailscale.state.value.forwardProxyAddr.takeIf { it.isNotBlank() } }
    )
    private val webLookupService = WebLookupService()
    private val deepLinkExecutor = DeepLinkExecutor(application, appsRepository, rootTools)
    private val channelLogoRepository = ChannelLogoRepository()
    private val castCoordinator: CastPlaybackCoordinator by lazy {
        CastPlaybackCoordinator(
            app = getApplication(),
            scope = viewModelScope,
            deepLinkExecutor = deepLinkExecutor,
            friendlyNameProvider = ::castFriendlyName,
            httpPortProvider = { webSettingsServer.port },
            installedAppsProvider = { _uiState.value.installedApps },
            activePlaybackProvider = { _uiState.value.fullscreenPlayback },
            activeTargetLabelProvider = ::activeTargetLabel,
            playbackPositionMsProvider = { activePlaybackPositionMs },
            playbackDurationMsProvider = { activePlaybackDurationMs },
            playbackPausedProvider = { activePlaybackPaused },
            onStartCastTarget = { target ->
                activePlaybackPositionMs = target.resumePositionMs
                activePlaybackDurationMs = 0L
                activePlaybackPaused = false
                _uiState.update {
                    it.copy(
                        fullscreenPlayback = target,
                        isSettingsOpen = false,
                        isWifiOverlayOpen = false,
                        isTailscaleOverlayOpen = false,
                        isCustomizeRowsOpen = false,
                        isAssistantOverlayOpen = false,
                        isCuratorOverlayOpen = false
                    )
                }
            },
            onCloseActiveCast = ::closeFullscreenPlayer,
            onSeekMs = { ms, label -> requestSeekTo(ms, label) },
            onSetPaused = ::setActivePlaybackPaused,
            onBanner = { msg -> showTemporaryBanner(msg) }
        )
    }
    private val quickSwitchCoordinator: ChannelQuickSwitchCoordinator by lazy {
        ChannelQuickSwitchCoordinator(
            app = getApplication(),
            scope = viewModelScope,
            uiState = _uiState,
            onPlayChannel = { ch -> playLiveChannel(ch) },
            onCloseTransientOverlays = ::closeTransientOverlays,
            onBanner = { msg -> showTemporaryBanner(msg) }
        )
    }
    private val epgCoordinator: EpgCacheCoordinator by lazy {
        EpgCacheCoordinator(
            scope = viewModelScope,
            api = api,
            stateProvider = { _uiState.value },
            onFlushBatch = { epgSnapshot, batch ->
                _uiState.update { state ->
                    val updatedCatchUp = state.catchUpOverlay?.let { ov ->
                        val epg = batch[ov.channel.streamId]
                        if (epg != null) ov.copy(channel = ov.channel.withEpg(epg), isLoading = false) else ov
                    }
                    val updatedFocus = if (state.focusedTarget is FocusedTarget.Channel) {
                        val epg = batch[state.focusedTarget.channel.streamId]
                        if (epg != null) FocusedTarget.Channel(state.focusedTarget.channel.withEpg(epg)) else state.focusedTarget
                    } else {
                        state.focusedTarget
                    }
                    state.copy(
                        epgByStreamId = epgSnapshot,
                        focusedTarget = updatedFocus,
                        catchUpOverlay = updatedCatchUp
                    )
                }
            }
        )
    }
    private var instantReplayRestoreJob: Job? = null
    private var instantReplaySavedAiCc: Boolean? = null
    private var instantReplaySavedNativeCc: Boolean? = null
    private var lastBounceAutoFlipMs: Long = 0L
    private val sportsRepository = LiveSportsRepository(
        cacheFile = File(application.filesDir, "sports_scoreboard_cache.json")
    )
    private val catchMeUpService by lazy { CatchMeUpService(assistantClient) }
    private val aiIntelligenceService by lazy { AiTvIntelligenceService(assistantClient) }
    private data class CachedSmartRecapEntry(
        val mediaKey: String,
        val result: CatchMeUpResult,
        val generatedAtMs: Long,
        val minutes: Int,
        val playbackGen: Long,
        val isAiResult: Boolean
    )

    private val curatorCacheLock = Any()
    private val curatorCache = mutableMapOf<String, CuratorResult>()
    private val dismissedCrunchTimeIds: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    private val playbackGeneration = AtomicLong(0L)
    private val smartRecapRequestSeq = AtomicLong(0L)
    @Volatile
    private var cachedSmartRecap: CachedSmartRecapEntry? = null
    private var backgroundAiPreGenJob: Job? = null
    private val reminderStore = ShowReminderStore(File(application.filesDir, "show_reminders.json"))
    private val assistantClient = OpenAiAssistantClient(
        tailnetProxyProvider = { embeddedTailscale.state.value.forwardProxyAddr.takeIf { it.isNotBlank() } },
        useProxyForAllProvider = { embeddedTailscale.state.value.activeExitNodeId.isNotBlank() }
    )
    private val voiceRecorder = VoiceRecorder()
    private val assistantAudioPlayer = AssistantAudioPlayer(application)
    private val localTts = LocalTtsManager.forContext(application)
    private val localLlm = LocalLlmManager.forContext(
        context = application,
        tailnetProxyProvider = { embeddedTailscale.state.value.forwardProxyAddr.takeIf { it.isNotBlank() } }
    )
    private val voiceFeedbackStore = VoiceFeedbackStore(java.io.File(application.filesDir, "assistant_feedback.json"))
    private val otaUpdateManager = OtaUpdateManager(application, rootTools)
    private val systemTts = SystemTtsEngine(application)
    private val systemStt = SystemSttRecognizer(application)
    private val aiCaptionModels = AiCaptionModelManager.forContext(application)
    private val assistantHarness = AssistantHarness(
        client = assistantClient,
        reminderStore = reminderStore,
        settingsProvider = { _uiState.value.settings },
        channelsProvider = { _uiState.value.liveChannels },
        hydrateChannels = { channels ->
            coroutineScope {
                val sem = Semaphore(4)
                channels.map { ch ->
                    async { sem.withPermit { hydrateChannelEpg(ch, forceRefresh = false) } }
                }.awaitAll()
            }
        },
        nowPlayingProvider = { buildNowPlaying(_uiState.value) },
        onTuneChannel = { ch ->
            viewModelScope.launch {
                closeTransientOverlays()
                playLiveChannel(ch)
            }
        },
        onToggleAiCc = { enabled -> setAiCcEnabled(enabled) },
        onTvPower = { action -> rootTools.hdmiCecPower(action) },
        onListApps = { _uiState.value.installedApps },
        onLaunchApp = { query -> launchExternalAppForHarness(query) },
        onOpenDeepLink = { uri, pkg -> openDeepLinkForHarness(uri, pkg) },
        onListShortcuts = { shortcutStore.listAll() },
        onRunShortcut = { query, param -> runShortcutForHarness(query, if (param.isNotBlank()) mapOf("param" to param) else emptyMap()) },
        onListTvPeers = { embeddedTailscale.state.value.tvPeers },
        onControlTvPeer = { tvQuery, action, arg -> controlTailscaleTvPeer(tvQuery, action, arg) },
        onPlaybackControl = { action, steps -> handlePlaybackControlForHarness(action, steps) },
        onRestartShow = { channelQuery -> handleRestartShowForHarness(channelQuery) },
        onSleepTimer = { action, minutes, whenShowEnds -> handleSleepTimer(action, minutes, whenShowEnds) },
        onPreviousChannel = { tunePreviousLiveChannel() },
        onToggleFavorite = { channelQuery -> toggleFavoriteForHarness(channelQuery) },
        vodMoviesProvider = { _uiState.value.vodMovies },
        vodSeriesProvider = { _uiState.value.vodSeries },
        continueWatchingProvider = { _uiState.value.continueWatching },
        onPlayVod = { kind, query, resumeLatest -> playVodForHarness(kind, query, resumeLatest) },
        onFindLiveSports = { league, team, liveOnly -> findLiveSportsForHarness(league, team, liveOnly) },
        onGetGameStats = { query, league, eventId -> getGameStatsForHarness(query, league, eventId).second },
        onCatchMeUp = { query, minutes -> catchMeUpForHarness(query = query, minutes = minutes) },
        onGetRecentCaptions = { seconds -> getRecentCaptionsForHarness(seconds) },
        onListRoutines = { routineStore.listAll() },
        onRunRoutine = { query -> runRoutineForHarness(query) },
        onPinGameScore = { query, action -> pinGameScoreForHarness(query, action) },
        onSeekRelative = { deltaSeconds -> seekRelativeForHarness(deltaSeconds) },
        onJumpToMoment = { action, query -> jumpToMomentForHarness(action, query) },
        onPlayerSettings = { audioProfile, nativeCc, captionSize, captionColor, captionPosition, audioLang, subtitleLang ->
            applyPlayerSettingsForHarness(audioProfile, nativeCc, captionSize, captionColor, captionPosition, audioLang, subtitleLang)
        },
        onTvIntelligence = { mode, mood, openUi -> runTvIntelligenceForHarness(mode, mood, openUi) },
        onDeviceNetwork = { action, arg -> handleDeviceNetworkForHarness(action, arg) },
        onPlayInApp = { app, query, mode -> playInAppForHarness(app, query, mode) },
        onWatchAutomation = { action, ruleId, name, triggerType, cronExpr, intervalMinutes, teamOrLeague, pointMargin, actionType, actionArg, oneShot ->
            handleWatchAutomationForHarness(action, ruleId, name, triggerType, cronExpr, intervalMinutes, teamOrLeague, pointMargin, actionType, actionArg, oneShot)
        },
        onListWebhooks = { webhookStore.listAll(maskSecrets = false) },
        onCallWebhook = { name, payload -> callWebhookForHarness(name, payload) },
        onWebLookup = { query, kind -> webLookupService.lookup(query, kind) },
        soulProfileProvider = { soulStore.current() },
        onUpdateSoul = { section, entry, mode ->
            soulStore.updateSection(section, entry, mode).map { profile ->
                _uiState.update { recomputeSportsHudState(it) }
                val verb = if (mode.equals("remove", ignoreCase = true)) "Removed" else "Saved"
                "$verb \"$entry\" in SOUL.md ($section). Favorite teams: ${profile.favoriteTeams.joinToString(", ").ifBlank { "none" }}."
            }
        },
        ambientContextProvider = { buildAmbientContextLine() },
        onRecallHistory = { kind, query, minutes -> recallHistoryForHarness(kind, query, minutes) },
        isLocalVisionReadyProvider = { localLlm.hasMmproj() },
        onCaptureLocalVisionFrame = {
            val active = _uiState.value.fullscreenPlayback
            val mediaKey = active?.let { CaptionTimelineCache.mediaKeyFor(it) }
            val label = active?.let { activeTargetLabel(it) }.orEmpty()
            VideoFrameGrabber.captureFrameJpegDataUrl(
                width = 512,
                height = 288,
                quality = 70,
                preferFreshRingMs = 8_000L,
                mediaKey = mediaKey,
                channelOrTitle = label,
                allowRingFallback = true
            ) {
                rootTools.captureScreenPng()
            }
        },
        onGetRecentVisionFrames = { maxFrames, _ ->
            val now = System.currentTimeMillis()
            val activeKey = _uiState.value.fullscreenPlayback?.let { CaptionTimelineCache.mediaKeyFor(it) }
            val frames = VideoFrameRingBuffer.recent(count = maxFrames, mediaKey = activeKey, nowMs = now)
                .ifEmpty { VideoFrameRingBuffer.recent(count = maxFrames, mediaKey = null, nowMs = now) }
            frames.map { f ->
                val ageSec = ((now - f.timestampMs).coerceAtLeast(0L) / 1_000L)
                val ageLabel = when {
                    ageSec < 60L -> "${ageSec}s ago"
                    else -> "${ageSec / 60L}m${if (ageSec % 60L >= 10L) "${ageSec % 60L}s" else ""} ago"
                }
                val source = f.channelOrTitle.takeIf { it.isNotBlank() }?.let { " on $it" }.orEmpty()
                "$ageLabel$source" to VideoFrameGrabber.encodeJpegDataUrl(f.jpegBytes)
            }
        },
        onLocalTts = { text ->
            if (localTts.refreshState() !is LocalTtsState.Ready) {
                localTts.downloadModel().getOrElse { return@AssistantHarness Result.failure(it) }
            }
            localTts.synthesizeToWav(text)
        },
        onSystemTts = { text, voice ->
            systemTts.synthesizeToWav(text, voice)
        },
        onLocalStt = { bytes, _ ->
            val model = _uiState.value.settings.aiCaptionModel
            val ready = aiCaptionModels.refreshState(model) as? ModelDownloadState.Ready
                ?: return@AssistantHarness Result.failure(IllegalStateException("AI CC model (${model.name}) not downloaded"))
            LocalSttTranscriber.transcribeWav(ready.paths, bytes)
        },
        isLocalLlmReadyProvider = { localLlm.isModelReady() },
        isLocalLlmWarmProvider = { localLlm.isServerRunning() },
        onLocalChatCompletion = { messages, tools ->
            if (!localLlm.isModelReady()) {
                Result.failure(
                    IllegalStateException("On-device LLM model not downloaded. Open Settings → Voice Assistant to download LFM2-350M.")
                )
            } else {
                val s = _uiState.value.settings
                val hasCloudBackup = !s.assistantChatModel.equals(LocalLlmManager.LOCAL_MODEL_ID, ignoreCase = true) &&
                    s.assistantChatModel.isNotBlank() &&
                    (s.assistantApiKey.isNotBlank() ||
                        OpenAiAssistantClient.isTailnetHostUrl(s.assistantBaseUrl) ||
                        OpenAiAssistantClient.isLoopbackHostUrl(s.assistantBaseUrl))
                val timeoutSec = if (s.assistantSmartRouting && hasCloudBackup && localLlm.isServerRunning()) 18L else null
                localLlm.completeWithLocalServer(assistantClient, messages, tools, readTimeoutSec = timeoutSec)
            }
        },
        onLocalSubagentCompletion = { messages, maxTokens ->
            if (!localLlm.isModelReady()) {
                Result.failure(IllegalStateException("On-device LLM model not downloaded."))
            } else {
                localLlm.completeWithLocalServer(assistantClient, messages, JsonArray(emptyList()), maxTokens = maxTokens)
            }
        },
        onRecordFeedback = { userText, reply, toolCalls, source, contextLine ->
            sessionHistory.recordInteraction(
                kind = "VOICE_ACTION",
                title = userText.take(80),
                detail = toolCalls.joinToString(",") { it.name }.ifBlank { source }
            )
            voiceFeedbackStore.recordTurn(userText, reply, toolCalls, source, contextLine)
            refreshFeedbackCounts()
        },
        onCaptureScreenFrame = {
            val active = _uiState.value.fullscreenPlayback
            val mediaKey = active?.let { CaptionTimelineCache.mediaKeyFor(it) }
            val label = active?.let { activeTargetLabel(it) }.orEmpty()
            VideoFrameGrabber.captureFrameJpegDataUrl(
                width = 640,
                height = 360,
                quality = 72,
                mediaKey = mediaKey,
                channelOrTitle = label,
                allowRingFallback = true
            ) {
                rootTools.captureScreenPng()
            }
        }
    )
    private val webSettingsServer = LocalWebSettingsServer(
        settingsStore = settingsRepository,
        snapshotProvider = ::buildWebSettingsSnapshot,
        nowPlayingProvider = { buildNowPlaying(_uiState.value) },
        onTestConnection = { serverUrl, username, password ->
            val effective = resolveEffectiveBaseUrl(serverUrl) ?: XtreamUrlBuilder.normalizeServerUrl(serverUrl)
            api.authenticate(effective, username, password)
        },
        onRefreshCatalog = {
            viewModelScope.launch { refreshCatalog(showLoading = false) }
        },
        onListAccounts = { listResolvedXtreamAccounts() },
        onUpsertAccount = { id, label, serverUrl, username, password, enabled ->
            upsertXtreamAccountInternal(id, label, serverUrl, username, password, enabled)
        },
        onToggleAccount = { id, enabled -> setXtreamAccountEnabledInternal(id, enabled) },
        onDeleteAccount = { id -> deleteXtreamAccountInternal(id) },
        onRestoreAccounts = { accounts -> restoreXtreamAccountsInternal(accounts) },
        onTailscaleAction = { action, authKey ->
            when (action) {
                "connect" -> embeddedTailscale.start()
                "disconnect" -> embeddedTailscale.disconnect()
                "logout" -> embeddedTailscale.logout()
                "auth_key" -> if (!authKey.isNullOrBlank()) embeddedTailscale.loginWithAuthKey(authKey.trim())
            }
        },
        onRemoteCommand = ::handleRemoteCommand,
        onChannelAction = ::handleWebChannelAction,
        onWifiAction = ::handleWebWifiAction,
        onRunDiagnostics = { runConnectionDiagnosticsInternal() },
        onAssistantAsk = { text, audioBytes, filename, mimeType, speakOnTv, returnAudio, includeScreen ->
            val reply = if (audioBytes != null) {
                handleAssistantAudioInternal(audioBytes, filename, mimeType, speakOnTv, returnAudio)
            } else {
                handleAssistantTextInternal(text.orEmpty(), speakOnTv, returnAudio, includeScreen)
            }
            reply
        },
        onAssistantListModels = { fetchAssistantModelsInternal() },
        onAssistantClear = { clearAssistantHistory() },
        onReminderAdd = { streamId, channelName, showTitle, startTimeMs, leadMinutes ->
            addShowReminder(streamId, channelName, showTitle, startTimeMs, leadMinutes)
        },
        onReminderDelete = { id -> deleteShowReminder(id) },
        onLocalTtsDownload = { localTts.downloadModel() },
        onLocalTtsDelete = { localTts.deleteModel() },
        onLocalTtsTest = { engine -> testTtsInternal(engine) },
        onLocalLlmDownload = { urlOverride ->
            val targetUrl = urlOverride?.trim()?.takeIf { it.isNotBlank() }
                ?: _uiState.value.settings.assistantLocalModelUrl
            localLlm.downloadModel(targetUrl)
        },
        onLocalLlmDelete = { localLlm.deleteModel() },
        onLocalLlmStop = {
            localLlm.stopServerAwait()
            _uiState.update { it.copy(assistantState = it.assistantState.copy(localLlmState = localLlm.state.value)) }
        },
        onLocalLlmTest = { testLocalLlmInternal() },
        onLocalLlmDownloadMmproj = { url -> localLlm.downloadMmproj(url) },
        onLocalLlmDeleteMmproj = { localLlm.deleteMmproj() },
        onGetSoul = { soulStore.current() },
        onSaveSoul = { md ->
            soulStore.saveRaw(md).also { if (it.isSuccess) _uiState.update { st -> recomputeSportsHudState(st) } }
        },
        onResetSoul = {
            soulStore.resetToTemplate().also { _uiState.update { st -> recomputeSportsHudState(st) } }
        },
        onRecallHistory = { kind, query, minutes -> recallHistoryForHarness(kind, query, minutes) },
        onOtaCheck = {
            val s = _uiState.value.settings
            otaUpdateManager.checkForUpdate(s.otaGithubRepo, s.otaGithubToken)
        },
        onOtaInstall = {
            val s = _uiState.value.settings
            otaUpdateManager.downloadAndInstall(s.otaGithubRepo, s.otaGithubToken)
        },
        onListFeedback = { voiceFeedbackStore.listEntries(100) },
        onRateFeedback = { id, rating, tool, argsJson, reply ->
            voiceFeedbackStore.rateEntry(id, rating, tool, argsJson, reply).also { refreshFeedbackCounts() }
        },
        onExportFeedbackJsonl = { voiceFeedbackStore.exportTrainingJsonl(assistantHarness.toolsSchema()) },
        onClearFeedback = {
            voiceFeedbackStore.clear()
            refreshFeedbackCounts()
        },
        onRootHealth = { refreshSystemHealthInternal(forceRootProbe = true) },
        onRootScreenshot = { rootTools.captureScreenPng() },
        onRootScreenshotJpeg = {
            if (rootTools.checkRootAvailable()) {
                rootTools.captureScreenJpeg(quality = 72)
            } else {
                val frame = VideoFrameGrabber.captureRawJpeg(width = 640, height = 360, quality = 75)
                if (frame != null) {
                    Result.success(frame)
                } else {
                    Result.failure(
                        RootUnavailableException(
                            feature = "Full UI screenshot (start playback for non-root video preview)",
                            platformLabel = rootTools.platform.displayName
                        )
                    )
                }
            }
        },
        onFetchChannelLogo = { streamId -> fetchChannelLogo(streamId) },
        onRootCec = { action -> rootTools.hdmiCecPower(action) },
        onRootMaintenance = { action, value -> handleRootMaintenance(action, value) },
        onRootDns = { hostname -> applyPrivateDnsInternal(hostname) },
        onRootWifiCredentials = { rootTools.readSavedWifiCredentials() },
        onRootMac = { action, mac -> handleRootMacAction(action, mac) },
        onListApps = { _uiState.value.installedApps },
        onLaunchApp = { query -> launchExternalAppForHarness(query) },
        onOpenDeepLink = { uri, pkg, action -> openDeepLinkForHarness(uri, pkg, action) },
        onListShortcuts = { shortcutStore.listAll() },
        onUpsertShortcut = { name, uriTemplate, pkg, desc, id ->
            shortcutStore.upsertCustom(name, uriTemplate, pkg, desc, id)
        },
        onDeleteShortcut = { id -> shortcutStore.deleteCustom(id) },
        onRunShortcut = { idOrName, params -> runShortcutForHarness(idOrName, params) },
        onInspectAmazonBloat = { rootTools.inspectAmazonBloat() },
        onAmazonBloatAction = { action -> handleAmazonBloatAction(action) },
        onTailscaleExitNode = { node -> setTailscaleExitNodeInternal(node) },
        onTailscaleDiscover = { embeddedTailscale.discoverServices() },
        onTailscaleRemoteAdb = { enabled -> setTailscaleRemoteAdbInternal(enabled) },
        onTailscalePeerControl = { peer, action, arg -> controlTailscaleTvPeer(peer, action, arg) },
        onTaildropList = { embeddedTailscale.refreshTaildropFiles() },
        onTaildropReceive = { name, autoApply, installApk -> receiveTaildropInternal(name, autoApply, installApk) },
        onTaildropDelete = { name -> embeddedTailscale.deleteTaildropFile(name) },
        onFindLiveSports = { league, team, liveOnly -> findLiveSportsForHarness(league, team, liveOnly) },
        onGetGameStats = { query, league, eventId -> getGameStatsForHarness(query, league, eventId).second },
        onGetRecentCaptions = { seconds -> getRecentCaptionsForHarness(seconds) },
        onSleepTimer = { action, minutes, whenShowEnds -> handleSleepTimer(action, minutes, whenShowEnds) },
        onSleepTimerInfo = { sleepTimerEndsAtMs to sleepTimerLabel },
        onSportsUpdatedAtMs = { sportsRepository.snapshot.value.updatedAtMs },
        onRefreshLiveSports = {
            val snap = sportsRepository.refreshDefaultLeagues(force = true)
            snap.games.size
        },
        onCatchMeUp = { query, minutes, forceCloud, localOnly ->
            catchMeUpForHarness(query = query, minutes = minutes, forceCloud = forceCloud, preferLocalOnly = localOnly)
        },
        onCrunchTimeAlerts = {
            val state = _uiState.value
            val playingId = state.fullscreenPlayback?.let {
                SportsEpgEnricher.resolvePlayingGame(it, state.sportsGames, state.sportsByChannelId, "", state.epgByStreamId)?.game?.id
            }
            SportsEpgEnricher.findCrunchTimeAlerts(
                games = state.sportsGames,
                channels = state.liveChannels,
                sportsByChannelId = state.sportsByChannelId,
                excludeGameId = playingId,
                dismissedEventIds = dismissedCrunchTimeIds
            )
        },
        onListRoutines = { routineStore.listAll() },
        onUpsertRoutine = { name, desc, steps, id -> routineStore.upsertCustom(name, desc, steps, id) },
        onDeleteRoutine = { id -> routineStore.deleteCustom(id) },
        onRunRoutine = { query -> runRoutineForHarness(query) },
        onPinnedScoreGames = { _uiState.value.pinnedScoreGames },
        onPinGameScore = { query, action -> pinGameScoreForHarness(query, action) },
        onLoadLiveXRay = { forceCloud, localOnly ->
            loadLiveXRayForApi(positionMs = activePlaybackPositionMs, forceCloud = forceCloud, preferLocalOnly = localOnly)
        },
        onCurateTonight = { mood, force -> curateTonightForApi(mood, force) },
        onPlayCuratorPick = { kind, targetId -> playCuratorPickById(kind, targetId) },
        onSearchCaptions = { query ->
            val (hits, highlights) = searchActiveCaptions(query)
            val target = _uiState.value.fullscreenPlayback
            val timelineCues = target?.let { CaptionTimelineCache.cueCount(CaptionTimelineCache.mediaKeyFor(it)) } ?: 0
            val transcriptCues = CaptionTranscriptBuffer.recentEntries(windowSec = 3_600).size
            val cueCount = maxOf(timelineCues, transcriptCues)
            val seekable = target != null && (target !is FullscreenPlaybackTarget.Live || activePlaybackSeekable)
            Triple(hits, highlights, cueCount to seekable)
        },
        onJumpToCaptionPosition = { posMs, label -> requestSeekTo(posMs, label) },
        onSeekPlayback = { posMs, deltaMs, label ->
            when {
                deltaMs != null -> requestRelativeSeek(deltaMs, label)
                posMs != null -> requestSeekTo(posMs, label)
                else -> false
            }
        },
        onListWebhooks = { mask -> webhookStore.listAll(maskSecrets = mask) },
        onUpsertWebhook = { name, url, method, headers, bodyTemplate, desc, id ->
            webhookStore.upsert(name, url, method, headers, bodyTemplate, desc, id)
                .also { refreshAutomationAndWebhookCounts() }
        },
        onDeleteWebhook = { id ->
            webhookStore.delete(id).also { refreshAutomationAndWebhookCounts() }
        },
        onRunWebhook = { nameOrId, payload -> callWebhookForHarness(nameOrId, payload) },
        onListAutomations = { watchAutomationStore.listAll() },
        onUpsertAutomation = { name, triggerType, actionType, actionArg, cronExpr, intervalMinutes, teamOrLeague, pointMargin, oneShot, enabled, id ->
            watchAutomationStore.upsert(
                name = name,
                triggerType = triggerType,
                actionType = actionType,
                actionArg = actionArg,
                cronExpr = cronExpr,
                intervalMinutes = intervalMinutes,
                teamOrLeague = teamOrLeague,
                pointMargin = pointMargin,
                oneShot = oneShot,
                enabled = enabled,
                id = id
            ).also { refreshAutomationAndWebhookCounts() }
        },
        onToggleAutomation = { idOrName, enabled ->
            watchAutomationStore.setEnabled(idOrName, enabled)
        },
        onDeleteAutomation = { idOrName ->
            watchAutomationStore.delete(idOrName).also { refreshAutomationAndWebhookCounts() }
        },
        onRunAutomation = { idOrName -> runWatchAutomationByIdOrName(idOrName) },
        onWebLookup = { query, kind -> webLookupService.lookup(query, kind) },
        onCastStatus = { castCoordinator.currentStatus() },
        onCastUrl = { url, title, posSec, forcePlayer ->
            castCoordinator.startCastPlayback(url = url, title = title, source = "Web Cast", positionSec = posSec, forcePlayer = forcePlayer)
        },
        onCastUploadStream = { input, contentLength, fileName, contentType ->
            castCoordinator.castLocalUpload(input, contentLength, fileName, contentType)
        },
        onCastStop = { castCoordinator.stopCasting() },
        onSetCastReceivers = { airplay, dlna -> castCoordinator.updateReceivers(airplay, dlna) },
        onServeCastMedia = { token -> castCoordinator.getCachedMediaByToken(token) },
        dlnaHandlerProvider = { castCoordinator.dlnaHandlerIfEnabled() },
        onInstantReplay = { sec, capSec -> triggerInstantReplay(sec, capSec) },
        onLiveTranscript = { minutes, limit -> getLiveTranscriptPayload(minutes, limit) },
        onBounceStatus = { quickSwitchCoordinator.currentBounceStatus() },
        onBounceAction = { action, chA, chB, slot, autoFlip -> quickSwitchCoordinator.handleBounceAction(action, chA, chB, slot, autoFlip) },
        onGetSpeedDial = { quickSwitchCoordinator.getSpeedDialChannels() },
        onSetSpeedDial = { ids -> quickSwitchCoordinator.setSpeedDialIds(ids) },
        onTuneChannelNumber = { num -> quickSwitchCoordinator.tuneLiveChannelByNumber(num) },
        onRemoteAudioControl = { action -> handleRemoteAudioControl(action) }
    )

    private val _remoteUiEvents = MutableSharedFlow<RemoteUiEvent>(extraBufferCapacity = 32)
    val remoteUiEvents: SharedFlow<RemoteUiEvent> = _remoteUiEvents.asSharedFlow()

    private val _uiState = MutableStateFlow(LauncherUiState())
    val uiState: StateFlow<LauncherUiState> = _uiState.asStateFlow()

    private var dwellPreviewJob: Job? = null
    private var backgroundTeardownJob: Job? = null
    private var refreshJob: Job? = null
    private var bannerAutoHideJob: Job? = null
    private var autoTuneJob: Job? = null
    private var travelFallbackJob: Job? = null
    private var reminderTickerJob: Job? = null
    private var automationHeartbeatJob: Job? = null
    private var sportsRefreshJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var assistantSpeakJob: Job? = null
    @Volatile
    private var activePlaybackPositionMs: Long = 0L
    @Volatile
    private var activePlaybackDurationMs: Long = 0L
    @Volatile
    private var activePlaybackPaused: Boolean = false
    @Volatile
    private var activePlaybackSeekable: Boolean = false
    @Volatile
    private var lastCommercialBreakState: Boolean = false
    @Volatile
    private var commercialBreakEnteredAtMs: Long = 0L
    private val seenLiveGameIds = Collections.synchronizedSet(mutableSetOf<String>())
    private val runningAutomationIds = Collections.synchronizedSet(mutableSetOf<String>())
    @Volatile
    private var sleepTimerEndsAtMs: Long? = null
    @Volatile
    private var sleepTimerLabel: String = ""
    @Volatile
    private var previousLiveChannelId: String = ""
    private var bootAutoTuneAttempted: Boolean = false
    private var bootAmazonTrimAttempted: Boolean = false
    private var loadedFromCacheOnly: Boolean = false
    private var isForeground: Boolean = true
    private var networkCallbackRegistered: Boolean = false

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            travelFallbackJob?.cancel()
            viewModelScope.launch {
                val freshWifi = wifiManager.refreshState()
                _uiState.update { it.copy(wifiState = freshWifi) }
                refreshWebSettingsUrl()
                val s = _uiState.value
                if (s.settings.autoStartTailscale &&
                    embeddedTailscale.state.value.hasSavedState &&
                    !embeddedTailscale.state.value.isConnected &&
                    !freshWifi.status.captivePortalDetected
                ) {
                    embeddedTailscale.start()
                }
                if (s.liveChannels.isEmpty() || s.connectionState is ConnectionState.Error || loadedFromCacheOnly || s.activeBaseUrl.isBlank()) {
                    refreshCatalog(showLoading = s.liveChannels.isEmpty())
                }
            }
        }

        override fun onLost(network: Network) {
            travelFallbackJob?.cancel()
            travelFallbackJob = viewModelScope.launch {
                val freshWifi = wifiManager.refreshState()
                _uiState.update { it.copy(wifiState = freshWifi) }
                delay(6_000L)
                val latest = _uiState.value
                if (!latest.wifiState.status.isConnected && latest.settings.travelWifiPriority.isNotEmpty()) {
                    wifiManager.tryConnectTravelPriority(latest.settings.travelWifiPriority)
                    refreshWifi()
                }
            }
        }
    }

    init {
        embeddedTailscale.refreshSavedStateFlag()
        startWebSettingsServer()
        registerNetworkCallback()
        refreshWifi()
        loadInstalledApps()
        observeWatchHistory()
        observeLastWatchedChannel()
        observeEmbeddedTailscale()
        observeSettings()
        observeReminders()
        observeMicLevel()
        observeLocalTts()
        observeLocalLlm()
        observeOtaState()
        refreshFeedbackCounts()
        refreshAutomationAndWebhookCounts()
        LiveTimeshiftServer.wipeStaleSessions(application.cacheDir)
        RemoteAudioStreamHub.onAutoIdleStop = {
            _uiState.update { it.copy(tvMutedForRemoteListen = false) }
        }
        startReminderTicker()
        startAutomationHeartbeat()
        localLlm.setOnServerStarted {
            viewModelScope.launch {
                if (rootTools.checkRootAvailable()) {
                    rootTools.reniceLlamaServer()
                }
            }
        }
        viewModelScope.launch { refreshSystemHealthInternal(forceRootProbe = false) }
        localLlm.setWarmupSpecProvider { assistantHarness.buildLocalWarmupSpec() }
        System1Router.setModelDir(File(application.filesDir, "ai_llm"))
        viewModelScope.launch { sportsRepository.loadPersistedAsync() }
        observeSportsBoard()
        startSportsRefresher()
        startBackgroundSmartRecapLoop()
    }

    private fun registerNetworkCallback() {
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching {
            cm.registerNetworkCallback(NetworkRequest.Builder().build(), networkCallback)
            networkCallbackRegistered = true
        }.onFailure { err ->
            Log.w(TAG, "Failed to register network callback: ${err.message}")
        }
    }

    private fun observeLastWatchedChannel() {
        viewModelScope.launch {
            settingsRepository.lastWatchedChannelIdFlow.collectLatest { id ->
                _uiState.update { it.copy(lastWatchedChannelId = id) }
            }
        }
    }

    private fun startWebSettingsServer() {
        runCatching {
            val port = webSettingsServer.start()
            embeddedTailscale.configureWebServerPort(port)
            refreshWebSettingsUrl(port = port)
            castCoordinator.applyReceiverState()
            Log.i(TAG, "Web settings server started on port $port (${_uiState.value.webSettingsUrl})")
        }.onFailure { err ->
            Log.w(TAG, "Failed to start web settings server: ${err.message}", err)
        }
    }

    private fun refreshWebSettingsUrl(
        port: Int = webSettingsServer.port,
        tailscaleIp: String? = _uiState.value.embeddedTailscaleState.selfIp
    ) {
        if (port <= 0) return
        val urls = LocalWebSettingsServer.resolveLocalUrls(port = port, tailscaleIp = tailscaleIp)
        val primary = urls.firstOrNull().orEmpty()
        if (primary != _uiState.value.webSettingsUrl) {
            _uiState.update { it.copy(webSettingsUrl = primary) }
        }
    }

    private fun buildWebSettingsSnapshot(): WebSettingsSnapshot {
        val state = _uiState.value
        val connLabel = when (val cs = state.connectionState) {
            is ConnectionState.Connected -> "Connected"
            ConnectionState.Demo -> "Demo Mode"
            ConnectionState.Loading -> "Connecting…"
            ConnectionState.Unconfigured -> "Not Configured"
            is ConnectionState.Error -> "Error: ${cs.message}"
        }
        val favNames = state.liveChannels
            .asSequence()
            .filter { it.streamId in state.settings.favoriteChannelIds }
            .associate { it.streamId to it.name }
        val nowPlaying = buildNowPlaying(state)
        val catNames = state.liveCategories.associate { it.id to it.name }
        val webChannels = state.liveChannels.map { ch ->
            val curProg = ch.resolvedCurrentProgram(state.epgByStreamId)
            WebChannelSummary(
                streamId = ch.streamId,
                number = ch.number,
                name = ch.name,
                categoryId = ch.categoryId,
                categoryName = catNames[ch.categoryId].orEmpty(),
                hasCatchUp = ch.hasCatchUp,
                isFavorite = ch.streamId in state.settings.favoriteChannelIds,
                currentProgramTitle = curProg?.title.orEmpty(),
                remainingMinutes = curProg?.remainingMinutes(),
                hasLogo = !ch.logoUrl.isNullOrBlank(),
                accountId = ch.accountId,
                accountLabel = ch.accountLabel
            )
        }
        return WebSettingsSnapshot(
            rows = state.allRows,
            tailscale = embeddedTailscale.state.value,
            connectionLabel = connLabel,
            activeBaseUrl = state.activeBaseUrl,
            favoriteChannelNames = favNames,
            nowPlaying = nowPlaying,
            wifiState = state.wifiState,
            diagnostics = state.diagnosticsReport,
            liveCategories = state.liveCategories,
            liveChannels = webChannels,
            assistantState = state.assistantState,
            reminders = state.showReminders,
            otaUpdateState = state.otaUpdateState,
            feedbackCounts = voiceFeedbackStore.counts(),
            systemHealth = state.systemHealth,
            accounts = listResolvedXtreamAccounts()
        )
    }

    private fun handleWebChannelAction(streamId: String, action: String): Boolean {
        val channel = _uiState.value.liveChannels.firstOrNull { it.streamId == streamId } ?: return false
        when (action) {
            "live" -> viewModelScope.launch {
                closeTransientOverlays()
                playLiveChannel(channel)
            }
            "restart" -> viewModelScope.launch {
                closeTransientOverlays()
                restartCurrentProgram(channel)
            }
            "favorite" -> toggleFavoriteChannel(streamId)
            else -> return false
        }
        return true
    }

    private suspend fun handleWebWifiAction(
        action: String,
        ssid: String?,
        security: WifiSecurityType?,
        passphrase: String?,
        networkId: Int?
    ): Result<String> {
        return when (action) {
            "scan" -> {
                val fresh = wifiManager.triggerScan()
                _uiState.update { it.copy(wifiState = fresh) }
                Result.success("Scan complete (${fresh.scannedNetworks.size} nearby).")
            }
            "connect" -> {
                val targetSsid = ssid.orEmpty().trim()
                val res = wifiManager.connectToNetwork(targetSsid, security ?: WifiSecurityType.WPA2, passphrase)
                if (res.isSuccess) {
                    delay(2_500L)
                    val fresh = wifiManager.refreshState()
                    _uiState.update { it.copy(wifiState = fresh) }
                    refreshWebSettingsUrl()
                }
                res
            }
            "forget" -> {
                val id = networkId ?: return Result.failure(IllegalArgumentException("networkId is required"))
                val res = wifiManager.forgetSavedNetwork(id)
                if (res.isSuccess) {
                    _uiState.update { it.copy(wifiState = wifiManager.refreshState()) }
                }
                res
            }
            "open_portal" -> {
                val url = _uiState.value.wifiState.status.captivePortalUrl.ifBlank {
                    "http://connectivitycheck.gstatic.com/generate_204"
                }
                openCaptivePortal(url)
                Result.success("Opened captive portal login page on TV.")
            }
            "open_system" -> {
                val ok = wifiManager.openSystemWifiSettings()
                if (ok) Result.success("Opened System Wi-Fi Settings on TV.")
                else Result.failure(IllegalStateException("Could not open System Wi-Fi Settings."))
            }
            "try_travel_fallback" -> {
                val res = wifiManager.tryConnectTravelPriority(_uiState.value.settings.travelWifiPriority)
                _uiState.update { it.copy(wifiState = wifiManager.refreshState()) }
                res
            }
            else -> Result.failure(IllegalArgumentException("Unknown wifi action '$action'"))
        }
    }

    private suspend fun runConnectionDiagnosticsInternal(): com.xtreamtv.launcher.data.network.ConnectionDiagnosticsReport {
        _uiState.update { it.copy(isRunningDiagnostics = true) }
        val s = _uiState.value
        val report = ConnectionDiagnosticsRunner.run(
            wifiManager = wifiManager,
            tailscaleState = embeddedTailscale.state.value,
            settings = s.settings,
            api = api,
            resolveBaseUrl = ::resolveEffectiveBaseUrl
        )
        _uiState.update { it.copy(diagnosticsReport = report, isRunningDiagnostics = false) }
        return report
    }

    private fun buildNowPlaying(state: LauncherUiState): RemoteNowPlaying {
        val playback = state.fullscreenPlayback
        if (playback != null) {
            return when (playback) {
                is FullscreenPlaybackTarget.Live -> {
                    val prog = playback.channel.resolvedCurrentProgram(state.epgByStreamId)
                    RemoteNowPlaying(
                        screen = "Live TV Player",
                        title = playback.channel.name,
                        subtitle = prog?.title ?: "Live Channel",
                        isPlaying = true,
                        isLive = true,
                        canRestart = playback.channel.hasCatchUp,
                        aiCcEnabled = state.aiCcEnabled,
                        aiCcListening = isAiCcListening(state),
                        nativeCcEnabled = state.nativeCcEnabled,
                        inCommercial = state.inCommercialBreak,
                        commercialSpanCount = state.commercialSpanCount,
                        streamId = playback.channel.streamId,
                        hasLogo = !playback.channel.logoUrl.isNullOrBlank(),
                        mediaKind = "live",
                        positionMs = if (activePlaybackSeekable) activePlaybackPositionMs else 0L,
                        durationMs = if (activePlaybackSeekable) activePlaybackDurationMs else 0L,
                        seekable = activePlaybackSeekable,
                        isPaused = activePlaybackPaused,
                        programRemainingMinutes = prog?.remainingMinutes() ?: -1,
                        tvMutedForListen = state.tvMutedForRemoteListen,
                        remoteAudioActive = RemoteAudioStreamHub.isActive
                    )
                }
                is FullscreenPlaybackTarget.CatchUp -> RemoteNowPlaying(
                    screen = "Catch-Up Replay",
                    title = playback.program.title,
                    subtitle = playback.channel.name,
                    isPlaying = true,
                    isLive = false,
                    canRestart = true,
                    aiCcEnabled = state.aiCcEnabled,
                    aiCcListening = isAiCcListening(state),
                    nativeCcEnabled = state.nativeCcEnabled,
                    inCommercial = state.inCommercialBreak,
                    commercialSpanCount = state.commercialSpanCount,
                    streamId = playback.channel.streamId,
                    hasLogo = !playback.channel.logoUrl.isNullOrBlank(),
                    mediaKind = "catchup",
                    positionMs = activePlaybackPositionMs,
                    durationMs = activePlaybackDurationMs,
                    seekable = true,
                    isPaused = activePlaybackPaused,
                    tvMutedForListen = state.tvMutedForRemoteListen,
                    remoteAudioActive = RemoteAudioStreamHub.isActive
                )
                is FullscreenPlaybackTarget.Movie -> RemoteNowPlaying(
                    screen = "Movie Player",
                    title = playback.movie.name,
                    subtitle = playback.movie.releaseDate ?: "Movie",
                    isPlaying = true,
                    isLive = false,
                    canRestart = false,
                    aiCcEnabled = state.aiCcEnabled,
                    aiCcListening = isAiCcListening(state),
                    nativeCcEnabled = state.nativeCcEnabled,
                    inCommercial = state.inCommercialBreak,
                    commercialSpanCount = state.commercialSpanCount,
                    mediaKind = "movie",
                    positionMs = activePlaybackPositionMs,
                    durationMs = activePlaybackDurationMs,
                    seekable = true,
                    isPaused = activePlaybackPaused,
                    tvMutedForListen = state.tvMutedForRemoteListen,
                    remoteAudioActive = RemoteAudioStreamHub.isActive
                )
                is FullscreenPlaybackTarget.Episode -> RemoteNowPlaying(
                    screen = "Series Player",
                    title = playback.series.name,
                    subtitle = "S${playback.episode.seasonNumber}E${playback.episode.episodeNumber} · ${playback.episode.title}",
                    isPlaying = true,
                    isLive = false,
                    canRestart = false,
                    aiCcEnabled = state.aiCcEnabled,
                    aiCcListening = isAiCcListening(state),
                    nativeCcEnabled = state.nativeCcEnabled,
                    inCommercial = state.inCommercialBreak,
                    commercialSpanCount = state.commercialSpanCount,
                    mediaKind = "episode",
                    positionMs = activePlaybackPositionMs,
                    durationMs = activePlaybackDurationMs,
                    seekable = true,
                    isPaused = activePlaybackPaused,
                    tvMutedForListen = state.tvMutedForRemoteListen,
                    remoteAudioActive = RemoteAudioStreamHub.isActive
                )
                is FullscreenPlaybackTarget.Cast -> RemoteNowPlaying(
                    screen = playback.source,
                    title = playback.title,
                    subtitle = playback.subtitle,
                    isPlaying = true,
                    isLive = false,
                    canRestart = false,
                    aiCcEnabled = state.aiCcEnabled,
                    aiCcListening = isAiCcListening(state),
                    nativeCcEnabled = state.nativeCcEnabled,
                    inCommercial = state.inCommercialBreak,
                    commercialSpanCount = state.commercialSpanCount,
                    mediaKind = "cast",
                    positionMs = activePlaybackPositionMs,
                    durationMs = activePlaybackDurationMs,
                    seekable = true,
                    isPaused = activePlaybackPaused,
                    tvMutedForListen = state.tvMutedForRemoteListen,
                    remoteAudioActive = RemoteAudioStreamHub.isActive
                )
            }
        }

        val screenLabel = when {
            state.isSettingsOpen -> "Settings"
            state.isWifiOverlayOpen -> "Wi-Fi"
            state.isTailscaleOverlayOpen -> "Tailscale"
            state.isCustomizeRowsOpen -> "Customize Rows"
            state.catchUpOverlay != null -> "Catch-Up Guide"
            state.detailsOverlay != null -> "Details"
            else -> state.activeSection.label
        }

        val (title, subtitle, canRestart) = when (val focused = state.focusedTarget) {
            is FocusedTarget.Channel -> Triple(
                focused.channel.name,
                focused.channel.currentProgram?.title ?: "Live Channel",
                focused.channel.hasCatchUp
            )
            is FocusedTarget.Movie -> Triple(focused.movie.name, focused.movie.releaseDate ?: "Movie", false)
            is FocusedTarget.Series -> Triple(focused.series.name, focused.series.releaseDate ?: "TV Series", false)
            is FocusedTarget.History -> Triple(focused.item.title, focused.item.subtitle.orEmpty(), false)
            is FocusedTarget.App -> Triple(focused.app.label, "App", false)
            FocusedTarget.None -> Triple(screenLabel, "", false)
        }

        return RemoteNowPlaying(
            screen = screenLabel,
            title = title,
            subtitle = subtitle,
            isPlaying = false,
            isLive = false,
            canRestart = canRestart,
            aiCcEnabled = state.aiCcEnabled,
            aiCcListening = isAiCcListening(state),
            nativeCcEnabled = state.nativeCcEnabled,
            tvMutedForListen = state.tvMutedForRemoteListen,
            remoteAudioActive = RemoteAudioStreamHub.isActive
        )
    }

    fun handleRemoteAudioControl(action: String): Pair<Boolean, String> {
        return when (action.trim().lowercase()) {
            "start" -> {
                RemoteAudioStreamHub.ensureStarted()
                true to "Phone audio stream ready"
            }
            "stop" -> {
                RemoteAudioStreamHub.stopNow()
                _uiState.update { it.copy(tvMutedForRemoteListen = false) }
                true to "Stopped phone audio"
            }
            "mute_tv" -> {
                _uiState.update { it.copy(tvMutedForRemoteListen = true) }
                true to "TV muted for private listening"
            }
            "unmute_tv" -> {
                _uiState.update { it.copy(tvMutedForRemoteListen = false) }
                true to "TV unmuted"
            }
            "toggle_mute_tv" -> {
                var next = false
                _uiState.update {
                    next = !it.tvMutedForRemoteListen
                    it.copy(tvMutedForRemoteListen = next)
                }
                true to if (next) "TV muted for private listening" else "TV unmuted"
            }
            else -> false to "Invalid audio action '$action'"
        }
    }

    private fun isAiCcListening(state: LauncherUiState): Boolean =
        state.aiCcEnabled || state.settings.aiCcAlwaysListen

    fun setAiCcAlwaysListen(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateAiCcAlwaysListen(enabled)
            showTemporaryBanner(
                if (enabled) "Always-on AI CC engine enabled (subtitles stay toggleable)"
                else "Always-on AI CC engine disabled"
            )
        }
    }

    fun setAiCcEnabled(enabled: Boolean) {
        cancelInstantReplayRestore()
        _uiState.update { it.copy(aiCcEnabled = enabled, nativeCcEnabled = if (enabled) false else it.nativeCcEnabled) }
    }

    fun setNativeCcEnabled(enabled: Boolean) {
        cancelInstantReplayRestore()
        _uiState.update { it.copy(nativeCcEnabled = enabled, aiCcEnabled = if (enabled) false else it.aiCcEnabled) }
    }

    fun toggleAiCc() {
        cancelInstantReplayRestore()
        _uiState.update {
            val next = !it.aiCcEnabled
            it.copy(aiCcEnabled = next, nativeCcEnabled = if (next) false else it.nativeCcEnabled)
        }
    }

    fun toggleNativeCc() {
        cancelInstantReplayRestore()
        _uiState.update {
            val next = !it.nativeCcEnabled
            it.copy(nativeCcEnabled = next, aiCcEnabled = if (next) false else it.aiCcEnabled)
        }
    }

    private fun cancelInstantReplayRestore() {
        instantReplayRestoreJob?.cancel()
        instantReplayRestoreJob = null
        instantReplaySavedAiCc = null
        instantReplaySavedNativeCc = null
    }

    fun triggerInstantReplay(rewindSeconds: Int = 15, captionSeconds: Int = 20): Pair<Boolean, String> {
        val state = _uiState.value
        val target = state.fullscreenPlayback ?: return false to "Nothing is playing right now."
        val rewindSec = rewindSeconds.coerceIn(5, 60)
        val capSec = captionSeconds.coerceIn(5, 60)
        val seekable = target !is FullscreenPlaybackTarget.Live || activePlaybackSeekable
        if (seekable) {
            requestRelativeSeek(-rewindSec * 1_000L, "↺ -${rewindSec}s + CC")
        }
        if (instantReplayRestoreJob == null) {
            instantReplaySavedAiCc = state.aiCcEnabled
            instantReplaySavedNativeCc = state.nativeCcEnabled
        }
        if (!state.aiCcEnabled && !state.nativeCcEnabled) {
            _uiState.update { it.copy(aiCcEnabled = true) }
        }
        instantReplayRestoreJob?.cancel()
        instantReplayRestoreJob = viewModelScope.launch {
            delay(capSec * 1_000L)
            val restoreAi = instantReplaySavedAiCc
            val restoreNat = instantReplaySavedNativeCc
            instantReplayRestoreJob = null
            instantReplaySavedAiCc = null
            instantReplaySavedNativeCc = null
            if (restoreAi != null && restoreNat != null) {
                _uiState.update { it.copy(aiCcEnabled = restoreAi, nativeCcEnabled = restoreNat) }
            }
        }
        val msg = if (seekable) {
            "↺ -${rewindSec}s · Subtitles on for ${capSec}s"
        } else {
            "Subtitles on for ${capSec}s"
        }
        showTemporaryBanner(msg)
        return true to msg
    }

    fun handleRemoteCommand(command: RemoteCommand) {
        when (command.action) {
            RemoteAction.TOGGLE_AI_CC -> {
                toggleAiCc()
                return
            }
            RemoteAction.TOGGLE_CC -> {
                toggleNativeCc()
                return
            }
            else -> Unit
        }
        viewModelScope.launch {
            val state = _uiState.value
            when (command.action) {
                RemoteAction.UP -> _remoteUiEvents.tryEmit(RemoteUiEvent.KeyCode(KeyEvent.KEYCODE_DPAD_UP))
                RemoteAction.DOWN -> _remoteUiEvents.tryEmit(RemoteUiEvent.KeyCode(KeyEvent.KEYCODE_DPAD_DOWN))
                RemoteAction.LEFT -> _remoteUiEvents.tryEmit(RemoteUiEvent.KeyCode(KeyEvent.KEYCODE_DPAD_LEFT))
                RemoteAction.RIGHT -> _remoteUiEvents.tryEmit(RemoteUiEvent.KeyCode(KeyEvent.KEYCODE_DPAD_RIGHT))
                RemoteAction.SELECT -> _remoteUiEvents.tryEmit(RemoteUiEvent.KeyCode(KeyEvent.KEYCODE_DPAD_CENTER))
                RemoteAction.BACK -> _remoteUiEvents.tryEmit(RemoteUiEvent.Back)
                RemoteAction.PLAY_PAUSE -> _remoteUiEvents.tryEmit(RemoteUiEvent.KeyCode(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                RemoteAction.REWIND -> _remoteUiEvents.tryEmit(RemoteUiEvent.KeyCode(KeyEvent.KEYCODE_MEDIA_REWIND))
                RemoteAction.FAST_FORWARD -> _remoteUiEvents.tryEmit(RemoteUiEvent.KeyCode(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD))
                RemoteAction.CHANNEL_UP -> {
                    val code = if (state.fullscreenPlayback is FullscreenPlaybackTarget.Live) {
                        KeyEvent.KEYCODE_CHANNEL_UP
                    } else {
                        KeyEvent.KEYCODE_DPAD_UP
                    }
                    _remoteUiEvents.tryEmit(RemoteUiEvent.KeyCode(code))
                }
                RemoteAction.CHANNEL_DOWN -> {
                    val code = if (state.fullscreenPlayback is FullscreenPlaybackTarget.Live) {
                        KeyEvent.KEYCODE_CHANNEL_DOWN
                    } else {
                        KeyEvent.KEYCODE_DPAD_DOWN
                    }
                    _remoteUiEvents.tryEmit(RemoteUiEvent.KeyCode(code))
                }
                RemoteAction.STOP -> closeFullscreenPlayer()
                RemoteAction.TOGGLE_AI_CC, RemoteAction.TOGGLE_CC -> Unit
                RemoteAction.SKIP_COMMERCIAL -> {
                    val playback = state.fullscreenPlayback
                    val canSkipLive = playback is FullscreenPlaybackTarget.Live && state.settings.liveTimeshiftEnabled
                    if (playback == null || (playback is FullscreenPlaybackTarget.Live && !canSkipLive)) {
                        showTemporaryBanner("Commercial skip is available during Catch-Up, VOD, or Live Timeshift playback.")
                    } else {
                        sessionHistory.recordInteraction("COMMERCIAL_SKIP", buildNowPlaying(state).title, "")
                        _uiState.update { it.copy(skipCommercialNonce = it.skipCommercialNonce + 1) }
                    }
                }
                RemoteAction.RESTART_SHOW -> {
                    val channel = (state.fullscreenPlayback as? FullscreenPlaybackTarget.Live)?.channel
                        ?: (state.focusedTarget as? FocusedTarget.Channel)?.channel
                    if (channel != null) {
                        restartCurrentProgram(channel)
                    } else {
                        showTemporaryBanner("Select a live channel first to restart its show.")
                    }
                }
                RemoteAction.VOLUME_UP -> adjustTvVolume(AudioManager.ADJUST_RAISE)
                RemoteAction.VOLUME_DOWN -> adjustTvVolume(AudioManager.ADJUST_LOWER)
                RemoteAction.VOLUME_MUTE -> adjustTvVolume(AudioManager.ADJUST_TOGGLE_MUTE)
                RemoteAction.TV_WAKE -> hdmiCecPower("wake")
                RemoteAction.TV_SLEEP -> hdmiCecPower("sleep")
                RemoteAction.HOME -> jumpToSection(HomeNavSection.HOME)
                RemoteAction.LIVE_TV -> jumpToSection(HomeNavSection.LIVE_TV)
                RemoteAction.MOVIES -> jumpToSection(HomeNavSection.MOVIES)
                RemoteAction.SERIES -> jumpToSection(HomeNavSection.SERIES)
                RemoteAction.SEARCH -> jumpToSection(HomeNavSection.SEARCH)
                RemoteAction.APPS -> jumpToSection(HomeNavSection.APPS)
                RemoteAction.WIFI -> {
                    closeTransientOverlays()
                    openWifiOverlay()
                }
                RemoteAction.SETTINGS -> {
                    closeTransientOverlays()
                    openSettings()
                }
                RemoteAction.TAILSCALE -> {
                    closeTransientOverlays()
                    openTailscaleOverlay()
                }
                RemoteAction.ASSISTANT -> {
                    openAssistantOverlay()
                }
                RemoteAction.SEARCH_TEXT -> {
                    jumpToSection(HomeNavSection.SEARCH)
                    updateSearchQuery(command.text.orEmpty())
                }
                RemoteAction.TYPE_TEXT -> {
                    val text = command.text.orEmpty()
                    if (text.isNotEmpty()) {
                        _remoteUiEvents.tryEmit(RemoteUiEvent.TypeText(text))
                    }
                }
            }
        }
    }

    private fun closeTransientOverlays() {
        closeDetailsOverlay()
        closeCatchUpOverlay()
        closeFullscreenPlayer()
        closeSettings()
        closeCustomizeRows()
        closeTailscaleOverlay()
        closeWifiOverlay()
        closeCaptivePortal()
    }

    private fun jumpToSection(section: HomeNavSection) {
        closeTransientOverlays()
        selectNavSection(section)
    }

    private fun adjustTvVolume(direction: Int) {
        val audio = getApplication<Application>().getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        }
    }

    private fun observeWatchHistory() {
        viewModelScope.launch {
            watchHistoryRepository.load()
            watchHistoryRepository.history.collectLatest { items ->
                val cw = WatchHistoryReducer.activeContinueWatching(items)
                _uiState.update { state ->
                    val cwKeysChanged = cw.size != state.continueWatching.size ||
                        cw.indices.any { cw[it].key != state.continueWatching[it].key }
                    if (!cwKeysChanged && state.allRows.isNotEmpty()) {
                        if (state.fullscreenPlayback != null) {
                            // Avoid churning LauncherUiState and lazy filters during active playback progress ticks
                            return@update state.copy(watchHistory = items)
                        }
                        return@update state.copy(watchHistory = items, continueWatching = cw)
                    }
                    val rows = rebuildRows(
                        liveCategories = state.liveCategories,
                        channelsByCategoryId = state.channelsByCategoryId,
                        favoritesCount = state.favoriteChannels.size,
                        continueWatchingCount = cw.size,
                        moviesCount = state.vodMovies.size,
                        seriesCount = state.vodSeries.size,
                        appsCount = state.installedApps.size,
                        settings = state.settings
                    )
                    state.copy(
                        watchHistory = items,
                        continueWatching = cw,
                        allRows = rows
                    )
                }
            }
        }
    }

    private fun observeEmbeddedTailscale() {
        viewModelScope.launch {
            var wasConnected = false
            embeddedTailscale.state.collectLatest { tsState ->
                _uiState.update { it.copy(embeddedTailscaleState = tsState) }
                refreshWebSettingsUrl(tailscaleIp = tsState.selfIp)
                if (tsState.isConnected && !wasConnected) {
                    val s = _uiState.value
                    if (s.settings.tailscaleExitNode.isNotBlank()) {
                        viewModelScope.launch { embeddedTailscale.setExitNode(s.settings.tailscaleExitNode) }
                    }
                    if (s.settings.tailscaleRemoteAdb) {
                        viewModelScope.launch { embeddedTailscale.setRemoteAdbEnabled(true) }
                    }
                    if (!s.settings.demoMode &&
                        (isTailscaleAddress(s.settings.serverUrl) || s.xtreamAccounts.any { it.enabled && isTailscaleAddress(it.serverUrl) }) &&
                        (s.liveChannels.isEmpty() || s.connectionState is ConnectionState.Error || loadedFromCacheOnly || s.activeBaseUrl.isBlank())
                    ) {
                        refreshCatalog(showLoading = s.liveChannels.isEmpty())
                    }
                }
                wasConnected = tsState.isConnected
            }
        }
    }

    private fun observeSettings() {
        viewModelScope.launch {
            settingsRepository.settingsFlow
                .distinctUntilChanged()
                .collectLatest { settings ->
                    val previous = _uiState.value.settings
                    val syncedAccounts = accountStore.syncPrimaryFromSettings(
                        settings.serverUrl,
                        settings.username,
                        settings.password
                    )
                    _uiState.update { state ->
                        val favCount = state.liveChannels.count { it.streamId in settings.favoriteChannelIds }
                        val rows = rebuildRows(
                            liveCategories = state.liveCategories,
                            channelsByCategoryId = state.channelsByCategoryId,
                            favoritesCount = favCount,
                            continueWatchingCount = state.continueWatching.size,
                            moviesCount = state.vodMovies.size,
                            seriesCount = state.vodSeries.size,
                            appsCount = state.installedApps.size,
                            settings = settings
                        )
                        state.copy(
                            settings = settings,
                            xtreamAccounts = syncedAccounts,
                            allRows = rows
                        )
                    }

                    val credsChanged = previous.serverUrl != settings.serverUrl ||
                        previous.username != settings.username ||
                        previous.password != settings.password ||
                        previous.demoMode != settings.demoMode ||
                        _uiState.value.liveChannels.isEmpty()

                    if (credsChanged) {
                        epgCoordinator.clearCache()
                        refreshCatalog(showLoading = _uiState.value.liveChannels.isEmpty())
                    }
                    if (settings.autoStartTailscale &&
                        embeddedTailscale.state.value.hasSavedState &&
                        !embeddedTailscale.state.value.isConnected &&
                        embeddedTailscale.state.value.status == EmbeddedTailscaleStatus.STOPPED
                    ) {
                        embeddedTailscale.start()
                    }
                    if (settings.buttonRemapEnabled && rootTools.checkRootAvailable()) {
                        buttonRemapper.start(viewModelScope, ::handleCapturedRemoteKey)
                    } else {
                        buttonRemapper.stop()
                    }
                    val isInitialLoad = previous == LauncherSettings()
                    if ((previous.swappinessProfile != settings.swappinessProfile) &&
                        (!isInitialLoad || settings.swappinessProfile != SwappinessProfile.DEFAULT)
                    ) {
                        viewModelScope.launch {
                            if (rootTools.checkRootAvailable()) {
                                rootTools.applySwappiness(settings.swappinessProfile.value)
                            }
                        }
                    }
                    if ((previous.privateDnsHost != settings.privateDnsHost) &&
                        (!isInitialLoad || settings.privateDnsHost.isNotBlank())
                    ) {
                        viewModelScope.launch {
                            if (rootTools.checkRootAvailable()) {
                                rootTools.applyPrivateDns(settings.privateDnsHost)
                            }
                        }
                    }
                    if (settings.trimAmazonAppsOnBoot && !bootAmazonTrimAttempted) {
                        bootAmazonTrimAttempted = true
                        if (rootTools.isFireOs) {
                            viewModelScope.launch {
                                delay(4_000L)
                                if (rootTools.checkRootAvailable()) {
                                    rootTools.applyKernelVmTuning(settings.swappinessProfile.value)
                                    rootTools.trimAmazonAppsNow()
                                }
                            }
                        }
                    }
                }
        }
    }

    private fun handleCapturedRemoteKey(captured: CapturedRemoteKey) {
        val btn = captured.button ?: return
        val s = _uiState.value.settings
        val action = when (btn) {
            FireTvRemoteButton.ALEXA -> s.remapAlexaAction
            FireTvRemoteButton.LIVE_TV -> s.remapLiveTvAction
            FireTvRemoteButton.APP_1 -> s.remapApp1Action
            FireTvRemoteButton.APP_2 -> s.remapApp2Action
            FireTvRemoteButton.APP_3 -> s.remapApp3Action
            FireTvRemoteButton.APP_4 -> s.remapApp4Action
        }
        if (action == RemapButtonAction.NONE) return
        executeRemappedAction(action)
        val pkg = getApplication<Application>().packageName
        viewModelScope.launch {
            delay(250L)
            if (!isForeground) rootTools.bringLauncherToFront(pkg)
            delay(400L)
            if (!isForeground) rootTools.bringLauncherToFront(pkg)
        }
    }

    private fun executeRemappedAction(action: RemapButtonAction) {
        when (action) {
            RemapButtonAction.NONE -> Unit
            RemapButtonAction.VOICE_ASSISTANT -> openAssistantOverlay()
            RemapButtonAction.LIVE_GUIDE -> jumpToSection(HomeNavSection.LIVE_TV)
            RemapButtonAction.TOGGLE_AI_CC -> toggleAiCc()
            RemapButtonAction.HOME -> jumpToSection(HomeNavSection.HOME)
            RemapButtonAction.WIFI -> {
                closeTransientOverlays()
                openWifiOverlay()
            }
            RemapButtonAction.SETTINGS -> {
                closeTransientOverlays()
                openSettings()
            }
            RemapButtonAction.LAST_CHANNEL -> {
                val state = _uiState.value
                val ch = state.liveChannels.firstOrNull { it.streamId == state.lastWatchedChannelId }
                    ?: state.liveChannels.firstOrNull()
                if (ch != null) {
                    closeTransientOverlays()
                    playLiveChannel(ch)
                }
            }
            RemapButtonAction.TV_POWER_WAKE -> hdmiCecPower("wake")
            RemapButtonAction.TV_POWER_SLEEP -> hdmiCecPower("sleep")
            RemapButtonAction.ROUTINE_BEDTIME -> viewModelScope.launch {
                val res = runRoutineForHarness("bedtime")
                showTemporaryBanner(res.message)
            }
            RemapButtonAction.ROUTINE_GAME_NIGHT -> viewModelScope.launch {
                val res = runRoutineForHarness("game_night")
                showTemporaryBanner(res.message)
            }
            RemapButtonAction.ROUTINE_MORNING -> viewModelScope.launch {
                val res = runRoutineForHarness("morning")
                showTemporaryBanner(res.message)
            }
            RemapButtonAction.ROUTINE_QUIET -> viewModelScope.launch {
                val res = runRoutineForHarness("quiet")
                showTemporaryBanner(res.message)
            }
        }
    }

    fun refreshSystemHealth() {
        viewModelScope.launch {
            refreshSystemHealthInternal(forceRootProbe = true)
        }
    }

    private suspend fun refreshSystemHealthInternal(forceRootProbe: Boolean = false): SystemHealthSnapshot {
        val snap = rootTools.readSystemHealth(
            remapperRunning = buttonRemapper.isRunning,
            remapperDevice = buttonRemapper.monitoredDevice,
            lastCapturedKey = buttonRemapper.lastCapturedSummary,
            forceRootProbe = forceRootProbe
        )
        _uiState.update { it.copy(systemHealth = snap) }
        return snap
    }

    fun applyPrivateDns(hostname: String) {
        viewModelScope.launch {
            applyPrivateDnsInternal(hostname).fold(
                onSuccess = { msg -> showTemporaryBanner(msg) },
                onFailure = { err -> showTemporaryBanner("DNS error: ${err.message}") }
            )
        }
    }

    private suspend fun applyPrivateDnsInternal(hostname: String): Result<String> {
        val clean = RootToolsParsers.validatePrivateDnsHost(hostname)
            ?: return Result.failure(IllegalArgumentException("Invalid Private DNS hostname '$hostname'"))
        val res = rootTools.applyPrivateDns(clean)
        if (res.isSuccess) {
            settingsRepository.updatePrivateDnsHost(clean)
            refreshSystemHealthInternal()
        }
        return res
    }

    fun setSwappinessProfile(profile: SwappinessProfile) {
        viewModelScope.launch {
            settingsRepository.updateSwappinessProfile(profile)
            val res = rootTools.applySwappiness(profile.value)
            res.fold(
                onSuccess = { msg -> showTemporaryBanner(msg) },
                onFailure = { err -> showTemporaryBanner("Swappiness error: ${err.message}") }
            )
            refreshSystemHealthInternal()
        }
    }

    fun setButtonRemapEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateButtonRemapEnabled(enabled)
            if (enabled) {
                if (rootTools.checkRootAvailable()) {
                    buttonRemapper.start(viewModelScope, ::handleCapturedRemoteKey)
                    showTemporaryBanner("Remote button remapper enabled")
                } else {
                    buttonRemapper.stop()
                    showTemporaryBanner("Remote button remapping requires root on this ${rootTools.platform.displayName} device")
                }
            } else {
                buttonRemapper.stop()
                showTemporaryBanner("Remote button remapper disabled")
            }
            delay(200L)
            refreshSystemHealthInternal()
        }
    }

    fun setRemapAction(button: FireTvRemoteButton, action: RemapButtonAction) {
        viewModelScope.launch {
            settingsRepository.updateRemapAction(button, action)
        }
    }

    fun killBackgroundApps() {
        viewModelScope.launch {
            rootTools.killBackgroundApps().fold(
                onSuccess = { msg -> showTemporaryBanner(msg) },
                onFailure = { err -> showTemporaryBanner("Cleanup failed: ${err.message}") }
            )
            refreshSystemHealthInternal()
        }
    }

    fun hdmiCecPower(action: String) {
        viewModelScope.launch {
            rootTools.hdmiCecPower(action).fold(
                onSuccess = { msg -> showTemporaryBanner(msg) },
                onFailure = { err -> showTemporaryBanner("HDMI-CEC error: ${err.message}") }
            )
        }
    }

    fun runTurboOptimize() {
        viewModelScope.launch {
            showTemporaryBanner("Running Turbo Optimize (AOT + 0.25x + VM + RAM)…")
            rootTools.runTurboOptimize(animScale = 0.25f).fold(
                onSuccess = { msg -> showTemporaryBanner(msg) },
                onFailure = { err -> showTemporaryBanner("Turbo optimize failed: ${err.message}") }
            )
            refreshSystemHealthInternal()
        }
    }

    private suspend fun handleRootMaintenance(action: String, value: Int?): Result<String> {
        val result = when (action) {
            "kill_background" -> rootTools.killBackgroundApps()
            "restart_audio" -> rootTools.restartAudioServer()
            "apply_swappiness" -> {
                val target = (value ?: _uiState.value.settings.swappinessProfile.value).coerceIn(0, 100)
                rootTools.applySwappiness(target)
            }
            "resize_zram" -> rootTools.resizeZram(value ?: 1024)
            "aot_compile" -> rootTools.compileAppAotSpeed()
            "animation_scale" -> rootTools.applyAnimationScale(((value ?: 25).coerceIn(0, 100)) / 100f)
            "kernel_vm_tune" -> rootTools.applyKernelVmTuning(_uiState.value.settings.swappinessProfile.value)
            "turbo_optimize" -> rootTools.runTurboOptimize(animScale = ((value ?: 25).coerceIn(0, 100)) / 100f)
            "reboot" -> rootTools.rebootDevice()
            else -> Result.failure(IllegalArgumentException("Unknown maintenance action '$action'"))
        }
        if (action != "reboot") {
            refreshSystemHealthInternal()
        }
        return result
    }

    private suspend fun handleRootMacAction(action: String, mac: String?): Result<String> {
        val result = when (action) {
            "spoof" -> rootTools.spoofWifiMac(mac.orEmpty())
            "random" -> rootTools.spoofWifiMac(RootToolsParsers.generateRandomMac())
            "restore" -> rootTools.restoreFactoryMac()
            else -> Result.failure(IllegalArgumentException("Unknown MAC action '$action'"))
        }
        if (result.isSuccess) {
            refreshSystemHealthInternal()
        }
        return result
    }

    fun onActivityPaused() {
        isForeground = false
        cancelLivePreview()
    }

    fun onActivityStopped() {
        isForeground = false
        localLlm.setForegroundWarm(false)
        cancelLivePreview()
        backgroundTeardownJob?.cancel()
        backgroundTeardownJob = viewModelScope.launch {
            delay(BACKGROUND_TEARDOWN_DEBOUNCE_MS)
            if (!isForeground) {
                CaptionEnginePool.releaseAll()
                localTts.releaseRuntime()
                if (!localLlm.isInferenceInFlight()) {
                    localLlm.releaseRuntime()
                }
                LocalSttTranscriber.releaseWarm()
            }
        }
    }

    fun setForeground(foreground: Boolean) {
        isForeground = foreground
        if (!foreground) {
            onActivityStopped()
        } else {
            backgroundTeardownJob?.cancel()
            backgroundTeardownJob = null
            localLlm.setForegroundWarm(true)
            loadInstalledApps()
            refreshWifi(probePortal = false)
            val focused = _uiState.value.focusedTarget
            if (focused is FocusedTarget.Channel) {
                scheduleLivePreview(focused.channel)
            }
        }
    }

    fun loadInstalledApps() {
        viewModelScope.launch {
            val apps = appsRepository.loadTvApps()
            _uiState.update { state ->
                val rows = rebuildRows(
                    liveCategories = state.liveCategories,
                    channelsByCategoryId = state.channelsByCategoryId,
                    favoritesCount = state.favoriteChannels.size,
                    continueWatchingCount = state.continueWatching.size,
                    moviesCount = state.vodMovies.size,
                    seriesCount = state.vodSeries.size,
                    appsCount = apps.size,
                    settings = state.settings
                )
                state.copy(installedApps = apps, allRows = rows)
            }
        }
    }

    fun loadAppArtworkInfo(packageName: String): AppArtwork = appsRepository.loadAppArtworkInfo(packageName)

    fun refreshCatalog(showLoading: Boolean = true) {
        val settings = _uiState.value.settings
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val allAccounts = accountStore.syncPrimaryFromSettings(
                settings.serverUrl,
                settings.username,
                settings.password
            )
            _uiState.update { it.copy(xtreamAccounts = allAccounts) }
            val activeAccounts = allAccounts.filter { it.enabled && it.hasCredentials }

            if (settings.demoMode || activeAccounts.isEmpty()) {
                val demo = XtreamDemoDataProvider.buildDemoCatalog()
                applyCatalog(
                    payload = demo,
                    activeBaseUrl = "",
                    connectionState = if (settings.demoMode) ConnectionState.Demo else ConnectionState.Unconfigured,
                    settings = settings
                )
                return@launch
            }

            // Cold-start per-account cache load for instant startup.
            val cachedByAccountId = LinkedHashMap<String, XtreamCatalogPayload>()
            val resolvedMap = LinkedHashMap<String, ResolvedXtreamAccount>()
            for (acct in activeAccounts) {
                val cached = catalogCache.loadForAccount(acct.id, acct.serverUrl, acct.username)
                if (cached != null) {
                    cachedByAccountId[acct.id] = cached
                }
                val directBase = if (isTailscaleAddress(acct.serverUrl)) "" else XtreamUrlBuilder.normalizeServerUrl(acct.serverUrl)
                resolvedMap[acct.id] = ResolvedXtreamAccount(
                    account = acct,
                    baseUrl = directBase,
                    accountInfo = cached?.accountInfo,
                    status = if (cached != null) "Cached" else "Connecting…",
                    liveCount = cached?.liveChannels?.size ?: 0,
                    vodCount = cached?.vodMovies?.size ?: 0,
                    seriesCount = cached?.vodSeries?.size ?: 0
                )
            }
            if (_uiState.value.liveChannels.isEmpty() && cachedByAccountId.isNotEmpty()) {
                val cachedSlices = activeAccounts.mapNotNull { acct ->
                    cachedByAccountId[acct.id]?.let { XtreamCatalogMerger.AccountCatalogSlice(acct, it) }
                }
                val mergedCache = XtreamCatalogMerger.merge(cachedSlices)
                Log.i(
                    TAG,
                    "Loaded cached Xtream catalog (${cachedSlices.size} acct): ${mergedCache.liveChannels.size} live, ${mergedCache.vodMovies.size} movies, ${mergedCache.vodSeries.size} series"
                )
                loadedFromCacheOnly = true
                val primaryBase = activeAccounts
                    .firstOrNull { it.isPrimary || XtreamCatalogMerger.isPrimaryAccountId(it.id) }
                    ?.let { resolvedMap[it.id]?.baseUrl.orEmpty() }
                    ?.ifBlank { resolvedMap.values.firstOrNull { r -> r.baseUrl.isNotBlank() }?.baseUrl.orEmpty() }
                    .orEmpty()
                _uiState.update { it.copy(resolvedAccountsById = resolvedMap.toMap()) }
                applyCatalog(
                    payload = mergedCache,
                    activeBaseUrl = primaryBase,
                    connectionState = ConnectionState.Connected(mergedCache.accountInfo),
                    settings = settings
                )
            }

            _uiState.update {
                it.copy(
                    isRefreshing = true,
                    resolvedAccountsById = resolvedMap.toMap(),
                    connectionState = if (showLoading && it.liveChannels.isEmpty()) ConnectionState.Loading else it.connectionState
                )
            }

            // Stage 1: fetch live catalogs sequentially per account (gentle on Fire TV 1.67 GB RAM).
            val liveSlices = LinkedHashMap<String, XtreamCatalogPayload>()
            val connectedAccounts = mutableListOf<Pair<XtreamAccount, String>>()
            val failedLabels = mutableListOf<String>()
            var lastErrorMsg: String? = null
            var needsTailscale = false

            for (acct in activeAccounts) {
                val baseUrl = resolveEffectiveBaseUrl(acct.serverUrl)
                if (baseUrl == null) {
                    needsTailscale = true
                    failedLabels.add(acct.displayLabel)
                    lastErrorMsg = "Tailscale required to reach ${acct.serverUrl}. Open Tailscale from the left rail."
                    resolvedMap[acct.id] = (resolvedMap[acct.id] ?: ResolvedXtreamAccount(acct)).copy(
                        status = "Tailscale required"
                    )
                    cachedByAccountId[acct.id]?.let { liveSlices[acct.id] = it }
                    continue
                }
                val liveRes = runCatching {
                    api.fetchLiveCatalog(baseUrl, acct.username, acct.password)
                }
                liveRes.onSuccess { livePart ->
                    liveSlices[acct.id] = XtreamCatalogPayload(
                        accountInfo = livePart.accountInfo,
                        liveCategories = livePart.liveCategories,
                        liveChannels = livePart.liveChannels,
                        vodCategories = emptyList(),
                        vodMovies = emptyList(),
                        seriesCategories = emptyList(),
                        vodSeries = emptyList()
                    )
                    connectedAccounts.add(acct to baseUrl)
                    resolvedMap[acct.id] = ResolvedXtreamAccount(
                        account = acct,
                        baseUrl = baseUrl,
                        accountInfo = livePart.accountInfo,
                        status = "Connected",
                        liveCount = livePart.liveChannels.size,
                        vodCount = resolvedMap[acct.id]?.vodCount ?: 0,
                        seriesCount = resolvedMap[acct.id]?.seriesCount ?: 0
                    )
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    Log.w(TAG, "Xtream catalog fetch failed for ${acct.displayLabel}: ${err.message}", err)
                    failedLabels.add(acct.displayLabel)
                    lastErrorMsg = err.message ?: "Failed to connect to ${acct.displayLabel}"
                    resolvedMap[acct.id] = (resolvedMap[acct.id] ?: ResolvedXtreamAccount(acct)).copy(
                        baseUrl = baseUrl,
                        status = "Error: ${err.message?.take(60) ?: "Connect failed"}"
                    )
                    // Retain cached slice for this account if one exists so a single downed server stays browsable.
                    cachedByAccountId[acct.id]?.let { liveSlices[acct.id] = it }
                }
            }

            if (needsTailscale && connectedAccounts.isEmpty() && embeddedTailscale.state.value.hasSavedState) {
                embeddedTailscale.start()
            }

            if (liveSlices.isEmpty()) {
                _uiState.update {
                    it.copy(
                        isRefreshing = false,
                        resolvedAccountsById = resolvedMap.toMap(),
                        connectionState = if (it.liveChannels.isNotEmpty()) {
                            it.connectionState
                        } else {
                            ConnectionState.Error(lastErrorMsg ?: "Failed to connect to Xtream server")
                        }
                    )
                }
                return@launch
            }

            loadedFromCacheOnly = connectedAccounts.isEmpty()
            val mergedLiveSlices = activeAccounts.mapNotNull { acct ->
                liveSlices[acct.id]?.let { XtreamCatalogMerger.AccountCatalogSlice(acct, it) }
            }
            val mergedLive = XtreamCatalogMerger.merge(mergedLiveSlices)
            val currentState = _uiState.value
            val stagedPayload = XtreamCatalogPayload(
                accountInfo = mergedLive.accountInfo,
                liveCategories = mergedLive.liveCategories,
                liveChannels = mergedLive.liveChannels,
                vodCategories = currentState.vodCategories.ifEmpty { mergedLive.vodCategories },
                vodMovies = currentState.vodMovies.ifEmpty { mergedLive.vodMovies },
                seriesCategories = currentState.seriesCategories.ifEmpty { mergedLive.seriesCategories },
                vodSeries = currentState.vodSeries.ifEmpty { mergedLive.vodSeries }
            )
            val primaryBaseUrl = connectedAccounts
                .firstOrNull { (acct, _) -> acct.isPrimary || XtreamCatalogMerger.isPrimaryAccountId(acct.id) }
                ?.second
                ?: connectedAccounts.firstOrNull()?.second
                ?: resolvedMap.values.firstOrNull { it.baseUrl.isNotBlank() }?.baseUrl.orEmpty()

            _uiState.update { it.copy(resolvedAccountsById = resolvedMap.toMap()) }
            applyCatalog(
                payload = stagedPayload,
                activeBaseUrl = primaryBaseUrl,
                connectionState = ConnectionState.Connected(mergedLive.accountInfo),
                settings = settings
            )
            if (failedLabels.isNotEmpty() && connectedAccounts.isNotEmpty()) {
                showTemporaryBanner(
                    "Connected ${connectedAccounts.size}/${activeAccounts.size} accounts (${failedLabels.joinToString(", ")} failed)"
                )
            }
            prefetchInitialEpg(mergedLive.liveChannels.take(12))

            // Stage 2: fetch VOD movies & series sequentially per connected account.
            val fullByAccountId = LinkedHashMap<String, XtreamCatalogPayload>(liveSlices)
            for ((acct, baseUrl) in connectedAccounts) {
                val livePart = liveSlices[acct.id] ?: continue
                runCatching {
                    api.fetchVodCatalog(baseUrl, acct.username, acct.password)
                }.onSuccess { vodPart ->
                    val fullAccountPayload = XtreamCatalogPayload(
                        accountInfo = livePart.accountInfo,
                        liveCategories = livePart.liveCategories,
                        liveChannels = livePart.liveChannels,
                        vodCategories = vodPart.vodCategories,
                        vodMovies = vodPart.vodMovies,
                        seriesCategories = vodPart.seriesCategories,
                        vodSeries = vodPart.vodSeries
                    )
                    fullByAccountId[acct.id] = fullAccountPayload
                    resolvedMap[acct.id] = (resolvedMap[acct.id] ?: ResolvedXtreamAccount(acct)).copy(
                        vodCount = vodPart.vodMovies.size,
                        seriesCount = vodPart.vodSeries.size
                    )
                    catalogCache.saveForAccount(acct.id, acct.serverUrl, acct.username, fullAccountPayload)
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    Log.w(TAG, "Xtream VOD fetch failed for ${acct.displayLabel}: ${err.message}", err)
                }
            }

            val fullSlices = activeAccounts.mapNotNull { acct ->
                fullByAccountId[acct.id]?.let { XtreamCatalogMerger.AccountCatalogSlice(acct, it) }
            }
            val mergedFull = XtreamCatalogMerger.merge(fullSlices)
            Log.i(
                TAG,
                "Loaded merged Xtream catalog (${fullSlices.size} acct): ${mergedFull.liveChannels.size} live, ${mergedFull.vodMovies.size} movies, ${mergedFull.vodSeries.size} series"
            )
            _uiState.update { latest ->
                val rows = rebuildRows(
                    liveCategories = latest.liveCategories,
                    channelsByCategoryId = latest.channelsByCategoryId,
                    favoritesCount = latest.liveChannels.count { it.streamId in latest.settings.favoriteChannelIds },
                    continueWatchingCount = latest.continueWatching.size,
                    moviesCount = mergedFull.vodMovies.size,
                    seriesCount = mergedFull.vodSeries.size,
                    appsCount = latest.installedApps.size,
                    settings = latest.settings
                )
                latest.copy(
                    vodCategories = mergedFull.vodCategories,
                    vodMovies = mergedFull.vodMovies,
                    seriesCategories = mergedFull.seriesCategories,
                    vodSeries = mergedFull.vodSeries,
                    resolvedAccountsById = resolvedMap.toMap(),
                    allRows = rows,
                    isRefreshing = false
                )
            }
        }
    }

    private suspend fun resolveEffectiveBaseUrl(rawUrl: String): String? {
        val normalized = XtreamUrlBuilder.normalizeServerUrl(rawUrl)
        if (normalized.isBlank()) return null
        if (!isTailscaleAddress(normalized)) return normalized
        if (TailscaleController.isVpnActive(getApplication())) return normalized
        if (!embeddedTailscale.state.value.isConnected) return null
        return embeddedTailscale.setProxyUpstream(normalized)
    }

    private fun applyCatalog(
        payload: XtreamCatalogPayload,
        activeBaseUrl: String,
        connectionState: ConnectionState,
        settings: LauncherSettings
    ) {
        val grouped = payload.liveChannels.groupBy { it.categoryId }
        val favCount = payload.liveChannels.count { it.streamId in settings.favoriteChannelIds }
        val rows = rebuildRows(
            liveCategories = payload.liveCategories,
            channelsByCategoryId = grouped,
            favoritesCount = favCount,
            continueWatchingCount = _uiState.value.continueWatching.size,
            moviesCount = payload.vodMovies.size,
            seriesCount = payload.vodSeries.size,
            appsCount = _uiState.value.installedApps.size,
            settings = settings
        )

        val currentFocused = _uiState.value.focusedTarget
        val nextFocused = when {
            currentFocused is FocusedTarget.Channel -> {
                payload.liveChannels.firstOrNull { it.streamId == currentFocused.channel.streamId }
                    ?.let { FocusedTarget.Channel(it) }
                    ?: payload.liveChannels.firstOrNull()?.let { FocusedTarget.Channel(it) }
                    ?: FocusedTarget.None
            }
            currentFocused is FocusedTarget.None -> {
                payload.liveChannels.firstOrNull()?.let { FocusedTarget.Channel(it) }
                    ?: payload.vodMovies.firstOrNull()?.let { FocusedTarget.Movie(it) }
                    ?: FocusedTarget.None
            }
            else -> currentFocused
        }

        _uiState.update {
            it.copy(
                connectionState = connectionState,
                activeBaseUrl = activeBaseUrl,
                accountInfo = payload.accountInfo,
                liveCategories = payload.liveCategories,
                liveChannels = payload.liveChannels,
                channelsByCategoryId = grouped,
                vodCategories = payload.vodCategories,
                vodMovies = payload.vodMovies,
                seriesCategories = payload.seriesCategories,
                vodSeries = payload.vodSeries,
                allRows = rows,
                focusedTarget = nextFocused,
                isRefreshing = false
            )
        }
        maybeScheduleBootAutoTune(payload.liveChannels, settings)
    }

    private fun maybeScheduleBootAutoTune(channels: List<LiveChannel>, settings: LauncherSettings) {
        if (bootAutoTuneAttempted || !settings.bootToLastChannel || channels.isEmpty()) return
        val state = _uiState.value
        if (state.fullscreenPlayback != null || state.isSettingsOpen || state.isWifiOverlayOpen ||
            state.isTailscaleOverlayOpen || state.isCustomizeRowsOpen || state.captivePortalUrl != null
        ) return
        bootAutoTuneAttempted = true
        val target = channels.firstOrNull { it.streamId == state.lastWatchedChannelId }
            ?: channels.firstOrNull { it.streamId in settings.favoriteChannelIds }
            ?: channels.firstOrNull()
            ?: return
        autoTuneJob?.cancel()
        autoTuneJob = viewModelScope.launch {
            for (sec in 3 downTo 1) {
                _uiState.update { it.copy(pendingAutoTuneChannel = target, pendingAutoTuneSecondsLeft = sec) }
                delay(1_000L)
            }
            _uiState.update { it.copy(pendingAutoTuneChannel = null, pendingAutoTuneSecondsLeft = 0) }
            val latest = _uiState.value
            if (latest.fullscreenPlayback == null && !latest.isSettingsOpen && !latest.isWifiOverlayOpen && !latest.isTailscaleOverlayOpen) {
                playLiveChannel(target)
            }
        }
    }

    fun cancelPendingAutoTune() {
        autoTuneJob?.cancel()
        autoTuneJob = null
        _uiState.update { it.copy(pendingAutoTuneChannel = null, pendingAutoTuneSecondsLeft = 0) }
    }

    private fun prefetchInitialEpg(channels: List<LiveChannel>) =
        epgCoordinator.prefetchInitialEpg(channels)

    private suspend fun hydrateChannelEpg(channel: LiveChannel, forceRefresh: Boolean): LiveChannel =
        epgCoordinator.hydrateChannelEpg(channel, forceRefresh)

    fun hydrateGuideChannels(channels: List<LiveChannel>) =
        epgCoordinator.hydrateGuideChannels(channels)

    fun selectNavSection(section: HomeNavSection) {
        cancelLivePreview()
        _uiState.update { it.copy(activeSection = section) }
        if (section == HomeNavSection.LIVE_TV) {
            hydrateGuideChannels(_uiState.value.filteredLiveChannels.take(12))
        }
    }

    fun selectLiveCategory(categoryId: String) {
        _uiState.update { it.copy(selectedLiveCategoryId = categoryId) }
        if (_uiState.value.activeSection == HomeNavSection.LIVE_TV) {
            hydrateGuideChannels(_uiState.value.filteredLiveChannels.take(12))
        }
    }

    fun selectVodCategory(categoryId: String) {
        _uiState.update { it.copy(selectedVodCategoryId = categoryId) }
    }

    fun selectSeriesCategory(categoryId: String) {
        _uiState.update { it.copy(selectedSeriesCategoryId = categoryId) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun onChannelFocused(channel: LiveChannel) {
        _uiState.update { it.copy(focusedTarget = FocusedTarget.Channel(channel)) }
        viewModelScope.launch {
            hydrateChannelEpg(channel, forceRefresh = false)
        }
        scheduleLivePreview(channel)
    }

    fun onMovieFocused(movie: VodMovie) {
        cancelLivePreview()
        _uiState.update { it.copy(focusedTarget = FocusedTarget.Movie(movie)) }
    }

    fun onSeriesFocused(series: VodSeries) {
        cancelLivePreview()
        _uiState.update { it.copy(focusedTarget = FocusedTarget.Series(series)) }
    }

    fun onHistoryItemFocused(item: WatchHistoryItem) {
        cancelLivePreview()
        _uiState.update { it.copy(focusedTarget = FocusedTarget.History(item)) }
    }

    fun onAppFocused(app: TvAppInfo) {
        cancelLivePreview()
        _uiState.update { it.copy(focusedTarget = FocusedTarget.App(app)) }
    }

    private fun scheduleLivePreview(channel: LiveChannel) {
        dwellPreviewJob?.cancel()
        val state = _uiState.value
        val dwellMs = state.settings.previewDwellMs
        val creds = state.resolveCredentialsFor(channel.accountId)
        val hasStream = (!state.settings.demoMode &&
            creds.baseUrl.isNotBlank() &&
            creds.username.isNotBlank() &&
            creds.password.isNotBlank()) ||
            channel.streamUrlHls.isNotBlank() ||
            channel.streamUrlTs.isNotBlank()
        if (!isForeground ||
            state.activeSection != HomeNavSection.HOME ||
            state.isSettingsOpen ||
            state.isCustomizeRowsOpen ||
            state.isTailscaleOverlayOpen ||
            state.isWifiOverlayOpen ||
            state.detailsOverlay != null ||
            state.catchUpOverlay != null ||
            state.fullscreenPlayback != null ||
            dwellMs <= 0L ||
            !hasStream
        ) {
            _uiState.update { it.copy(activePreviewChannel = null) }
            return
        }

        if (state.activePreviewChannel?.streamId != channel.streamId) {
            _uiState.update { it.copy(activePreviewChannel = null) }
        }

        dwellPreviewJob = viewModelScope.launch {
            delay(dwellMs)
            val latest = _uiState.value
            val stillFocused = (latest.focusedTarget as? FocusedTarget.Channel)?.channel
            if (isForeground &&
                latest.activeSection == HomeNavSection.HOME &&
                !latest.isSettingsOpen &&
                !latest.isCustomizeRowsOpen &&
                !latest.isTailscaleOverlayOpen &&
                !latest.isWifiOverlayOpen &&
                latest.detailsOverlay == null &&
                latest.catchUpOverlay == null &&
                latest.fullscreenPlayback == null &&
                stillFocused?.streamId == channel.streamId
            ) {
                _uiState.update { it.copy(activePreviewChannel = channel) }
            }
        }
    }

    private fun cancelLivePreview() {
        dwellPreviewJob?.cancel()
        dwellPreviewJob = null
        _uiState.update { it.copy(activePreviewChannel = null) }
    }

    private fun resolveLiveStreamUrl(
        channel: LiveChannel,
        format: StreamFormat,
        state: LauncherUiState,
        overrideBaseUrl: String? = null
    ): String {
        val creds = state.resolveCredentialsFor(channel.accountId)
        val base = overrideBaseUrl?.takeIf { it.isNotBlank() } ?: creds.baseUrl
        if (!state.settings.demoMode && base.isNotBlank() && creds.username.isNotBlank() && creds.password.isNotBlank()) {
            return XtreamUrlBuilder.liveUrl(base, creds.username, creds.password, channel.providerStreamId, format)
        }
        return when (format) {
            StreamFormat.HLS -> channel.streamUrlHls.ifBlank { channel.streamUrlTs }
            StreamFormat.MPEG_TS -> channel.streamUrlTs.ifBlank { channel.streamUrlHls }
        }
    }

    fun playLiveChannel(channel: LiveChannel, channelList: List<LiveChannel> = _uiState.value.liveChannels) {
        cancelLivePreview()
        cancelPendingAutoTune()
        val state = _uiState.value
        val settings = state.settings
        if (settings.demoMode) {
            showTemporaryBanner("Connect an Xtream server to play live channels.")
            return
        }
        val creds = state.resolveCredentialsFor(channel.accountId)
        if (creds.baseUrl.isBlank() || (isTailscaleAddress(creds.rawServerUrl) && !creds.baseUrl.contains("127.0.0.1") && !TailscaleController.isVpnActive(getApplication()))) {
            viewModelScope.launch {
                val resolved = resolveEffectiveBaseUrl(creds.rawServerUrl)
                if (resolved.isNullOrBlank()) {
                    if (embeddedTailscale.state.value.hasSavedState && !embeddedTailscale.state.value.isConnected) {
                        embeddedTailscale.start()
                    }
                    showTemporaryBanner("Connecting to Tailscale… try again in a moment.")
                    return@launch
                }
                _uiState.update { latest ->
                    val acctId = channel.accountId
                    val updatedMap = if (acctId.isNotBlank()) {
                        val existing = latest.resolvedAccountsById[acctId]
                        if (existing != null) latest.resolvedAccountsById + (acctId to existing.copy(baseUrl = resolved))
                        else latest.resolvedAccountsById
                    } else latest.resolvedAccountsById
                    latest.copy(
                        activeBaseUrl = if (XtreamCatalogMerger.isPrimaryAccountId(acctId)) resolved else latest.activeBaseUrl,
                        resolvedAccountsById = updatedMap
                    )
                }
                val streamUrl = resolveLiveStreamUrl(channel, settings.streamFormat, _uiState.value, overrideBaseUrl = resolved)
                launchLivePlayback(channel, channelList, streamUrl)
            }
            return
        }
        val streamUrl = resolveLiveStreamUrl(channel, settings.streamFormat, state)
        if (streamUrl.isBlank()) {
            showTemporaryBanner("Connect an Xtream server to play live channels.")
            return
        }
        launchLivePlayback(channel, channelList, streamUrl)
    }

    private fun launchLivePlayback(
        channel: LiveChannel,
        channelList: List<LiveChannel>,
        streamUrl: String
    ) {
        instantReplayRestoreJob?.cancel()
        instantReplayRestoreJob = null
        instantReplaySavedAiCc = null
        instantReplaySavedNativeCc = null
        quickSwitchCoordinator.cancelReminders()
        val currentPlayingId = (_uiState.value.fullscreenPlayback as? FullscreenPlaybackTarget.Live)?.channel?.streamId
            ?: _uiState.value.lastWatchedChannelId
        if (currentPlayingId.isNotBlank() && currentPlayingId != channel.streamId) {
            previousLiveChannelId = currentPlayingId
        }
        viewModelScope.launch {
            settingsRepository.updateLastWatchedChannelId(channel.streamId)
            val currentState = _uiState.value
            if (!currentState.settings.demoMode && channel.resolvedCurrentProgram(currentState.epgByStreamId) == null) {
                val hydrated = runCatching { hydrateChannelEpg(channel, forceRefresh = false) }.getOrNull()
                val title = hydrated?.resolvedCurrentProgram(_uiState.value.epgByStreamId)?.title
                    ?: hydrated?.currentProgram?.title
                if (!title.isNullOrBlank()) {
                    val cur = (_uiState.value.fullscreenPlayback as? FullscreenPlaybackTarget.Live)?.channel
                    if (cur?.streamId == channel.streamId) {
                        CaptionTranscriptBuffer.setActiveSource(
                            streamId = channel.streamId,
                            channelName = channel.name,
                            showTitle = title
                        )
                    }
                }
            }
        }
        sessionHistory.recordChannelTune(
            streamId = channel.streamId,
            channelName = channel.name,
            channelNumber = channel.number,
            showTitle = channel.currentProgram?.title.orEmpty()
        )
        CaptionTranscriptBuffer.setActiveSource(
            streamId = channel.streamId,
            channelName = channel.name,
            showTitle = channel.currentProgram?.title.orEmpty()
        )
        _uiState.update {
            recomputeSportsHudState(
                it.copy(
                    catchUpOverlay = null,
                    detailsOverlay = null,
                    activeSmartRecap = null,
                    isLoadingSmartRecap = false,
                    fullscreenPlayback = FullscreenPlaybackTarget.Live(
                        channel = channel,
                        channelList = channelList.ifEmpty { listOf(channel) },
                        streamUrl = streamUrl,
                        isHls = streamUrl.endsWith(".m3u8", ignoreCase = true)
                    )
                )
            )
        }
    }

    fun restartCurrentProgram(channel: LiveChannel) {
        cancelLivePreview()
        viewModelScope.launch {
            val enriched = hydrateChannelEpg(channel, forceRefresh = channel.currentProgram == null)
            val state = _uiState.value
            val creds = state.resolveCredentialsFor(enriched.accountId)
            if (state.settings.demoMode || creds.baseUrl.isBlank()) {
                showTemporaryBanner("Restart Show requires a connected Xtream server with catch-up enabled.")
                return@launch
            }
            val nowMs = System.currentTimeMillis()
            val program = enriched.currentProgram ?: EpgProgram(
                id = "restart_${enriched.streamId}",
                title = "${enriched.name} (Restarted)",
                description = "Catch-up replay from 30 minutes ago.",
                startTimeMs = nowMs - 30 * 60_000L,
                endTimeMs = nowMs + 30 * 60_000L,
                hasArchive = true
            )
            playCatchUpProgram(enriched, program)
        }
    }

    fun playCatchUpProgram(channel: LiveChannel, program: EpgProgram) {
        cancelLivePreview()
        val state = _uiState.value
        val creds = state.resolveCredentialsFor(channel.accountId)
        val baseUrl = creds.baseUrl
        if (state.settings.demoMode || baseUrl.isBlank()) {
            showTemporaryBanner("Catch-Up playback requires a connected Xtream server.")
            return
        }
        val primaryFmt = state.settings.catchUpFormat
        val altFmt = if (primaryFmt == StreamFormat.MPEG_TS) StreamFormat.HLS else StreamFormat.MPEG_TS
        val tz = creds.serverTimezone
        val durationMin = program.durationMinutes.coerceAtLeast(15)

        val primaryUrl = XtreamUrlBuilder.catchUpUrl(
            serverUrl = baseUrl,
            username = creds.username,
            password = creds.password,
            streamId = channel.providerStreamId,
            startRaw = program.startRaw,
            startTimeMs = program.startTimeMs,
            durationMinutes = durationMin,
            serverTimezone = tz,
            extension = primaryFmt.extension
        )
        val fallbackUrl = XtreamUrlBuilder.catchUpUrl(
            serverUrl = baseUrl,
            username = creds.username,
            password = creds.password,
            streamId = channel.providerStreamId,
            startRaw = program.startRaw,
            startTimeMs = program.startTimeMs,
            durationMinutes = durationMin,
            serverTimezone = tz,
            extension = altFmt.extension
        )
        val existingResume = state.watchHistory
            .firstOrNull { it.key == catchUpHistoryKey(channel.streamId, program.id) && !it.watched }
            ?.positionMs ?: 0L

        sessionHistory.recordChannelTune(
            streamId = channel.streamId,
            channelName = channel.name,
            channelNumber = channel.number,
            showTitle = program.title
        )
        CaptionTranscriptBuffer.setActiveSource(
            streamId = channel.streamId,
            channelName = channel.name,
            showTitle = program.title
        )
        _uiState.update {
            it.copy(
                catchUpOverlay = null,
                detailsOverlay = null,
                activeSmartRecap = null,
                isLoadingSmartRecap = false,
                fullscreenPlayback = FullscreenPlaybackTarget.CatchUp(
                    channel = channel,
                    program = program,
                    streamUrl = primaryUrl,
                    fallbackStreamUrl = fallbackUrl,
                    resumePositionMs = existingResume
                )
            )
        }
    }

    fun openCatchUpOverlay(channel: LiveChannel) {
        cancelLivePreview()
        _uiState.update {
            it.copy(
                catchUpOverlay = CatchUpOverlayState(
                    channel = channel,
                    isLoading = !_uiState.value.settings.demoMode && _uiState.value.activeBaseUrl.isNotBlank()
                )
            )
        }
        viewModelScope.launch {
            hydrateChannelEpg(channel, forceRefresh = true)
            _uiState.update { state ->
                state.copy(catchUpOverlay = state.catchUpOverlay?.copy(isLoading = false))
            }
        }
    }

    fun closeCatchUpOverlay() {
        _uiState.update { it.copy(catchUpOverlay = null) }
    }

    fun openMovieDetails(movie: VodMovie) {
        cancelLivePreview()
        _uiState.update { it.copy(detailsOverlay = ActiveDetailsOverlay.Movie(movie, isLoading = !_uiState.value.settings.demoMode)) }
        val state = _uiState.value
        val creds = state.resolveCredentialsFor(movie.accountId)
        if (state.settings.demoMode || creds.baseUrl.isBlank()) return
        viewModelScope.launch {
            val enriched = api.fetchVodInfo(creds.baseUrl, creds.username, creds.password, movie)
            _uiState.update { latest ->
                if (latest.detailsOverlay is ActiveDetailsOverlay.Movie && latest.detailsOverlay.movie.streamId == movie.streamId) {
                    latest.copy(detailsOverlay = ActiveDetailsOverlay.Movie(enriched, isLoading = false))
                } else {
                    latest
                }
            }
        }
    }

    fun playMovie(movie: VodMovie, resumeOverrideMs: Long? = null) {
        cancelLivePreview()
        val state = _uiState.value
        val creds = state.resolveCredentialsFor(movie.accountId)
        if (state.settings.demoMode || creds.baseUrl.isBlank()) {
            showTemporaryBanner("VOD playback requires a connected Xtream server.")
            return
        }
        val url = XtreamUrlBuilder.movieUrl(
            serverUrl = creds.baseUrl,
            username = creds.username,
            password = creds.password,
            streamId = movie.providerStreamId,
            extension = movie.containerExtension
        )
        val resumeMs = resumeOverrideMs ?: state.watchHistory
            .firstOrNull { it.key == movieHistoryKey(movie.streamId) && !it.watched }
            ?.positionMs ?: 0L
        sessionHistory.closeActiveChannelVisit()
        sessionHistory.recordInteraction("VOD_PLAY", movie.name, "Movie")
        CaptionTranscriptBuffer.setActiveSource("movie_${movie.streamId}", movie.name, "Movie")
        _uiState.update {
            it.copy(
                detailsOverlay = null,
                activeSmartRecap = null,
                isLoadingSmartRecap = false,
                fullscreenPlayback = FullscreenPlaybackTarget.Movie(
                    movie = movie,
                    streamUrl = url,
                    resumePositionMs = resumeMs
                )
            )
        }
    }

    fun openSeriesDetails(series: VodSeries) {
        cancelLivePreview()
        val state = _uiState.value
        val creds = state.resolveCredentialsFor(series.accountId)
        if (state.settings.demoMode || creds.baseUrl.isBlank()) {
            _uiState.update {
                it.copy(
                    detailsOverlay = ActiveDetailsOverlay.Series(
                        series = series,
                        details = XtreamDemoDataProvider.buildDemoSeriesDetails(series),
                        isLoading = false
                    )
                )
            }
            return
        }

        _uiState.update { it.copy(detailsOverlay = ActiveDetailsOverlay.Series(series = series, isLoading = true)) }
        viewModelScope.launch {
            runCatching {
                api.fetchSeriesInfo(creds.baseUrl, creds.username, creds.password, series)
            }.onSuccess { details ->
                _uiState.update { latest ->
                    if (latest.detailsOverlay is ActiveDetailsOverlay.Series && latest.detailsOverlay.series.seriesId == series.seriesId) {
                        latest.copy(
                            detailsOverlay = ActiveDetailsOverlay.Series(
                                series = details.series,
                                details = details,
                                isLoading = false
                            )
                        )
                    } else {
                        latest
                    }
                }
            }.onFailure { err ->
                _uiState.update { latest ->
                    if (latest.detailsOverlay is ActiveDetailsOverlay.Series) {
                        latest.copy(detailsOverlay = latest.detailsOverlay.copy(isLoading = false))
                    } else {
                        latest
                    }
                }
                showTemporaryBanner(err.message ?: "Failed to load episodes")
            }
        }
    }

    fun playEpisode(
        series: VodSeries,
        episode: SeriesEpisode,
        seasonEpisodes: List<SeriesEpisode>,
        resumeOverrideMs: Long? = null
    ) {
        cancelLivePreview()
        val state = _uiState.value
        val creds = state.resolveCredentialsFor(episode.accountId.ifBlank { series.accountId })
        if (state.settings.demoMode || creds.baseUrl.isBlank()) {
            showTemporaryBanner("Episode playback requires a connected Xtream server.")
            return
        }
        val url = XtreamUrlBuilder.seriesEpisodeUrl(
            serverUrl = creds.baseUrl,
            username = creds.username,
            password = creds.password,
            episodeId = episode.providerEpisodeId,
            extension = episode.containerExtension
        )
        val resumeMs = resumeOverrideMs ?: state.watchHistory
            .firstOrNull { it.key == episodeHistoryKey(episode.id) && !it.watched }
            ?.positionMs ?: 0L
        sessionHistory.closeActiveChannelVisit()
        sessionHistory.recordInteraction("VOD_PLAY", "${series.name} · ${episode.title}", "Episode")
        CaptionTranscriptBuffer.setActiveSource("episode_${episode.id}", series.name, episode.title)
        _uiState.update {
            it.copy(
                detailsOverlay = null,
                activeSmartRecap = null,
                isLoadingSmartRecap = false,
                fullscreenPlayback = FullscreenPlaybackTarget.Episode(
                    series = series,
                    episode = episode,
                    seasonEpisodes = seasonEpisodes,
                    streamUrl = url,
                    resumePositionMs = resumeMs
                )
            )
        }
    }

    fun resumeHistoryItem(item: WatchHistoryItem) {
        cancelLivePreview()
        val state = _uiState.value
        when (item.kind) {
            WatchHistoryKind.MOVIE -> {
                val movie = state.vodMovies.firstOrNull { it.streamId == item.mediaId }
                    ?: VodMovie(
                        streamId = item.mediaId,
                        name = item.title,
                        posterUrl = item.imageUrl,
                        accountId = XtreamCatalogMerger.accountIdFromScoped(item.mediaId)
                    )
                playMovie(movie, resumeOverrideMs = item.positionMs)
            }
            WatchHistoryKind.EPISODE -> {
                val series = state.vodSeries.firstOrNull { it.seriesId == item.seriesId }
                    ?: VodSeries(seriesId = item.seriesId.orEmpty(), name = item.subtitle ?: item.title, posterUrl = item.imageUrl)
                val episode = SeriesEpisode(id = item.mediaId, seasonNumber = 1, episodeNumber = 1, title = item.title, imageUrl = item.imageUrl)
                _uiState.update {
                    it.copy(
                        fullscreenPlayback = FullscreenPlaybackTarget.Episode(
                            series = series,
                            episode = episode,
                            seasonEpisodes = listOf(episode),
                            streamUrl = item.streamUrl,
                            resumePositionMs = item.positionMs
                        )
                    )
                }
            }
            WatchHistoryKind.CATCHUP -> {
                val channel = state.liveChannels.firstOrNull { it.name == item.subtitle }
                    ?: LiveChannel(streamId = item.mediaId, number = "", name = item.subtitle ?: "Catch-Up", hasCatchUp = true)
                val program = EpgProgram(
                    id = item.mediaId,
                    title = item.title,
                    startTimeMs = 0L,
                    endTimeMs = item.durationMs.coerceAtLeast(60_000L),
                    hasArchive = true
                )
                _uiState.update {
                    it.copy(
                        fullscreenPlayback = FullscreenPlaybackTarget.CatchUp(
                            channel = channel,
                            program = program,
                            streamUrl = item.streamUrl,
                            resumePositionMs = item.positionMs
                        )
                    )
                }
            }
        }
    }

    fun closeDetailsOverlay() {
        _uiState.update { it.copy(detailsOverlay = null) }
    }

    fun onPlaybackProgress(target: FullscreenPlaybackTarget, positionMs: Long, durationMs: Long) {
        if (target is FullscreenPlaybackTarget.Live || target is FullscreenPlaybackTarget.Cast) return
        val nowMs = System.currentTimeMillis()
        val item = when (target) {
            is FullscreenPlaybackTarget.Movie -> WatchHistoryItem(
                key = movieHistoryKey(target.movie.streamId),
                kind = WatchHistoryKind.MOVIE,
                mediaId = target.movie.streamId,
                title = target.movie.name,
                subtitle = target.movie.releaseDate ?: "Movie",
                imageUrl = target.movie.backdropUrl ?: target.movie.posterUrl,
                streamUrl = target.streamUrl,
                positionMs = positionMs,
                durationMs = durationMs,
                updatedAtMs = nowMs
            )
            is FullscreenPlaybackTarget.Episode -> WatchHistoryItem(
                key = episodeHistoryKey(target.episode.id),
                kind = WatchHistoryKind.EPISODE,
                mediaId = target.episode.id,
                seriesId = target.series.seriesId,
                title = "${target.series.name} · S${target.episode.seasonNumber}E${target.episode.episodeNumber}",
                subtitle = target.episode.title,
                imageUrl = target.episode.imageUrl ?: target.series.backdropUrl ?: target.series.posterUrl,
                streamUrl = target.streamUrl,
                positionMs = positionMs,
                durationMs = durationMs,
                updatedAtMs = nowMs
            )
            is FullscreenPlaybackTarget.CatchUp -> WatchHistoryItem(
                key = catchUpHistoryKey(target.channel.streamId, target.program.id),
                kind = WatchHistoryKind.CATCHUP,
                mediaId = target.program.id,
                title = target.program.title,
                subtitle = target.channel.name,
                imageUrl = target.channel.logoUrl,
                streamUrl = target.streamUrl,
                positionMs = positionMs,
                durationMs = durationMs.takeIf { it > 0L } ?: (target.program.durationMinutes * 60_000L),
                updatedAtMs = nowMs
            )
            is FullscreenPlaybackTarget.Live -> return
            is FullscreenPlaybackTarget.Cast -> return
        }
        viewModelScope.launch {
            watchHistoryRepository.recordProgress(item)
        }
    }

    fun tuneAdjacentChannel(delta: Int) {
        val current = _uiState.value.fullscreenPlayback as? FullscreenPlaybackTarget.Live ?: return
        val list = current.channelList.ifEmpty { _uiState.value.liveChannels }
        if (list.isEmpty()) return
        val idx = list.indexOfFirst { it.streamId == current.channel.streamId }
        val nextIdx = if (idx == -1) 0 else (idx + delta + list.size) % list.size
        val nextChannel = list[nextIdx]
        val state = _uiState.value
        if (current.channel.streamId != nextChannel.streamId) {
            previousLiveChannelId = current.channel.streamId
        }
        val url = resolveLiveStreamUrl(nextChannel, state.settings.streamFormat, state)
        _uiState.update {
            recomputeSportsHudState(
                it.copy(
                    hasPreviousChannel = previousLiveChannelId.isNotBlank(),
                    activeSmartRecap = null,
                    isLoadingSmartRecap = false,
                    fullscreenPlayback = current.copy(
                        channel = nextChannel,
                        streamUrl = url,
                        isHls = url.endsWith(".m3u8", ignoreCase = true)
                    ),
                    focusedTarget = FocusedTarget.Channel(nextChannel)
                )
            )
        }
        viewModelScope.launch {
            settingsRepository.updateLastWatchedChannelId(nextChannel.streamId)
            val hydrated = runCatching { hydrateChannelEpg(nextChannel, forceRefresh = false) }.getOrNull()
            val title = hydrated?.resolvedCurrentProgram(_uiState.value.epgByStreamId)?.title
                ?: hydrated?.currentProgram?.title
            if (!title.isNullOrBlank()) {
                val cur = (_uiState.value.fullscreenPlayback as? FullscreenPlaybackTarget.Live)?.channel
                if (cur?.streamId == nextChannel.streamId) {
                    CaptionTranscriptBuffer.setActiveSource(
                        streamId = nextChannel.streamId,
                        channelName = nextChannel.name,
                        showTitle = title
                    )
                }
            }
        }
    }

    fun closeFullscreenPlayer() {
        instantReplayRestoreJob?.cancel()
        instantReplayRestoreJob = null
        instantReplaySavedAiCc = null
        instantReplaySavedNativeCc = null
        quickSwitchCoordinator.cancelReminders()
        sessionHistory.closeActiveChannelVisit()
        CaptionTranscriptBuffer.clearActiveSource()
        activePlaybackSeekable = false
        activePlaybackPositionMs = 0L
        activePlaybackDurationMs = 0L
        activePlaybackPaused = false
        _uiState.update {
            recomputeSportsHudState(
                it.copy(
                    fullscreenPlayback = null,
                    activeGameStats = null,
                    isLoadingGameStats = false,
                    activeSmartRecap = null,
                    isLoadingSmartRecap = false,
                    tvMutedForRemoteListen = false
                )
            )
        }
        if (!_uiState.value.settings.preloadAiCaptionEngine) {
            CaptionEnginePool.scheduleIdleRelease(120_000L)
        }
        val focused = _uiState.value.focusedTarget
        if (focused is FocusedTarget.Channel) {
            scheduleLivePreview(focused.channel)
        }
    }

    fun toggleFavoriteChannel(streamId: String) {
        viewModelScope.launch {
            settingsRepository.toggleFavoriteChannel(streamId)
        }
    }

    fun launchApp(app: TvAppInfo) {
        cancelLivePreview()
        if (!appsRepository.launchApp(app.packageName)) {
            showTemporaryBanner("Could not launch ${app.label}.")
        }
    }

    fun openSettings() {
        cancelLivePreview()
        refreshWebSettingsUrl()
        _uiState.update {
            it.copy(
                isSettingsOpen = true,
                isCustomizeRowsOpen = false,
                isTailscaleOverlayOpen = false,
                isWifiOverlayOpen = false
            )
        }
    }

    fun closeSettings() {
        _uiState.update { it.copy(isSettingsOpen = false, connectionTestResult = null) }
    }

    fun openCustomizeRows() {
        cancelLivePreview()
        _uiState.update {
            it.copy(
                isCustomizeRowsOpen = true,
                isSettingsOpen = false,
                isTailscaleOverlayOpen = false,
                isWifiOverlayOpen = false
            )
        }
    }

    fun closeCustomizeRows() {
        _uiState.update { it.copy(isCustomizeRowsOpen = false) }
    }

    fun openTailscaleOverlay() {
        cancelLivePreview()
        _uiState.update {
            it.copy(
                isTailscaleOverlayOpen = true,
                isSettingsOpen = false,
                isCustomizeRowsOpen = false,
                isWifiOverlayOpen = false
            )
        }
        val tsStatus = embeddedTailscale.state.value.status
        if (tsStatus == EmbeddedTailscaleStatus.STOPPED || tsStatus == EmbeddedTailscaleStatus.ERROR) {
            embeddedTailscale.start()
        }
    }

    fun closeTailscaleOverlay() {
        _uiState.update { it.copy(isTailscaleOverlayOpen = false) }
    }

    fun openWifiOverlay() {
        cancelLivePreview()
        _uiState.update {
            it.copy(
                isWifiOverlayOpen = true,
                isSettingsOpen = false,
                isCustomizeRowsOpen = false,
                isTailscaleOverlayOpen = false
            )
        }
        refreshWifi()
    }

    fun closeWifiOverlay() {
        _uiState.update {
            it.copy(
                isWifiOverlayOpen = false,
                wifiState = it.wifiState.copy(statusMessage = null, errorMessage = null)
            )
        }
    }

    fun refreshWifi(probePortal: Boolean = true) {
        viewModelScope.launch {
            val prevStatus = _uiState.value.wifiState.status
            val fresh = wifiManager.refreshState(
                probePortal = probePortal,
                previousPortalDetected = prevStatus.captivePortalDetected,
                previousPortalUrl = prevStatus.captivePortalUrl
            )
            _uiState.update { state ->
                state.copy(
                    wifiState = fresh.copy(
                        statusMessage = state.wifiState.statusMessage,
                        errorMessage = state.wifiState.errorMessage
                    )
                )
            }
            refreshWebSettingsUrl()
        }
    }

    fun scanWifiNetworks() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(wifiState = it.wifiState.copy(isScanning = true, statusMessage = null, errorMessage = null))
            }
            val fresh = wifiManager.triggerScan()
            _uiState.update {
                it.copy(wifiState = fresh.copy(isScanning = false))
            }
        }
    }

    fun connectToWifi(ssid: String, security: WifiSecurityType, passphrase: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(wifiState = it.wifiState.copy(isConnecting = true, statusMessage = null, errorMessage = null))
            }
            val result = wifiManager.connectToNetwork(ssid, security, passphrase)
            result.onSuccess { msg ->
                _uiState.update {
                    it.copy(wifiState = it.wifiState.copy(isConnecting = false, statusMessage = msg, errorMessage = null))
                }
                delay(3_000L)
                val fresh = wifiManager.refreshState()
                _uiState.update { it.copy(wifiState = fresh.copy(statusMessage = null)) }
                refreshWebSettingsUrl()
                refreshCatalog(showLoading = false)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(wifiState = it.wifiState.copy(isConnecting = false, errorMessage = err.message ?: "Failed to connect"))
                }
            }
        }
    }

    fun forgetWifiNetwork(networkId: Int) {
        viewModelScope.launch {
            val result = wifiManager.forgetSavedNetwork(networkId)
            result.onSuccess { msg ->
                val fresh = wifiManager.refreshState()
                _uiState.update { it.copy(wifiState = fresh.copy(statusMessage = msg)) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(wifiState = it.wifiState.copy(errorMessage = err.message ?: "Failed to forget network"))
                }
            }
        }
    }

    fun openSystemWifiSettings() {
        if (!wifiManager.openSystemWifiSettings()) {
            showTemporaryBanner("Could not open system Wi-Fi settings.")
        }
    }

    fun connectEmbeddedTailscale() = embeddedTailscale.start()
    fun refreshTailscaleLoginQr() = embeddedTailscale.startInteractiveLogin()
    fun loginTailscaleWithAuthKey(key: String) = embeddedTailscale.loginWithAuthKey(key)
    fun disconnectEmbeddedTailscale() = embeddedTailscale.disconnect()
    fun logoutEmbeddedTailscale() = embeddedTailscale.logout()

    fun listResolvedXtreamAccounts(): List<ResolvedXtreamAccount> {
        val state = _uiState.value
        val stored = accountStore.syncPrimaryFromSettings(
            state.settings.serverUrl,
            state.settings.username,
            state.settings.password
        )
        return stored.map { acct ->
            state.resolvedAccountsById[acct.id]?.copy(account = acct)
                ?: ResolvedXtreamAccount(
                    account = acct,
                    baseUrl = if (isTailscaleAddress(acct.serverUrl)) "" else XtreamUrlBuilder.normalizeServerUrl(acct.serverUrl),
                    status = if (!acct.enabled) "Disabled" else "Idle"
                )
        }
    }

    fun saveXtreamAccount(
        id: String?,
        label: String,
        serverUrl: String,
        username: String,
        password: String,
        enabled: Boolean = true
    ) {
        viewModelScope.launch {
            upsertXtreamAccountInternal(id, label, serverUrl, username, password, enabled).fold(
                onSuccess = { acct -> showTemporaryBanner("Saved account: ${acct.displayLabel}") },
                onFailure = { err -> showTemporaryBanner("Account error: ${err.message}") }
            )
        }
    }

    fun toggleXtreamAccountEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch {
            setXtreamAccountEnabledInternal(id, enabled).fold(
                onSuccess = { acct ->
                    showTemporaryBanner("${acct.displayLabel}: ${if (enabled) "Enabled" else "Disabled"}")
                },
                onFailure = { err -> showTemporaryBanner("Account error: ${err.message}") }
            )
        }
    }

    fun deleteXtreamAccount(id: String) {
        viewModelScope.launch {
            val ok = deleteXtreamAccountInternal(id)
            showTemporaryBanner(if (ok) "Removed account" else "Account not found")
        }
    }

    private suspend fun upsertXtreamAccountInternal(
        id: String?,
        label: String,
        serverUrl: String,
        username: String,
        password: String,
        enabled: Boolean
    ): Result<XtreamAccount> {
        val res = accountStore.upsert(id, label, serverUrl, username, password, enabled)
        res.onSuccess { saved ->
            val all = accountStore.listAll()
            _uiState.update { it.copy(xtreamAccounts = all) }
            if (saved.isPrimary) {
                settingsRepository.updateCredentials(saved.serverUrl, saved.username, saved.password)
            }
            epgCoordinator.clearCache()
            refreshCatalog(showLoading = _uiState.value.liveChannels.isEmpty())
        }
        return res
    }

    private suspend fun setXtreamAccountEnabledInternal(id: String, enabled: Boolean): Result<XtreamAccount> {
        val res = accountStore.setEnabled(id, enabled)
        res.onSuccess {
            val all = accountStore.listAll()
            _uiState.update { it.copy(xtreamAccounts = all) }
            epgCoordinator.clearCache()
            refreshCatalog(showLoading = _uiState.value.liveChannels.isEmpty())
        }
        return res
    }

    private suspend fun deleteXtreamAccountInternal(id: String): Boolean {
        val prevPrimary = accountStore.listAll().firstOrNull { it.isPrimary }
        val deleted = accountStore.delete(id)
        if (!deleted) return false
        catalogCache.deleteForAccount(id)
        val remaining = accountStore.listAll()
        val nextPrimary = remaining.firstOrNull { it.isPrimary } ?: remaining.firstOrNull()
        _uiState.update { st ->
            st.copy(
                xtreamAccounts = remaining,
                resolvedAccountsById = st.resolvedAccountsById - id
            )
        }
        val deletedWasPrimary = prevPrimary?.id == id || id == XtreamAccountStore.PRIMARY_ACCOUNT_ID
        if (deletedWasPrimary) {
            if (nextPrimary != null) {
                settingsRepository.updateCredentials(nextPrimary.serverUrl, nextPrimary.username, nextPrimary.password)
            } else {
                settingsRepository.updateCredentials("", "", "")
            }
        }
        epgCoordinator.clearCache()
        refreshCatalog(showLoading = true)
        return true
    }

    private suspend fun restoreXtreamAccountsInternal(accounts: List<XtreamAccount>) {
        accountStore.replaceAll(accounts)
        val updated = accountStore.listAll()
        _uiState.update { it.copy(xtreamAccounts = updated) }
        updated.firstOrNull { it.isPrimary }?.let { p ->
            settingsRepository.updateCredentials(p.serverUrl, p.username, p.password)
        }
        epgCoordinator.clearCache()
        refreshCatalog(showLoading = false)
    }

    fun saveXtreamCredentials(serverUrl: String, username: String, password: String) {
        viewModelScope.launch {
            settingsRepository.updateCredentials(serverUrl, username, password)
        }
        closeSettings()
    }

    fun testXtreamConnection(serverUrl: String, username: String, password: String) {
        viewModelScope.launch {
            val effective = resolveEffectiveBaseUrl(serverUrl) ?: XtreamUrlBuilder.normalizeServerUrl(serverUrl)
            val result = api.authenticate(effective, username, password)
            _uiState.update { it.copy(connectionTestResult = result) }
        }
    }

    fun setStreamFormat(format: StreamFormat) {
        viewModelScope.launch { settingsRepository.updateStreamFormat(format) }
    }

    fun setCatchUpFormat(format: StreamFormat) {
        viewModelScope.launch { settingsRepository.updateCatchUpFormat(format) }
    }

    fun setTintColor(color: AppTintColor) {
        viewModelScope.launch { settingsRepository.updateTintColor(color) }
    }

    fun setSidebarName(name: String) {
        viewModelScope.launch { settingsRepository.updateSidebarName(name) }
    }

    fun setSidebarIcon(icon: com.xtreamtv.launcher.data.model.SidebarBrandIcon) {
        viewModelScope.launch { settingsRepository.updateSidebarIcon(icon) }
    }

    fun setPreviewDwellMs(ms: Long) {
        viewModelScope.launch { settingsRepository.updatePreviewDwellMs(ms) }
    }

    fun setMutePreview(muted: Boolean) {
        viewModelScope.launch { settingsRepository.updateMutePreview(muted) }
    }

    fun setBufferProfile(profile: BufferProfile) {
        viewModelScope.launch { settingsRepository.updateBufferProfile(profile) }
    }

    fun setAiCaptionModel(model: com.xtreamtv.launcher.data.model.AiCaptionModel) {
        viewModelScope.launch { settingsRepository.updateAiCaptionModel(model) }
    }

    fun setPreloadAiCaptionEngine(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.updatePreloadAiCaptionEngine(enabled) }
    }

    fun setCommercialDetectionEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateCommercialDetectionEnabled(enabled)
            if (!enabled) {
                _uiState.update { it.copy(inCommercialBreak = false) }
            }
            showTemporaryBanner(if (enabled) "Commercial detection enabled" else "Commercial detection disabled")
        }
    }

    fun setAutoSkipCommercials(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateAutoSkipCommercials(enabled)
            showTemporaryBanner(if (enabled) "Auto-skip commercials enabled" else "Auto-skip commercials disabled")
        }
    }

    fun setAutoMuteCommercials(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateAutoMuteCommercials(enabled)
            showTemporaryBanner(if (enabled) "Live auto-mute commercials enabled" else "Live auto-mute commercials disabled")
        }
    }

    fun reportCommercialStatus(inCommercial: Boolean, spanCount: Int) {
        val wasInCommercial = lastCommercialBreakState
        val nowMs = System.currentTimeMillis()
        if (!wasInCommercial && inCommercial) {
            commercialBreakEnteredAtMs = nowMs
            val st = _uiState.value
            val curId = (st.fullscreenPlayback as? FullscreenPlaybackTarget.Live)?.channel?.streamId.orEmpty()
            if (curId.isNotBlank() && curId == st.bounceChannelAId && st.bounceChannelBId.isNotBlank()) {
                if (st.bounceAutoFlipEnabled && (nowMs - lastBounceAutoFlipMs) >= 45_000L) {
                    lastBounceAutoFlipMs = nowMs
                    val targetB = st.liveChannels.firstOrNull { it.streamId == st.bounceChannelBId }
                    if (targetB != null) {
                        viewModelScope.launch {
                            playLiveChannel(targetB)
                            quickSwitchCoordinator.scheduleBounceReturnReminder(st.bounceChannelAName)
                            showTemporaryBanner("Ad break on ${st.bounceChannelAName} → Flipped to ${targetB.name}")
                        }
                    }
                } else {
                    showTemporaryBanner("Ad break on ${st.bounceChannelAName} — ⇄ Flip to ${st.bounceChannelBName} ready")
                }
            }
        } else if (wasInCommercial && !inCommercial && commercialBreakEnteredAtMs > 0L) {
            val dwellMs = nowMs - commercialBreakEnteredAtMs
            commercialBreakEnteredAtMs = 0L
            if (dwellMs >= 15_000L && watchAutomationStore.hasEnabledRules()) {
                val rules = watchAutomationStore.listAll().filter { it.enabled && it.triggerType == "commercial_end" }
                if (rules.isNotEmpty()) {
                    viewModelScope.launch {
                        rules.forEach { rule ->
                            executeWatchAutomationRule(rule, "Commercial break ended.")
                        }
                    }
                }
            }
        }
        lastCommercialBreakState = inCommercial
        _uiState.update { s ->
            if (s.inCommercialBreak == inCommercial && s.commercialSpanCount == spanCount) s
            else s.copy(inCommercialBreak = inCommercial, commercialSpanCount = spanCount)
        }
    }

    fun updateActivePlaybackPosition(positionMs: Long) {
        if (positionMs >= 0L) {
            activePlaybackPositionMs = positionMs
        }
    }

    fun updateActivePlaybackMeta(positionMs: Long, durationMs: Long, isPaused: Boolean) {
        if (positionMs >= 0L) activePlaybackPositionMs = positionMs
        if (durationMs >= 0L) activePlaybackDurationMs = durationMs
        activePlaybackPaused = isPaused
    }

    fun requestRelativeSeek(deltaMs: Long, label: String? = null): Boolean {
        val maxPos = if (activePlaybackDurationMs > 0L) activePlaybackDurationMs else Long.MAX_VALUE
        val targetPos = (activePlaybackPositionMs + deltaMs).coerceIn(0L, maxPos)
        val ok = requestSeekTo(targetPos, label)
        if (ok) activePlaybackPositionMs = targetPos
        return ok
    }

    fun updateActivePlaybackSeekable(seekable: Boolean) {
        activePlaybackSeekable = seekable
    }

    fun toggleBufferProfile() {
        val next = if (_uiState.value.settings.bufferProfile == BufferProfile.FAST_ZAP) {
            BufferProfile.TRAVEL_HIGH
        } else {
            BufferProfile.FAST_ZAP
        }
        setBufferProfile(next)
        showTemporaryBanner("Switched to ${next.label}")
    }

    fun setAutoStartTailscale(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.updateAutoStartTailscale(enabled) }
    }

    fun setBootToLastChannel(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.updateBootToLastChannel(enabled) }
    }

    fun addTravelWifiSsid(ssid: String) {
        val clean = ssid.trim()
        if (clean.isBlank()) return
        val next = (_uiState.value.settings.travelWifiPriority + clean).distinct()
        viewModelScope.launch { settingsRepository.updateTravelWifiPriority(next) }
    }

    fun removeTravelWifiSsid(ssid: String) {
        val next = _uiState.value.settings.travelWifiPriority.filterNot { it == ssid }
        viewModelScope.launch { settingsRepository.updateTravelWifiPriority(next) }
    }

    fun clearTravelWifiPriority() {
        viewModelScope.launch { settingsRepository.updateTravelWifiPriority(emptyList()) }
    }

    fun openCaptivePortal(url: String? = null) {
        cancelLivePreview()
        cancelPendingAutoTune()
        val target = url?.takeIf { it.isNotBlank() }
            ?: _uiState.value.wifiState.status.captivePortalUrl.ifBlank {
                "http://connectivitycheck.gstatic.com/generate_204"
            }
        _uiState.update {
            it.copy(
                captivePortalUrl = target,
                isWifiOverlayOpen = false,
                isSettingsOpen = false,
                isTailscaleOverlayOpen = false,
                isCustomizeRowsOpen = false
            )
        }
    }

    fun closeCaptivePortal() {
        _uiState.update { it.copy(captivePortalUrl = null) }
    }

    fun openCaptivePortalInBrowser(url: String) {
        if (!wifiManager.openUrlInBrowser(url)) {
            showTemporaryBanner("Could not open browser on this device.")
        }
    }

    fun tryTravelWifiFallback() {
        viewModelScope.launch {
            val res = wifiManager.tryConnectTravelPriority(_uiState.value.settings.travelWifiPriority)
            val fresh = wifiManager.refreshState()
            res.onSuccess { msg ->
                _uiState.update { it.copy(wifiState = fresh.copy(statusMessage = msg, errorMessage = null)) }
            }.onFailure { err ->
                _uiState.update { it.copy(wifiState = fresh.copy(errorMessage = err.message ?: "No travel Wi-Fi found")) }
            }
        }
    }

    fun runConnectionDiagnostics() {
        viewModelScope.launch {
            runConnectionDiagnosticsInternal()
        }
    }

    fun setDemoMode(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.updateDemoMode(enabled) }
    }

    fun moveRowUp(rowId: String) {
        val next = HomeRowManager.moveRow(_uiState.value.allRows, rowId, delta = -1)
        viewModelScope.launch { settingsRepository.updateRowOrder(next) }
    }

    fun moveRowDown(rowId: String) {
        val next = HomeRowManager.moveRow(_uiState.value.allRows, rowId, delta = +1)
        viewModelScope.launch { settingsRepository.updateRowOrder(next) }
    }

    fun toggleRowVisibility(rowId: String) {
        val hidden = rowId in _uiState.value.settings.hiddenRowIds
        viewModelScope.launch { settingsRepository.setRowHidden(rowId, hidden = !hidden) }
    }

    fun resetRowCustomization() {
        viewModelScope.launch { settingsRepository.resetRowCustomization() }
    }

    fun clearFavoriteChannels() {
        viewModelScope.launch { settingsRepository.clearFavoriteChannels() }
    }

    fun saveAssistantSettings(
        baseUrl: String,
        apiKey: String,
        chatModel: String,
        sttModel: String,
        ttsModel: String,
        ttsVoice: String
    ) {
        viewModelScope.launch {
            settingsRepository.updateAssistantSettings(
                baseUrl = baseUrl,
                apiKey = apiKey,
                chatModel = chatModel,
                sttModel = sttModel,
                ttsModel = ttsModel,
                ttsVoice = ttsVoice
            )
            showTemporaryBanner("Saved voice assistant settings.")
        }
    }

    fun fetchAssistantModels() {
        viewModelScope.launch { fetchAssistantModelsInternal() }
    }

    private suspend fun fetchAssistantModelsInternal(): Result<List<String>> {
        val s = _uiState.value.settings
        _uiState.update { it.copy(assistantState = it.assistantState.copy(isLoadingModels = true, errorMessage = null)) }
        val res = assistantClient.listModels(s.assistantBaseUrl, s.assistantApiKey)
        res.onSuccess { models ->
            _uiState.update {
                it.copy(
                    assistantState = it.assistantState.copy(
                        availableModels = models,
                        isLoadingModels = false,
                        errorMessage = null
                    )
                )
            }
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    assistantState = it.assistantState.copy(
                        isLoadingModels = false,
                        errorMessage = err.message ?: "Failed to fetch models"
                    )
                )
            }
        }
        return res
    }

    fun setAssistantCustomPrompt(prompt: String) {
        viewModelScope.launch {
            settingsRepository.updateAssistantCustomPrompt(prompt)
            showTemporaryBanner("Assistant instructions saved")
        }
    }

    fun setTrimAmazonAppsOnBoot(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateTrimAmazonAppsOnBoot(enabled)
            showTemporaryBanner(if (enabled) "Amazon boot trim enabled" else "Amazon boot trim disabled")
        }
    }

    fun trimAmazonAppsNow() {
        viewModelScope.launch {
            rootTools.trimAmazonAppsNow().fold(
                onSuccess = { msg -> showTemporaryBanner(msg) },
                onFailure = { err -> showTemporaryBanner("Trim failed: ${err.message}") }
            )
            refreshSystemHealthInternal()
        }
    }

    fun setAmazonBloatDisabled(disable: Boolean) {
        viewModelScope.launch {
            rootTools.setSafeAmazonBloatDisabled(disable).fold(
                onSuccess = { msg -> showTemporaryBanner(msg) },
                onFailure = { err -> showTemporaryBanner("Debloat failed: ${err.message}") }
            )
            refreshSystemHealthInternal()
        }
    }

    private suspend fun handleAmazonBloatAction(action: String): Result<String> {
        val result = when (action) {
            "trim_now" -> rootTools.trimAmazonAppsNow()
            "disable_bloat" -> rootTools.setSafeAmazonBloatDisabled(true)
            "enable_bloat" -> rootTools.setSafeAmazonBloatDisabled(false)
            else -> Result.failure(IllegalArgumentException("Unknown Amazon bloat action '$action'"))
        }
        refreshSystemHealthInternal()
        return result
    }

    private fun prepareForExternalLaunch() {
        cancelLivePreview()
        CaptionEnginePool.releaseAll()
        localTts.releaseRuntime()
        localLlm.releaseRuntime()
        LocalSttTranscriber.releaseWarm()
    }

    private suspend fun launchExternalAppForHarness(query: String): DeepLinkLaunchResult {
        prepareForExternalLaunch()
        if (_uiState.value.installedApps.isEmpty()) {
            val loaded = appsRepository.loadTvApps()
            _uiState.update { it.copy(installedApps = loaded) }
        }
        return deepLinkExecutor.launchApp(query, _uiState.value.installedApps).also { res ->
            if (res.ok) {
                sessionHistory.recordInteraction("APP_LAUNCH", query, res.packageName)
            }
        }
    }

    private suspend fun openDeepLinkForHarness(
        uri: String,
        packageName: String,
        action: String = android.content.Intent.ACTION_VIEW
    ): DeepLinkLaunchResult {
        prepareForExternalLaunch()
        if (_uiState.value.installedApps.isEmpty()) {
            val loaded = appsRepository.loadTvApps()
            _uiState.update { it.copy(installedApps = loaded) }
        }
        return deepLinkExecutor.openDeepLink(uri, packageName, action, _uiState.value.installedApps)
    }

    private suspend fun runShortcutForHarness(
        idOrName: String,
        params: Map<String, String>
    ): DeepLinkLaunchResult {
        val sc = shortcutStore.findMatching(idOrName)
            ?: return DeepLinkLaunchResult(ok = false, message = "No shortcut matched '$idOrName'")
        val rendered = BuiltInAppDirectory.renderUriTemplate(sc.uriTemplate, params).getOrElse { err ->
            return DeepLinkLaunchResult(ok = false, message = err.message ?: "Missing shortcut parameter")
        }
        return openDeepLinkForHarness(rendered, sc.packageName, sc.action)
    }

    fun setTailscaleRemoteAdb(enabled: Boolean) {
        viewModelScope.launch {
            setTailscaleRemoteAdbInternal(enabled).fold(
                onSuccess = { msg -> showTemporaryBanner(msg) },
                onFailure = { err -> showTemporaryBanner("Remote ADB: ${err.message}") }
            )
        }
    }

    private suspend fun setTailscaleRemoteAdbInternal(enabled: Boolean): Result<String> {
        settingsRepository.updateTailscaleRemoteAdb(enabled)
        return if (embeddedTailscale.state.value.isConnected) {
            embeddedTailscale.setRemoteAdbEnabled(enabled)
        } else {
            Result.success(if (enabled) "Remote ADB will enable when Tailscale connects" else "Remote ADB disabled")
        }
    }

    fun setTailscaleExitNode(nodeIdOrIp: String) {
        viewModelScope.launch {
            setTailscaleExitNodeInternal(nodeIdOrIp).fold(
                onSuccess = { msg -> showTemporaryBanner(msg) },
                onFailure = { err -> showTemporaryBanner("Exit node error: ${err.message}") }
            )
        }
    }

    private suspend fun setTailscaleExitNodeInternal(nodeIdOrIp: String): Result<String> {
        val clean = nodeIdOrIp.trim()
        val effective = if (clean.equals("off", ignoreCase = true) || clean.equals("none", ignoreCase = true)) "" else clean
        settingsRepository.updateTailscaleExitNode(effective)
        return if (embeddedTailscale.state.value.isConnected) {
            embeddedTailscale.setExitNode(effective)
        } else {
            Result.success(if (effective.isBlank()) "Exit node cleared" else "Exit node saved for next connect")
        }
    }

    fun scanTailscaleServices() {
        viewModelScope.launch {
            val found = embeddedTailscale.discoverServices()
            showTemporaryBanner(
                if (found.isEmpty()) "No Tailnet media/LLM services found"
                else "Discovered ${found.size} Tailnet service(s)"
            )
        }
    }

    fun refreshTaildropFiles() {
        viewModelScope.launch {
            val files = embeddedTailscale.refreshTaildropFiles()
            showTemporaryBanner(
                if (files.isEmpty()) "No waiting Taildrop files"
                else "${files.size} Taildrop file(s) waiting"
            )
        }
    }

    private suspend fun receiveTaildropInternal(
        name: String,
        autoApply: Boolean,
        installApk: Boolean
    ): Result<String> {
        val destDir = File(getApplication<Application>().filesDir, "taildrop")
        val file = embeddedTailscale.receiveTaildropFile(name, destDir).getOrElse {
            return Result.failure(it)
        }
        val lower = file.name.lowercase()
        if (lower == "soul.md") {
            val md = runCatching { file.readText() }.getOrElse { return Result.failure(it) }
            val saved = soulStore.saveRaw(md).getOrElse { return Result.failure(it) }
            _uiState.update { recomputeSportsHudState(it) }
            return Result.success("Imported SOUL.md (${saved.favoriteTeams.size} favorite teams, ${saved.favoriteLeagues.size} leagues)")
        }
        if (lower.endsWith(".gguf")) {
            return localLlm.installLocalGgufFile(file)
        }
        if (autoApply && lower.endsWith(".json")) {
            val text = runCatching { file.readText() }.getOrElse { return Result.failure(it) }
            val jsonParser = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
            val rootObj = runCatching { jsonParser.parseToJsonElement(text) as? kotlinx.serialization.json.JsonObject }.getOrNull()
                ?: return Result.failure(IllegalArgumentException("Dropped JSON is not a valid settings object"))
            val settingsObj = (rootObj["settings"] as? kotlinx.serialization.json.JsonObject) ?: rootObj
            val patch = runCatching { com.xtreamtv.launcher.data.settings.SettingsSchema.parsePatch(settingsObj) }
                .getOrElse { return Result.failure(it) }
            settingsRepository.applyPatch(patch)
            return Result.success("Received ${file.name} and applied settings backup")
        }
        if (installApk && lower.endsWith(".apk")) {
            if (rootTools.checkRootAvailable()) {
                val safePath = com.xtreamtv.launcher.data.network.WifiNetworkParser.shellQuote(file.absolutePath)
                val res = rootTools.runSu("pm install -r $safePath", timeoutSec = 60L)
                return if (res != null && res.exitCode == 0) {
                    Result.success("Installed ${file.name} via root")
                } else {
                    Result.failure(IllegalStateException(res?.output?.ifBlank { "APK install failed" } ?: "Root unavailable"))
                }
            }
            return otaUpdateManager.launchSystemApkInstaller(file)
        }
        return Result.success("Saved ${file.name} (${file.length()} bytes)")
    }

    private suspend fun controlTailscaleTvPeer(
        peerQuery: String,
        action: String,
        arg: String
    ): Result<String> {
        val peers = embeddedTailscale.state.value.tvPeers
        val q = peerQuery.trim().lowercase()
        val peer = peers.firstOrNull { it.hostName.equals(q, ignoreCase = true) }
            ?: peers.firstOrNull { it.dnsName.equals(q, ignoreCase = true) }
            ?: peers.firstOrNull { it.ip == peerQuery.trim() }
            ?: peers.firstOrNull { it.hostName.lowercase().contains(q) }
            ?: return Result.failure(IllegalArgumentException("No Tailscale TV peer matched '$peerQuery'"))
        val (path, body) = when (action.trim().lowercase()) {
            "pause", "play_pause" -> "/api/remote" to """{"action":"play_pause"}"""
            "stop" -> "/api/remote" to """{"action":"stop"}"""
            "sleep" -> "/api/root/cec" to """{"action":"sleep"}"""
            "wake" -> "/api/root/cec" to """{"action":"wake"}"""
            "tune_channel" -> {
                val safeId = arg.trim().replace("\"", "")
                "/api/channels/tune" to """{"streamId":"$safeId","action":"live"}"""
            }
            "ask" -> {
                val safeText = arg.trim().replace("\\", "\\\\").replace("\"", "\\\"")
                "/api/assistant/ask" to """{"text":"$safeText","speakOnTv":true}"""
            }
            else -> return Result.failure(IllegalArgumentException("Unsupported peer action '$action'"))
        }
        return embeddedTailscale.sendPeerHttpPost(peer, path, body).map {
            "Sent '$action' to ${peer.hostName}"
        }
    }

    private fun handlePlaybackControlForHarness(action: String, steps: Int): Result<String> {
        val clean = action.trim().lowercase()
        if (clean == "skip_commercial") {
            handleRemoteCommand(RemoteCommand(RemoteAction.SKIP_COMMERCIAL))
            return Result.success("Skipping commercial")
        }
        if (clean == "go_live") {
            val state = _uiState.value
            val liveCh = (state.fullscreenPlayback as? FullscreenPlaybackTarget.Live)?.channel
                ?: (state.fullscreenPlayback as? FullscreenPlaybackTarget.CatchUp)?.channel
            return if (liveCh != null) {
                viewModelScope.launch { playLiveChannel(liveCh) }
                Result.success("Jumping live on ${liveCh.name}")
            } else {
                Result.failure(IllegalStateException("No active live or catch-up channel to return to live."))
            }
        }
        val mapped = when (clean) {
            "play_pause", "pause", "play" -> RemoteAction.PLAY_PAUSE
            "rewind", "back" -> RemoteAction.REWIND
            "fast_forward", "forward", "ff" -> RemoteAction.FAST_FORWARD
            "stop" -> RemoteAction.STOP
            "mute" -> RemoteAction.VOLUME_MUTE
            "volume_up" -> RemoteAction.VOLUME_UP
            "volume_down" -> RemoteAction.VOLUME_DOWN
            "channel_up" -> RemoteAction.CHANNEL_UP
            "channel_down" -> RemoteAction.CHANNEL_DOWN
            else -> return Result.failure(IllegalArgumentException("Unsupported playback action '$action'"))
        }
        val repeats = if (mapped in setOf(RemoteAction.VOLUME_UP, RemoteAction.VOLUME_DOWN, RemoteAction.REWIND, RemoteAction.FAST_FORWARD, RemoteAction.CHANNEL_UP, RemoteAction.CHANNEL_DOWN)) {
            steps.coerceIn(1, 5)
        } else 1
        repeat(repeats) { handleRemoteCommand(RemoteCommand(mapped)) }
        return Result.success("Sent ${mapped.apiName}" + if (repeats > 1) " (×$repeats)" else "")
    }

    private fun handleRestartShowForHarness(channelQuery: String): Result<String> {
        val state = _uiState.value
        val ch = if (channelQuery.isNotBlank()) {
            val q = channelQuery.trim().lowercase()
            state.liveChannels.firstOrNull { it.number.equals(q, ignoreCase = true) }
                ?: state.liveChannels.firstOrNull { it.name.equals(q, ignoreCase = true) }
                ?: state.liveChannels.firstOrNull { it.name.lowercase().contains(q) }
        } else {
            (state.fullscreenPlayback as? FullscreenPlaybackTarget.Live)?.channel
                ?: (state.focusedTarget as? FocusedTarget.Channel)?.channel
        } ?: return Result.failure(IllegalArgumentException("No matching live channel to restart"))
        restartCurrentProgram(ch)
        return Result.success("Restarting ${ch.currentProgram?.title ?: ch.name}")
    }

    private suspend fun handleSleepTimer(action: String, minutes: Int?, whenShowEnds: Boolean): Result<String> {
        val now = System.currentTimeMillis()
        when (action.trim().lowercase()) {
            "status" -> {
                val end = sleepTimerEndsAtMs
                return if (end == null || end <= now) {
                    Result.success("No sleep timer is active.")
                } else {
                    val minsLeft = ((end - now) + 59_999L) / 60_000L
                    Result.success("Sleep timer active: $minsLeft min left ($sleepTimerLabel).")
                }
            }
            "cancel" -> {
                sleepTimerJob?.cancel()
                sleepTimerJob = null
                sleepTimerEndsAtMs = null
                sleepTimerLabel = ""
                showTemporaryBanner("Sleep timer cancelled")
                return Result.success("Sleep timer cancelled.")
            }
            "set" -> {
                val delayMs: Long
                val label: String
                if (whenShowEnds) {
                    val liveCh = (_uiState.value.fullscreenPlayback as? FullscreenPlaybackTarget.Live)?.channel
                        ?: return Result.failure(IllegalStateException("Start a live channel first to sleep when the show ends."))
                    val hydrated = hydrateChannelEpg(liveCh, forceRefresh = liveCh.currentProgram == null)
                    val prog = hydrated.currentProgram
                        ?: return Result.failure(IllegalStateException("No current EPG end time found for ${liveCh.name}."))
                    delayMs = (prog.endTimeMs - now).coerceAtLeast(60_000L)
                    label = "when '${prog.title}' ends"
                } else {
                    val mins = (minutes ?: 30).coerceIn(1, 480)
                    delayMs = mins * 60_000L
                    label = "${mins}m timer"
                }
                sleepTimerJob?.cancel()
                val endsAt = now + delayMs
                sleepTimerEndsAtMs = endsAt
                sleepTimerLabel = label
                val minsLeft = ((delayMs + 59_999L) / 60_000L)
                sleepTimerJob = viewModelScope.launch {
                    delay(delayMs)
                    sleepTimerEndsAtMs = null
                    sleepTimerLabel = ""
                    closeFullscreenPlayer()
                    rootTools.hdmiCecPower("sleep")
                }
                showTemporaryBanner("Sleep timer set: $minsLeft min ($label)")
                return Result.success("Sleep timer set for $minsLeft min ($label).")
            }
            else -> return Result.failure(IllegalArgumentException("Invalid sleep timer action '$action'"))
        }
    }

    private fun tunePreviousLiveChannel(): Result<String> {
        val prevId = previousLiveChannelId
        if (prevId.isBlank()) {
            return Result.failure(IllegalStateException("No previous channel recorded yet."))
        }
        val ch = _uiState.value.liveChannels.firstOrNull { it.streamId == prevId }
            ?: return Result.failure(IllegalStateException("Previous channel is no longer in the lineup."))
        viewModelScope.launch {
            closeTransientOverlays()
            playLiveChannel(ch)
        }
        return Result.success("Switched back to ${ch.name}")
    }

    private fun toggleFavoriteForHarness(channelQuery: String): Result<String> {
        val state = _uiState.value
        val ch = if (channelQuery.isNotBlank()) {
            val q = channelQuery.trim().lowercase()
            state.liveChannels.firstOrNull { it.number.equals(q, ignoreCase = true) }
                ?: state.liveChannels.firstOrNull { it.name.equals(q, ignoreCase = true) }
                ?: state.liveChannels.firstOrNull { it.name.lowercase().contains(q) }
        } else {
            (state.fullscreenPlayback as? FullscreenPlaybackTarget.Live)?.channel
                ?: (state.focusedTarget as? FocusedTarget.Channel)?.channel
        } ?: return Result.failure(IllegalArgumentException("No matching channel to favorite"))
        val willBeFav = ch.streamId !in state.settings.favoriteChannelIds
        toggleFavoriteChannel(ch.streamId)
        return Result.success(if (willBeFav) "Added ${ch.name} to favorites" else "Removed ${ch.name} from favorites")
    }

    private fun playVodForHarness(kind: String, idOrQuery: String, resumeLatest: Boolean): Result<String> {
        val state = _uiState.value
        if (resumeLatest) {
            val latest = state.continueWatching.firstOrNull()
                ?: return Result.failure(IllegalStateException("Continue Watching is empty."))
            viewModelScope.launch {
                closeTransientOverlays()
                resumeHistoryItem(latest)
            }
            return Result.success("Resuming ${latest.title}")
        }
        val q = idOrQuery.trim().lowercase()
        if (q.isBlank()) {
            return Result.failure(IllegalArgumentException("Provide a movie/series title or set resume_latest=true"))
        }
        if (kind == "continue" || kind == "auto") {
            state.continueWatching.firstOrNull { it.key.equals(q, true) || it.title.lowercase().contains(q) }?.let { item ->
                viewModelScope.launch {
                    closeTransientOverlays()
                    resumeHistoryItem(item)
                }
                return Result.success("Resuming ${item.title}")
            }
        }
        if (kind == "movie" || kind == "auto") {
            state.vodMovies.firstOrNull { it.streamId == idOrQuery.trim() || it.name.equals(q, true) || it.name.lowercase().contains(q) }?.let { movie ->
                viewModelScope.launch {
                    closeTransientOverlays()
                    playMovie(movie)
                }
                return Result.success("Playing movie ${movie.name}")
            }
        }
        if (kind == "series" || kind == "auto") {
            state.vodSeries.firstOrNull { it.seriesId == idOrQuery.trim() || it.name.equals(q, true) || it.name.lowercase().contains(q) }?.let { series ->
                viewModelScope.launch {
                    closeTransientOverlays()
                    openSeriesDetails(series)
                }
                return Result.success("Opening series ${series.name}")
            }
        }
        return Result.failure(IllegalArgumentException("No movie or series matched '$idOrQuery'"))
    }

    private suspend fun findLiveSportsForHarness(
        league: String,
        team: String,
        liveOnly: Boolean
    ): List<SportsMatchSuggestion> {
        val games = sportsRepository.getGamesFast(league = league, teamQuery = team, liveOnly = liveOnly)
        val channels = _uiState.value.liveChannels
        return games.map { LiveSportsClient.matchGameToChannelsAndApps(it, channels) }
    }

    fun loadGameStats(game: LiveSportsGame, force: Boolean = false) {
        if (!force) {
            val cached = sportsRepository.getCachedGameStats(game.id)
            if (cached != null) {
                _uiState.update { it.copy(activeGameStats = cached, isLoadingGameStats = false) }
                return
            }
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingGameStats = true) }
            val summary = runCatching { sportsRepository.getGameStatsSummary(game, force = force) }.getOrNull()
            _uiState.update { state ->
                state.copy(
                    activeGameStats = summary ?: state.activeGameStats,
                    isLoadingGameStats = false
                )
            }
        }
    }

    suspend fun getGameStatsForHarness(
        query: String,
        league: String,
        eventId: String
    ): Pair<MatchedPlayingGame?, GameStatsSummary?> {
        val cleanEventId = eventId.trim()
        val cleanLeague = league.trim().lowercase()
        val cleanQuery = query.trim()

        if (cleanEventId.isNotBlank()) {
            val pool = sportsRepository.getGamesFast(league = cleanLeague.ifBlank { "all" })
            val matched = pool.firstOrNull { it.id == cleanEventId }
            val game = matched ?: if (cleanLeague.isNotBlank()) {
                LiveSportsGame(
                    league = cleanLeague.uppercase(),
                    id = cleanEventId,
                    shortName = "",
                    name = "",
                    state = "",
                    statusDetail = "",
                    homeTeam = "",
                    homeScore = "",
                    awayTeam = "",
                    awayScore = "",
                    broadcasts = emptyList()
                )
            } else null
            if (game != null) {
                val summary = sportsRepository.getGameStatsSummary(game, force = false)
                return MatchedPlayingGame(game, "Event ID") to summary
            }
            return null to null
        }

        if (cleanQuery.isNotBlank()) {
            val pool = sportsRepository.getGamesFast(league = cleanLeague.ifBlank { "all" }, teamQuery = cleanQuery)
            val best = pool.minByOrNull {
                when (it.state) {
                    "in" -> 0
                    "post" -> 1
                    else -> 2
                }
            } ?: return null to null
            val summary = sportsRepository.getGameStatsSummary(best, force = false)
            return MatchedPlayingGame(best, "Query") to summary
        }

        val state = _uiState.value
        val target = state.fullscreenPlayback ?: return null to null
        val games = if (state.sportsGames.isEmpty()) {
            sportsRepository.refreshDefaultLeagues(force = false).games
        } else {
            state.sportsGames
        }
        val captions = if (isAiCcListening(state)) CaptionTranscriptBuffer.recentText(90) else ""
        val resolved = SportsEpgEnricher.resolvePlayingGame(target, games, state.sportsByChannelId, captions, state.epgByStreamId)
            ?: return null to null
        val summary = sportsRepository.getGameStatsSummary(resolved.game, force = false)
        return resolved to summary
    }

    fun openSportsGame(game: LiveSportsGame) {
        viewModelScope.launch {
            val match = LiveSportsClient.matchGameToChannelsAndApps(game, _uiState.value.liveChannels)
            val firstChannelId = match.matchedChannels.firstOrNull()?.first
            if (firstChannelId != null) {
                val ch = _uiState.value.liveChannels.firstOrNull { it.streamId == firstChannelId }
                if (ch != null) {
                    closeTransientOverlays()
                    playLiveChannel(ch)
                    return@launch
                }
            }
            val firstApp = match.suggestedApps.firstOrNull()
            if (firstApp != null) {
                val launchRes = launchExternalAppForHarness(firstApp)
                if (launchRes.ok) {
                    showTemporaryBanner(launchRes.message)
                    return@launch
                }
            }
            val bc = game.broadcasts.joinToString(", ").ifBlank { "no broadcast listed" }
            showTemporaryBanner("${SportsEpgEnricher.formatTickerPill(game)} · $bc")
        }
    }

    private fun observeSportsBoard() {
        viewModelScope.launch {
            sportsRepository.snapshot
                .distinctUntilChangedBy { it.games }
                .collectLatest { snap ->
                    val currentState = _uiState.value
                    val (enriched, hudPatch) = withContext(Dispatchers.Default) {
                        val map = SportsEpgEnricher.buildChannelSportsMap(
                            snap.games,
                            currentState.liveChannels,
                            currentState.epgByStreamId
                        )
                        val staged = currentState.copy(
                            sportsGames = snap.games,
                            sportsByChannelId = map,
                            sportsUpdatedAtMs = snap.updatedAtMs
                        )
                        map to computeSportsHudValues(staged)
                    }
                    _uiState.update { state ->
                        state.copy(
                            sportsGames = snap.games,
                            sportsByChannelId = enriched,
                            sportsUpdatedAtMs = snap.updatedAtMs,
                            liveSportsSwitcherEntries = hudPatch.switcher,
                            activeCrunchTimeAlert = hudPatch.alert,
                            hasPreviousChannel = hudPatch.hasPrevious,
                            pinnedScoreGames = hudPatch.pinnedGames
                        )
                    }
                }
        }
        viewModelScope.launch {
            _uiState
                .map { it.liveChannels.size to it.sportsGames.size }
                .distinctUntilChanged()
                .collectLatest { (chCount, gameCount) ->
                    val state = _uiState.value
                    if (chCount > 0 && gameCount > 0 && state.sportsByChannelId.isEmpty()) {
                        val (enriched, hudPatch) = withContext(Dispatchers.Default) {
                            val map = SportsEpgEnricher.buildChannelSportsMap(
                                state.sportsGames,
                                state.liveChannels,
                                state.epgByStreamId
                            )
                            map to computeSportsHudValues(state.copy(sportsByChannelId = map))
                        }
                        if (enriched.isNotEmpty()) {
                            _uiState.update {
                                it.copy(
                                    sportsByChannelId = enriched,
                                    liveSportsSwitcherEntries = hudPatch.switcher,
                                    activeCrunchTimeAlert = hudPatch.alert,
                                    hasPreviousChannel = hudPatch.hasPrevious,
                                    pinnedScoreGames = hudPatch.pinnedGames
                                )
                            }
                        }
                    }
                }
        }
    }

    private data class SportsHudValues(
        val switcher: List<LiveSportsChannelEntry>,
        val alert: CrunchTimeAlert?,
        val hasPrevious: Boolean,
        val pinnedGames: List<LiveSportsGame>
    )

    private fun computeSportsHudValues(state: LauncherUiState): SportsHudValues {
        val soul = soulStore.current()
        val switcher = SportsEpgEnricher.buildLiveSportsSwitcherEntries(
            games = state.sportsGames,
            channels = state.liveChannels,
            sportsByChannelId = state.sportsByChannelId
        ).sortedWith(
            compareByDescending<LiveSportsChannelEntry> { soul.matchesTeam(it.game) }
                .thenByDescending { soul.matchesLeague(it.game.league) }
        )
        val playingGameId = state.fullscreenPlayback?.let {
            SportsEpgEnricher.resolvePlayingGame(it, state.sportsGames, state.sportsByChannelId, "", state.epgByStreamId)?.game?.id
        }
        val alert = if (state.settings.crunchTimeAlertsEnabled) {
            val alerts = SportsEpgEnricher.findCrunchTimeAlerts(
                games = state.sportsGames,
                channels = state.liveChannels,
                sportsByChannelId = state.sportsByChannelId,
                excludeGameId = playingGameId,
                dismissedEventIds = dismissedCrunchTimeIds
            )
            alerts.firstOrNull { soul.matchesTeam(it.game) } ?: alerts.firstOrNull()
        } else null
        val pinnedGames = state.pinnedScoreGameIds.mapNotNull { id ->
            state.sportsGames.firstOrNull { it.id == id }
        }
        return SportsHudValues(
            switcher = switcher,
            alert = alert,
            hasPrevious = previousLiveChannelId.isNotBlank(),
            pinnedGames = pinnedGames
        )
    }

    private fun recomputeSportsHudState(state: LauncherUiState): LauncherUiState {
        val hud = computeSportsHudValues(state)
        return state.copy(
            liveSportsSwitcherEntries = hud.switcher,
            activeCrunchTimeAlert = hud.alert,
            hasPreviousChannel = hud.hasPrevious,
            pinnedScoreGames = hud.pinnedGames
        )
    }

    fun togglePinScoreGame(gameId: String) {
        val cleanId = gameId.trim()
        if (cleanId.isBlank()) return
        _uiState.update { state ->
            val nextIds = if (cleanId in state.pinnedScoreGameIds) {
                state.pinnedScoreGameIds.filterNot { it == cleanId }
            } else {
                (state.pinnedScoreGameIds + cleanId).takeLast(2)
            }
            recomputeSportsHudState(state.copy(pinnedScoreGameIds = nextIds))
        }
    }

    fun clearPinnedScoreGames() {
        _uiState.update { state ->
            recomputeSportsHudState(state.copy(pinnedScoreGameIds = emptyList(), pinnedScoreGames = emptyList()))
        }
    }

    suspend fun pinGameScoreForHarness(query: String, action: String): Result<String> {
        val act = action.trim().lowercase().ifBlank { "toggle" }
        if (act == "clear") {
            clearPinnedScoreGames()
            return Result.success("Cleared pinned scores")
        }
        val state = _uiState.value
        val cleanQuery = query.trim()
        val game = if (cleanQuery.isBlank()) {
            val target = state.fullscreenPlayback
            val captions = if (isAiCcListening(state)) CaptionTranscriptBuffer.recentText(90) else ""
            target?.let {
                SportsEpgEnricher.resolvePlayingGame(it, state.sportsGames, state.sportsByChannelId, captions, state.epgByStreamId)?.game
            } ?: state.liveSportsSwitcherEntries.firstOrNull()?.game
        } else {
            val allGames = sportsRepository.getGamesFast(teamQuery = "")
            val byId = allGames.firstOrNull { it.id == cleanQuery }
            if (byId != null) {
                byId
            } else {
                val pool = sportsRepository.getGamesFast(teamQuery = cleanQuery)
                pool.minByOrNull {
                    when (it.state) {
                        "in" -> 0
                        "post" -> 1
                        else -> 2
                    }
                }
            }
        } ?: return Result.failure(IllegalArgumentException("No matching game found to pin"))

        val scoreText = SportsEpgEnricher.formatScoreText(game)
        val currentlyPinned = game.id in _uiState.value.pinnedScoreGameIds
        return when (act) {
            "unpin" -> {
                _uiState.update { s ->
                    recomputeSportsHudState(s.copy(pinnedScoreGameIds = s.pinnedScoreGameIds.filterNot { it == game.id }))
                }
                Result.success("Unpinned $scoreText")
            }
            "pin" -> {
                _uiState.update { s ->
                    val nextIds = (s.pinnedScoreGameIds.filterNot { it == game.id } + game.id).takeLast(2)
                    recomputeSportsHudState(s.copy(pinnedScoreGameIds = nextIds))
                }
                Result.success("Pinned $scoreText to corner")
            }
            else -> {
                togglePinScoreGame(game.id)
                if (currentlyPinned) Result.success("Unpinned $scoreText")
                else Result.success("Pinned $scoreText to corner")
            }
        }
    }

    suspend fun runRoutineForHarness(query: String): RoutineRunResult {
        val routine = routineStore.findMatching(query)
            ?: return RoutineRunResult(
                ok = false,
                routineId = "",
                routineName = query,
                stepSummaries = emptyList(),
                message = "No routine found matching '$query'"
            )
        val summaries = mutableListOf<String>()
        for (step in routine.steps) {
            when (step.action) {
                "wake_tv" -> {
                    val res = rootTools.hdmiCecPower("wake")
                    summaries.add(if (res.isSuccess) "woke TV" else "wake TV failed")
                }
                "sleep_tv" -> {
                    val res = rootTools.hdmiCecPower("sleep")
                    summaries.add(if (res.isSuccess) "TV standby" else "sleep TV failed")
                }
                "tune_channel" -> {
                    val state = _uiState.value
                    val q = step.arg.trim().lowercase()
                    val ch = if (q.isBlank()) {
                        state.liveChannels.firstOrNull { it.streamId in state.settings.favoriteChannelIds }
                            ?: state.liveChannels.firstOrNull { it.streamId == state.lastWatchedChannelId }
                            ?: state.liveChannels.firstOrNull()
                    } else {
                        state.liveChannels.firstOrNull { it.number.equals(q, true) || it.name.equals(q, true) }
                            ?: state.liveChannels.firstOrNull { it.name.lowercase().contains(q) }
                            ?: state.liveChannels.firstOrNull { it.currentProgram?.title?.lowercase()?.contains(q) == true }
                            ?: state.liveChannels.firstOrNull { it.streamId in state.settings.favoriteChannelIds }
                            ?: state.liveChannels.firstOrNull()
                    }
                    if (ch != null) {
                        closeTransientOverlays()
                        playLiveChannel(ch)
                        summaries.add("tuned ${ch.name}")
                    } else {
                        summaries.add("no channel")
                    }
                }
                "tune_best_sports" -> {
                    val best = _uiState.value.liveSportsSwitcherEntries.firstOrNull()
                    if (best != null) {
                        switchToSportsEntry(best)
                        summaries.add("tuned ${best.scoreText}")
                    } else {
                        val games = sportsRepository.getGamesFast(liveOnly = true)
                        val firstLive = games.firstOrNull()
                        if (firstLive != null) {
                            openSportsGame(firstLive)
                            summaries.add("opened ${SportsEpgEnricher.formatScoreText(firstLive)}")
                        } else {
                            summaries.add("no live games")
                        }
                    }
                }
                "ai_cc" -> {
                    setAiCcEnabled(step.boolArg)
                    summaries.add(if (step.boolArg) "AI CC on" else "AI CC off")
                }
                "smart_audio" -> {
                    val profile = runCatching { SmartAudioProfile.valueOf(step.arg.uppercase()) }
                        .getOrDefault(SmartAudioProfile.NIGHT_MODE)
                    setSmartAudioProfile(profile)
                    summaries.add("audio ${profile.name.lowercase()}")
                }
                "sleep_timer" -> {
                    val mins = step.intArg.takeIf { it > 0 } ?: 45
                    val res = handleSleepTimer("set", mins, step.boolArg)
                    summaries.add(res.getOrElse { "sleep timer failed" })
                }
                "volume_up", "volume_down", "mute" -> {
                    val res = handlePlaybackControlForHarness(step.action, step.intArg.coerceIn(1, 5))
                    summaries.add(res.getOrElse { step.action })
                }
                "launch_app" -> {
                    val res = launchExternalAppForHarness(step.arg)
                    summaries.add(res.message)
                }
                "run_shortcut" -> {
                    val res = runShortcutForHarness(step.arg, emptyMap())
                    summaries.add(res.message)
                }
                "call_webhook" -> {
                    val res = callWebhookForHarness(step.arg, "")
                    summaries.add(res.message)
                }
            }
        }
        val msg = "Ran ${routine.name}: ${summaries.joinToString(", ")}"
        return RoutineRunResult(
            ok = true,
            routineId = routine.id,
            routineName = routine.name,
            stepSummaries = summaries,
            message = msg
        )
    }

    private fun startSportsRefresher() {
        sportsRefreshJob?.cancel()
        sportsRefreshJob = viewModelScope.launch {
            delay(3_000L)
            while (true) {
                val state = _uiState.value
                val inFullscreen = state.fullscreenPlayback != null
                val hasPinned = state.pinnedScoreGameIds.isNotEmpty()
                val shouldRefresh = isForeground && (
                    !inFullscreen ||
                        hasPinned ||
                        (state.settings.crunchTimeAlertsEnabled && sportsRepository.hasLiveGames())
                    )
                if (shouldRefresh) {
                    runCatching { sportsRepository.refreshDefaultLeagues(force = false) }
                }
                val intervalMs = when {
                    hasPinned -> 60_000L
                    !sportsRepository.hasLiveGames() -> 600_000L
                    inFullscreen -> 90_000L
                    else -> 60_000L
                }
                delay(intervalMs)
            }
        }
    }

    fun setCrunchTimeAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateCrunchTimeAlertsEnabled(enabled)
            _uiState.update { recomputeSportsHudState(it) }
            showTemporaryBanner(if (enabled) "Crunch-time alerts enabled" else "Crunch-time alerts disabled")
        }
    }

    fun dismissCrunchTimeAlert(eventId: String) {
        dismissedCrunchTimeIds.add(eventId)
        _uiState.update { recomputeSportsHudState(it) }
    }

    fun jumpToCrunchTimeAlert(alert: CrunchTimeAlert) {
        dismissedCrunchTimeIds.add(alert.game.id)
        val chId = alert.channelId
        val ch = if (chId != null) _uiState.value.liveChannels.firstOrNull { it.streamId == chId } else null
        if (ch != null) {
            playLiveChannel(ch)
        } else {
            openSportsGame(alert.game)
        }
    }

    fun switchToSportsEntry(entry: LiveSportsChannelEntry) {
        val ch = _uiState.value.liveChannels.firstOrNull { it.streamId == entry.channelId }
        if (ch != null) {
            playLiveChannel(ch)
        } else {
            openSportsGame(entry.game)
        }
    }

    fun tunePreviousChannelFromHud() {
        tunePreviousLiveChannel()
    }

    private fun formatAgeSuffix(generatedAtMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val ageMin = ((nowMs - generatedAtMs).coerceAtLeast(0L) / 60_000L).toInt()
        return if (ageMin <= 0) " (just now)" else " (${ageMin}m ago)"
    }

    private fun startBackgroundSmartRecapLoop() {
        backgroundAiPreGenJob?.cancel()
        backgroundAiPreGenJob = viewModelScope.launch {
            _uiState
                .map { it.fullscreenPlayback?.let { target -> CaptionTimelineCache.mediaKeyFor(target) }.orEmpty() }
                .distinctUntilChanged()
                .collectLatest { currentKey ->
                    playbackGeneration.incrementAndGet()
                    cachedSmartRecap = null
                    val curState = _uiState.value
                    if (curState.activeSmartRecap != null) {
                        _uiState.update { it.copy(activeSmartRecap = null) }
                    }
                    if (currentKey.isBlank()) return@collectLatest
                    delay(BACKGROUND_AI_INITIAL_DELAY_MS)
                    while (isActive) {
                        val state = _uiState.value
                        val liveKey = state.fullscreenPlayback?.let { CaptionTimelineCache.mediaKeyFor(it) }.orEmpty()
                        if (liveKey != currentKey) return@collectLatest
                        val now = System.currentTimeMillis()
                        if (isForeground && localLlm.isModelReady() && !localLlm.isInferenceInFlight() && state.assistantState.phase == AssistantPhase.IDLE) {
                            val entry = cachedSmartRecap
                            val refreshMs = if (entry?.isAiResult == false) BACKGROUND_AI_FALLBACK_TTL_MS else BACKGROUND_AI_REFRESH_INTERVAL_MS
                            if (entry == null || entry.mediaKey != currentKey || now - entry.generatedAtMs >= refreshMs) {
                                try {
                                    buildSmartRecapForHarness(
                                        query = "",
                                        minutes = 5,
                                        positionMs = activePlaybackPositionMs,
                                        forceCloud = false,
                                        preferLocalOnly = true
                                    )
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (_: Throwable) {
                                }
                            }
                        }
                        delay(BACKGROUND_AI_POLL_INTERVAL_MS)
                    }
                }
        }
    }

    fun loadSmartRecap(positionMs: Long = -1L, minutes: Int = 5, forceCloud: Boolean = false) {
        val reqGen = playbackGeneration.get()
        val reqId = smartRecapRequestSeq.incrementAndGet()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSmartRecap = true) }
            val result = try {
                buildSmartRecapForHarness(query = "", minutes = minutes, positionMs = positionMs, forceCloud = forceCloud)
            } catch (ce: CancellationException) {
                if (smartRecapRequestSeq.get() == reqId) {
                    _uiState.update { it.copy(isLoadingSmartRecap = false) }
                }
                throw ce
            } catch (err: Throwable) {
                CatchMeUpResult(
                    headline = "Smart Recap",
                    summary = "Could not build Smart Recap right now: ${err.message}",
                    source = "Error"
                )
            }
            _uiState.update { state ->
                val sameSession = playbackGeneration.get() == reqGen && smartRecapRequestSeq.get() == reqId
                val isLatest = smartRecapRequestSeq.get() == reqId
                state.copy(
                    activeSmartRecap = if (sameSession) result else state.activeSmartRecap,
                    isLoadingSmartRecap = if (isLatest) false else state.isLoadingSmartRecap
                )
            }
        }
    }

    fun loadCatchMeUp(positionMs: Long = -1L, minutes: Int = 5, forceCloud: Boolean = false) {
        loadSmartRecap(positionMs = positionMs, minutes = minutes, forceCloud = forceCloud)
    }

    suspend fun catchMeUpForHarness(
        query: String = "",
        minutes: Int = 5,
        positionMs: Long = -1L,
        forceCloud: Boolean = false,
        preferLocalOnly: Boolean = false
    ): CatchMeUpResult = buildSmartRecapForHarness(
        query = query,
        minutes = minutes,
        positionMs = positionMs,
        forceCloud = forceCloud,
        preferLocalOnly = preferLocalOnly
    )

    suspend fun buildSmartRecapForHarness(
        query: String = "",
        minutes: Int = 5,
        positionMs: Long = -1L,
        forceCloud: Boolean = false,
        preferLocalOnly: Boolean = false
    ): CatchMeUpResult {
        val mins = minutes.coerceIn(1, 10)
        val state = _uiState.value
        val cleanQuery = query.trim()
        val priority = if (preferLocalOnly) InferencePriority.BACKGROUND_RECAP else InferencePriority.MANUAL_AI

        if (cleanQuery.isNotBlank()) {
            val summary = getGameStatsForHarness(query = cleanQuery, league = "", eventId = "").second
            if (summary != null) {
                return catchMeUpService.buildSmartRecap(
                    title = cleanQuery,
                    gameSummary = summary,
                    settings = state.settings,
                    soulProfile = soulStore.current(),
                    preferLocalOnly = preferLocalOnly,
                    forceCloud = forceCloud,
                    localLlmRunner = if (localLlm.isModelReady()) {
                        { msgs ->
                            localLlm.completeWithLocalServer(
                                assistantClient,
                                msgs,
                                JsonArray(emptyList()),
                                maxTokens = 112,
                                priority = priority
                            )
                        }
                    } else null
                )
            }
            return CatchMeUpResult(
                headline = cleanQuery,
                summary = "No live or recent sports game found matching '$cleanQuery'.",
                source = "Not Found"
            )
        }

        val target = state.fullscreenPlayback ?: return CatchMeUpResult(
            headline = "Nothing Playing",
            summary = "Start a live channel, game, movie, or show to get a Smart Recap.",
            source = "Idle"
        )
        val mediaKey = CaptionTimelineCache.mediaKeyFor(target)
        val startGen = playbackGeneration.get()
        val nowMs = System.currentTimeMillis()
        if (!forceCloud && !preferLocalOnly) {
            cachedSmartRecap?.takeIf {
                it.isAiResult &&
                    it.mediaKey == mediaKey &&
                    it.playbackGen == startGen &&
                    it.minutes == mins &&
                    nowMs - it.generatedAtMs <= BACKGROUND_AI_CACHE_MAX_AGE_MS
            }?.let { entry ->
                val baseSrc = entry.result.source.substringBefore(" (")
                return entry.result.copy(source = "$baseSrc${formatAgeSuffix(entry.generatedAtMs, nowMs)}")
            }
        }

        val (title, subtitle, desc, cast, director) = when (target) {
            is FullscreenPlaybackTarget.Live -> {
                var liveProg = target.channel.resolvedCurrentProgram(state.epgByStreamId)
                if (liveProg == null) {
                    val hydrated = withTimeoutOrNull(2_000L) {
                        runCatching { hydrateChannelEpg(target.channel, forceRefresh = false) }.getOrNull()
                    }
                    liveProg = hydrated?.resolvedCurrentProgram(_uiState.value.epgByStreamId)
                        ?: hydrated?.currentProgram
                        ?: target.channel.resolvedCurrentProgram(_uiState.value.epgByStreamId)
                }
                if (liveProg == null) {
                    val netKey = CatchMeUpService.extractBroadcastNetworkKey(target.channel.name)
                    if (netKey != null) {
                        val epgSnapshot = _uiState.value.epgByStreamId
                        val siblings = _uiState.value.liveChannels.filter { ch ->
                            ch.streamId != target.channel.streamId &&
                                ch.epgChannelId != target.channel.epgChannelId &&
                                CatchMeUpService.extractBroadcastNetworkKey(ch.name) == netKey
                        }
                        liveProg = siblings.firstNotNullOfOrNull { it.resolvedCurrentProgram(epgSnapshot) }
                        if (liveProg == null) {
                            for (sibling in siblings.filter { !it.epgChannelId.isNullOrBlank() }.take(2)) {
                                val hydratedSib = withTimeoutOrNull(1_500L) {
                                    runCatching { hydrateChannelEpg(sibling, forceRefresh = false) }.getOrNull()
                                }
                                val sibProg = hydratedSib?.resolvedCurrentProgram(_uiState.value.epgByStreamId)
                                    ?: hydratedSib?.currentProgram
                                if (sibProg != null) {
                                    liveProg = sibProg
                                    break
                                }
                            }
                        }
                    }
                }
                listOf(
                    liveProg?.title ?: target.channel.name,
                    target.channel.name,
                    liveProg?.description.orEmpty(),
                    "",
                    ""
                )
            }
            is FullscreenPlaybackTarget.CatchUp -> listOf(
                target.program.title,
                "${target.channel.name} · Catch-Up",
                target.program.description.orEmpty(),
                "",
                ""
            )
            is FullscreenPlaybackTarget.Movie -> listOf(
                target.movie.name,
                listOfNotNull(target.movie.releaseDate, target.movie.genre).joinToString(" · ").ifBlank { "Movie" },
                target.movie.plot.orEmpty(),
                target.movie.cast.orEmpty(),
                target.movie.director.orEmpty()
            )
            is FullscreenPlaybackTarget.Episode -> listOf(
                "${target.series.name} · S${target.episode.seasonNumber}E${target.episode.episodeNumber}",
                target.episode.title,
                target.episode.plot.orEmpty().ifBlank { target.series.plot.orEmpty() },
                target.series.cast.orEmpty(),
                ""
            )
            is FullscreenPlaybackTarget.Cast -> listOf(
                target.title,
                target.subtitle,
                "",
                "",
                ""
            )
        }

        val games = if (state.sportsGames.isEmpty()) {
            sportsRepository.refreshDefaultLeagues(force = false).games
        } else {
            state.sportsGames
        }
        val transcript = if (target !is FullscreenPlaybackTarget.Live) {
            CaptionTimelineCache.recentTextBefore(mediaKey, positionMs, mins * 60_000L)
                .ifBlank { if (isAiCcListening(state)) CaptionTranscriptBuffer.recentText(mins * 60) else "" }
        } else {
            val liveBuf = if (isAiCcListening(state)) CaptionTranscriptBuffer.recentText(mins * 60) else ""
            liveBuf.ifBlank { CaptionTimelineCache.recentTextBefore(mediaKey, positionMs, mins * 60_000L) }
        }
        val liveCaptionsShort = if (isAiCcListening(state)) CaptionTranscriptBuffer.recentText(90) else ""
        val matchedGame = SportsEpgEnricher.resolvePlayingGame(target, games, state.sportsByChannelId, liveCaptionsShort, state.epgByStreamId)
        val gameSummary = matchedGame?.let { mg ->
            val g = mg.game
            sportsRepository.getGameStatsSummary(g, force = false) ?: GameStatsSummary(
                eventId = g.id,
                league = g.league,
                statusDetail = g.statusDetail,
                state = g.state,
                awayTeam = g.awayTeam,
                awayAbbrev = g.awayAbbrev,
                awayScore = g.awayScore,
                homeTeam = g.homeTeam,
                homeAbbrev = g.homeAbbrev,
                homeScore = g.homeScore,
                awayLinescores = g.awayLinescores,
                homeLinescores = g.homeLinescores,
                situationText = g.situationText,
                leaders = g.leaders
            )
        }

        val effectiveModel = state.settings.assistantVisionModel.trim().ifBlank { state.settings.assistantChatModel }
        val useLocalVision = !preferLocalOnly && !forceCloud && localLlm.hasMmproj() &&
            effectiveModel.equals(LocalLlmManager.LOCAL_MODEL_ID, ignoreCase = true)
        val remoteVisionConfigured = !effectiveModel.equals(LocalLlmManager.LOCAL_MODEL_ID, ignoreCase = true) &&
            effectiveModel.isNotBlank() &&
            (state.settings.assistantApiKey.isNotBlank() ||
                state.settings.assistantBaseUrl.contains("127.") ||
                state.settings.assistantBaseUrl.contains("localhost") ||
                state.settings.assistantBaseUrl.contains("192.168.") ||
                state.settings.assistantBaseUrl.contains("10.") ||
                state.settings.assistantBaseUrl.contains("100.") ||
                state.settings.assistantBaseUrl.contains(".ts.net"))
        val shouldGrabFrame = !preferLocalOnly && (useLocalVision || remoteVisionConfigured)
        val frameDataUrl = if (shouldGrabFrame) {
            VideoFrameGrabber.captureFrameJpegDataUrl(
                width = 640,
                height = 360,
                quality = 72,
                mediaKey = mediaKey,
                channelOrTitle = subtitle.ifBlank { title },
                allowRingFallback = true
            ) {
                rootTools.captureScreenPng()
            }
        } else null

        val built = catchMeUpService.buildSmartRecap(
            title = title,
            subtitle = subtitle,
            description = desc,
            cast = cast,
            director = director,
            transcript = transcript,
            minutesLookback = mins,
            gameSummary = gameSummary,
            frameDataUrl = frameDataUrl,
            settings = state.settings,
            soulProfile = soulStore.current(),
            localVisionReady = useLocalVision,
            preferLocalOnly = preferLocalOnly,
            forceCloud = forceCloud,
            localLlmRunner = if (localLlm.isModelReady()) {
                { msgs ->
                    localLlm.completeWithLocalServer(
                        assistantClient,
                        msgs,
                        JsonArray(emptyList()),
                        maxTokens = 112,
                        priority = priority
                    )
                }
            } else null
        )
        val stillSame = playbackGeneration.get() == startGen &&
            _uiState.value.fullscreenPlayback?.let { CaptionTimelineCache.mediaKeyFor(it) } == mediaKey
        val isWaitingForContext = !built.usedLlm && built.source == "Waiting for Context"
        if (stillSame && !isWaitingForContext && (built.usedLlm || gameSummary != null)) {
            cachedSmartRecap = CachedSmartRecapEntry(
                mediaKey = mediaKey,
                result = built,
                generatedAtMs = nowMs,
                minutes = mins,
                playbackGen = startGen,
                isAiResult = built.usedLlm
            )
        }
        return built
    }

    private fun getRecentCaptionsForHarness(seconds: Int): Pair<Boolean, String> =
        isAiCcListening(_uiState.value) to CaptionTranscriptBuffer.recentText(seconds)

    fun loadLiveXRay(positionMs: Long = -1L, forceCloud: Boolean = false) {
        loadSmartRecap(positionMs = positionMs, forceCloud = forceCloud)
    }

    suspend fun loadLiveXRayForApi(
        positionMs: Long = -1L,
        forceCloud: Boolean = false,
        preferLocalOnly: Boolean = false
    ): XRayContextResult {
        val recap = buildSmartRecapForHarness(
            query = "",
            minutes = 5,
            positionMs = positionMs,
            forceCloud = forceCloud,
            preferLocalOnly = preferLocalOnly
        )
        return XRayContextResult(
            title = recap.headline,
            subtitle = recap.subtitle,
            summary = recap.summary,
            entities = recap.entities,
            source = recap.source,
            usedLlm = recap.usedLlm,
            generatedAtMs = recap.generatedAtMs,
            hasFrame = recap.hasFrame,
            thumbnailDataUrl = recap.thumbnailDataUrl
        )
    }

    fun openCuratorOverlay(mood: String = "") {
        cancelLivePreview()
        _uiState.update {
            it.copy(
                isCuratorOverlayOpen = true,
                isSettingsOpen = false,
                isWifiOverlayOpen = false,
                isTailscaleOverlayOpen = false,
                isCustomizeRowsOpen = false,
                isAssistantOverlayOpen = false,
                curatorMood = mood
            )
        }
        refreshCurator(mood = mood, force = false)
    }

    fun closeCuratorOverlay() {
        _uiState.update { it.copy(isCuratorOverlayOpen = false) }
    }

    fun refreshCurator(mood: String = "", force: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingCurator = true, curatorMood = mood) }
            val result = curateTonightForApi(mood = mood, force = force)
            _uiState.update { it.copy(curatorResult = result, isLoadingCurator = false) }
        }
    }

    suspend fun curateTonightForApi(mood: String = "", force: Boolean = false): CuratorResult {
        val cleanMood = mood.trim()
        val cacheKey = cleanMood.lowercase()
        val now = System.currentTimeMillis()
        if (!force) {
            synchronized(curatorCacheLock) { curatorCache[cacheKey] }?.let { cached ->
                if (now - cached.generatedAtMs <= 15 * 60_000L) {
                    return cached
                }
            }
        }
        val state = _uiState.value
        val soul = soulStore.current()
        val hydratedChannels = kotlinx.coroutines.withTimeoutOrNull(4_000L) {
            hydrateCuratorPriorityChannels(
                channels = state.liveChannels,
                favoriteIds = state.settings.favoriteChannelIds,
                sportsByChannelId = state.sportsByChannelId,
                preferredChannels = soul.preferredChannels
            )
        } ?: state.liveChannels
        val result = aiIntelligenceService.curateTonight(
            channels = hydratedChannels,
            favoriteIds = state.settings.favoriteChannelIds,
            sportsGames = state.sportsGames,
            sportsByChannelId = state.sportsByChannelId,
            watchHistory = state.watchHistory,
            movies = state.vodMovies,
            series = state.vodSeries,
            moodPrompt = cleanMood,
            settings = state.settings,
            soulProfile = soul,
            epgByStreamId = state.epgByStreamId,
            localLlmRunner = { msgs, tools ->
                localLlm.completeWithLocalServer(
                    assistantClient,
                    msgs,
                    tools,
                    maxTokens = 128,
                    readTimeoutSec = 12L,
                    priority = InferencePriority.MANUAL_AI
                )
            }
        )
        synchronized(curatorCacheLock) { curatorCache[cacheKey] = result }
        return result
    }

    private suspend fun hydrateCuratorPriorityChannels(
        channels: List<LiveChannel>,
        favoriteIds: Set<String>,
        sportsByChannelId: Map<String, ChannelSportsBadge>,
        preferredChannels: List<String>,
        maxToHydrate: Int = 16
    ): List<LiveChannel> {
        if (channels.isEmpty() || _uiState.value.settings.demoMode || _uiState.value.activeBaseUrl.isBlank()) {
            return channels
        }
        val epgMap = _uiState.value.epgByStreamId
        val toHydrate = channels
            .asSequence()
            .filter { it.resolvedCurrentProgram(epgMap) == null }
            .mapNotNull { ch ->
                val priority = when {
                    sportsByChannelId.containsKey(ch.streamId) -> 4
                    ch.streamId in favoriteIds -> 3
                    preferredChannels.any { ch.name.contains(it, ignoreCase = true) } -> 2
                    curatorMajorNetworkRegex.containsMatchIn(ch.name) -> 1
                    else -> 0
                }
                if (priority > 0) ch to priority else null
            }
            .sortedByDescending { it.second }
            .take(maxToHydrate)
            .map { it.first }
            .toList()

        if (toHydrate.isEmpty()) return channels
        val hydrated = coroutineScope {
            val sem = Semaphore(4)
            toHydrate.map { ch ->
                async { sem.withPermit { hydrateChannelEpg(ch, forceRefresh = false) } }
            }.awaitAll()
        }
        val byId = hydrated.associateBy { it.streamId }
        return channels.map { byId[it.streamId] ?: it }
    }

    fun playCuratorPick(pick: CuratorPick) {
        closeCuratorOverlay()
        playCuratorPickById(pick.kind, pick.targetId)
    }

    private fun playCuratorPickById(kind: String, targetId: String): Boolean {
        val state = _uiState.value
        return when (kind.uppercase()) {
            "LIVE" -> {
                val ch = state.liveChannels.firstOrNull { it.streamId == targetId } ?: return false
                playLiveChannel(ch)
                true
            }
            "MOVIE" -> {
                val m = state.vodMovies.firstOrNull { it.streamId == targetId } ?: return false
                playMovie(m)
                true
            }
            "SERIES" -> {
                val s = state.vodSeries.firstOrNull { it.seriesId == targetId } ?: return false
                openSeriesDetails(s)
                true
            }
            else -> false
        }
    }

    fun searchActiveCaptions(query: String): Pair<List<CaptionSearchHit>, List<TimelineHighlight>> {
        val activeTarget = _uiState.value.fullscreenPlayback
        val isSeekableNow = activeTarget != null &&
            (activeTarget !is FullscreenPlaybackTarget.Live || activePlaybackSeekable)
        val activeStreamId = (activeTarget as? FullscreenPlaybackTarget.Live)?.channel?.streamId.orEmpty()

        val timelineHits = if (activeTarget != null) {
            val mediaKey = CaptionTimelineCache.mediaKeyFor(activeTarget)
            val raw = if (query.isBlank()) {
                CaptionTimelineCache.recentCues(mediaKey, limit = 12)
                    .reversed()
                    .map { CaptionSearchHit(it.startMs, it.endMs, it.text, 1, seekable = isSeekableNow) }
            } else {
                CaptionTimelineCache.searchCues(mediaKey, query, limit = 12)
                    .map { it.copy(seekable = isSeekableNow) }
            }
            raw
        } else {
            emptyList()
        }

        val highlights = if (activeTarget != null) {
            HighlightTimelineCache.highlightsFor(CaptionTimelineCache.mediaKeyFor(activeTarget))
        } else {
            emptyList()
        }

        if (timelineHits.isNotEmpty()) {
            return timelineHits to highlights
        }

        val allTranscriptHits = CaptionTranscriptBuffer.searchAcrossChannels(
            query = query,
            windowMinutes = 60,
            limit = 12
        )
        val orderedHits = if (activeStreamId.isNotBlank() && query.isBlank()) {
            val currentOnly = allTranscriptHits.filter { it.streamId == activeStreamId }
            if (currentOnly.isNotEmpty()) currentOnly else allTranscriptHits
        } else if (activeStreamId.isNotBlank()) {
            allTranscriptHits.sortedWith(
                compareByDescending<com.xtreamtv.launcher.data.captions.CrossChannelQuoteHit> { it.streamId == activeStreamId }
                    .thenByDescending { it.score }
                    .thenByDescending { it.timestampMs }
            )
        } else {
            allTranscriptHits
        }

        val fallbackHits = orderedHits.map { hit ->
            val canSeekHit = hit.streamId == activeStreamId && isSeekableNow && hit.mediaPosMs >= 0L
            CaptionSearchHit(
                startMs = hit.mediaPosMs,
                endMs = if (hit.mediaPosMs >= 0L) hit.mediaPosMs + 3_000L else -1L,
                text = hit.text,
                score = hit.score,
                timestampMs = hit.timestampMs,
                channelName = hit.channelName,
                streamId = hit.streamId,
                seekable = canSeekHit
            )
        }
        return fallbackHits to highlights
    }

    fun requestSeekTo(positionMs: Long, label: String? = null): Boolean {
        val state = _uiState.value
        val target = state.fullscreenPlayback ?: return false
        if (target is FullscreenPlaybackTarget.Live && !activePlaybackSeekable) return false
        _uiState.update {
            it.copy(
                pendingSeekPositionMs = positionMs.coerceAtLeast(0L),
                pendingSeekLabel = label,
                pendingSeekNonce = it.pendingSeekNonce + 1
            )
        }
        return true
    }

    fun openAssistantOverlay() {
        cancelLivePreview()
        _uiState.update {
            it.copy(
                isAssistantOverlayOpen = true,
                isSettingsOpen = false,
                isWifiOverlayOpen = false,
                isTailscaleOverlayOpen = false,
                isCustomizeRowsOpen = false
            )
        }
    }

    fun closeAssistantOverlay() {
        if (voiceRecorder.isRecording) voiceRecorder.cancel()
        systemStt.cancel()
        assistantSpeakJob?.cancel()
        assistantSpeakJob = null
        assistantAudioPlayer.stop()
        _uiState.update {
            it.copy(
                isAssistantOverlayOpen = false,
                assistantState = it.assistantState.copy(phase = AssistantPhase.IDLE, micLevel = 0f)
            )
        }
    }

    fun toggleVoiceListening() {
        val sttModel = _uiState.value.settings.assistantSttModel
        if (sttModel.equals(SYSTEM_MODEL_ID, ignoreCase = true)) {
            if (systemStt.isListening) {
                systemStt.stop()
                return
            }
            assistantAudioPlayer.stop()
            val started = systemStt.start(
                onRms = { level ->
                    _uiState.update { s ->
                        if (s.assistantState.phase == AssistantPhase.LISTENING) {
                            s.copy(assistantState = s.assistantState.copy(micLevel = level))
                        } else s
                    }
                },
                onPartial = { partial ->
                    _uiState.update {
                        it.copy(assistantState = it.assistantState.copy(lastTranscript = partial))
                    }
                },
                onFinal = { finalText ->
                    askAssistantText(finalText, speakOnTv = true)
                },
                onError = { errMsg ->
                    _uiState.update {
                        it.copy(
                            assistantState = it.assistantState.copy(
                                phase = AssistantPhase.ERROR,
                                micLevel = 0f,
                                errorMessage = errMsg
                            )
                        )
                    }
                }
            )
            started.onSuccess {
                _uiState.update {
                    it.copy(
                        assistantState = it.assistantState.copy(
                            phase = AssistantPhase.LISTENING,
                            errorMessage = null
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        assistantState = it.assistantState.copy(
                            phase = AssistantPhase.ERROR,
                            errorMessage = err.message ?: "System speech recognition unavailable"
                        )
                    )
                }
            }
            return
        }

        if (voiceRecorder.isRecording) {
            val wav = voiceRecorder.stopAndEncodeWav()
            askAssistantAudio(wav, filename = "voice.wav", mimeType = "audio/wav", speakOnTv = true)
        } else {
            assistantAudioPlayer.stop()
            val started = voiceRecorder.start()
            started.onSuccess {
                _uiState.update {
                    it.copy(
                        assistantState = it.assistantState.copy(
                            phase = AssistantPhase.LISTENING,
                            errorMessage = null
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        assistantState = it.assistantState.copy(
                            phase = AssistantPhase.ERROR,
                            errorMessage = err.message ?: "Microphone unavailable"
                        )
                    )
                }
            }
        }
    }

    fun askAssistantText(text: String, speakOnTv: Boolean = true) {
        viewModelScope.launch {
            handleAssistantTextInternal(text, speakOnTv = speakOnTv, returnAudio = false)
        }
    }

    fun askAssistantAudio(
        bytes: ByteArray,
        filename: String = "voice.wav",
        mimeType: String = "audio/wav",
        speakOnTv: Boolean = true
    ) {
        viewModelScope.launch {
            handleAssistantAudioInternal(bytes, filename, mimeType, speakOnTv = speakOnTv, returnAudio = false)
        }
    }

    private suspend fun handleAssistantTextInternal(
        text: String,
        speakOnTv: Boolean,
        returnAudio: Boolean,
        includeScreen: Boolean = false
    ): AssistantReply {
        assistantSpeakJob?.cancel()
        assistantSpeakJob = null
        assistantAudioPlayer.stop()
        _uiState.update {
            it.copy(
                assistantState = it.assistantState.copy(
                    phase = AssistantPhase.THINKING,
                    lastTranscript = text,
                    errorMessage = null
                )
            )
        }
        val reply = assistantHarness.handleTextTurn(text, synthesizeTts = returnAudio, includeScreen = includeScreen)
        applyAssistantReply(reply, speakOnTv = speakOnTv)
        return reply
    }

    private suspend fun handleAssistantAudioInternal(
        bytes: ByteArray,
        filename: String,
        mimeType: String,
        speakOnTv: Boolean,
        returnAudio: Boolean
    ): AssistantReply {
        assistantSpeakJob?.cancel()
        assistantSpeakJob = null
        assistantAudioPlayer.stop()
        _uiState.update {
            it.copy(
                assistantState = it.assistantState.copy(
                    phase = AssistantPhase.THINKING,
                    errorMessage = null
                )
            )
        }
        val reply = assistantHarness.handleAudioTurn(
            audioBytes = bytes,
            filename = filename,
            mimeType = mimeType,
            synthesizeTts = returnAudio
        )
        applyAssistantReply(reply, speakOnTv = speakOnTv)
        return reply
    }

    private fun applyAssistantReply(reply: AssistantReply, speakOnTv: Boolean) {
        val hasDirectAudio = speakOnTv && reply.audioMp3 != null
        val nextPhase = when {
            reply.error != null -> AssistantPhase.ERROR
            hasDirectAudio -> AssistantPhase.SPEAKING
            else -> AssistantPhase.IDLE
        }
        _uiState.update {
            it.copy(
                assistantState = it.assistantState.copy(
                    phase = nextPhase,
                    micLevel = 0f,
                    lastTranscript = reply.transcript.ifBlank { it.assistantState.lastTranscript },
                    lastReply = reply.reply,
                    errorMessage = reply.error,
                    history = assistantHarness.currentHistory()
                )
            )
        }
        if (!speakOnTv || reply.error != null || reply.reply.isBlank()) return

        if (reply.audioMp3 != null) {
            val ext = if (reply.audioMimeType == "audio/wav") "wav" else "mp3"
            assistantAudioPlayer.playAudio(reply.audioMp3, extension = ext) {
                _uiState.update { s ->
                    if (s.assistantState.phase == AssistantPhase.SPEAKING) {
                        s.copy(assistantState = s.assistantState.copy(phase = AssistantPhase.IDLE))
                    } else s
                }
            }
            return
        }

        val ttsModel = _uiState.value.settings.assistantTtsModel
        if (ttsModel.isBlank()) return

        assistantSpeakJob?.cancel()
        if (ttsModel.equals(SYSTEM_MODEL_ID, ignoreCase = true)) {
            val voice = _uiState.value.settings.assistantTtsVoice
            assistantSpeakJob = viewModelScope.launch {
                _uiState.update { s ->
                    s.copy(assistantState = s.assistantState.copy(phase = AssistantPhase.SPEAKING))
                }
                systemTts.speakDirect(reply.reply, voice) {
                    _uiState.update { s ->
                        if (s.assistantState.phase == AssistantPhase.SPEAKING) {
                            s.copy(assistantState = s.assistantState.copy(phase = AssistantPhase.IDLE))
                        } else s
                    }
                }
            }
        } else {
            assistantSpeakJob = viewModelScope.launch {
                val (audioBytes, mime) = assistantHarness.synthesizeReplyAudio(reply.reply)
                if (audioBytes == null || audioBytes.isEmpty()) return@launch
                _uiState.update { s ->
                    s.copy(assistantState = s.assistantState.copy(phase = AssistantPhase.SPEAKING))
                }
                val ext = if (mime == "audio/wav") "wav" else "mp3"
                assistantAudioPlayer.playAudio(audioBytes, extension = ext) {
                    _uiState.update { s ->
                        if (s.assistantState.phase == AssistantPhase.SPEAKING) {
                            s.copy(assistantState = s.assistantState.copy(phase = AssistantPhase.IDLE))
                        } else s
                    }
                }
            }
        }
    }

    fun clearAssistantHistory() {
        assistantHarness.clearHistory()
        _uiState.update {
            it.copy(
                assistantState = it.assistantState.copy(
                    history = emptyList(),
                    lastTranscript = "",
                    lastReply = "",
                    errorMessage = null,
                    phase = AssistantPhase.IDLE
                )
            )
        }
    }

    fun addShowReminder(
        streamId: String,
        channelName: String,
        showTitle: String,
        startTimeMs: Long,
        leadMinutes: Int = 2
    ): ShowReminder = reminderStore.addReminder(streamId, channelName, showTitle, startTimeMs, leadMinutes)

    fun deleteShowReminder(id: String): Boolean = reminderStore.removeReminder(id) != null

    fun dismissReminderAlert() {
        _uiState.update { it.copy(activeReminderAlert = null) }
    }

    fun tuneReminderChannel(reminder: ShowReminder) {
        dismissReminderAlert()
        val channel = _uiState.value.liveChannels.firstOrNull {
            it.streamId == reminder.streamId || it.name.equals(reminder.channelName, ignoreCase = true)
        }
        if (channel != null) {
            viewModelScope.launch {
                closeTransientOverlays()
                playLiveChannel(channel)
            }
        } else {
            showTemporaryBanner("Channel '${reminder.channelName}' not found.")
        }
    }

    private fun observeReminders() {
        viewModelScope.launch {
            reminderStore.reminders.collectLatest { list ->
                _uiState.update { it.copy(showReminders = list) }
            }
        }
    }

    private fun observeMicLevel() {
        viewModelScope.launch {
            voiceRecorder.micLevel.collectLatest { lvl ->
                _uiState.update { s ->
                    if (s.assistantState.phase == AssistantPhase.LISTENING) {
                        s.copy(assistantState = s.assistantState.copy(micLevel = lvl))
                    } else s
                }
            }
        }
    }

    private fun observeLocalTts() {
        viewModelScope.launch {
            localTts.state.collectLatest { ttsState ->
                _uiState.update { it.copy(assistantState = it.assistantState.copy(localTtsState = ttsState)) }
            }
        }
    }

    private fun observeLocalLlm() {
        viewModelScope.launch {
            localLlm.state.collectLatest { llmState ->
                _uiState.update { it.copy(assistantState = it.assistantState.copy(localLlmState = llmState)) }
            }
        }
    }

    private fun observeOtaState() {
        viewModelScope.launch {
            otaUpdateManager.state.collectLatest { ota ->
                _uiState.update { it.copy(otaUpdateState = ota) }
            }
        }
    }

    private fun refreshFeedbackCounts() {
        val counts = voiceFeedbackStore.counts()
        _uiState.update {
            it.copy(
                feedbackTotalCount = counts.total,
                feedbackRatedCount = counts.good + counts.corrected
            )
        }
    }

    fun setOtaConfig(repo: String, token: String) {
        viewModelScope.launch {
            settingsRepository.updateOtaConfig(repo, token)
            showTemporaryBanner("Saved OTA update settings")
        }
    }

    fun checkOtaUpdate() {
        viewModelScope.launch {
            val s = _uiState.value.settings
            otaUpdateManager.checkForUpdate(s.otaGithubRepo, s.otaGithubToken).onSuccess { rel ->
                showTemporaryBanner(
                    if (rel.isNewer) "Update available: ${rel.tagName}" else "Up to date (${rel.tagName})"
                )
            }.onFailure { err ->
                showTemporaryBanner("Update check failed: ${err.message}")
            }
        }
    }

    fun installOtaUpdate() {
        viewModelScope.launch {
            val s = _uiState.value.settings
            showTemporaryBanner("Downloading & verifying update…")
            otaUpdateManager.downloadAndInstall(s.otaGithubRepo, s.otaGithubToken).onFailure { err ->
                showTemporaryBanner("OTA install failed: ${err.message}")
            }
        }
    }

    fun setLiveTimeshiftEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateLiveTimeshiftEnabled(enabled)
            showTemporaryBanner(if (enabled) "Live TV timeshift enabled" else "Live TV timeshift disabled")
        }
    }

    fun setAssistantFeedbackLogging(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateAssistantFeedbackLogging(enabled)
            showTemporaryBanner(if (enabled) "Voice feedback logging enabled" else "Voice feedback logging disabled")
        }
    }

    fun setAssistantSmartRouting(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateAssistantSmartRouting(enabled)
            val (_, source, _) = System1Router.statusSnapshot()
            val mode = if (source == "neural_int8") "INT8 model" else "heuristic policy"
            showTemporaryBanner(if (enabled) "Smart Hybrid Routing ON ($mode)" else "Smart Hybrid Routing OFF")
        }
    }

    fun setSmartAudioProfile(profile: SmartAudioProfile) {
        viewModelScope.launch {
            settingsRepository.updateSmartAudioProfile(profile)
            showTemporaryBanner("Audio: ${profile.label}")
        }
    }

    fun cycleSmartAudioProfile() {
        val entries = SmartAudioProfile.entries
        val cur = _uiState.value.settings.smartAudioProfile
        val next = entries[(entries.indexOf(cur) + 1) % entries.size]
        setSmartAudioProfile(next)
    }

    fun buildLiveTimeshiftUpstreamUrl(channel: LiveChannel): String {
        val state = _uiState.value
        val s = state.settings
        if (s.demoMode) return ""
        val creds = state.resolveCredentialsFor(channel.accountId)
        val base = creds.baseUrl.ifBlank { creds.rawServerUrl }
        if (base.isBlank() || creds.username.isBlank() || creds.password.isBlank()) return ""
        return XtreamUrlBuilder.liveUrl(
            serverUrl = base,
            username = creds.username,
            password = creds.password,
            streamId = channel.providerStreamId,
            format = com.xtreamtv.launcher.data.model.StreamFormat.MPEG_TS
        )
    }

    fun setWebSettingsPin(pin: String) {
        viewModelScope.launch {
            val clean = pin.trim().take(16)
            settingsRepository.updateWebSettingsPin(clean)
            showTemporaryBanner(if (clean.isBlank()) "Web Settings PIN cleared" else "Web Settings PIN saved")
        }
    }

    fun setAssistantVisionModel(model: String) {
        viewModelScope.launch {
            val clean = model.trim()
            settingsRepository.updateAssistantVisionModel(clean)
            showTemporaryBanner(if (clean.isBlank()) "Vision model cleared (using chat model)" else "Vision model saved")
        }
    }

    fun setCaptionTextColor(color: CaptionTextColor) {
        viewModelScope.launch {
            settingsRepository.updateCaptionTextColor(color)
            showTemporaryBanner("Caption color: ${color.label}")
        }
    }

    fun setCaptionBackgroundStyle(style: CaptionBackgroundStyle) {
        viewModelScope.launch {
            settingsRepository.updateCaptionBackgroundStyle(style)
            showTemporaryBanner("Caption background: ${style.label}")
        }
    }

    fun setCaptionPosition(position: CaptionPosition) {
        viewModelScope.launch {
            settingsRepository.updateCaptionPosition(position)
            showTemporaryBanner("Caption position: ${position.label}")
        }
    }

    fun setCaptionTextSize(size: CaptionTextSize) {
        viewModelScope.launch {
            settingsRepository.updateCaptionTextSize(size)
            showTemporaryBanner("Caption size: ${size.label}")
        }
    }

    private fun clearLogoCache() = channelLogoRepository.clear()

    suspend fun fetchChannelLogo(streamId: String): Pair<ByteArray, String>? {
        val cleanId = streamId.trim()
        if (cleanId.isBlank()) return null
        val rawUrl = _uiState.value.liveChannels.firstOrNull { it.streamId == cleanId }?.logoUrl.orEmpty()
        return channelLogoRepository.fetchLogo(cleanId, rawUrl, currentTailnetProxyAddr())
    }

    fun onTrimMemoryPressure(severe: Boolean = true) {
        epgCoordinator.clearAllForTrim()
        clearLogoCache()
        _uiState.update { it.copy(epgByStreamId = emptyMap()) }
        VideoFrameRingBuffer.clear()
        if (severe) {
            localLlm.requestDeferredMemoryRelease()
        }
        localTts.releaseRuntime()
        LocalSttTranscriber.releaseWarm()
    }

    private fun activeTargetLabel(target: FullscreenPlaybackTarget): String = when (target) {
        is FullscreenPlaybackTarget.Live -> target.channel.name
        is FullscreenPlaybackTarget.CatchUp -> "${target.channel.name} · ${target.program.title}"
        is FullscreenPlaybackTarget.Movie -> target.movie.name
        is FullscreenPlaybackTarget.Episode -> "${target.series.name} S${target.episode.seasonNumber}E${target.episode.episodeNumber}"
        is FullscreenPlaybackTarget.Cast -> target.title
    }

    fun currentTailnetProxyAddr(): String? =
        embeddedTailscale.state.value.forwardProxyAddr.takeIf { it.isNotBlank() }

    fun setAssistantLocalModelUrl(url: String) {
        viewModelScope.launch {
            settingsRepository.updateAssistantLocalModelUrl(url.trim())
            showTemporaryBanner("Saved local LLM model URL")
        }
    }

    fun downloadLocalLlmModel(urlOverride: String? = null) {
        val url = urlOverride?.trim()?.takeIf { it.isNotBlank() }
            ?: _uiState.value.settings.assistantLocalModelUrl
        viewModelScope.launch {
            localLlm.downloadModel(url).onSuccess {
                showTemporaryBanner("On-device LLM ready")
            }.onFailure { err ->
                showTemporaryBanner("Local LLM download error: ${err.message}")
            }
        }
    }

    fun deleteLocalLlmModel() {
        viewModelScope.launch {
            localLlm.deleteModel()
            showTemporaryBanner("Deleted on-device LLM model")
        }
    }

    fun stopLocalLlmServer() {
        localLlm.stopServer()
        showTemporaryBanner("Unloaded on-device LLM from RAM")
    }

    private var localLlmTestJob: Job? = null

    fun testLocalLlm() {
        if (localLlmTestJob?.isActive == true) {
            showTemporaryBanner("Local LLM test already running…")
            return
        }
        localLlmTestJob = viewModelScope.launch {
            showTemporaryBanner("Testing on-device LFM2…")
            testLocalLlmInternal().onSuccess { res ->
                val summary = if (res.toolCalls.isNotEmpty()) {
                    "LFM2 OK (${res.durationMs}ms): ${res.toolCalls.joinToString(", ")}"
                } else {
                    "LFM2 OK (${res.durationMs}ms): ${res.reply.take(60)}"
                }
                showTemporaryBanner(summary)
            }.onFailure { err ->
                showTemporaryBanner("Local LLM error: ${err.message}")
            }
        }
    }

    private suspend fun testLocalLlmInternal(): Result<LocalLlmTestResult> {
        val msgs = kotlinx.serialization.json.buildJsonArray {
            add(kotlinx.serialization.json.buildJsonObject {
                put("role", kotlinx.serialization.json.JsonPrimitive("system"))
                put("content", kotlinx.serialization.json.JsonPrimitive("You are a concise TV voice assistant. Use the change_channel tool to tune channels."))
            })
            add(kotlinx.serialization.json.buildJsonObject {
                put("role", kotlinx.serialization.json.JsonPrimitive("user"))
                put("content", kotlinx.serialization.json.JsonPrimitive("Switch to ESPN"))
            })
        }
        val tools = kotlinx.serialization.json.buildJsonArray {
            add(kotlinx.serialization.json.buildJsonObject {
                put("type", kotlinx.serialization.json.JsonPrimitive("function"))
                put("function", kotlinx.serialization.json.buildJsonObject {
                    put("name", kotlinx.serialization.json.JsonPrimitive("change_channel"))
                    put("description", kotlinx.serialization.json.JsonPrimitive("Tune live TV by channel name or number."))
                    put("parameters", kotlinx.serialization.json.buildJsonObject {
                        put("type", kotlinx.serialization.json.JsonPrimitive("object"))
                        put("properties", kotlinx.serialization.json.buildJsonObject {
                            put("query", kotlinx.serialization.json.buildJsonObject {
                                put("type", kotlinx.serialization.json.JsonPrimitive("string"))
                            })
                        })
                        put("required", kotlinx.serialization.json.buildJsonArray {
                            add(kotlinx.serialization.json.JsonPrimitive("query"))
                        })
                    })
                })
            })
        }
        return localLlm.completeWithLocalServer(assistantClient, msgs, tools).map { choice ->
            LocalLlmTestResult(
                reply = choice.content.orEmpty(),
                toolCalls = choice.toolCalls.map { "${it.name}(${it.argumentsJson})" },
                durationMs = localLlm.lastInferenceDurationMs(),
                telemetry = localLlm.lastTelemetrySummary()
            )
        }
    }

    fun downloadLocalTtsModel() {
        viewModelScope.launch { localTts.downloadModel() }
    }

    fun deleteLocalTtsModel() {
        viewModelScope.launch { localTts.deleteModel() }
    }

    fun testLocalTts() {
        viewModelScope.launch {
            testTtsInternal(LocalTtsManager.LOCAL_MODEL_ID).onFailure { err ->
                showTemporaryBanner("Piper TTS error: ${err.message}")
            }
        }
    }

    fun testSystemTts() {
        viewModelScope.launch {
            testTtsInternal(SYSTEM_MODEL_ID).onFailure { err ->
                showTemporaryBanner("System TTS error: ${err.message}")
            }
        }
    }

    private suspend fun testTtsInternal(engine: String): Result<Pair<Int, Long>> {
        if (engine.equals(SYSTEM_MODEL_ID, ignoreCase = true)) {
            val voice = _uiState.value.settings.assistantTtsVoice
            val phrase = "Hello, Android system voice is ready."
            val wavRes = systemTts.synthesizeToWav(phrase, voice)
            if (wavRes.isSuccess) {
                val wav = wavRes.getOrThrow()
                assistantAudioPlayer.playAudio(wav, extension = "wav")
                return Result.success(wav.size to systemTts.lastSynthesisMs())
            }
            return systemTts.speakDirect(phrase, voice).map { elapsed ->
                0 to elapsed
            }
        }
        if (localTts.refreshState() !is LocalTtsState.Ready) {
            localTts.downloadModel().getOrElse { return Result.failure(it) }
        }
        val res = localTts.synthesizeToWav("Hello, on-device Piper voice is ready.")
        return res.map { wav ->
            assistantAudioPlayer.playAudio(wav, extension = "wav")
            wav.size to localTts.lastSynthesisMs()
        }
    }

    private fun refreshAutomationAndWebhookCounts() {
        _uiState.update {
            it.copy(
                watchAutomationCount = watchAutomationStore.listAll().size,
                webhookCount = webhookStore.count()
            )
        }
    }

    private fun seekRelativeForHarness(deltaSeconds: Int): Result<String> {
        val state = _uiState.value
        val target = state.fullscreenPlayback
            ?: return Result.failure(IllegalStateException("Nothing is playing right now."))
        if (target is FullscreenPlaybackTarget.Live && !state.settings.liveTimeshiftEnabled) {
            return Result.failure(IllegalStateException("Relative seek requires VOD, Catch-Up, or Live Timeshift."))
        }
        val clampedDelta = deltaSeconds.coerceIn(-3600, 3600)
        val curPos = activePlaybackPositionMs.coerceAtLeast(0L)
        val destPos = (curPos + clampedDelta * 1_000L).coerceAtLeast(0L)
        val label = if (clampedDelta < 0) "Rewound ${-clampedDelta}s" else "Skipped ahead ${clampedDelta}s"
        val ok = requestSeekTo(destPos, label)
        return if (ok) Result.success(label) else Result.failure(IllegalStateException("Could not seek current stream."))
    }

    private fun jumpToMomentForHarness(action: String, query: String): Result<String> {
        val state = _uiState.value
        val target = state.fullscreenPlayback
            ?: return Result.failure(IllegalStateException("Nothing is playing right now."))
        val mediaKey = CaptionTimelineCache.mediaKeyFor(target)
        val curPos = activePlaybackPositionMs.coerceAtLeast(0L)
        val seekable = target !is FullscreenPlaybackTarget.Live || state.settings.liveTimeshiftEnabled
        return when (action.trim().lowercase()) {
            "bookmark" -> {
                val label = query.trim().ifBlank { "Bookmark ${formatTimeShort(curPos)}" }
                val added = HighlightTimelineCache.record(mediaKey, curPos, label, HighlightKind.MANUAL_BOOKMARK)
                if (added) {
                    sessionHistory.recordInteraction("BOOKMARK", label, buildNowPlaying(state).title)
                    Result.success("Bookmarked \"$label\" at ${formatTimeShort(curPos)}")
                } else {
                    Result.success("Already bookmarked near ${formatTimeShort(curPos)}")
                }
            }
            "next_highlight" -> {
                if (!seekable) return Result.failure(IllegalStateException("Seeking requires VOD, Catch-Up, or Live Timeshift."))
                val next = HighlightTimelineCache.nextAfter(mediaKey, curPos)
                    ?: return Result.failure(IllegalStateException("No upcoming highlight after ${formatTimeShort(curPos)}."))
                requestSeekTo(next.timestampMs, next.label)
                Result.success("Jumped to ${next.label} (${formatTimeShort(next.timestampMs)})")
            }
            "prev_highlight" -> {
                if (!seekable) return Result.failure(IllegalStateException("Seeking requires VOD, Catch-Up, or Live Timeshift."))
                val prev = HighlightTimelineCache.prevBefore(mediaKey, curPos)
                    ?: return Result.failure(IllegalStateException("No earlier highlight found."))
                requestSeekTo(prev.timestampMs, prev.label)
                Result.success("Jumped to ${prev.label} (${formatTimeShort(prev.timestampMs)})")
            }
            "search_quote" -> {
                val q = query.trim()
                if (q.isBlank()) return Result.failure(IllegalArgumentException("Provide a word or phrase to search."))
                val hits = CaptionTimelineCache.searchCues(mediaKey, q, limit = 5)
                val first = hits.firstOrNull()
                    ?: return Result.failure(IllegalStateException("No cached captions matched '$q'."))
                if (seekable) {
                    requestSeekTo(first.startMs, "\"${first.text.take(40)}\"")
                    Result.success("Jumped to ${formatTimeShort(first.startMs)}: \"${first.text.take(80)}\"")
                } else {
                    Result.success("Found at ${formatTimeShort(first.startMs)}: \"${first.text.take(80)}\"")
                }
            }
            "list" -> {
                val highlights = HighlightTimelineCache.highlightsFor(mediaKey).takeLast(6)
                if (highlights.isEmpty()) {
                    Result.success("No highlights or bookmarks saved for this stream yet.")
                } else {
                    Result.success(highlights.joinToString("; ") { "${formatTimeShort(it.timestampMs)} ${it.label}" })
                }
            }
            else -> Result.failure(IllegalArgumentException("Unknown moment action '$action'"))
        }
    }

    private fun normalizeLangCode(raw: String): String {
        val clean = raw.trim().lowercase()
        return when (clean) {
            "english", "eng", "en" -> "en"
            "spanish", "espanol", "español", "spa", "es" -> "es"
            "french", "français", "fre", "fra", "fr" -> "fr"
            "german", "deutsch", "ger", "deu", "de" -> "de"
            "portuguese", "português", "por", "pt" -> "pt"
            "italian", "italiano", "ita", "it" -> "it"
            "japanese", "jpn", "ja" -> "ja"
            "korean", "kor", "ko" -> "ko"
            else -> clean.take(5)
        }
    }

    private suspend fun applyPlayerSettingsForHarness(
        audioProfile: String?,
        nativeCc: Boolean?,
        captionSize: String?,
        captionColor: String?,
        captionPosition: String?,
        audioLang: String?,
        subtitleLang: String?
    ): Result<String> {
        val changes = mutableListOf<String>()
        audioProfile?.let { raw ->
            val p = when (raw.trim().lowercase()) {
                "off", "passthrough" -> SmartAudioProfile.OFF
                "smart_tv_2_1", "smart", "dialogue", "2.1" -> SmartAudioProfile.SMART_TV_2_1
                "night_mode", "night", "late_night", "drc" -> SmartAudioProfile.NIGHT_MODE
                else -> return Result.failure(IllegalArgumentException("Unknown audio profile '$raw'"))
            }
            setSmartAudioProfile(p)
            changes.add("Audio → ${p.label}")
        }
        nativeCc?.let { en ->
            setNativeCcEnabled(en)
            changes.add("Native CC ${if (en) "on" else "off"}")
        }
        captionSize?.let { raw ->
            val size = runCatching { CaptionTextSize.valueOf(raw.trim().uppercase()) }.getOrNull()
                ?: return Result.failure(IllegalArgumentException("Unknown caption size '$raw'"))
            setCaptionTextSize(size)
            changes.add("Caption size → ${size.label}")
        }
        captionColor?.let { raw ->
            val color = runCatching { CaptionTextColor.valueOf(raw.trim().uppercase()) }.getOrNull()
                ?: return Result.failure(IllegalArgumentException("Unknown caption color '$raw'"))
            setCaptionTextColor(color)
            changes.add("Caption color → ${color.label}")
        }
        captionPosition?.let { raw ->
            val pos = runCatching { CaptionPosition.valueOf(raw.trim().uppercase()) }.getOrNull()
                ?: return Result.failure(IllegalArgumentException("Unknown caption position '$raw'"))
            setCaptionPosition(pos)
            changes.add("Caption position → ${pos.label}")
        }
        if (audioLang != null || subtitleLang != null) {
            val aCode = audioLang?.let(::normalizeLangCode)
            val sCode = subtitleLang?.let(::normalizeLangCode)
            _uiState.update { st ->
                st.copy(
                    preferredAudioLanguage = aCode ?: st.preferredAudioLanguage,
                    preferredSubtitleLanguage = sCode ?: st.preferredSubtitleLanguage,
                    trackPrefNonce = st.trackPrefNonce + 1
                )
            }
            if (aCode != null) changes.add("Audio language → $aCode")
            if (sCode != null) {
                if (nativeCc == null) setNativeCcEnabled(true)
                changes.add("Subtitle language → $sCode")
            }
        }
        return if (changes.isEmpty()) {
            Result.failure(IllegalArgumentException("No player settings specified."))
        } else {
            Result.success(changes.joinToString(", "))
        }
    }

    private suspend fun runTvIntelligenceForHarness(
        mode: String,
        mood: String,
        openUi: Boolean
    ): Result<JsonObject> {
        return when (mode.trim().lowercase()) {
            "xray" -> {
                if (openUi && _uiState.value.fullscreenPlayback != null) {
                    _uiState.update { it.copy(openSmartRecapNonce = it.openSmartRecapNonce + 1) }
                }
                val res = loadLiveXRayForApi(activePlaybackPositionMs)
                Result.success(buildJsonObject {
                    put("ok", true)
                    put("mode", "xray")
                    put("title", res.title)
                    put("summary", res.summary)
                    put("source", res.source)
                    put("hasFrame", res.hasFrame)
                    put("entities", buildJsonArray {
                        res.entities.take(8).forEach { ent ->
                            add(buildJsonObject {
                                put("name", ent.name)
                                put("detail", ent.detail)
                            })
                        }
                    })
                })
            }
            "curate" -> {
                if (openUi) openCuratorOverlay(mood)
                val res = curateTonightForApi(mood, force = false)
                Result.success(buildJsonObject {
                    put("ok", true)
                    put("mode", "curate")
                    put("mood", mood)
                    put("headline", res.headline)
                    put("source", res.source)
                    put("picks", buildJsonArray {
                        res.picks.take(6).forEach { p ->
                            add(buildJsonObject {
                                put("kind", p.kind)
                                put("targetId", p.targetId)
                                put("title", p.title)
                                put("subtitle", p.subtitle)
                                put("reason", p.reason)
                            })
                        }
                    })
                })
            }
            else -> Result.failure(IllegalArgumentException("Unknown mode '$mode' (use xray or curate)"))
        }
    }

    private suspend fun handleDeviceNetworkForHarness(action: String, arg: String): Result<JsonObject> {
        val clean = action.trim().lowercase()
        return when (clean) {
            "diagnostics" -> {
                val report = runConnectionDiagnosticsInternal()
                val health = refreshSystemHealthInternal()
                Result.success(buildJsonObject {
                    put("ok", true)
                    put("summary", report.summary)
                    put("wifiSsid", _uiState.value.wifiState.status.connectedSsid)
                    put("wifiRssiDbm", _uiState.value.wifiState.status.rssi)
                    put("tailscaleConnected", embeddedTailscale.state.value.isConnected)
                    put("tailscaleIp", embeddedTailscale.state.value.selfIp)
                    put("memAvailableMb", health.memAvailableMb)
                    put("memTotalMb", health.memTotalMb)
                    put("zramFreeMb", (health.zramTotalMb - health.zramUsedMb).coerceAtLeast(0))
                    put("socTempC", health.socTempC ?: 0f)
                })
            }
            "wifi_status" -> {
                val w = wifiManager.refreshState()
                _uiState.update { it.copy(wifiState = w) }
                Result.success(buildJsonObject {
                    put("ok", true)
                    put("connected", w.status.isConnected)
                    put("ssid", w.status.connectedSsid)
                    put("rssiDbm", w.status.rssi)
                    put("captivePortal", w.status.captivePortalDetected)
                    put("nearbyNetworks", buildJsonArray {
                        w.scannedNetworks.take(8).forEach { add(JsonPrimitive(it.ssid)) }
                    })
                })
            }
            "wifi_connect" -> {
                val ssid = arg.trim()
                if (ssid.isBlank()) return Result.failure(IllegalArgumentException("SSID is required"))
                val res = wifiManager.connectToNetwork(ssid, WifiSecurityType.WPA2, null)
                res.map { msg ->
                    buildJsonObject {
                        put("ok", true)
                        put("message", msg)
                    }
                }
            }
            "tailscale_status" -> {
                val ts = embeddedTailscale.state.value
                Result.success(buildJsonObject {
                    put("ok", true)
                    put("connected", ts.isConnected)
                    put("ip", ts.selfIp)
                    put("activeExitNode", ts.activeExitNodeId)
                    put("exitNodes", buildJsonArray {
                        ts.exitNodes.take(10).forEach { add(JsonPrimitive(it.hostName)) }
                    })
                })
            }
            "tailscale_connect" -> {
                embeddedTailscale.start()
                Result.success(buildJsonObject {
                    put("ok", true)
                    put("message", "Connecting Tailscale.")
                })
            }
            "tailscale_disconnect" -> {
                embeddedTailscale.disconnect()
                Result.success(buildJsonObject {
                    put("ok", true)
                    put("message", "Disconnected Tailscale.")
                })
            }
            "tailscale_exit_node" -> {
                val res = setTailscaleExitNodeInternal(arg.trim())
                res.map { msg ->
                    buildJsonObject {
                        put("ok", true)
                        put("message", msg)
                    }
                }
            }
            "free_memory" -> {
                val res = handleRootMaintenance("kill_background", null)
                res.map { msg ->
                    val h = _uiState.value.systemHealth
                    buildJsonObject {
                        put("ok", true)
                        put("message", msg)
                        put("memAvailableMb", h.memAvailableMb)
                        put("memTotalMb", h.memTotalMb)
                    }
                }
            }
            else -> Result.failure(IllegalArgumentException("Unknown device_network action '$action'"))
        }
    }

    private suspend fun playInAppForHarness(app: String, query: String, mode: String): DeepLinkLaunchResult {
        val installed = _uiState.value.installedApps
        val resolved = BuiltInAppDirectory.resolveAppActionUri(app, query, mode, installed)
            .getOrElse { err ->
                return DeepLinkLaunchResult(ok = false, message = err.message ?: "Failed to resolve app action")
            }
        val (uri, pkg) = resolved
        return if (uri.isBlank()) {
            deepLinkExecutor.launchApp(app, installed)
        } else {
            deepLinkExecutor.openDeepLink(uri = uri, packageName = pkg, installed = installed)
        }
    }

    private suspend fun callWebhookForHarness(name: String, payload: String): com.xtreamtv.launcher.data.harness.WebhookExecutionResult {
        val now = buildNowPlaying(_uiState.value)
        val ctx = mapOf(
            "channel" to now.title,
            "show" to now.subtitle
        )
        return webhookStore.execute(name, payload, ctx)
    }

    private fun automationToJsonObject(r: WatchAutomationRule): JsonObject = buildJsonObject {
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
    }

    private suspend fun handleWatchAutomationForHarness(
        action: String,
        ruleId: String,
        name: String,
        triggerType: String,
        cronExpr: String,
        intervalMinutes: Int?,
        teamOrLeague: String,
        pointMargin: Int?,
        actionType: String,
        actionArg: String,
        oneShot: Boolean?
    ): Result<JsonObject> {
        return when (action.trim().lowercase()) {
            "list" -> {
                val all = watchAutomationStore.listAll()
                Result.success(buildJsonObject {
                    put("ok", true)
                    put("count", all.size)
                    put("rules", buildJsonArray { all.forEach { add(automationToJsonObject(it)) } })
                })
            }
            "create" -> {
                val cleanName = name.ifBlank {
                    when (triggerType.lowercase()) {
                        "cron" -> "Cron $cronExpr"
                        "heartbeat" -> "Heartbeat ${intervalMinutes ?: 30}m"
                        "close_game" -> "Close Game ${teamOrLeague.ifBlank { "Alert" }}"
                        "commercial_end" -> "Commercial Break End"
                        "game_start" -> "Game Start ${teamOrLeague.ifBlank { "Alert" }}"
                        else -> "Watch Rule"
                    }
                }
                val res = watchAutomationStore.upsert(
                    name = cleanName,
                    triggerType = triggerType,
                    actionType = actionType.ifBlank { "notify" },
                    actionArg = actionArg,
                    cronExpr = cronExpr,
                    intervalMinutes = intervalMinutes ?: 30,
                    teamOrLeague = teamOrLeague,
                    pointMargin = pointMargin ?: 6,
                    oneShot = oneShot ?: (triggerType.lowercase() == "commercial_end"),
                    id = ruleId.takeIf { it.isNotBlank() }
                )
                refreshAutomationAndWebhookCounts()
                res.map { r ->
                    buildJsonObject {
                        put("ok", true)
                        put("message", "Saved automation '${r.name}' (${r.triggerType} → ${r.actionType}).")
                        put("rule", automationToJsonObject(r))
                    }
                }
            }
            "delete" -> {
                val target = ruleId.ifBlank { name }
                val deleted = watchAutomationStore.delete(target)
                refreshAutomationAndWebhookCounts()
                if (deleted) {
                    Result.success(buildJsonObject {
                        put("ok", true)
                        put("message", "Deleted automation '$target'.")
                    })
                } else {
                    Result.failure(IllegalArgumentException("No automation matched '$target'."))
                }
            }
            "toggle" -> {
                val target = ruleId.ifBlank { name }
                val existing = watchAutomationStore.findMatching(target)
                    ?: return Result.failure(IllegalArgumentException("No automation matched '$target'."))
                val updated = watchAutomationStore.setEnabled(existing.id, !existing.enabled)
                    ?: return Result.failure(IllegalStateException("Could not toggle '$target'."))
                Result.success(buildJsonObject {
                    put("ok", true)
                    put("message", "${updated.name} is now ${if (updated.enabled) "enabled" else "disabled"}.")
                    put("rule", automationToJsonObject(updated))
                })
            }
            "run_now" -> {
                val target = ruleId.ifBlank { name }
                val msg = runWatchAutomationByIdOrName(target).getOrElse { return Result.failure(it) }
                Result.success(buildJsonObject {
                    put("ok", true)
                    put("message", msg)
                })
            }
            else -> Result.failure(IllegalArgumentException("Unknown watch_automation action '$action'"))
        }
    }

    private suspend fun runWatchAutomationByIdOrName(idOrName: String): Result<String> {
        val rule = watchAutomationStore.findMatching(idOrName)
            ?: return Result.failure(IllegalArgumentException("No automation matched '$idOrName'."))
        return Result.success(executeWatchAutomationRule(rule, "Manually triggered '${rule.name}'."))
    }

    private suspend fun executeWatchAutomationRule(
        rule: WatchAutomationRule,
        reason: String,
        matchedGame: LiveSportsGame? = null
    ): String {
        if (!runningAutomationIds.add(rule.id)) {
            return "Automation '${rule.name}' is already running."
        }
        return try {
            val summary = when (rule.actionType) {
                "notify" -> {
                    val msg = rule.actionArg.ifBlank { reason }
                    showTemporaryBanner(msg, durationMs = 6_000L)
                    speakAlertIfConfigured(msg)
                    "Notified: $msg"
                }
                "tune_channel" -> {
                    val q = rule.actionArg.trim().lowercase()
                    val ch = _uiState.value.liveChannels.firstOrNull {
                        it.number.equals(q, ignoreCase = true) ||
                            it.name.equals(q, ignoreCase = true) ||
                            it.name.lowercase().contains(q)
                    }
                    if (ch != null) {
                        playLiveChannel(ch)
                        "Tuned ${ch.name}"
                    } else {
                        "No channel matched '${rule.actionArg}'"
                    }
                }
                "tune_game" -> {
                    val game = matchedGame ?: sportsRepository.getGamesFast(
                        league = "all",
                        teamQuery = rule.actionArg.ifBlank { rule.teamOrLeague },
                        liveOnly = true
                    ).firstOrNull()
                    if (game != null) {
                        openSportsGame(game)
                        "Opened ${SportsEpgEnricher.formatTickerPill(game)}"
                    } else {
                        "No matching live game to tune."
                    }
                }
                "run_routine" -> {
                    runRoutineForHarness(rule.actionArg).message
                }
                "call_webhook" -> {
                    callWebhookForHarness(rule.actionArg, reason).message
                }
                "ask_assistant" -> {
                    val prompt = rule.actionArg.ifBlank { reason }
                    val reply = assistantHarness.handleTextTurn(prompt, synthesizeTts = false, includeScreen = false)
                    showTemporaryBanner("${rule.name}: ${reply.reply}", durationMs = 6_000L)
                    reply.reply.take(180)
                }
                "curate_tonight" -> {
                    val res = curateTonightForApi(rule.actionArg, force = true)
                    showTemporaryBanner("For You: ${res.headline}", durationMs = 6_000L)
                    "Curated ${res.picks.size} picks (${res.source})"
                }
                else -> reason
            }
            watchAutomationStore.recordFired(rule.id, System.currentTimeMillis(), summary)
            summary
        } finally {
            runningAutomationIds.remove(rule.id)
        }
    }

    private suspend fun speakAlertIfConfigured(alertText: String) {
        val s = _uiState.value.settings
        if (s.assistantTtsModel.equals(LocalTtsManager.LOCAL_MODEL_ID, ignoreCase = true)) {
            if (localTts.refreshState() is LocalTtsState.Ready) {
                localTts.synthesizeToWav(alertText).onSuccess { wav ->
                    assistantAudioPlayer.playAudio(wav, extension = "wav")
                }
            }
        } else if (s.assistantTtsModel.equals(SYSTEM_MODEL_ID, ignoreCase = true)) {
            val wavRes = systemTts.synthesizeToWav(alertText, s.assistantTtsVoice)
            if (wavRes.isSuccess) {
                assistantAudioPlayer.playAudio(wavRes.getOrThrow(), extension = "wav")
            } else {
                systemTts.speakDirect(alertText, s.assistantTtsVoice)
            }
        } else if (s.assistantTtsModel.isNotBlank() && s.assistantBaseUrl.isNotBlank()) {
            val mp3 = assistantClient.synthesizeSpeech(
                baseUrl = s.assistantBaseUrl,
                apiKey = s.assistantApiKey,
                model = s.assistantTtsModel,
                voice = s.assistantTtsVoice,
                text = alertText
            ).getOrNull()
            if (mp3 != null) {
                assistantAudioPlayer.playAudio(mp3, extension = "mp3")
            }
        }
    }

    private fun buildAmbientContextLine(): String {
        val state = _uiState.value
        val nowMs = System.currentTimeMillis()
        val lines = mutableListOf<String>()

        val liveTarget = state.fullscreenPlayback as? FullscreenPlaybackTarget.Live
        if (liveTarget != null) {
            val parts = mutableListOf<String>()
            liveTarget.channel.currentProgram?.let { prog ->
                val rem = prog.remainingMinutes(nowMs)
                if (rem > 0) parts.add("${rem}m left")
            }
            if (state.settings.liveTimeshiftEnabled) parts.add("Timeshift on")
            parts.add(
                when {
                    state.aiCcEnabled -> "Subtitles on"
                    state.settings.aiCcAlwaysListen -> "AI CC listening (subtitles hidden)"
                    else -> "AI CC off"
                }
            )
            if (parts.isNotEmpty()) lines.add("Playback: ${parts.joinToString(" · ")}")
            state.sportsByChannelId[liveTarget.channel.streamId]?.let { badge ->
                val detail = badge.game.statusDetail.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                lines.add("Game: ${badge.scoreText}$detail")
            }
        }

        val crumb = sessionHistory.recentChannelsBreadcrumb(maxItems = 4, minDwellMs = 15_000L)
        if (crumb.isNotBlank()) {
            lines.add("Recent: $crumb")
        }

        val flags = mutableListOf<String>()
        if (state.inCommercialBreak) flags.add("In commercial")
        if (state.settings.smartAudioProfile != SmartAudioProfile.OFF) {
            flags.add("Audio: ${state.settings.smartAudioProfile.label.substringBefore(" (")}")
        }
        val timerEnd = sleepTimerEndsAtMs
        if (timerEnd != null && timerEnd > nowMs) {
            val minsLeft = ((timerEnd - nowMs) + 59_999L) / 60_000L
            flags.add("Sleep: ${minsLeft}m")
        }
        if (state.pinnedScoreGames.isNotEmpty()) {
            val pinned = state.pinnedScoreGames.joinToString(", ") { "${it.awayAbbrev}-${it.homeAbbrev}" }
            flags.add("Pinned: $pinned")
        }
        if (flags.isNotEmpty()) {
            lines.add("State: ${flags.joinToString(" · ")}")
        }
        return lines.joinToString("\n")
    }

    private fun recallHistoryForHarness(kind: String, query: String, minutes: Int): Result<JsonObject> {
        val nowMs = System.currentTimeMillis()
        return when (kind.trim().lowercase()) {
            "quote" -> {
                val hits = CaptionTranscriptBuffer.searchAcrossChannels(
                    query = query,
                    windowMinutes = minutes.coerceIn(5, 60),
                    limit = 8,
                    nowMs = nowMs
                )
                Result.success(buildJsonObject {
                    put("ok", true)
                    put("kind", "quote")
                    put("query", query)
                    put("count", hits.size)
                    put("hits", buildJsonArray {
                        hits.forEach { h ->
                            val minsAgo = ((nowMs - h.timestampMs) / 60_000L).coerceAtLeast(0L)
                            add(buildJsonObject {
                                put("streamId", h.streamId)
                                put("channelName", h.channelName.ifBlank { "Unknown" })
                                put("showTitle", h.showTitle)
                                put("minutesAgo", minsAgo)
                                put("text", h.text)
                            })
                        }
                    })
                })
            }
            "channels" -> {
                val visits = sessionHistory.recentChannelVisits(windowMinutes = minutes.coerceIn(5, 360), limit = 12)
                Result.success(buildJsonObject {
                    put("ok", true)
                    put("kind", "channels")
                    put("count", visits.size)
                    put("visits", buildJsonArray {
                        visits.forEach { v ->
                            val minsAgo = if (v.endedAtMs == 0L) 0L else ((nowMs - v.endedAtMs) / 60_000L).coerceAtLeast(1L)
                            add(buildJsonObject {
                                put("streamId", v.streamId)
                                put("channelName", v.channelName)
                                put("channelNumber", v.channelNumber)
                                put("showTitle", v.showTitle)
                                put("dwellSeconds", v.dwellMs(nowMs) / 1_000L)
                                put("minutesAgo", minsAgo)
                            })
                        }
                    })
                })
            }
            "interactions" -> {
                val events = sessionHistory.recentInteractions(
                    windowMinutes = minutes.coerceIn(5, 360),
                    query = query,
                    limit = 15
                )
                Result.success(buildJsonObject {
                    put("ok", true)
                    put("kind", "interactions")
                    put("count", events.size)
                    put("events", buildJsonArray {
                        events.forEach { e ->
                            val minsAgo = ((nowMs - e.timestampMs) / 60_000L).coerceAtLeast(0L)
                            add(buildJsonObject {
                                put("kind", e.kind)
                                put("title", e.title)
                                put("detail", e.detail)
                                put("minutesAgo", minsAgo)
                            })
                        }
                    })
                })
            }
            else -> Result.failure(IllegalArgumentException("Unknown history kind '$kind' (use quote, channels, or interactions)"))
        }
    }

    private fun formatTimeShort(ms: Long): String {
        val totalSec = (ms / 1_000L).coerceAtLeast(0L)
        val hrs = totalSec / 3_600L
        val mins = (totalSec % 3_600L) / 60L
        val secs = totalSec % 60L
        return if (hrs > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", hrs, mins, secs)
        else String.format(java.util.Locale.US, "%d:%02d", mins, secs)
    }

    private fun startAutomationHeartbeat() {
        automationHeartbeatJob?.cancel()
        automationHeartbeatJob = viewModelScope.launch {
            while (true) {
                delay(30_000L)
                if (!watchAutomationStore.hasEnabledRules()) continue
                val nowMs = System.currentTimeMillis()
                val games = _uiState.value.sportsGames
                val currentLiveIds = games.filter { it.state.equals("in", ignoreCase = true) }.map { it.id }.toSet()
                val snapshotSeen = seenLiveGameIds.toSet()
                seenLiveGameIds.addAll(currentLiveIds)
                val rules = watchAutomationStore.listAll().filter { it.enabled }
                for (rule in rules) {
                    when (rule.triggerType) {
                        "cron" -> if (WatchTriggerEvaluator.isCronDue(rule, nowMs)) {
                            executeWatchAutomationRule(rule, "Scheduled cron '${rule.name}' fired.")
                        }
                        "heartbeat" -> if (WatchTriggerEvaluator.isHeartbeatDue(rule, nowMs)) {
                            executeWatchAutomationRule(rule, "Heartbeat '${rule.name}' fired.")
                        }
                        "close_game" -> WatchTriggerEvaluator.findMatchingCloseGame(rule, games, nowMs)?.let { game ->
                            val scoreLine = SportsEpgEnricher.formatTickerPill(game)
                            executeWatchAutomationRule(rule, "Close game: $scoreLine", matchedGame = game)
                        }
                        "game_start" -> if (snapshotSeen.isNotEmpty()) {
                            WatchTriggerEvaluator.findNewlyStartedGame(rule, games, snapshotSeen)?.let { game ->
                                val line = "${game.awayTeam} vs ${game.homeTeam} just started!"
                                executeWatchAutomationRule(rule, line, matchedGame = game)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun startReminderTicker() {
        reminderTickerJob?.cancel()
        reminderTickerJob = viewModelScope.launch {
            while (true) {
                delay(15_000L)
                val due = reminderStore.dueReminders()
                val next = due.firstOrNull() ?: continue
                val fired = reminderStore.markFired(next.id) ?: continue
                _uiState.update { it.copy(activeReminderAlert = fired) }
                val s = _uiState.value.settings
                val alertText = "Reminder: ${fired.showTitle} is starting soon on ${fired.channelName}."
                if (s.assistantTtsModel.equals(LocalTtsManager.LOCAL_MODEL_ID, ignoreCase = true)) {
                    if (localTts.refreshState() is LocalTtsState.Ready) {
                        localTts.synthesizeToWav(alertText).onSuccess { wav ->
                            assistantAudioPlayer.playAudio(wav, extension = "wav")
                        }
                    }
                } else if (s.assistantTtsModel.equals(SYSTEM_MODEL_ID, ignoreCase = true)) {
                    val wavRes = systemTts.synthesizeToWav(alertText, s.assistantTtsVoice)
                    if (wavRes.isSuccess) {
                        assistantAudioPlayer.playAudio(wavRes.getOrThrow(), extension = "wav")
                    } else {
                        systemTts.speakDirect(alertText, s.assistantTtsVoice)
                    }
                } else if (s.assistantTtsModel.isNotBlank() && s.assistantBaseUrl.isNotBlank()) {
                    val mp3 = assistantClient.synthesizeSpeech(
                        baseUrl = s.assistantBaseUrl,
                        apiKey = s.assistantApiKey,
                        model = s.assistantTtsModel,
                        voice = s.assistantTtsVoice,
                        text = alertText
                    ).getOrNull()
                    if (mp3 != null) {
                        assistantAudioPlayer.playAudio(mp3, extension = "mp3")
                    }
                }
            }
        }
    }

    fun openHomeLauncherSettings() {
        val ctx = getApplication<Application>()
        val candidates = listOf(
            Settings.ACTION_HOME_SETTINGS,
            Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS,
            Settings.ACTION_SETTINGS
        )
        for (action in candidates) {
            val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            val ok = runCatching { ctx.startActivity(intent); true }.getOrDefault(false)
            if (ok) return
        }
        showTemporaryBanner("Open Settings > Apps > Default apps > Home app to set as default.")
    }

    fun showBannerMessage(message: String) {
        showTemporaryBanner(message)
    }

    fun dismissBanner() {
        bannerAutoHideJob?.cancel()
        _uiState.update { it.copy(statusBannerMessage = null) }
    }

    private fun showTemporaryBanner(message: String, durationMs: Long = 3_200L) {
        bannerAutoHideJob?.cancel()
        _uiState.update { it.copy(statusBannerMessage = message) }
        bannerAutoHideJob = viewModelScope.launch {
            delay(durationMs)
            _uiState.update { if (it.statusBannerMessage == message) it.copy(statusBannerMessage = null) else it }
        }
    }

    private fun rebuildRows(
        liveCategories: List<MediaCategory>,
        channelsByCategoryId: Map<String, List<LiveChannel>>,
        favoritesCount: Int,
        continueWatchingCount: Int,
        moviesCount: Int,
        seriesCount: Int,
        appsCount: Int,
        settings: LauncherSettings
    ): List<HomeRowConfig> = HomeRowManager.buildOrderedRows(
        liveCategories = liveCategories,
        channelsByCategoryId = channelsByCategoryId,
        favoritesCount = favoritesCount,
        continueWatchingCount = continueWatchingCount,
        moviesCount = moviesCount,
        seriesCount = seriesCount,
        appsCount = appsCount,
        savedOrder = settings.rowOrder,
        hiddenRowIds = settings.hiddenRowIds
    )

    private fun isTailscaleAddress(url: String): Boolean {
        val host = runCatching { URI(XtreamUrlBuilder.normalizeServerUrl(url)).host.orEmpty() }.getOrDefault("")
        return host.startsWith("100.") || host.endsWith(".ts.net", ignoreCase = true)
    }

    private fun movieHistoryKey(streamId: String): String = "movie_$streamId"
    private fun episodeHistoryKey(episodeId: String): String = "episode_$episodeId"
    private fun catchUpHistoryKey(streamId: String, programId: String): String = "catchup_${streamId}_$programId"

    private fun castFriendlyName(): String {
        val raw = _uiState.value.settings.sidebarName.trim()
        return if (raw.isBlank() || raw.equals("xtream", ignoreCase = true)) "Xtream TV" else raw
    }

    suspend fun startCastPlayback(
        url: String,
        title: String = "",
        source: String = "Web Cast",
        positionSec: Double = 0.0,
        forcePlayer: Boolean = false
    ): CastActionResult = castCoordinator.startCastPlayback(url, title, source, positionSec, forcePlayer)

    fun stopCasting() = castCoordinator.stopCasting()

    fun setActivePlaybackPaused(paused: Boolean) {
        activePlaybackPaused = paused
        _uiState.update {
            it.copy(
                pendingPlayWhenReady = !paused,
                pendingPlayWhenReadyNonce = it.pendingPlayWhenReadyNonce + 1
            )
        }
    }

    fun setBouncePair(channelAId: String?, channelBId: String?, autoFlip: Boolean? = null): BounceStatusSnapshot =
        quickSwitchCoordinator.setBouncePair(channelAId, channelBId, autoFlip)

    fun pinCurrentAsBounceChannel(slot: String = "auto"): Pair<Boolean, String> =
        quickSwitchCoordinator.pinCurrentAsBounceChannel(slot)

    fun flipBounceChannel(): Pair<Boolean, String> =
        quickSwitchCoordinator.flipBounceChannel()

    fun clearBouncePair() = quickSwitchCoordinator.clearBouncePair()

    fun getSpeedDialChannels(): List<WebChannelSummary> =
        quickSwitchCoordinator.getSpeedDialChannels()

    fun setSpeedDialIds(streamIds: List<String>): List<WebChannelSummary> =
        quickSwitchCoordinator.setSpeedDialIds(streamIds)

    fun tuneLiveChannelByNumber(rawNumber: String): Pair<Boolean, String> =
        quickSwitchCoordinator.tuneLiveChannelByNumber(rawNumber)

    private fun getLiveTranscriptPayload(minutes: Int = 30, limit: Int = 120): LiveTranscriptSnapshot {
        val st = _uiState.value
        val curLive = (st.fullscreenPlayback as? FullscreenPlaybackTarget.Live)?.channel
        val entries = CaptionTranscriptBuffer.recentEntries(windowSec = minutes.coerceIn(1, 60) * 60)
            .takeLast(limit.coerceIn(10, 200))
        return LiveTranscriptSnapshot(
            aiCcListening = isAiCcListening(st),
            partial = CaptionTranscriptBuffer.currentPartial(),
            activeStreamId = curLive?.streamId.orEmpty(),
            activeChannelName = curLive?.name.orEmpty(),
            lines = entries.map { e ->
                LiveTranscriptLine(
                    timestampMs = e.timestampMs,
                    text = e.text,
                    streamId = e.streamId,
                    channelName = e.channelName,
                    showTitle = e.showTitle,
                    mediaPosMs = e.mediaPosMs
                )
            }
        )
    }

    override fun onCleared() {
        super.onCleared()
        dwellPreviewJob?.cancel()
        refreshJob?.cancel()
        epgCoordinator.cancelFlush()
        bannerAutoHideJob?.cancel()
        autoTuneJob?.cancel()
        travelFallbackJob?.cancel()
        reminderTickerJob?.cancel()
        automationHeartbeatJob?.cancel()
        sportsRefreshJob?.cancel()
        backgroundAiPreGenJob?.cancel()
        sleepTimerJob?.cancel()
        instantReplayRestoreJob?.cancel()
        quickSwitchCoordinator.cancelReminders()
        voiceRecorder.cancel()
        systemStt.cancel()
        assistantSpeakJob?.cancel()
        assistantSpeakJob = null
        assistantAudioPlayer.stop()
        localTts.releaseRuntime()
        localLlm.releaseRuntime()
        LocalSttTranscriber.releaseWarm()
        systemTts.release()
        buttonRemapper.stop()
        if (networkCallbackRegistered) {
            val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            runCatching { cm?.unregisterNetworkCallback(networkCallback) }
            networkCallbackRegistered = false
        }
        webSettingsServer.stop()
        RemoteAudioStreamHub.stopNow()
        castCoordinator.shutdown()
        embeddedTailscale.disconnect()
    }

    companion object {
        private const val TAG = "XtreamLauncher"
        private const val BACKGROUND_TEARDOWN_DEBOUNCE_MS = 20_000L
        private const val BACKGROUND_AI_POLL_INTERVAL_MS = 30_000L
        private const val BACKGROUND_AI_INITIAL_DELAY_MS = 90_000L
        private const val BACKGROUND_AI_REFRESH_INTERVAL_MS = 7 * 60_000L
        private const val BACKGROUND_AI_CACHE_MAX_AGE_MS = 10 * 60_000L
        private const val BACKGROUND_AI_FALLBACK_TTL_MS = 90_000L
        private val curatorMajorNetworkRegex = Regex(
            """\b(ESPN|FS1|FS2|FOX\s*SPORTS|TNT|TBS|CBS|NBC|FOX|ABC|NFL|NBA|MLB|NHL|HBO|USA|PARAMOUNT|SHOWTIME|PEACOCK|TRU\s*TV|UNIVERSAL|UFC|GOLF|TENNIS|MLS|BEIN|SEC|BIG\s*TEN|BTN|ACC|YES|NESN|MSG|MARQUEE|BALLY|FANDUEL|SNY)\b""",
            RegexOption.IGNORE_CASE
        )
    }
}
