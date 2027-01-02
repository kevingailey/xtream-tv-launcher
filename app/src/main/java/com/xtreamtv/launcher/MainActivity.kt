package com.xtreamtv.launcher

import android.os.Bundle
import android.os.SystemClock
import android.view.KeyCharacterMap
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.xtreamtv.launcher.data.assistant.LocalTtsManager
import com.xtreamtv.launcher.data.captions.AiCaptionModelManager
import com.xtreamtv.launcher.data.captions.CaptionEnginePool
import com.xtreamtv.launcher.data.captions.ModelDownloadState
import com.xtreamtv.launcher.data.player.VideoFrameGrabber
import com.xtreamtv.launcher.data.player.VideoFrameRingBuffer
import kotlinx.coroutines.launch
import com.xtreamtv.launcher.ui.LauncherViewModel
import com.xtreamtv.launcher.ui.RemoteUiEvent
import com.xtreamtv.launcher.ui.components.ReminderAlertBanner
import com.xtreamtv.launcher.ui.screens.CaptivePortalOverlay
import com.xtreamtv.launcher.ui.screens.CatchUpOverlay
import com.xtreamtv.launcher.ui.screens.CustomizeRowsOverlay
import com.xtreamtv.launcher.ui.screens.FullscreenPlayerOverlay
import com.xtreamtv.launcher.ui.screens.LauncherHomeScreen
import com.xtreamtv.launcher.ui.screens.MediaDetailsOverlay
import com.xtreamtv.launcher.ui.screens.TonightCuratorOverlay
import com.xtreamtv.launcher.ui.screens.SettingsOverlay
import com.xtreamtv.launcher.ui.screens.TailscaleOverlay
import com.xtreamtv.launcher.ui.screens.VoiceAssistantOverlay
import com.xtreamtv.launcher.ui.screens.WifiOverlay
import com.xtreamtv.launcher.ui.theme.XtreamTvLauncherTheme

class MainActivity : ComponentActivity() {

    private val viewModel: LauncherViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val lifecycleOwner = LocalLifecycleOwner.current
            val aiModelManager = remember { AiCaptionModelManager.forContext(applicationContext) }
            val selectedAiModel = uiState.settings.aiCaptionModel
            val aiModelState by remember(aiModelManager, selectedAiModel) {
                aiModelManager.stateFor(selectedAiModel)
            }.collectAsState()

            LaunchedEffect(uiState.settings.preloadAiCaptionEngine, selectedAiModel, aiModelState) {
                if (uiState.settings.preloadAiCaptionEngine) {
                    val ready = aiModelState as? ModelDownloadState.Ready ?: return@LaunchedEffect
                    kotlinx.coroutines.delay(8_000L)
                    CaptionEnginePool.preload(ready.paths)
                }
            }

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> viewModel.setForeground(true)
                        Lifecycle.Event.ON_PAUSE -> viewModel.onActivityPaused()
                        Lifecycle.Event.ON_STOP -> viewModel.onActivityStopped()
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            LaunchedEffect(Unit) {
                viewModel.remoteUiEvents.collect { event ->
                    when (event) {
                        is RemoteUiEvent.KeyCode -> {
                            val now = SystemClock.uptimeMillis()
                            dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, event.keyCode, 0))
                            dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, event.keyCode, 0))
                        }
                        RemoteUiEvent.Back -> {
                            onBackPressedDispatcher.onBackPressed()
                        }
                        is RemoteUiEvent.TypeText -> {
                            val kcm = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD)
                            val events = kcm.getEvents(event.text.toCharArray())
                            events?.forEach { dispatchKeyEvent(it) }
                        }
                    }
                }
            }

            LaunchedEffect(uiState.fullscreenPlayback != null) {
                if (uiState.fullscreenPlayback != null) {
                    Coil.imageLoader(applicationContext).memoryCache?.clear()
                }
            }

            XtreamTvLauncherTheme(tintColor = uiState.settings.tintColor) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (uiState.fullscreenPlayback == null) {
                        LauncherHomeScreen(
                        state = uiState,
                        loadAppArtwork = viewModel::loadAppArtworkInfo,
                        onSelectSection = viewModel::selectNavSection,
                        onSelectLiveCategory = viewModel::selectLiveCategory,
                        onSelectVodCategory = viewModel::selectVodCategory,
                        onSelectSeriesCategory = viewModel::selectSeriesCategory,
                        onSearchQueryChanged = viewModel::updateSearchQuery,
                        onChannelFocused = viewModel::onChannelFocused,
                        onChannelClick = viewModel::playLiveChannel,
                        onRestartShow = viewModel::restartCurrentProgram,
                        onOpenCatchUp = viewModel::openCatchUpOverlay,
                        onPlayCatchUpProgram = viewModel::playCatchUpProgram,
                        onHydrateGuideChannels = viewModel::hydrateGuideChannels,
                        onShowBanner = viewModel::showBannerMessage,
                        onToggleFavorite = viewModel::toggleFavoriteChannel,
                        onMovieFocused = viewModel::onMovieFocused,
                        onMovieClick = viewModel::openMovieDetails,
                        onPlayMovie = { movie -> viewModel.playMovie(movie) },
                        onSeriesFocused = viewModel::onSeriesFocused,
                        onSeriesClick = viewModel::openSeriesDetails,
                        onHistoryFocused = viewModel::onHistoryItemFocused,
                        onHistoryClick = viewModel::resumeHistoryItem,
                        onAppFocused = viewModel::onAppFocused,
                        onAppClick = viewModel::launchApp,
                        onOpenCurator = { viewModel.openCuratorOverlay() },
                        onOpenAssistant = viewModel::openAssistantOverlay,
                        onOpenWifi = viewModel::openWifiOverlay,
                        onOpenTailscale = viewModel::openTailscaleOverlay,
                        onOpenCustomizeRows = viewModel::openCustomizeRows,
                        onOpenSettings = viewModel::openSettings,
                        onEnableDemoMode = { viewModel.setDemoMode(true) },
                        onCancelAutoTune = viewModel::cancelPendingAutoTune,
                        onSportsGameClick = viewModel::openSportsGame,
                        onDismissBanner = viewModel::dismissBanner
                    )
                    }

                    uiState.detailsOverlay?.let { details ->
                        MediaDetailsOverlay(
                            overlay = details,
                            onPlayMovie = { movie -> viewModel.playMovie(movie) },
                            onPlayEpisode = { series, ep, list -> viewModel.playEpisode(series, ep, list) },
                            onClose = viewModel::closeDetailsOverlay
                        )
                    }

                    uiState.catchUpOverlay?.let { catchUp ->
                        CatchUpOverlay(
                            overlayState = catchUp,
                            epg = uiState.epgByStreamId[catchUp.channel.streamId],
                            onWatchLive = { ch -> viewModel.playLiveChannel(ch) },
                            onPlayProgram = viewModel::playCatchUpProgram,
                            onClose = viewModel::closeCatchUpOverlay
                        )
                    }

                    uiState.fullscreenPlayback?.let { target ->
                        FullscreenPlayerOverlay(
                            target = target,
                            bufferProfile = uiState.settings.bufferProfile,
                            aiCaptionModel = uiState.settings.aiCaptionModel,
                            aiCcEnabled = uiState.aiCcEnabled,
                            aiCcAlwaysListen = uiState.settings.aiCcAlwaysListen,
                            nativeCcEnabled = uiState.nativeCcEnabled,
                            captionTextColor = uiState.settings.captionTextColor,
                            captionBackgroundStyle = uiState.settings.captionBackgroundStyle,
                            captionPosition = uiState.settings.captionPosition,
                            captionTextSize = uiState.settings.captionTextSize,
                            commercialDetectionEnabled = uiState.settings.commercialDetectionEnabled,
                            autoSkipCommercials = uiState.settings.autoSkipCommercials,
                            autoMuteCommercials = uiState.settings.autoMuteCommercials,
                            smartAudioProfile = uiState.settings.smartAudioProfile,
                            liveTimeshiftEnabled = uiState.settings.liveTimeshiftEnabled,
                            liveChannels = uiState.liveChannels,
                            epgByStreamId = uiState.epgByStreamId,
                            favoriteChannelIds = uiState.settings.favoriteChannelIds,
                            onCycleSmartAudioProfile = viewModel::cycleSmartAudioProfile,
                            onSelectChannelFromMiniGuide = { ch -> viewModel.playLiveChannel(ch) },
                            timeshiftUpstreamUrlProvider = viewModel::buildLiveTimeshiftUpstreamUrl,
                            tailnetProxyProvider = viewModel::currentTailnetProxyAddr,
                            skipCommercialNonce = uiState.skipCommercialNonce,
                            onCommercialStatusChanged = viewModel::reportCommercialStatus,
                            sportsGames = uiState.sportsGames,
                            sportsByChannelId = uiState.sportsByChannelId,
                            activeGameStats = uiState.activeGameStats,
                            isLoadingGameStats = uiState.isLoadingGameStats,
                            onLoadGameStats = viewModel::loadGameStats,
                            activeCrunchTimeAlert = uiState.activeCrunchTimeAlert,
                            liveSportsSwitcherEntries = uiState.liveSportsSwitcherEntries,
                            hasPreviousChannel = uiState.hasPreviousChannel,
                            activeSmartRecap = uiState.activeSmartRecap,
                            isLoadingSmartRecap = uiState.isLoadingSmartRecap,
                            onLoadSmartRecap = { posMs, forceCloud -> viewModel.loadSmartRecap(positionMs = posMs, forceCloud = forceCloud) },
                            pendingSeekPositionMs = uiState.pendingSeekPositionMs,
                            pendingSeekLabel = uiState.pendingSeekLabel,
                            pendingSeekNonce = uiState.pendingSeekNonce,
                            pendingPlayWhenReady = uiState.pendingPlayWhenReady,
                            pendingPlayWhenReadyNonce = uiState.pendingPlayWhenReadyNonce,
                            openSmartRecapNonce = uiState.openSmartRecapNonce,
                            preferredAudioLanguage = uiState.preferredAudioLanguage,
                            preferredSubtitleLanguage = uiState.preferredSubtitleLanguage,
                            trackPrefNonce = uiState.trackPrefNonce,
                            onPlaybackPositionTick = viewModel::updateActivePlaybackPosition,
                            onPlaybackMetaTick = viewModel::updateActivePlaybackMeta,
                            onSeekableChanged = viewModel::updateActivePlaybackSeekable,
                            onJumpToCrunchTimeAlert = viewModel::jumpToCrunchTimeAlert,
                            onDismissCrunchTimeAlert = viewModel::dismissCrunchTimeAlert,
                            onSwitchToSportsEntry = viewModel::switchToSportsEntry,
                            onTunePreviousChannel = viewModel::tunePreviousChannelFromHud,
                            pinnedScoreGames = uiState.pinnedScoreGames,
                            pinnedScoreGameIds = uiState.pinnedScoreGameIds,
                            onTogglePinScoreGame = viewModel::togglePinScoreGame,
                            onClearPinnedScoreGames = viewModel::clearPinnedScoreGames,
                            onSetAiCcEnabled = viewModel::setAiCcEnabled,
                            onSetNativeCcEnabled = viewModel::setNativeCcEnabled,
                            onToggleBufferProfile = viewModel::toggleBufferProfile,
                            tvMutedForRemoteListen = uiState.tvMutedForRemoteListen,
                            bounceChannelAId = uiState.bounceChannelAId,
                            bounceChannelAName = uiState.bounceChannelAName,
                            bounceChannelBId = uiState.bounceChannelBId,
                            bounceChannelBName = uiState.bounceChannelBName,
                            onInstantReplay = { viewModel.triggerInstantReplay() },
                            onFlipBounce = { viewModel.flipBounceChannel() },
                            onPinBounceCurrent = { viewModel.pinCurrentAsBounceChannel("auto") },
                            onTuneAdjacentChannel = viewModel::tuneAdjacentChannel,
                            onRestartCurrentShow = viewModel::restartCurrentProgram,
                            onOpenCatchUp = viewModel::openCatchUpOverlay,
                            onGoLive = { ch -> viewModel.playLiveChannel(ch) },
                            onPlayNextEpisode = { s, ep, list -> viewModel.playEpisode(s, ep, list, resumeOverrideMs = 0L) },
                            onProgressUpdate = viewModel::onPlaybackProgress,
                            onClose = viewModel::closeFullscreenPlayer
                        )
                    }

                    if (uiState.isCuratorOverlayOpen) {
                        TonightCuratorOverlay(
                            result = uiState.curatorResult,
                            isLoading = uiState.isLoadingCurator,
                            selectedMood = uiState.curatorMood,
                            onSelectMood = { mood -> viewModel.refreshCurator(mood = mood, force = false) },
                            onRefresh = { viewModel.refreshCurator(mood = uiState.curatorMood, force = true) },
                            onPlayPick = viewModel::playCuratorPick,
                            onClose = viewModel::closeCuratorOverlay
                        )
                    }

                    if (uiState.isWifiOverlayOpen) {
                        WifiOverlay(
                            wifiState = uiState.wifiState,
                            travelWifiPriority = uiState.settings.travelWifiPriority,
                            diagnosticsReport = uiState.diagnosticsReport,
                            isRunningDiagnostics = uiState.isRunningDiagnostics,
                            onScan = viewModel::scanWifiNetworks,
                            onPermissionGranted = viewModel::scanWifiNetworks,
                            onConnect = viewModel::connectToWifi,
                            onForget = viewModel::forgetWifiNetwork,
                            onOpenCaptivePortal = viewModel::openCaptivePortal,
                            onTryTravelFallback = viewModel::tryTravelWifiFallback,
                            onRunDiagnostics = viewModel::runConnectionDiagnostics,
                            onOpenSystemWifi = viewModel::openSystemWifiSettings,
                            onClose = viewModel::closeWifiOverlay
                        )
                    }

                    uiState.captivePortalUrl?.let { portalUrl ->
                        CaptivePortalOverlay(
                            portalUrl = portalUrl,
                            onRecheck = {
                                viewModel.closeCaptivePortal()
                                viewModel.openWifiOverlay()
                                viewModel.runConnectionDiagnostics()
                            },
                            onOpenInBrowser = { viewModel.openCaptivePortalInBrowser(portalUrl) },
                            onClose = viewModel::closeCaptivePortal
                        )
                    }

                    if (uiState.isTailscaleOverlayOpen) {
                        TailscaleOverlay(
                            state = uiState,
                            onConnectOrSignIn = viewModel::connectEmbeddedTailscale,
                            onRefreshLoginQr = viewModel::refreshTailscaleLoginQr,
                            onLoginWithAuthKey = viewModel::loginTailscaleWithAuthKey,
                            onDisconnect = viewModel::disconnectEmbeddedTailscale,
                            onLogout = viewModel::logoutEmbeddedTailscale,
                            onScanServices = viewModel::scanTailscaleServices,
                            onToggleRemoteAdb = viewModel::setTailscaleRemoteAdb,
                            onRefreshTaildrop = viewModel::refreshTaildropFiles,
                            onClose = viewModel::closeTailscaleOverlay
                        )
                    }

                    if (uiState.isCustomizeRowsOpen) {
                        CustomizeRowsOverlay(
                            rows = uiState.allRows,
                            onMoveUp = viewModel::moveRowUp,
                            onMoveDown = viewModel::moveRowDown,
                            onToggleVisibility = viewModel::toggleRowVisibility,
                            onResetToDefault = viewModel::resetRowCustomization,
                            onClose = viewModel::closeCustomizeRows
                        )
                    }

                    if (uiState.isSettingsOpen) {
                        val coroutineScope = rememberCoroutineScope()
                        SettingsOverlay(
                            state = uiState,
                            onSaveCredentials = viewModel::saveXtreamCredentials,
                            onTestConnection = viewModel::testXtreamConnection,
                            onRefreshNow = { viewModel.refreshCatalog(showLoading = false) },
                            onSaveAccount = { id, label, url, user, pass, enabled ->
                                viewModel.saveXtreamAccount(id, label, url, user, pass, enabled)
                            },
                            onToggleAccountEnabled = viewModel::toggleXtreamAccountEnabled,
                            onDeleteAccount = viewModel::deleteXtreamAccount,
                            onSelectStreamFormat = viewModel::setStreamFormat,
                            onSelectCatchUpFormat = viewModel::setCatchUpFormat,
                            onSelectBufferProfile = viewModel::setBufferProfile,
                            onSelectTintColor = viewModel::setTintColor,
                            onSaveSidebarName = viewModel::setSidebarName,
                            onSelectSidebarIcon = viewModel::setSidebarIcon,
                            onSelectPreviewDwellMs = viewModel::setPreviewDwellMs,
                            onToggleMutePreview = viewModel::setMutePreview,
                            onToggleDemoMode = viewModel::setDemoMode,
                            onToggleAutoStartTailscale = viewModel::setAutoStartTailscale,
                            onToggleBootToLastChannel = viewModel::setBootToLastChannel,
                            onAddTravelWifiSsid = viewModel::addTravelWifiSsid,
                            onClearTravelWifiPriority = viewModel::clearTravelWifiPriority,
                            onRunDiagnostics = viewModel::runConnectionDiagnostics,
                            onClearFavorites = viewModel::clearFavoriteChannels,
                            onSaveAssistantSettings = viewModel::saveAssistantSettings,
                            onFetchAssistantModels = viewModel::fetchAssistantModels,
                            onDownloadLocalTts = viewModel::downloadLocalTtsModel,
                            onDeleteLocalTts = viewModel::deleteLocalTtsModel,
                            onTestLocalTts = viewModel::testLocalTts,
                            onTestSystemTts = viewModel::testSystemTts,
                            onSaveAssistantLocalModelUrl = viewModel::setAssistantLocalModelUrl,
                            onSaveAssistantVisionModel = viewModel::setAssistantVisionModel,
                            onDownloadLocalLlm = { viewModel.downloadLocalLlmModel() },
                            onDeleteLocalLlm = viewModel::deleteLocalLlmModel,
                            onStopLocalLlm = viewModel::stopLocalLlmServer,
                            onTestLocalLlm = viewModel::testLocalLlm,
                            aiCaptionModelState = aiModelState,
                            onSelectAiCaptionModel = viewModel::setAiCaptionModel,
                            onTogglePreloadAiCaptionEngine = viewModel::setPreloadAiCaptionEngine,
                            onToggleAiCcAlwaysListen = viewModel::setAiCcAlwaysListen,
                            onToggleCommercialDetectionEnabled = viewModel::setCommercialDetectionEnabled,
                            onToggleAutoSkipCommercials = viewModel::setAutoSkipCommercials,
                            onToggleAutoMuteCommercials = viewModel::setAutoMuteCommercials,
                            onToggleLiveTimeshiftEnabled = viewModel::setLiveTimeshiftEnabled,
                            onSelectSmartAudioProfile = viewModel::setSmartAudioProfile,
                            onToggleAssistantFeedbackLogging = viewModel::setAssistantFeedbackLogging,
                            onToggleAssistantSmartRouting = viewModel::setAssistantSmartRouting,
                            onSaveOtaConfig = viewModel::setOtaConfig,
                            onCheckOtaUpdate = viewModel::checkOtaUpdate,
                            onInstallOtaUpdate = viewModel::installOtaUpdate,
                            onSaveWebSettingsPin = viewModel::setWebSettingsPin,
                            onSelectCaptionTextColor = viewModel::setCaptionTextColor,
                            onSelectCaptionBackgroundStyle = viewModel::setCaptionBackgroundStyle,
                            onSelectCaptionPosition = viewModel::setCaptionPosition,
                            onSelectCaptionTextSize = viewModel::setCaptionTextSize,
                            onDownloadAiCaptionModel = { coroutineScope.launch { aiModelManager.downloadModels(selectedAiModel) } },
                            onDeleteAiCaptionModel = { coroutineScope.launch { aiModelManager.deleteModels(selectedAiModel) } },
                            onOpenTailscaleLogin = viewModel::openTailscaleOverlay,
                            onOpenCustomizeRows = viewModel::openCustomizeRows,
                            onOpenHomeLauncherSettings = viewModel::openHomeLauncherSettings,
                            onApplyPrivateDns = viewModel::applyPrivateDns,
                            onSelectSwappinessProfile = viewModel::setSwappinessProfile,
                            onToggleButtonRemapEnabled = viewModel::setButtonRemapEnabled,
                            onSelectRemapAction = viewModel::setRemapAction,
                            onKillBackgroundApps = viewModel::killBackgroundApps,
                            onHdmiCecPower = viewModel::hdmiCecPower,
                            onRefreshSystemHealth = viewModel::refreshSystemHealth,
                            onSaveAssistantCustomPrompt = viewModel::setAssistantCustomPrompt,
                            onToggleTrimAmazonAppsOnBoot = viewModel::setTrimAmazonAppsOnBoot,
                            onTrimAmazonNow = viewModel::trimAmazonAppsNow,
                            onDisableAmazonBloat = { viewModel.setAmazonBloatDisabled(true) },
                            onEnableAmazonBloat = { viewModel.setAmazonBloatDisabled(false) },
                            onTurboOptimize = viewModel::runTurboOptimize,
                            onToggleTailscaleRemoteAdb = viewModel::setTailscaleRemoteAdb,
                            onSaveTailscaleExitNode = viewModel::setTailscaleExitNode,
                            onToggleCrunchTimeAlertsEnabled = viewModel::setCrunchTimeAlertsEnabled,
                            onClose = viewModel::closeSettings
                        )
                    }

                    if (uiState.isAssistantOverlayOpen) {
                        VoiceAssistantOverlay(
                            assistantState = uiState.assistantState,
                            reminders = uiState.showReminders,
                            onToggleListening = viewModel::toggleVoiceListening,
                            onAskText = { txt -> viewModel.askAssistantText(txt, speakOnTv = true) },
                            onClearHistory = viewModel::clearAssistantHistory,
                            onDeleteReminder = { id -> viewModel.deleteShowReminder(id) },
                            onClose = viewModel::closeAssistantOverlay
                        )
                    }

                    uiState.activeReminderAlert?.let { alert ->
                        ReminderAlertBanner(
                            reminder = alert,
                            onTuneNow = { viewModel.tuneReminderChannel(alert) },
                            onDismiss = viewModel::dismissReminderAlert
                        )
                    }
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN &&
            (event.keyCode == KeyEvent.KEYCODE_VOICE_ASSIST || event.keyCode == KeyEvent.KEYCODE_ASSIST)
        ) {
            viewModel.openAssistantOverlay()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        val shouldTrimLight = level >= TRIM_MEMORY_UI_HIDDEN || level >= TRIM_MEMORY_RUNNING_LOW
        val shouldTrimSevere = level >= TRIM_MEMORY_UI_HIDDEN || level >= TRIM_MEMORY_RUNNING_CRITICAL
        if (shouldTrimLight) {
            Coil.imageLoader(applicationContext).memoryCache?.clear()
            viewModel.onTrimMemoryPressure(severe = shouldTrimSevere)
        }
        if (level >= TRIM_MEMORY_RUNNING_CRITICAL && viewModel.uiState.value.fullscreenPlayback == null) {
            CaptionEnginePool.releaseAll()
            LocalTtsManager.forContext(applicationContext).releaseRuntime()
        }
    }

    override fun onDestroy() {
        VideoFrameRingBuffer.clear()
        VideoFrameGrabber.releaseCachedBitmap()
        CaptionEnginePool.releaseAll()
        LocalTtsManager.forContext(applicationContext).releaseRuntime()
        super.onDestroy()
    }
}
