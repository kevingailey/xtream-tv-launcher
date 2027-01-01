package com.xtreamtv.launcher.ui.screens

import android.content.Context
import android.view.KeyEvent
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import com.xtreamtv.launcher.ui.components.TvLivePill
import com.xtreamtv.launcher.ui.components.TvSlimProgressBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.scte35.SpliceInsertCommand
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.xtreamtv.launcher.data.audio.SmartAudioProcessor
import com.xtreamtv.launcher.data.captions.AiCaptionModelManager
import com.xtreamtv.launcher.data.captions.CaptionAudioTapProcessor
import com.xtreamtv.launcher.data.captions.CaptionEnginePool
import com.xtreamtv.launcher.data.captions.CaptionTimelineCache
import com.xtreamtv.launcher.data.captions.CaptionTranscriptBuffer
import com.xtreamtv.launcher.data.captions.HighlightDetector
import com.xtreamtv.launcher.data.captions.HighlightKind
import com.xtreamtv.launcher.data.captions.HighlightTimelineCache
import com.xtreamtv.launcher.data.captions.TimelineHighlight
import com.xtreamtv.launcher.data.harness.XRayContextResult
import com.xtreamtv.launcher.data.captions.CommercialDetector
import com.xtreamtv.launcher.data.captions.CommercialSpan
import com.xtreamtv.launcher.data.captions.CommercialTimelineCache
import com.xtreamtv.launcher.data.captions.ModelDownloadState
import com.xtreamtv.launcher.data.player.LiveTimeshiftServer
import com.xtreamtv.launcher.data.player.VideoFrameGrabber
import java.util.concurrent.atomic.AtomicLong
import com.xtreamtv.launcher.data.captions.OnDeviceCaptionEngine
import com.xtreamtv.launcher.data.harness.CatchMeUpResult
import com.xtreamtv.launcher.data.harness.ChannelSportsBadge
import com.xtreamtv.launcher.data.harness.CrunchTimeAlert
import com.xtreamtv.launcher.data.harness.GameStatsSummary
import com.xtreamtv.launcher.data.harness.LiveSportsChannelEntry
import com.xtreamtv.launcher.data.harness.LiveSportsGame
import com.xtreamtv.launcher.data.harness.MatchedPlayingGame
import com.xtreamtv.launcher.data.harness.SportsEpgEnricher
import com.xtreamtv.launcher.data.harness.SportsStatLeader
import com.xtreamtv.launcher.data.model.AiCaptionModel
import com.xtreamtv.launcher.data.model.BufferProfile
import com.xtreamtv.launcher.data.model.CaptionBackgroundStyle
import com.xtreamtv.launcher.data.model.CaptionPosition
import com.xtreamtv.launcher.data.model.CaptionTextColor
import com.xtreamtv.launcher.data.model.CaptionTextSize
import com.xtreamtv.launcher.data.model.ChannelEpgData
import com.xtreamtv.launcher.data.model.FullscreenPlaybackTarget
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.SeriesEpisode
import com.xtreamtv.launcher.data.model.SmartAudioProfile
import com.xtreamtv.launcher.data.model.VodSeries
import com.xtreamtv.launcher.data.xtream.XtreamApi
import com.xtreamtv.launcher.ui.theme.TvColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FullscreenPlayerOverlay(
    target: FullscreenPlaybackTarget,
    bufferProfile: BufferProfile = BufferProfile.FAST_ZAP,
    aiCaptionModel: AiCaptionModel = AiCaptionModel.KROKO_65M,
    aiCcEnabled: Boolean = false,
    aiCcAlwaysListen: Boolean = true,
    nativeCcEnabled: Boolean = false,
    captionTextColor: CaptionTextColor = CaptionTextColor.WHITE,
    captionBackgroundStyle: CaptionBackgroundStyle = CaptionBackgroundStyle.SEMI_BLACK,
    captionPosition: CaptionPosition = CaptionPosition.BOTTOM,
    captionTextSize: CaptionTextSize = CaptionTextSize.MEDIUM,
    commercialDetectionEnabled: Boolean = true,
    autoSkipCommercials: Boolean = false,
    autoMuteCommercials: Boolean = false,
    smartAudioProfile: SmartAudioProfile = SmartAudioProfile.SMART_TV_2_1,
    liveTimeshiftEnabled: Boolean = true,
    liveChannels: List<LiveChannel> = emptyList(),
    epgByStreamId: Map<String, ChannelEpgData> = emptyMap(),
    favoriteChannelIds: Set<String> = emptySet(),
    onCycleSmartAudioProfile: () -> Unit = {},
    onSelectChannelFromMiniGuide: (LiveChannel) -> Unit = {},
    timeshiftUpstreamUrlProvider: (LiveChannel) -> String = { "" },
    tailnetProxyProvider: () -> String? = { null },
    skipCommercialNonce: Int = 0,
    onCommercialStatusChanged: (inCommercial: Boolean, spanCount: Int) -> Unit = { _, _ -> },
    sportsGames: List<LiveSportsGame> = emptyList(),
    sportsByChannelId: Map<String, ChannelSportsBadge> = emptyMap(),
    activeGameStats: GameStatsSummary? = null,
    isLoadingGameStats: Boolean = false,
    onLoadGameStats: (LiveSportsGame, Boolean) -> Unit = { _, _ -> },
    activeCrunchTimeAlert: CrunchTimeAlert? = null,
    liveSportsSwitcherEntries: List<LiveSportsChannelEntry> = emptyList(),
    hasPreviousChannel: Boolean = false,
    activeSmartRecap: CatchMeUpResult? = null,
    isLoadingSmartRecap: Boolean = false,
    onLoadSmartRecap: (Long, Boolean) -> Unit = { _, _ -> },
    pendingSeekPositionMs: Long = -1L,
    pendingSeekLabel: String? = null,
    pendingSeekNonce: Int = 0,
    pendingPlayWhenReady: Boolean? = null,
    pendingPlayWhenReadyNonce: Int = 0,
    openSmartRecapNonce: Int = 0,
    preferredAudioLanguage: String = "",
    preferredSubtitleLanguage: String = "",
    trackPrefNonce: Int = 0,
    onPlaybackPositionTick: (Long) -> Unit = {},
    onPlaybackMetaTick: (positionMs: Long, durationMs: Long, isPaused: Boolean) -> Unit = { _, _, _ -> },
    onSeekableChanged: (Boolean) -> Unit = {},
    onJumpToCrunchTimeAlert: (CrunchTimeAlert) -> Unit = {},
    onDismissCrunchTimeAlert: (String) -> Unit = {},
    onSwitchToSportsEntry: (LiveSportsChannelEntry) -> Unit = {},
    onTunePreviousChannel: () -> Unit = {},
    pinnedScoreGames: List<LiveSportsGame> = emptyList(),
    pinnedScoreGameIds: List<String> = emptyList(),
    onTogglePinScoreGame: (String) -> Unit = {},
    onClearPinnedScoreGames: () -> Unit = {},
    onSetAiCcEnabled: (Boolean) -> Unit = {},
    onSetNativeCcEnabled: (Boolean) -> Unit = {},
    onToggleBufferProfile: () -> Unit = {},
    bounceChannelAId: String = "",
    bounceChannelAName: String = "",
    bounceChannelBId: String = "",
    bounceChannelBName: String = "",
    onInstantReplay: () -> Unit = {},
    onFlipBounce: () -> Unit = {},
    onPinBounceCurrent: () -> Unit = {},
    onTuneAdjacentChannel: (Int) -> Unit,
    onRestartCurrentShow: (LiveChannel) -> Unit,
    onOpenCatchUp: (LiveChannel) -> Unit,
    onGoLive: (LiveChannel) -> Unit,
    onPlayNextEpisode: (VodSeries, SeriesEpisode, List<SeriesEpisode>) -> Unit,
    onProgressUpdate: (FullscreenPlaybackTarget, Long, Long) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val rootFocusRequester = remember { FocusRequester() }
    val firstOsdFocus = remember { FocusRequester() }
    val statsCloseFocus = remember { FocusRequester() }
    val gamesSwitcherFocus = remember { FocusRequester() }
    val smartRecapCloseFocus = remember { FocusRequester() }
    val momentsCloseFocus = remember { FocusRequester() }
    val miniGuideCloseFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val modelManager = remember(context) { AiCaptionModelManager.forContext(context) }
    val modelState by remember(modelManager, aiCaptionModel) {
        modelManager.stateFor(aiCaptionModel)
    }.collectAsState()

    val primaryUrl = when (target) {
        is FullscreenPlaybackTarget.Live -> target.streamUrl
        is FullscreenPlaybackTarget.CatchUp -> target.streamUrl
        is FullscreenPlaybackTarget.Movie -> target.streamUrl
        is FullscreenPlaybackTarget.Episode -> target.streamUrl
        is FullscreenPlaybackTarget.Cast -> target.streamUrl
    }

    val candidateTsUrl = remember(target, liveTimeshiftEnabled) {
        if (target is FullscreenPlaybackTarget.Live && liveTimeshiftEnabled) {
            timeshiftUpstreamUrlProvider(target.channel).ifBlank { primaryUrl }
        } else ""
    }
    val shouldStartTimeshift = target is FullscreenPlaybackTarget.Live &&
        liveTimeshiftEnabled &&
        candidateTsUrl.startsWith("http") &&
        !candidateTsUrl.contains(".m3u8", ignoreCase = true)

    var activeUrl by remember(target, liveTimeshiftEnabled) {
        mutableStateOf<String?>(if (shouldStartTimeshift) null else primaryUrl)
    }
    var triedFallback by remember(target) { mutableStateOf(false) }
    var isBuffering by remember(target) { mutableStateOf(true) }
    var errorMessage by remember(target) { mutableStateOf<String?>(null) }
    var retryCount by remember(target, activeUrl) { mutableIntStateOf(0) }
    var reconnectingText by remember(target) { mutableStateOf<String?>(null) }
    var showOsd by remember { mutableStateOf(true) }
    var osdTick by remember { mutableIntStateOf(0) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var positionMs by remember(target) { mutableLongStateOf(0L) }
    var durationMs by remember(target) { mutableLongStateOf(0L) }
    var hasNativeCaptions by remember(target) { mutableStateOf(false) }
    var ccNotice by remember { mutableStateOf<String?>(null) }
    var captionEngine by remember { mutableStateOf<OnDeviceCaptionEngine?>(null) }
    var captionEpoch by remember { mutableIntStateOf(0) }
    val isAiModelReady = modelState is ModelDownloadState.Ready
    val aiCcEngineActive = aiCcAlwaysListen || aiCcEnabled
    val mediaKey = remember(target) { CaptionTimelineCache.mediaKeyFor(target) }
    val timeshiftServer = remember(context) { LiveTimeshiftServer(context.cacheDir, maxDiskMb = 256) }
    var liveTimeshiftActive by remember(target) { mutableStateOf(false) }
    val timeshiftBufferedMs by timeshiftServer.bufferedDurationMs.collectAsState()
    val isSeekableStream = target !is FullscreenPlaybackTarget.Live || liveTimeshiftActive
    LaunchedEffect(isSeekableStream) {
        onSeekableChanged(isSeekableStream)
    }
    DisposableEffect(Unit) {
        onDispose { onSeekableChanged(false) }
    }
    val atomicPlaybackPosMs = remember { AtomicLong(0L) }
    var replayingCachedCc by remember(target) { mutableStateOf(false) }
    var cachedCaptionLines by remember(target) { mutableStateOf<List<String>>(emptyList()) }
    var showStatsOverlay by remember(target) { mutableStateOf(false) }
    var showGamesSwitcher by remember(target) { mutableStateOf(false) }
    var showSmartRecapOverlay by remember(target) { mutableStateOf(false) }
    var showMomentsOverlay by remember(target) { mutableStateOf(false) }
    var showMiniGuide by remember(target) { mutableStateOf(false) }
    var miniGuideFilter by remember { mutableStateOf("all") }
    var toastAlertIdShown by remember { mutableStateOf<String?>(null) }
    var showCrunchToast by remember { mutableStateOf(false) }
    var captionProbeTick by remember(target) { mutableIntStateOf(0) }
    val anySubOverlayOpen = showStatsOverlay || showGamesSwitcher || showSmartRecapOverlay || showMomentsOverlay || showMiniGuide
    var highlights by remember(mediaKey) { mutableStateOf(HighlightTimelineCache.highlightsFor(mediaKey)) }
    var lastHighlightCueWallMs by remember(mediaKey) { mutableLongStateOf(0L) }
    var lastCommercialStateForHl by remember(mediaKey) { mutableStateOf(false) }
    var lastMatchedScoreKey by remember(mediaKey) { mutableStateOf("") }
    var lastHandledSeekNonce by remember(target) { mutableIntStateOf(pendingSeekNonce) }
    var lastHandledSmartRecapNonce by remember(target) { mutableIntStateOf(openSmartRecapNonce) }

    val commercialKeywords = remember(target, epgByStreamId) {
        when (target) {
            is FullscreenPlaybackTarget.Live -> CommercialDetector.extractKeywords(
                target.channel.name,
                target.channel.resolvedCurrentProgram(epgByStreamId)?.title
            )
            is FullscreenPlaybackTarget.CatchUp -> CommercialDetector.extractKeywords(target.channel.name, target.program.title)
            is FullscreenPlaybackTarget.Movie -> CommercialDetector.extractKeywords(target.movie.name)
            is FullscreenPlaybackTarget.Episode -> CommercialDetector.extractKeywords(target.series.name, target.episode.title)
            is FullscreenPlaybackTarget.Cast -> CommercialDetector.extractKeywords(target.title)
        }
    }
    val commercialDetector = remember(mediaKey, isSeekableStream) {
        CommercialDetector(mediaKey = mediaKey, isSeekable = isSeekableStream, showKeywords = commercialKeywords)
    }
    val commercialState by commercialDetector.state.collectAsState()
    var userOverrodeMuteForBreak by remember(target) { mutableStateOf(false) }
    var undoSkipFromPosMs by remember(target) { mutableLongStateOf(-1L) }
    var undoSkipDeadlineMs by remember(target) { mutableLongStateOf(0L) }
    var suppressAutoSkipUntilMs by remember(target) { mutableLongStateOf(0L) }
    var lastSmartHopWallMs by remember(target) { mutableLongStateOf(0L) }
    var smartHopCount by remember(target) { mutableIntStateOf(0) }
    var lastHandledSkipNonce by remember(target) { mutableIntStateOf(skipCommercialNonce) }

    LaunchedEffect(commercialState.inCommercial) {
        if (!commercialState.inCommercial) {
            userOverrodeMuteForBreak = false
            smartHopCount = 0
        }
    }

    LaunchedEffect(commercialState.inCommercial, commercialState.spans.size, commercialDetectionEnabled) {
        onCommercialStatusChanged(
            commercialDetectionEnabled && commercialState.inCommercial,
            commercialState.spans.size
        )
    }

    val shouldAutoMuteNow = target is FullscreenPlaybackTarget.Live &&
        commercialDetectionEnabled &&
        autoMuteCommercials &&
        commercialState.inCommercial &&
        !userOverrodeMuteForBreak

    LaunchedEffect(activeCrunchTimeAlert?.game?.id) {
        val alertId = activeCrunchTimeAlert?.game?.id
        if (alertId != null && alertId != toastAlertIdShown) {
            toastAlertIdShown = alertId
            showCrunchToast = true
            delay(12_000L)
            showCrunchToast = false
        } else if (alertId == null) {
            showCrunchToast = false
        }
    }

    val matchedGame: MatchedPlayingGame? = remember(target, sportsGames, sportsByChannelId, aiCcEngineActive, captionProbeTick) {
        val recentText = if (aiCcEngineActive) CaptionTranscriptBuffer.recentText(90) else ""
        SportsEpgEnricher.resolvePlayingGame(target, sportsGames, sportsByChannelId, recentText)
    }

    LaunchedEffect(matchedGame?.game?.awayScore, matchedGame?.game?.homeScore, isSeekableStream) {
        val game = matchedGame?.game ?: return@LaunchedEffect
        val curKey = "${game.awayScore}-${game.homeScore}"
        if (isSeekableStream) {
            HighlightDetector.detectScoreChange(lastMatchedScoreKey, game)?.let { scoreLabel ->
                val pos = atomicPlaybackPosMs.get().coerceAtLeast(0L)
                if (HighlightTimelineCache.record(mediaKey, pos, scoreLabel, HighlightKind.SPORTS_PLAY)) {
                    highlights = HighlightTimelineCache.highlightsFor(mediaKey)
                }
            }
        }
        if (game.awayScore.isNotBlank() && game.homeScore.isNotBlank()) {
            lastMatchedScoreKey = curKey
        }
    }

    val matchedSummary: GameStatsSummary? = remember(matchedGame, activeGameStats) {
        val mg = matchedGame?.game ?: return@remember null
        if (activeGameStats?.eventId == mg.id) activeGameStats else null
    }

    // Periodically re-check AI CC transcript ONLY while unmatched and AI CC engine is active
    LaunchedEffect(aiCcEngineActive, matchedGame == null, target) {
        val canHaveGame = target is FullscreenPlaybackTarget.Live || target is FullscreenPlaybackTarget.CatchUp
        if (aiCcEngineActive && matchedGame == null && canHaveGame) {
            while (true) {
                delay(5_000L)
                captionProbeTick++
            }
        }
    }

    // On-demand deep stats fetch ONLY when HUD or Box Score overlay is visible
    LaunchedEffect(showOsd, showStatsOverlay, matchedGame?.game?.id) {
        val mg = matchedGame?.game
        if ((showOsd || showStatsOverlay) && mg != null) {
            onLoadGameStats(mg, false)
        }
    }

    var pendingSeekMs by remember(target) {
        mutableLongStateOf(
            when (target) {
                is FullscreenPlaybackTarget.CatchUp -> target.resumePositionMs
                is FullscreenPlaybackTarget.Movie -> target.resumePositionMs
                is FullscreenPlaybackTarget.Episode -> target.resumePositionMs
                is FullscreenPlaybackTarget.Cast -> target.resumePositionMs
                is FullscreenPlaybackTarget.Live -> 0L
            }
        )
    }

    val needSmartAudio = smartAudioProfile != SmartAudioProfile.OFF
    val needAiCcAudio = aiCcEngineActive && isAiModelReady
    val forcePcmForAiCc = needAiCcAudio || needSmartAudio

    // Create audioTap + smartAudioProcessor INSIDE the exoPlayer remember block so player
    // recreations NEVER share a processor instance between an old releasing player and a new one.
    val playerBundle = remember(context, bufferProfile, forcePcmForAiCc) {
        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(XtreamApi.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(if (bufferProfile == BufferProfile.TRAVEL_HIGH) 18_000 else 12_000)
            .setReadTimeoutMs(if (bufferProfile == BufferProfile.TRAVEL_HIGH) 28_000 else 18_000)
        val targetBytes = if (bufferProfile == BufferProfile.TRAVEL_HIGH) 32 * 1024 * 1024 else 16 * 1024 * 1024
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                bufferProfile.minBufferMs,
                bufferProfile.maxBufferMs,
                bufferProfile.playbackBufferMs,
                bufferProfile.rebufferMs
            )
            .setTargetBufferBytes(targetBytes)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        val localTap = CaptionAudioTapProcessor { bytes, length, sampleRate, channelCount, isFloat ->
            captionEngine?.submitPcmChunk(
                pcmBytes = bytes,
                length = length,
                sampleRate = sampleRate,
                channelCount = channelCount,
                isFloat = isFloat,
                mediaPosMs = atomicPlaybackPosMs.get()
            )
        }
        val localSmartAudio = SmartAudioProcessor().apply { profile = smartAudioProfile }
        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                ctx: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                @Suppress("DEPRECATION")
                val builder = if (forcePcmForAiCc) {
                    // Must use no-arg Builder() (context == null) so DefaultAudioSink does NOT register
                    // AudioCapabilitiesReceiver and overwrite audioCapabilities with HDMI AC3 passthrough.
                    DefaultAudioSink.Builder()
                        .setAudioCapabilities(AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES)
                } else {
                    DefaultAudioSink.Builder(ctx)
                }
                // Order: smartAudioProcessor BEFORE audioTap so 5.1 -> 2.1 downmix cuts AI CC PCM by 3x!
                val processors = if (forcePcmForAiCc) {
                    arrayOf(localSmartAudio, localTap)
                } else {
                    emptyArray()
                }
                return builder
                    .setAudioProcessors(processors)
                    .build()
            }
        }
        val player = ExoPlayer.Builder(context, renderersFactory)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                volume = 1f
                repeatMode = Player.REPEAT_MODE_OFF
            }
        Triple(player, localTap, localSmartAudio)
    }
    val exoPlayer = playerBundle.first
    val audioTap = playerBundle.second
    val smartAudioProcessor = playerBundle.third

    LaunchedEffect(smartAudioProcessor, smartAudioProfile) {
        smartAudioProcessor.profile = smartAudioProfile
    }

    // Lifecycle for on-device AI caption engine (kept warm in CaptionEnginePool across channel switches)
    DisposableEffect(aiCcEngineActive, aiCaptionModel, isAiModelReady, captionEpoch, mediaKey, isSeekableStream, commercialDetectionEnabled, commercialDetector, audioTap) {
        val ready = modelState as? ModelDownloadState.Ready
        if (aiCcEngineActive && ready != null) {
            val engine = CaptionEnginePool.acquire(ready.paths)
            engine.onTimedCueCommitted = if (isSeekableStream) {
                { startMs, endMs, text ->
                    CaptionTimelineCache.recordSpeechCue(mediaKey, startMs, endMs, text)
                }
            } else null
            engine.onSpanTranscribed = if (isSeekableStream) {
                { startMs, endMs ->
                    CaptionTimelineCache.markTranscribedSpan(mediaKey, startMs, endMs)
                }
            } else null
            engine.onAudioFrameRms = if (commercialDetectionEnabled) {
                { rms, frameDurationMs, mediaPosMs ->
                    commercialDetector.onAudioFrameRms(rms, frameDurationMs, mediaPosMs)
                }
            } else null
            engine.onSpeechCueForDetector = if (commercialDetectionEnabled || isSeekableStream) {
                { text, mediaPosMs ->
                    if (commercialDetectionEnabled) {
                        commercialDetector.onCaptionText(text, mediaPosMs)
                    }
                    if (isSeekableStream) {
                        val nowWall = System.currentTimeMillis()
                        val gapMs = if (lastHighlightCueWallMs > 0L) nowWall - lastHighlightCueWallMs else 0L
                        lastHighlightCueWallMs = nowWall
                        val curAd = commercialState.inCommercial
                        HighlightDetector.detectFromCaption(
                            text = text,
                            wasInCommercial = lastCommercialStateForHl,
                            nowInCommercial = curAd,
                            silenceGapMs = gapMs
                        )?.let { (kind, label) ->
                            if (HighlightTimelineCache.record(mediaKey, mediaPosMs, label, kind)) {
                                highlights = HighlightTimelineCache.highlightsFor(mediaKey)
                            }
                        }
                        lastCommercialStateForHl = curAd
                    }
                }
            } else null
            captionEngine = engine
            audioTap.tapEnabled = true
            onDispose {
                audioTap.tapEnabled = false
                engine.onTimedCueCommitted = null
                engine.onSpanTranscribed = null
                engine.onAudioFrameRms = null
                engine.onSpeechCueForDetector = null
                if (captionEngine === engine) captionEngine = null
                engine.resetStream()
            }
        } else {
            audioTap.tapEnabled = false
            captionEngine = null
            replayingCachedCc = false
            cachedCaptionLines = emptyList()
            onDispose {}
        }
    }

    LaunchedEffect(exoPlayer, shouldAutoMuteNow) {
        exoPlayer.volume = if (shouldAutoMuteNow) 0f else 1f
    }

    val performSmartSkip: () -> Unit = {
        val dur = exoPlayer.duration.coerceAtLeast(durationMs)
        val cur = exoPlayer.currentPosition.coerceAtLeast(0L)
        if (isSeekableStream && dur > 5_000L) {
            val nowWall = System.currentTimeMillis()
            val knownEnd = CommercialTimelineCache.nextSkipTargetMs(mediaKey, cur)
            val targetPos: Long
            val noticeText: String
            if (knownEnd != null) {
                targetPos = knownEnd.coerceAtMost(dur - 3_000L).coerceAtLeast(cur)
                smartHopCount = 0
                noticeText = "Skipped marked commercial"
            } else {
                val consecutiveHop = (nowWall - lastSmartHopWallMs) <= 15_000L
                val nextHopCount = if (consecutiveHop) smartHopCount + 1 else 1
                val hopMs = if (nextHopCount == 1) 120_000L else 30_000L
                targetPos = (cur + hopMs).coerceAtMost(dur - 5_000L).coerceAtLeast(cur)
                if (targetPos > cur + 1_000L) {
                    smartHopCount = nextHopCount
                    lastSmartHopWallMs = nowWall
                    commercialDetector.recordManualOrSkippedSpan(cur, targetPos, "Skipped commercial")
                }
                noticeText = if (hopMs >= 120_000L) "Skipped ahead +2:00 (Undo available)" else "Skipped ahead +0:30 (Undo available)"
            }
            if (targetPos > cur + 1_000L) {
                undoSkipFromPosMs = cur
                undoSkipDeadlineMs = nowWall + 12_000L
                exoPlayer.seekTo(targetPos)
                atomicPlaybackPosMs.set(targetPos)
                positionMs = targetPos
                captionEngine?.resetStream()
                ccNotice = noticeText
                showOsd = true
                osdTick++
            }
        }
    }

    LaunchedEffect(skipCommercialNonce) {
        if (skipCommercialNonce > lastHandledSkipNonce) {
            lastHandledSkipNonce = skipCommercialNonce
            if (isSeekableStream) {
                performSmartSkip()
            }
        }
    }

    LaunchedEffect(
        commercialState.inCommercial,
        autoSkipCommercials,
        commercialDetectionEnabled,
        isSeekableStream,
        suppressAutoSkipUntilMs
    ) {
        if (
            isSeekableStream &&
            commercialDetectionEnabled &&
            autoSkipCommercials &&
            commercialState.inCommercial &&
            System.currentTimeMillis() >= suppressAutoSkipUntilMs &&
            smartHopCount < 3
        ) {
            performSmartSkip()
        }
    }

    LaunchedEffect(undoSkipDeadlineMs) {
        if (undoSkipDeadlineMs > 0L) {
            val remaining = (undoSkipDeadlineMs - System.currentTimeMillis()).coerceAtLeast(0L)
            if (remaining > 0L) delay(remaining)
            undoSkipFromPosMs = -1L
            undoSkipDeadlineMs = 0L
        }
    }

    LaunchedEffect(target, exoPlayer) {
        captionEngine?.resetStream()
    }

    LaunchedEffect(aiCcEngineActive, aiCaptionModel, isAiModelReady) {
        if (aiCcEngineActive && (modelState is ModelDownloadState.NotDownloaded || modelState is ModelDownloadState.Error)) {
            modelManager.downloadModels(aiCaptionModel)
        }
    }

    LaunchedEffect(nativeCcEnabled, preferredAudioLanguage, preferredSubtitleLanguage, trackPrefNonce, exoPlayer) {
        val builder = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !nativeCcEnabled)
        if (preferredAudioLanguage.isNotBlank()) {
            builder.setPreferredAudioLanguage(preferredAudioLanguage)
        }
        if (preferredSubtitleLanguage.isNotBlank()) {
            builder.setPreferredTextLanguage(preferredSubtitleLanguage)
        }
        exoPlayer.trackSelectionParameters = builder.build()
    }

    LaunchedEffect(ccNotice) {
        if (ccNotice != null) {
            delay(2_800L)
            ccNotice = null
        }
    }

    DisposableEffect(exoPlayer, target) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    reconnectingText = null
                    retryCount = 0
                }
                if (playbackState == Player.STATE_READY && pendingSeekMs > 0L) {
                    val seekTarget = pendingSeekMs
                    pendingSeekMs = 0L
                    exoPlayer.seekTo(seekTarget)
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                val cur = if (isSeekableStream) exoPlayer.currentPosition.coerceAtLeast(0L) else 0L
                val dur = if (isSeekableStream) exoPlayer.duration.coerceAtLeast(0L) else 0L
                onPlaybackMetaTick(cur, dur, !isPlaying)
            }

            override fun onTracksChanged(tracks: Tracks) {
                hasNativeCaptions = tracks.groups.any { group ->
                    group.type == C.TRACK_TYPE_TEXT && group.length > 0
                }
            }

            override fun onMetadata(metadata: Metadata) {
                if (!commercialDetectionEnabled) return
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                for (i in 0 until metadata.length()) {
                    val entry = metadata.get(i)
                    if (entry is SpliceInsertCommand) {
                        if (entry.outOfNetworkIndicator) {
                            val durMs = if (entry.breakDurationUs != C.TIME_UNSET && entry.breakDurationUs > 0L) {
                                entry.breakDurationUs / 1_000L
                            } else null
                            commercialDetector.onScte35CueOut(pos, durMs)
                        } else if (!entry.spliceEventCancelIndicator) {
                            commercialDetector.onScte35CueIn(pos)
                        }
                    }
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (isSeekableStream && (reason == Player.DISCONTINUITY_REASON_SEEK || newPosition.positionMs < oldPosition.positionMs)) {
                    val targetPos = newPosition.positionMs.coerceAtLeast(0L)
                    atomicPlaybackPosMs.set(targetPos)
                    captionEngine?.resetStream()
                    commercialDetector.onSeek(targetPos)
                    if (aiCcEngineActive && CaptionTimelineCache.isPositionCached(mediaKey, targetPos)) {
                        replayingCachedCc = true
                        if (aiCcEnabled) {
                            cachedCaptionLines = CaptionTimelineCache.linesAt(mediaKey, targetPos)
                        }
                        audioTap.tapEnabled = false
                    } else {
                        replayingCachedCc = false
                        cachedCaptionLines = emptyList()
                        audioTap.tapEnabled = aiCcEngineActive && modelState is ModelDownloadState.Ready
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (liveTimeshiftActive) {
                    android.util.Log.w("XtreamTimeshift", "ExoPlayer error during timeshift (code=${error.errorCodeName}): ${error.message}; falling back to direct stream")
                    liveTimeshiftActive = false
                    timeshiftServer.stop()
                    ccNotice = "Timeshift fallback → direct stream"
                    activeUrl = primaryUrl
                    return
                }
                if (target is FullscreenPlaybackTarget.CatchUp &&
                    !triedFallback &&
                    !target.fallbackStreamUrl.isNullOrBlank()
                ) {
                    triedFallback = true
                    activeUrl = target.fallbackStreamUrl
                    return
                }
                if (retryCount < bufferProfile.maxAutoRetries) {
                    retryCount++
                    reconnectingText = "Reconnecting ($retryCount/${bufferProfile.maxAutoRetries})…"
                    isBuffering = true
                    return
                }
                reconnectingText = null
                isBuffering = false
                errorMessage = error.localizedMessage ?: "Unable to play stream"
                showOsd = true
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration.coerceAtLeast(0L)
            if (target !is FullscreenPlaybackTarget.Live && pos > 0L) {
                pendingSeekMs = pos
                onProgressUpdate(target, pos, dur)
            }
            exoPlayer.removeListener(listener)
        }
    }

        DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer.volume = 1f
            exoPlayer.release()
        }
    }

    DisposableEffect(timeshiftServer) {
        onDispose {
            timeshiftServer.release()
        }
    }

    LaunchedEffect(target, liveTimeshiftEnabled, shouldStartTimeshift) {
        if (shouldStartTimeshift) {
            val proxy = tailnetProxyProvider()
            val t0 = System.currentTimeMillis()
            val res = timeshiftServer.start(candidateTsUrl, proxyAddr = proxy)
            val dt = System.currentTimeMillis() - t0
            if (res.isSuccess) {
                val url = res.getOrThrow()
                android.util.Log.i("XtreamTimeshift", "Started timeshift in ${dt}ms -> $url (proxy=${proxy ?: "direct"})")
                liveTimeshiftActive = true
                activeUrl = url
            } else {
                android.util.Log.w("XtreamTimeshift", "Timeshift start failed after ${dt}ms (proxy=${proxy ?: "direct"}): ${res.exceptionOrNull()?.message}; falling back to direct stream")
                liveTimeshiftActive = false
                activeUrl = primaryUrl
            }
        } else {
            liveTimeshiftActive = false
            timeshiftServer.stop()
            activeUrl = primaryUrl
        }
    }

    var wasPlayingBeforePause by remember(exoPlayer) { mutableStateOf(true) }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                wasPlayingBeforePause = exoPlayer.playWhenReady
                exoPlayer.pause()
            } else if (event == Lifecycle.Event.ON_STOP) {
                wasPlayingBeforePause = exoPlayer.playWhenReady
                exoPlayer.pause()
                timeshiftServer.stop()
                liveTimeshiftActive = false
            } else if (event == Lifecycle.Event.ON_RESUME) {
                if (target is FullscreenPlaybackTarget.Live &&
                    activeUrl?.startsWith("http://127.0.0.1:") == true &&
                    !liveTimeshiftActive
                ) {
                    activeUrl = primaryUrl
                }
                exoPlayer.playWhenReady = wasPlayingBeforePause
                if (aiCcEngineActive) captionEpoch++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(reconnectingText) {
        if (reconnectingText != null) {
            delay(bufferProfile.retryDelayMs)
            reloadNonce++
        }
    }

    LaunchedEffect(activeUrl, reloadNonce, exoPlayer) {
        val urlToPlay = activeUrl ?: return@LaunchedEffect
        errorMessage = null
        isBuffering = true
        showOsd = true
        osdTick++

        val builder = MediaItem.Builder().setUri(urlToPlay)
        val castMime = (target as? FullscreenPlaybackTarget.Cast)?.mimeType
        when {
            !castMime.isNullOrBlank() && castMime.contains("mpegurl", ignoreCase = true) ->
                builder.setMimeType(MimeTypes.APPLICATION_M3U8)
            !castMime.isNullOrBlank() && castMime.contains("dash", ignoreCase = true) ->
                builder.setMimeType(MimeTypes.APPLICATION_MPD)
            urlToPlay.substringBefore('?').endsWith(".m3u8", ignoreCase = true) ->
                builder.setMimeType(MimeTypes.APPLICATION_M3U8)
            urlToPlay.substringBefore('?').endsWith(".mpd", ignoreCase = true) ->
                builder.setMimeType(MimeTypes.APPLICATION_MPD)
            !castMime.isNullOrBlank() ->
                builder.setMimeType(castMime)
        }
        exoPlayer.setMediaItem(builder.build())
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    var lastHandledPlayWhenReadyNonce by remember { mutableIntStateOf(pendingPlayWhenReadyNonce) }
    LaunchedEffect(pendingPlayWhenReadyNonce) {
        if (pendingPlayWhenReadyNonce > lastHandledPlayWhenReadyNonce) {
            lastHandledPlayWhenReadyNonce = pendingPlayWhenReadyNonce
            if (pendingPlayWhenReady != null) {
                exoPlayer.playWhenReady = pendingPlayWhenReady
                showOsd = true
                osdTick++
            }
        }
    }

    // Lightweight RAM-only PixelCopy frame sampler (zero eMMC writes, zero Compose state churn).
    LaunchedEffect(target, exoPlayer) {
        val mediaKey = CaptionTimelineCache.mediaKeyFor(target)
        val label = when (target) {
            is FullscreenPlaybackTarget.Live -> target.channel.name
            is FullscreenPlaybackTarget.CatchUp -> "${target.channel.name} · ${target.program.title}"
            is FullscreenPlaybackTarget.Movie -> target.movie.name
            is FullscreenPlaybackTarget.Episode -> "${target.series.name} S${target.episode.seasonNumber}E${target.episode.episodeNumber}"
            is FullscreenPlaybackTarget.Cast -> target.title
        }
        delay(6_000L)
        while (true) {
            if (exoPlayer.isPlaying && !isBuffering && errorMessage == null) {
                VideoFrameGrabber.sampleIntoRingBuffer(
                    mediaKey = mediaKey,
                    channelOrTitle = label,
                    mediaPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                )
            }
            delay(25_000L)
        }
    }

    LaunchedEffect(Unit) {
        runCatching { rootFocusRequester.requestFocus() }
    }

    LaunchedEffect(osdTick, showOsd, anySubOverlayOpen) {
        if (showOsd && !anySubOverlayOpen && errorMessage == null) {
            delay(6_500L)
            showOsd = false
            runCatching { rootFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(pendingSeekNonce) {
        if (pendingSeekNonce != lastHandledSeekNonce && pendingSeekPositionMs >= 0L && isSeekableStream) {
            lastHandledSeekNonce = pendingSeekNonce
            exoPlayer.seekTo(pendingSeekPositionMs)
            atomicPlaybackPosMs.set(pendingSeekPositionMs)
            positionMs = pendingSeekPositionMs
            captionEngine?.resetStream()
            ccNotice = pendingSeekLabel ?: "Jumped to ${formatDuration(pendingSeekPositionMs)}"
            osdTick++
        }
    }

    LaunchedEffect(openSmartRecapNonce) {
        if (openSmartRecapNonce != lastHandledSmartRecapNonce) {
            lastHandledSmartRecapNonce = openSmartRecapNonce
            showStatsOverlay = false
            showGamesSwitcher = false
            showMomentsOverlay = false
            showMiniGuide = false
            showSmartRecapOverlay = true
            onLoadSmartRecap(atomicPlaybackPosMs.get().coerceAtLeast(0L), false)
        }
    }

    LaunchedEffect(showOsd, showStatsOverlay, showGamesSwitcher, showSmartRecapOverlay, showMomentsOverlay, showMiniGuide, target, errorMessage) {
        when {
            showMiniGuide -> {
                delay(100L)
                runCatching { miniGuideCloseFocus.requestFocus() }
            }
            showMomentsOverlay -> {
                delay(100L)
                runCatching { momentsCloseFocus.requestFocus() }
            }
            showSmartRecapOverlay -> {
                delay(100L)
                runCatching { smartRecapCloseFocus.requestFocus() }
            }
            showGamesSwitcher -> {
                delay(100L)
                runCatching { gamesSwitcherFocus.requestFocus() }
            }
            showStatsOverlay -> {
                delay(100L)
                runCatching { statsCloseFocus.requestFocus() }
            }
            showOsd && errorMessage == null -> {
                delay(120L)
                runCatching { firstOsdFocus.requestFocus() }
            }
        }
    }

    LaunchedEffect(target, exoPlayer, aiCcEngineActive, aiCcEnabled, isSeekableStream, mediaKey, modelState) {
        var tick = 0
        val readyModel = modelState is ModelDownloadState.Ready
        while (true) {
            if (!isSeekableStream) {
                atomicPlaybackPosMs.set(-1L)
                onPlaybackMetaTick(0L, 0L, !exoPlayer.isPlaying)
                if (replayingCachedCc) replayingCachedCc = false
                if (cachedCaptionLines.isNotEmpty()) cachedCaptionLines = emptyList()
                audioTap.tapEnabled = aiCcEngineActive && readyModel
                delay(1_000L)
                continue
            }

            val curPos = exoPlayer.currentPosition.coerceAtLeast(0L)
            atomicPlaybackPosMs.set(curPos)
            onPlaybackPositionTick(curPos)
            onPlaybackMetaTick(curPos, exoPlayer.duration.coerceAtLeast(0L), !exoPlayer.isPlaying)

            if (aiCcEngineActive) {
                val cachedNow = CaptionTimelineCache.isPositionCached(mediaKey, curPos)
                if (cachedNow) {
                    if (!replayingCachedCc) {
                        captionEngine?.resetStream()
                        replayingCachedCc = true
                    }
                    if (aiCcEnabled) {
                        val nextLines = CaptionTimelineCache.linesAt(mediaKey, curPos)
                        if (nextLines != cachedCaptionLines) cachedCaptionLines = nextLines
                    } else if (cachedCaptionLines.isNotEmpty()) {
                        cachedCaptionLines = emptyList()
                    }
                    audioTap.tapEnabled = false
                } else {
                    if (replayingCachedCc) replayingCachedCc = false
                    if (cachedCaptionLines.isNotEmpty()) cachedCaptionLines = emptyList()
                    audioTap.tapEnabled = readyModel
                }
            } else {
                if (replayingCachedCc) replayingCachedCc = false
                if (cachedCaptionLines.isNotEmpty()) cachedCaptionLines = emptyList()
                audioTap.tapEnabled = false
            }

            val stepDelay = if (aiCcEnabled) 200L else 1_000L
            val posUpdateMod = if (aiCcEnabled) 5 else 1
            val progressMod = if (aiCcEnabled) 50 else 10
            if (tick % posUpdateMod == 0) {
                val dur = exoPlayer.duration.coerceAtLeast(0L)
                if (curPos != positionMs) positionMs = curPos
                if (dur != durationMs) durationMs = dur
            }
            if (tick > 0 && tick % progressMod == 0 && curPos > 0L) {
                onProgressUpdate(target, curPos, exoPlayer.duration.coerceAtLeast(0L))
            }
            tick++
            delay(stepDelay)
        }
    }

    BackHandler(enabled = anySubOverlayOpen) {
        when {
            showMiniGuide -> showMiniGuide = false
            showMomentsOverlay -> showMomentsOverlay = false
            showSmartRecapOverlay -> showSmartRecapOverlay = false
            showGamesSwitcher -> showGamesSwitcher = false
            showStatsOverlay -> showStatsOverlay = false
        }
        osdTick++
        runCatching { rootFocusRequester.requestFocus() }
    }
    BackHandler(enabled = !anySubOverlayOpen) { onClose() }

    val isSeekable = target !is FullscreenPlaybackTarget.Live || liveTimeshiftActive

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown && showOsd && errorMessage == null) {
                    osdTick++
                }
                false
            }
            .onKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (keyEvent.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_CHANNEL_UP -> {
                        if (target is FullscreenPlaybackTarget.Live) {
                            onTuneAdjacentChannel(+1)
                            showOsd = true
                            osdTick++
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                        if (target is FullscreenPlaybackTarget.Live) {
                            onTuneAdjacentChannel(-1)
                            showOsd = true
                            osdTick++
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        if (showOsd && errorMessage == null) {
                            showOsd = false
                            runCatching { rootFocusRequester.requestFocus() }
                            true
                        } else if (target is FullscreenPlaybackTarget.Live) {
                            onTuneAdjacentChannel(+1)
                            showOsd = true
                            osdTick++
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_MENU -> {
                        if (liveChannels.isNotEmpty()) {
                            showMiniGuide = !showMiniGuide
                            osdTick++
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (showOsd && errorMessage == null && liveChannels.isNotEmpty()) {
                            showMiniGuide = true
                            true
                        } else if (showOsd && errorMessage == null) {
                            true
                        } else if (target is FullscreenPlaybackTarget.Live) {
                            onTuneAdjacentChannel(-1)
                            showOsd = true
                            osdTick++
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_MEDIA_REWIND -> {
                        if (isSeekable) {
                            val nextPos = (exoPlayer.currentPosition - 15_000L).coerceAtLeast(0L)
                            exoPlayer.seekTo(nextPos)
                            positionMs = nextPos
                            showOsd = true
                            osdTick++
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        if (isSeekable) {
                            val maxPos = if (exoPlayer.duration > 0L) exoPlayer.duration else Long.MAX_VALUE
                            val nextPos = (exoPlayer.currentPosition + 30_000L).coerceAtMost(maxPos)
                            exoPlayer.seekTo(nextPos)
                            positionMs = nextPos
                            showOsd = true
                            osdTick++
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (!showOsd && isSeekable) {
                            val nextPos = (exoPlayer.currentPosition - 15_000L).coerceAtLeast(0L)
                            exoPlayer.seekTo(nextPos)
                            positionMs = nextPos
                            showOsd = true
                            osdTick++
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (!showOsd && isSeekable) {
                            val maxPos = if (exoPlayer.duration > 0L) exoPlayer.duration else Long.MAX_VALUE
                            val nextPos = (exoPlayer.currentPosition + 30_000L).coerceAtMost(maxPos)
                            exoPlayer.seekTo(nextPos)
                            positionMs = nextPos
                            showOsd = true
                            osdTick++
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        showOsd = true
                        osdTick++
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        if (!showOsd) {
                            showOsd = true
                            osdTick++
                            true
                        } else false
                    }
                    else -> false
                }
            }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    keepScreenOn = true
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    player = exoPlayer
                }
            },
            update = { view ->
                if (view.player !== exoPlayer) view.player = exoPlayer
                VideoFrameGrabber.attachSurface(view.videoSurfaceView as? android.view.SurfaceView)
                view.subtitleView?.let { sub ->
                    sub.visibility = if (nativeCcEnabled) View.VISIBLE else View.GONE
                    sub.setApplyEmbeddedStyles(false)
                    sub.setApplyEmbeddedFontSizes(false)
                    sub.setStyle(
                        CaptionStyleCompat(
                            captionTextColor.argb.toInt(),
                            captionBackgroundStyle.argb.toInt(),
                            android.graphics.Color.TRANSPARENT,
                            if (captionBackgroundStyle.useTextOutline) {
                                CaptionStyleCompat.EDGE_TYPE_OUTLINE
                            } else {
                                CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
                            },
                            android.graphics.Color.BLACK,
                            null
                        )
                    )
                    sub.setFractionalTextSize(captionTextSize.nativeFraction)
                    val padFrac = if (!captionPosition.isTop && showOsd && errorMessage == null) {
                        maxOf(captionPosition.nativeBottomPaddingFraction, 0.28f)
                    } else {
                        captionPosition.nativeBottomPaddingFraction
                    }
                    sub.setBottomPaddingFraction(padFrac)
                }
            },
            onRelease = { view ->
                VideoFrameGrabber.detachSurface(view.videoSurfaceView as? android.view.SurfaceView)
                view.player = null
            },
            modifier = Modifier.fillMaxSize()
        )

        // Isolated caption overlay scope so 5-15 Hz ASR partial updates never recompose the player root
        val captionAlignment = if (captionPosition.isTop) Alignment.TopCenter else Alignment.BottomCenter
        val captionTopPad = if (captionPosition.isTop) captionPosition.verticalOffsetDp.dp else 0.dp
        val captionBottomPad = if (captionPosition.isTop) {
            0.dp
        } else when {
            anySubOverlayOpen -> 24.dp
            showOsd && errorMessage == null && matchedGame != null -> 290.dp
            showOsd && errorMessage == null -> 210.dp
            else -> captionPosition.verticalOffsetDp.dp
        }
        AiCaptionLayer(
            aiCcEnabled = aiCcEnabled,
            captionLinesFlow = (if (aiCcEnabled) captionEngine?.captionLines else null) ?: EMPTY_CAPTION_LINES_FLOW,
            statusMessageFlow = (if (aiCcEnabled) captionEngine?.statusMessage else null) ?: EMPTY_CAPTION_STATUS_FLOW,
            modelState = modelState,
            ccNotice = ccNotice,
            replayingCachedCc = replayingCachedCc,
            cachedCaptionLines = cachedCaptionLines,
            captionTextColor = captionTextColor,
            captionBackgroundStyle = captionBackgroundStyle,
            captionTextSize = captionTextSize,
            modifier = Modifier
                .align(captionAlignment)
                .padding(top = captionTopPad, bottom = captionBottomPad, start = 48.dp, end = 48.dp)
        )

        if (isBuffering && errorMessage == null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.align(Alignment.Center)
            ) {
                CircularProgressIndicator(
                    color = TvColors.HuluGreen,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(42.dp)
                )
                reconnectingText?.let { msg ->
                    Text(msg, color = TvColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (errorMessage != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(14.dp))
                    .background(TvColors.Background.copy(alpha = 0.90f))
                    .padding(24.dp)
            ) {
                Text(errorMessage!!, color = TvColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PlayerPillButton("Retry", primary = true) { reloadNonce++ }
                    if (target is FullscreenPlaybackTarget.CatchUp) {
                        PlayerPillButton("Go Live") { onGoLive(target.channel) }
                    }
                    PlayerPillButton(
                        label = if (nativeCcEnabled) "CC: ON" else "CC",
                        accent = nativeCcEnabled
                    ) {
                        if (!nativeCcEnabled && !hasNativeCaptions) {
                            ccNotice = "No embedded CC on this stream — try AI CC"
                        } else {
                            onSetNativeCcEnabled(!nativeCcEnabled)
                        }
                        osdTick++
                    }
                    PlayerPillButton(
                        label = when {
                            aiCcEnabled && modelState is ModelDownloadState.Downloading ->
                                "AI CC ${(modelState as ModelDownloadState.Downloading).progressPercent}%"
                            aiCcEnabled -> "Subtitles: ON"
                            aiCcAlwaysListen -> "AI CC: Hidden"
                            else -> "AI CC: Off"
                        },
                        accent = aiCcEnabled
                    ) {
                        onSetAiCcEnabled(!aiCcEnabled)
                        osdTick++
                    }
                    PlayerPillButton(
                        label = if (bufferProfile == BufferProfile.TRAVEL_HIGH) "Buffer: Travel" else "Buffer: Fast",
                        accent = bufferProfile == BufferProfile.TRAVEL_HIGH
                    ) { onToggleBufferProfile() }
                    PlayerPillButton("Exit") { onClose() }
                }
            }
        }

        // Non-focus-stealing pinned corner score bugs (up to 2 games, zero second decoder)
        val visiblePinned = remember(pinnedScoreGames, matchedGame?.game?.id) {
            pinnedScoreGames.filter { it.id != matchedGame?.game?.id }.take(2)
        }
        AnimatedVisibility(
            visible = visiblePinned.isNotEmpty() && !anySubOverlayOpen && errorMessage == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 20.dp, start = 28.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                visiblePinned.forEach { pg ->
                    val isCrunch = SportsEpgEnricher.detectCrunchTimeReason(pg) != null
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(TvColors.Background.copy(alpha = 0.84f))
                            .border(
                                width = if (isCrunch) 1.5.dp else 1.dp,
                                color = if (isCrunch) TvColors.HuluGreen else Color.White.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        if (pg.state == "in") {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(TvColors.HuluGreen)
                            )
                        }
                        Text(
                            text = pg.league,
                            color = TvColors.HuluGreen,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.6.sp
                        )
                        Text(
                            text = SportsEpgEnricher.formatScoreText(pg),
                            color = TvColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (pg.statusDetail.isNotBlank()) {
                            Text(
                                text = pg.statusDetail,
                                color = TvColors.TextSecondary,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }

        // Non-focus-stealing crunch-time alert toast in top-right when HUD is hidden
        AnimatedVisibility(
            visible = showCrunchToast && activeCrunchTimeAlert != null && !showOsd && !anySubOverlayOpen && errorMessage == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 24.dp, end = 32.dp)
        ) {
            activeCrunchTimeAlert?.let { alert ->
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0D0D11).copy(alpha = 0.90f))
                        .border(1.dp, TvColors.HairlineStrong, RoundedCornerShape(10.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "CRUNCH TIME · ${alert.game.league}",
                        color = TvColors.HuluGreen,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.9.sp
                    )
                    Text(
                        text = alert.scoreText,
                        color = TvColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${alert.reason}${alert.channelName?.let { " · $it" }.orEmpty()}",
                        color = TvColors.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Press OK to jump from HUD",
                        color = TvColors.TextMuted,
                        fontSize = 10.sp
                    )
                }
            }
        }

        // Non-focus-stealing commercial break badge in top-right when HUD is hidden
        AnimatedVisibility(
            visible = commercialDetectionEnabled && commercialState.inCommercial && !showOsd && !anySubOverlayOpen && errorMessage == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = if (showCrunchToast && activeCrunchTimeAlert != null) 118.dp else 24.dp, end = 32.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF0D0D11).copy(alpha = 0.90f))
                    .border(1.dp, TvColors.HairlineStrong, RoundedCornerShape(8.dp))
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFF59E0B))
                )
                Text(
                    text = when {
                        shouldAutoMuteNow -> "AD BREAK · MUTED"
                        isSeekableStream -> "AD BREAK · OK to Skip"
                        else -> "AD BREAK"
                    },
                    color = Color(0xFFF59E0B),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.8.sp
                )
            }
        }

        AnimatedVisibility(
            visible = showOsd && !anySubOverlayOpen && errorMessage == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.35f to TvColors.Background.copy(alpha = 0.72f),
                                1f to TvColors.Background.copy(alpha = 0.96f)
                            )
                        )
                        .padding(horizontal = 42.dp, vertical = 26.dp)
                ) {
                    if (matchedGame != null) {
                        HudLiveGameStrip(
                            matched = matchedGame,
                            summary = matchedSummary,
                            isLoading = isLoadingGameStats && matchedSummary == null
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    when (target) {
                        is FullscreenPlaybackTarget.Live -> {
                            val ch = target.channel
                            val program = ch.resolvedCurrentProgram(epgByStreamId)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TvLivePill("LIVE")
                                Text(
                                    text = ch.name.uppercase(),
                                    color = TvColors.TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 1.2.sp
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = program?.title ?: ch.name,
                                color = TvColors.TextPrimary,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.4).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val frac = program?.progressFraction() ?: 0f
                            if (liveTimeshiftActive && timeshiftBufferedMs > 0L) {
                                val behindMs = (durationMs - positionMs).coerceAtLeast(0L)
                                val liveTag = if (behindMs > 12_000L) "−${formatDuration(behindMs)} BEHIND LIVE" else "LIVE · TIMESHIFT ${formatDuration(timeshiftBufferedMs)}"
                                Spacer(Modifier.height(4.dp))
                                Text(liveTag, color = if (behindMs > 12_000L) Color(0xFFF59E0B) else TvColors.HuluGreen, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(6.dp))
                                SeekProgressBarWithCommercials(
                                    progressFraction = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 1f,
                                    durationMs = durationMs,
                                    spans = commercialState.spans,
                                    activeSpanStartMs = if (commercialState.inCommercial) commercialState.activeSpanStartMs else -1L,
                                    currentPosMs = positionMs,
                                    highlights = highlights
                                )
                            } else if (frac > 0f) {
                                Spacer(Modifier.height(8.dp))
                                TvSlimProgressBar(
                                    progress = frac,
                                    fillColor = TvColors.Accent,
                                    trackColor = Color.White.copy(alpha = 0.16f),
                                    modifier = Modifier
                                        .fillMaxWidth(0.45f)
                                        .height(3.dp)
                                )
                            }
                        }

                        is FullscreenPlaybackTarget.CatchUp -> {
                            Text(
                                text = "↺ CATCH-UP · ${target.channel.name.uppercase()}",
                                color = TvColors.HuluGreen,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.0.sp
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(target.program.title, color = TvColors.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            val frac = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                            Text("${formatDuration(positionMs)} / ${formatDuration(durationMs)}", color = TvColors.TextSecondary, fontSize = 12.sp)
                            Spacer(Modifier.height(8.dp))
                            SeekProgressBarWithCommercials(
                                progressFraction = frac,
                                durationMs = durationMs,
                                spans = commercialState.spans,
                                activeSpanStartMs = if (commercialState.inCommercial) commercialState.activeSpanStartMs else -1L,
                                currentPosMs = positionMs,
                                highlights = highlights
                            )
                        }

                        is FullscreenPlaybackTarget.Movie -> {
                            Text("MOVIE · ON DEMAND", color = TvColors.HuluGreen, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.0.sp)
                            Spacer(Modifier.height(6.dp))
                            Text(target.movie.name, color = TvColors.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            val frac = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                            Text("${formatDuration(positionMs)} / ${formatDuration(durationMs)}", color = TvColors.TextSecondary, fontSize = 12.sp)
                            Spacer(Modifier.height(8.dp))
                            SeekProgressBarWithCommercials(
                                progressFraction = frac,
                                durationMs = durationMs,
                                spans = commercialState.spans,
                                activeSpanStartMs = if (commercialState.inCommercial) commercialState.activeSpanStartMs else -1L,
                                currentPosMs = positionMs,
                                highlights = highlights
                            )
                        }

                        is FullscreenPlaybackTarget.Episode -> {
                            Text(
                                text = "${target.series.name.uppercase()} · S${target.episode.seasonNumber}E${target.episode.episodeNumber}",
                                color = TvColors.HuluGreen,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.0.sp
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(target.episode.title, color = TvColors.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            val frac = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                            Text("${formatDuration(positionMs)} / ${formatDuration(durationMs)}", color = TvColors.TextSecondary, fontSize = 12.sp)
                            Spacer(Modifier.height(8.dp))
                            SeekProgressBarWithCommercials(
                                progressFraction = frac,
                                durationMs = durationMs,
                                spans = commercialState.spans,
                                activeSpanStartMs = if (commercialState.inCommercial) commercialState.activeSpanStartMs else -1L,
                                currentPosMs = positionMs,
                                highlights = highlights
                            )
                            Spacer(Modifier.height(8.dp))
                        }

                        is FullscreenPlaybackTarget.Cast -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TvLivePill(target.source.uppercase())
                                Text(
                                    text = target.subtitle.uppercase(),
                                    color = TvColors.TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 1.1.sp
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = target.title,
                                color = TvColors.TextPrimary,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val frac = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                            val durLabel = if (durationMs > 0L) "${formatDuration(positionMs)} / ${formatDuration(durationMs)}" else formatDuration(positionMs)
                            Text(durLabel, color = TvColors.TextSecondary, fontSize = 12.sp)
                            Spacer(Modifier.height(8.dp))
                            SeekProgressBarWithCommercials(
                                progressFraction = frac,
                                durationMs = durationMs,
                                spans = commercialState.spans,
                                activeSpanStartMs = if (commercialState.inCommercial) commercialState.activeSpanStartMs else -1L,
                                currentPosMs = positionMs,
                                highlights = highlights
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (activeCrunchTimeAlert != null) {
                            PlayerPillButton(
                                label = "Jump: ${activeCrunchTimeAlert.scoreText}",
                                primary = true
                            ) {
                                onJumpToCrunchTimeAlert(activeCrunchTimeAlert)
                            }
                        }
                        if (isSeekableStream && commercialDetectionEnabled && (commercialState.inCommercial || CommercialTimelineCache.spanContaining(mediaKey, positionMs) != null)) {
                            PlayerPillButton(
                                label = "Skip Ad ⏭",
                                primary = true
                            ) {
                                performSmartSkip()
                            }
                        }
                        if (undoSkipFromPosMs >= 0L) {
                            PlayerPillButton(
                                label = "↩ Undo Skip",
                                accent = true
                            ) {
                                val backTo = undoSkipFromPosMs
                                undoSkipFromPosMs = -1L
                                undoSkipDeadlineMs = 0L
                                suppressAutoSkipUntilMs = System.currentTimeMillis() + 15_000L
                                exoPlayer.seekTo(backTo)
                                atomicPlaybackPosMs.set(backTo)
                                positionMs = backTo
                                captionEngine?.resetStream()
                                ccNotice = "Returned before ad skip"
                                osdTick++
                            }
                        }
                        if (shouldAutoMuteNow) {
                            PlayerPillButton(
                                label = "🔊 Unmute Ad",
                                accent = true
                            ) {
                                userOverrodeMuteForBreak = true
                                exoPlayer.volume = 1f
                                osdTick++
                            }
                        }
                        PlayerPillButton(
                            label = when {
                                aiCcEnabled && modelState is ModelDownloadState.Downloading ->
                                    "AI CC ${(modelState as ModelDownloadState.Downloading).progressPercent}%"
                                aiCcEnabled -> "Subtitles: ON"
                                aiCcAlwaysListen -> "AI CC: Hidden"
                                else -> "AI CC: Off"
                            },
                            accent = aiCcEnabled,
                            modifier = Modifier.focusRequester(firstOsdFocus)
                        ) {
                            onSetAiCcEnabled(!aiCcEnabled)
                            osdTick++
                        }
                        PlayerPillButton(
                            label = if (nativeCcEnabled) "CC: ON" else "CC",
                            accent = nativeCcEnabled
                        ) {
                            if (!nativeCcEnabled && !hasNativeCaptions) {
                                ccNotice = "No embedded CC on this stream — try AI CC"
                            } else {
                                onSetNativeCcEnabled(!nativeCcEnabled)
                            }
                            osdTick++
                        }
                        if (matchedGame != null) {
                            PlayerPillButton("Stats", accent = true) {
                                showStatsOverlay = true
                                onLoadGameStats(matchedGame.game, false)
                            }
                            val isPinnedHere = matchedGame.game.id in pinnedScoreGameIds
                            PlayerPillButton(
                                label = if (isPinnedHere) "Pinned ✓" else "Pin Score",
                                accent = isPinnedHere
                            ) {
                                onTogglePinScoreGame(matchedGame.game.id)
                                osdTick++
                            }
                        }
                        if (pinnedScoreGames.isNotEmpty()) {
                            PlayerPillButton("Unpin (${pinnedScoreGames.size})") {
                                onClearPinnedScoreGames()
                                osdTick++
                            }
                        }
                        PlayerPillButton("Smart Recap ✦", accent = true) {
                            showSmartRecapOverlay = true
                            onLoadSmartRecap(positionMs, false)
                        }
                        if (isSeekableStream) {
                            PlayerPillButton("↺ -15s + CC") {
                                onInstantReplay()
                                osdTick++
                            }
                        }
                        if (target is FullscreenPlaybackTarget.Live) {
                            if (bounceChannelAId.isNotBlank() && bounceChannelBId.isNotBlank()) {
                                val otherName = if (target.channel.streamId == bounceChannelAId) bounceChannelBName else bounceChannelAName
                                PlayerPillButton(
                                    label = "⇄ Flip: ${otherName.take(12)}",
                                    primary = commercialState.inCommercial,
                                    accent = !commercialState.inCommercial
                                ) {
                                    onFlipBounce()
                                    osdTick++
                                }
                            } else {
                                PlayerPillButton("⇄ Set Flip") {
                                    onPinBounceCurrent()
                                    osdTick++
                                }
                            }
                        }
                        if (isSeekableStream) {
                            val nextHl = HighlightTimelineCache.nextAfter(mediaKey, positionMs)
                            if (nextHl != null) {
                                PlayerPillButton("Next ✦") {
                                    exoPlayer.seekTo(nextHl.timestampMs)
                                    atomicPlaybackPosMs.set(nextHl.timestampMs)
                                    positionMs = nextHl.timestampMs
                                    captionEngine?.resetStream()
                                    ccNotice = "${formatDuration(nextHl.timestampMs)} · ${nextHl.label}"
                                    osdTick++
                                }
                            }
                            val cueTotal = CaptionTimelineCache.cueCount(mediaKey)
                            PlayerPillButton(
                                label = if (highlights.isNotEmpty()) "Moments (${highlights.size})" else "Moments"
                            ) {
                                highlights = HighlightTimelineCache.highlightsFor(mediaKey)
                                showMomentsOverlay = true
                            }
                        }
                        if (liveSportsSwitcherEntries.isNotEmpty()) {
                            PlayerPillButton("Games (${liveSportsSwitcherEntries.size})") {
                                showGamesSwitcher = true
                            }
                        }
                        if (hasPreviousChannel && target is FullscreenPlaybackTarget.Live) {
                            PlayerPillButton("↩ Prev") {
                                onTunePreviousChannel()
                            }
                        }
                        when (target) {
                            is FullscreenPlaybackTarget.Live -> {
                                if (target.channel.hasCatchUp) {
                                    PlayerPillButton("↺ Restart Show", accent = true) {
                                        onRestartCurrentShow(target.channel)
                                    }
                                    PlayerPillButton("Catch-Up") {
                                        onOpenCatchUp(target.channel)
                                    }
                                }
                            }
                            is FullscreenPlaybackTarget.CatchUp -> {
                                PlayerPillButton("● Go Live", primary = true) {
                                    onGoLive(target.channel)
                                }
                            }
                            is FullscreenPlaybackTarget.Episode -> {
                                val idx = target.seasonEpisodes.indexOfFirst { it.id == target.episode.id }
                                val nextEp = if (idx >= 0 && idx + 1 < target.seasonEpisodes.size) {
                                    target.seasonEpisodes[idx + 1]
                                } else null
                                if (nextEp != null) {
                                    PlayerPillButton("Next Episode ▶", primary = true) {
                                        onPlayNextEpisode(target.series, nextEp, target.seasonEpisodes)
                                    }
                                }
                            }
                            is FullscreenPlaybackTarget.Movie -> Unit
                            is FullscreenPlaybackTarget.Cast -> Unit
                        }
                        PlayerPillButton(
                            label = if (bufferProfile == BufferProfile.TRAVEL_HIGH) "Buffer: Travel" else "Buffer: Fast",
                            accent = bufferProfile == BufferProfile.TRAVEL_HIGH
                        ) { onToggleBufferProfile() }
                        val audioLabel = when (smartAudioProfile) {
                            SmartAudioProfile.OFF -> "Audio: Off"
                            SmartAudioProfile.SMART_TV_2_1 -> "Audio: Smart 2.1"
                            SmartAudioProfile.NIGHT_MODE -> "Audio: Night"
                        }
                        PlayerPillButton(
                            label = audioLabel,
                            accent = smartAudioProfile != SmartAudioProfile.OFF
                        ) {
                            onCycleSmartAudioProfile()
                            osdTick++
                        }
                        if (liveChannels.isNotEmpty()) {
                            PlayerPillButton("Guide ☰") {
                                showMiniGuide = true
                            }
                        }
                        if (liveTimeshiftActive && durationMs > 0L && (durationMs - positionMs) > 12_000L) {
                            PlayerPillButton("● Jump to Live", primary = true) {
                                val edge = (durationMs - 2_000L).coerceAtLeast(0L)
                                exoPlayer.seekTo(edge)
                                positionMs = edge
                                osdTick++
                            }
                        }
                        PlayerPillButton("Exit") { onClose() }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (target is FullscreenPlaybackTarget.Live) {
                            "◀▶ Controls  •  ▲ Hide HUD  •  ▲▼ Channel (HUD hidden)  •  Back Exit"
                        } else {
                            "◀▶ Controls / Seek  •  ▲ Hide HUD  •  Back Exit"
                        },
                        color = TvColors.TextMuted,
                        fontSize = 11.sp
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showMiniGuide && liveChannels.isNotEmpty(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            val currentChannelId = (target as? FullscreenPlaybackTarget.Live)?.channel?.streamId
            val filtered = remember(liveChannels, miniGuideFilter, favoriteChannelIds, sportsByChannelId) {
                when (miniGuideFilter) {
                    "favorites" -> liveChannels.filter { it.streamId in favoriteChannelIds }
                    "sports" -> liveChannels.filter { it.streamId in sportsByChannelId }
                    "catchup" -> liveChannels.filter { it.hasCatchUp }
                    else -> liveChannels
                }.take(80)
            }
            Box(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .width(380.dp)
                        .background(TvColors.Background.copy(alpha = 0.90f))
                        .border(1.dp, Color.White.copy(alpha = 0.12f))
                        .padding(horizontal = 18.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("MINI-GUIDE", color = TvColors.HuluGreen, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.0.sp)
                            Text("${filtered.size} channels", color = TvColors.TextSecondary, fontSize = 11.sp)
                        }
                        PlayerPillButton(
                            label = "Close",
                            primary = true,
                            modifier = Modifier.focusRequester(miniGuideCloseFocus)
                        ) {
                            showMiniGuide = false
                            osdTick++
                            runCatching { rootFocusRequester.requestFocus() }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("all" to "All", "favorites" to "Favs", "sports" to "Sports", "catchup" to "Catch-Up").forEach { (id, label) ->
                            PlayerPillButton(label = label, accent = miniGuideFilter == id) {
                                miniGuideFilter = id
                            }
                        }
                    }
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth().weight(1f)
                    ) {
                        items(filtered, key = { it.streamId }) { ch ->
                            val isCurrent = ch.streamId == currentChannelId
                            val badge = sportsByChannelId[ch.streamId]
                            Surface(
                                onClick = {
                                    showMiniGuide = false
                                    onSelectChannelFromMiniGuide(ch)
                                },
                                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = if (isCurrent) TvColors.HuluGreen.copy(alpha = 0.22f) else TvColors.SurfaceElevated.copy(alpha = 0.78f),
                                    contentColor = TvColors.TextPrimary,
                                    focusedContainerColor = TvColors.FocusRing,
                                    focusedContentColor = TvColors.Background
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${ch.number}  ${ch.name}",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (badge != null) {
                                            Text(
                                                text = badge.badgeText,
                                                color = TvColors.HuluGreen,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Black
                                            )
                                        }
                                    }
                                    Text(
                                        text = ch.resolvedCurrentProgram(epgByStreamId)?.title ?: if (ch.hasCatchUp) "Catch-Up available" else "Live Channel",
                                        fontSize = 11.sp,
                                        color = TvColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showStatsOverlay && matchedGame != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            val mg = matchedGame
            if (mg != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    GameBoxScoreOverlay(
                        matched = mg,
                        summary = matchedSummary,
                        isLoading = isLoadingGameStats,
                        closeFocusRequester = statsCloseFocus,
                        onRefresh = { onLoadGameStats(mg.game, true) },
                        onClose = {
                            showStatsOverlay = false
                            osdTick++
                            runCatching { rootFocusRequester.requestFocus() }
                        }
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showGamesSwitcher && liveSportsSwitcherEntries.isNotEmpty(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            val currentChannelId = (target as? FullscreenPlaybackTarget.Live)?.channel?.streamId
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .padding(bottom = 36.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(TvColors.Background.copy(alpha = 0.94f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "LIVE SPORTS SWITCHER",
                                color = TvColors.HuluGreen,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.0.sp
                            )
                            Text(
                                text = "${liveSportsSwitcherEntries.size} live games matched to your channels",
                                color = TvColors.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (pinnedScoreGames.isNotEmpty()) {
                                PlayerPillButton("Unpin All") {
                                    onClearPinnedScoreGames()
                                }
                            }
                            if (activeCrunchTimeAlert != null) {
                                PlayerPillButton("Dismiss Alert") {
                                    onDismissCrunchTimeAlert(activeCrunchTimeAlert.game.id)
                                }
                            }
                            PlayerPillButton(
                                label = "Close",
                                primary = true,
                                modifier = Modifier.focusRequester(gamesSwitcherFocus)
                            ) {
                                showGamesSwitcher = false
                                osdTick++
                                runCatching { rootFocusRequester.requestFocus() }
                            }
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(liveSportsSwitcherEntries, key = { it.game.id }) { entry ->
                            val isCurrent = currentChannelId == entry.channelId
                            val isPinned = entry.game.id in pinnedScoreGameIds
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Surface(
                                    onClick = {
                                        showGamesSwitcher = false
                                        onSwitchToSportsEntry(entry)
                                    },
                                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                                    colors = ClickableSurfaceDefaults.colors(
                                        containerColor = if (isCurrent) TvColors.HuluGreen.copy(alpha = 0.22f) else TvColors.SurfaceElevated,
                                        contentColor = TvColors.TextPrimary,
                                        focusedContainerColor = TvColors.FocusRing,
                                        focusedContentColor = TvColors.Background
                                    ),
                                    border = ClickableSurfaceDefaults.border(
                                        border = Border(
                                            border = androidx.compose.foundation.BorderStroke(
                                                width = if (entry.isCrunchTime || isCurrent) 1.5.dp else 1.dp,
                                                color = if (entry.isCrunchTime || isCurrent) TvColors.HuluGreen else Color.White.copy(alpha = 0.14f)
                                            ),
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                    ),
                                    modifier = Modifier.width(230.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = entry.game.league,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Black,
                                                letterSpacing = 0.8.sp
                                            )
                                            if (entry.isCrunchTime) {
                                                Text("CRUNCH", fontSize = 9.sp, fontWeight = FontWeight.Black)
                                            } else if (isCurrent) {
                                                Text("WATCHING", fontSize = 9.sp, fontWeight = FontWeight.Black)
                                            }
                                        }
                                        Text(
                                            text = entry.scoreText,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (entry.isCrunchTime) entry.crunchReason else entry.game.statusDetail,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = entry.channelName,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                PlayerPillButton(
                                    label = if (isPinned) "Pinned ✓" else "Pin Score",
                                    accent = isPinned
                                ) {
                                    onTogglePinScoreGame(entry.game.id)
                                }
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showSmartRecapOverlay,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.58f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.76f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(TvColors.Background.copy(alpha = 0.95f))
                        .border(1.dp, TvColors.HuluGreen.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "SMART RECAP",
                                    color = TvColors.HuluGreen,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 1.0.sp
                                )
                                activeSmartRecap?.source?.takeIf { it.isNotBlank() }?.let { src ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color.White.copy(alpha = 0.12f))
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    ) {
                                        Text(src, color = TvColors.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (isLoadingSmartRecap) {
                                    CircularProgressIndicator(
                                        color = TvColors.HuluGreen,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            Text(
                                text = activeSmartRecap?.headline ?: "Building Smart Recap…",
                                color = TvColors.TextPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            activeSmartRecap?.subtitle?.takeIf { it.isNotBlank() && it != activeSmartRecap.headline }?.let { sub ->
                                Text(
                                    text = sub,
                                    color = TvColors.TextMuted,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PlayerPillButton(
                                label = if (isLoadingSmartRecap) "Loading…" else "Refresh (Cloud)",
                                accent = true
                            ) {
                                if (!isLoadingSmartRecap) {
                                    onLoadSmartRecap(positionMs, true)
                                }
                            }
                            PlayerPillButton(
                                label = "Close",
                                primary = true,
                                modifier = Modifier.focusRequester(smartRecapCloseFocus)
                            ) {
                                showSmartRecapOverlay = false
                                osdTick++
                                runCatching { rootFocusRequester.requestFocus() }
                            }
                        }
                    }

                    if (isLoadingSmartRecap && activeSmartRecap == null) {
                        Text(
                            text = "Pulling stats, captions, and live context…",
                            color = TvColors.TextSecondary,
                            fontSize = 14.sp
                        )
                    } else if (activeSmartRecap != null) {
                        Text(
                            text = activeSmartRecap.summary,
                            color = TvColors.TextPrimary,
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (activeSmartRecap.bullets.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(TvColors.SurfaceElevated.copy(alpha = 0.65f))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = "HIGHLIGHTS & STATS",
                                    color = TvColors.TextMuted,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.8.sp
                                )
                                activeSmartRecap.bullets.forEach { bullet ->
                                    Text(
                                        text = "•  $bullet",
                                        color = TvColors.TextSecondary,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        if (activeSmartRecap.entities.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(TvColors.SurfaceElevated)
                                    .border(1.dp, TvColors.Hairline, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "ON SCREEN & MENTIONED",
                                    color = TvColors.Accent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.8.sp
                                )
                                activeSmartRecap.entities.forEach { entity ->
                                    Column {
                                        Text(entity.name, color = TvColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        if (entity.detail.isNotBlank()) {
                                            Text(entity.detail, color = TvColors.TextMuted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // #4 & #7 Highlights & Recent Quotes Drawer
        AnimatedVisibility(
            visible = showMomentsOverlay,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            val recentQuotes = remember(showMomentsOverlay, mediaKey) {
                if (showMomentsOverlay) CaptionTimelineCache.recentCues(mediaKey, limit = 14).reversed() else emptyList()
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxWidth(0.46f)
                        .padding(24.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(TvColors.Surface.copy(alpha = 0.96f))
                        .border(1.dp, TvColors.HairlineStrong, RoundedCornerShape(14.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Highlights & Quotes", color = TvColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PlayerPillButton("+ Bookmark") {
                                HighlightTimelineCache.record(
                                    mediaKey = mediaKey,
                                    timestampMs = positionMs,
                                    label = "Bookmark at ${formatDuration(positionMs)}",
                                    kind = HighlightKind.MANUAL_BOOKMARK
                                )
                                highlights = HighlightTimelineCache.highlightsFor(mediaKey)
                            }
                            PlayerPillButton(
                                label = "Close",
                                primary = true,
                                modifier = Modifier.focusRequester(momentsCloseFocus)
                            ) {
                                showMomentsOverlay = false
                                osdTick++
                                runCatching { rootFocusRequester.requestFocus() }
                            }
                        }
                    }

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth().height(380.dp)
                    ) {
                        if (highlights.isNotEmpty()) {
                            item {
                                Text("TIMELINE MARKERS", color = Color(0xFF38BDF8), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.9.sp)
                            }
                            items(highlights.reversed(), key = { "hl_${it.timestampMs}_${it.label}" }) { hl ->
                                Surface(
                                    onClick = {
                                        exoPlayer.seekTo(hl.timestampMs)
                                        atomicPlaybackPosMs.set(hl.timestampMs)
                                        positionMs = hl.timestampMs
                                        captionEngine?.resetStream()
                                        showMomentsOverlay = false
                                        osdTick++
                                        runCatching { rootFocusRequester.requestFocus() }
                                    },
                                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                                    colors = ClickableSurfaceDefaults.colors(
                                        containerColor = TvColors.SurfaceElevated,
                                        contentColor = TvColors.TextPrimary,
                                        focusedContainerColor = TvColors.FocusRing,
                                        focusedContentColor = TvColors.Background
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Text(formatDuration(hl.timestampMs), color = Color(0xFF38BDF8), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        Text(hl.label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                        if (recentQuotes.isNotEmpty()) {
                            item {
                                Spacer(Modifier.height(6.dp))
                                Text("RECENT CAPTIONS (PRESS OK TO JUMP)", color = TvColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.9.sp)
                            }
                            items(recentQuotes, key = { "q_${it.startMs}_${it.text.hashCode()}" }) { cue ->
                                Surface(
                                    onClick = {
                                        exoPlayer.seekTo(cue.startMs)
                                        atomicPlaybackPosMs.set(cue.startMs)
                                        positionMs = cue.startMs
                                        captionEngine?.resetStream()
                                        showMomentsOverlay = false
                                        osdTick++
                                        runCatching { rootFocusRequester.requestFocus() }
                                    },
                                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                                    colors = ClickableSurfaceDefaults.colors(
                                        containerColor = TvColors.SurfaceElevated.copy(alpha = 0.7f),
                                        contentColor = TvColors.TextPrimary,
                                        focusedContainerColor = TvColors.FocusRing,
                                        focusedContentColor = TvColors.Background
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                    ) {
                                        Text(formatDuration(cue.startMs), color = TvColors.Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        Text(cue.text, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                        if (highlights.isEmpty() && recentQuotes.isEmpty()) {
                            item {
                                Text(
                                    text = "No markers yet. Tap + Bookmark or turn on AI CC to detect plays, segment shifts, and searchable quotes.",
                                    color = TvColors.TextSecondary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HudLiveGameStrip(
    matched: MatchedPlayingGame,
    summary: GameStatsSummary?,
    isLoading: Boolean
) {
    val g = matched.game
    val isLive = (summary?.state ?: g.state) == "in"
    val awayAbbrev = (summary?.awayAbbrev?.ifBlank { g.awayAbbrev } ?: g.awayAbbrev).ifBlank { g.awayTeam }
    val homeAbbrev = (summary?.homeAbbrev?.ifBlank { g.homeAbbrev } ?: g.homeAbbrev).ifBlank { g.homeTeam }
    val awayScore = summary?.awayScore?.ifBlank { g.awayScore } ?: g.awayScore
    val homeScore = summary?.homeScore?.ifBlank { g.homeScore } ?: g.homeScore
    val status = summary?.statusDetail?.ifBlank { g.statusDetail } ?: g.statusDetail
    val awayLs = if (!summary?.awayLinescores.isNullOrEmpty()) summary!!.awayLinescores else g.awayLinescores
    val homeLs = if (!summary?.homeLinescores.isNullOrEmpty()) summary!!.homeLinescores else g.homeLinescores
    val situation = summary?.situationText?.ifBlank { g.situationText } ?: g.situationText
    val leaders = if (!summary?.leaders.isNullOrEmpty()) summary!!.leaders else g.leaders
    val lastPlay = summary?.recentPlays?.firstOrNull()

    Column(
        modifier = Modifier
            .fillMaxWidth(0.78f)
            .clip(RoundedCornerShape(10.dp))
            .background(TvColors.SurfaceElevated.copy(alpha = 0.88f))
            .border(1.dp, TvColors.HuluGreen.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isLive) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(TvColors.HuluGreen)
                )
            }
            Text(
                text = g.league,
                color = TvColors.HuluGreen,
                fontSize = 10.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.8.sp
            )
            val scoreDisplay = if (awayScore.isNotBlank() && homeScore.isNotBlank()) {
                "$awayAbbrev $awayScore  –  $homeScore $homeAbbrev"
            } else {
                "$awayAbbrev @ $homeAbbrev"
            }
            Text(
                text = scoreDisplay,
                color = TvColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            if (status.isNotBlank()) {
                Text(
                    text = status,
                    color = TvColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (summary?.awayWinPct != null && summary.homeWinPct != null) {
                val favTeam = if (summary.homeWinPct >= summary.awayWinPct) "$homeAbbrev ${summary.homeWinPct}%" else "$awayAbbrev ${summary.awayWinPct}%"
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(TvColors.HuluGreen.copy(alpha = 0.18f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(favTeam, color = TvColors.HuluGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White.copy(alpha = 0.10f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(matched.matchSource, color = TvColors.TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
            if (isLoading) {
                CircularProgressIndicator(
                    color = TvColors.HuluGreen,
                    strokeWidth = 1.5.dp,
                    modifier = Modifier.size(12.dp)
                )
            }
        }

        val line2Parts = buildList {
            if (awayLs.isNotEmpty() && homeLs.isNotEmpty()) {
                add("$awayAbbrev ${awayLs.joinToString("-")}  |  $homeAbbrev ${homeLs.joinToString("-")}")
            }
            if (situation.isNotBlank()) {
                add(situation)
            } else if (lastPlay != null && lastPlay.text.isNotBlank()) {
                val prefix = listOf(lastPlay.clock, lastPlay.period).filter { it.isNotBlank() }.joinToString(" ")
                add(if (prefix.isNotBlank()) "Last: $prefix — ${lastPlay.text}" else "Last: ${lastPlay.text}")
            }
            if (isEmpty() && leaders.isNotEmpty()) {
                add(leaders.take(2).joinToString("  •  ") { "${it.category}: ${it.playerName} (${it.displayValue})" })
            }
        }
        if (line2Parts.isNotEmpty()) {
            Text(
                text = line2Parts.joinToString("   •   "),
                color = TvColors.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (leaders.isNotEmpty() && (situation.isNotBlank() || lastPlay != null || awayLs.isNotEmpty())) {
            Text(
                text = leaders.take(3).joinToString("  •  ") { "${it.teamAbbrev} ${it.category}: ${it.playerName} ${it.displayValue}" },
                color = TvColors.TextMuted,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@kotlin.OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GameBoxScoreOverlay(
    matched: MatchedPlayingGame,
    summary: GameStatsSummary?,
    isLoading: Boolean,
    closeFocusRequester: FocusRequester,
    onRefresh: () -> Unit,
    onClose: () -> Unit
) {
    val g = matched.game
    val awayAbbrev = (summary?.awayAbbrev?.ifBlank { g.awayAbbrev } ?: g.awayAbbrev).ifBlank { g.awayTeam }
    val homeAbbrev = (summary?.homeAbbrev?.ifBlank { g.homeAbbrev } ?: g.homeAbbrev).ifBlank { g.homeTeam }
    val awayName = summary?.awayTeam?.ifBlank { g.awayTeam } ?: g.awayTeam
    val homeName = summary?.homeTeam?.ifBlank { g.homeTeam } ?: g.homeTeam
    val awayScore = summary?.awayScore?.ifBlank { g.awayScore } ?: g.awayScore
    val homeScore = summary?.homeScore?.ifBlank { g.homeScore } ?: g.homeScore
    val status = summary?.statusDetail?.ifBlank { g.statusDetail } ?: g.statusDetail
    val isLive = (summary?.state ?: g.state) == "in"
    val awayLs = if (!summary?.awayLinescores.isNullOrEmpty()) summary!!.awayLinescores else g.awayLinescores
    val homeLs = if (!summary?.homeLinescores.isNullOrEmpty()) summary!!.homeLinescores else g.homeLinescores
    val situation = summary?.situationText?.ifBlank { g.situationText } ?: g.situationText
    val teamStats = summary?.teamStats.orEmpty()
    val leaders: List<SportsStatLeader> = if (!summary?.leaders.isNullOrEmpty()) summary!!.leaders else g.leaders
    val topPlayers = summary?.topPlayers.orEmpty()
    val recentPlays = summary?.recentPlays.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth(0.90f)
            .clip(RoundedCornerShape(16.dp))
            .background(TvColors.Background.copy(alpha = 0.94f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
            .padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isLive) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(TvColors.HuluGreen)
                        )
                    }
                    Text(
                        text = "${g.league}  ·  ${status.ifBlank { "MATCHUP" }}",
                        color = TvColors.HuluGreen,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.0.sp
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White.copy(alpha = 0.10f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("Matched: ${matched.matchSource}", color = TvColors.TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    if (isLoading && summary == null) {
                        CircularProgressIndicator(
                            color = TvColors.HuluGreen,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Text(
                    text = if (awayScore.isNotBlank() && homeScore.isNotBlank()) {
                        "$awayName  $awayScore   –   $homeScore  $homeName"
                    } else {
                        "$awayName @ $homeName"
                    },
                    color = TvColors.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PlayerPillButton(label = if (isLoading) "Refreshing…" else "Refresh", accent = true) { onRefresh() }
                PlayerPillButton(
                    label = "Close",
                    primary = true,
                    modifier = Modifier.focusRequester(closeFocusRequester)
                ) { onClose() }
            }
        }

        // Situation & Win Probability bar
        if (situation.isNotBlank() || (summary?.awayWinPct != null && summary.homeWinPct != null)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(TvColors.SurfaceElevated.copy(alpha = 0.72f))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (situation.isNotBlank()) {
                    Text(
                        text = situation,
                        color = TvColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (summary?.awayWinPct != null && summary.homeWinPct != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(start = if (situation.isNotBlank()) 12.dp else 0.dp)
                    ) {
                        Text("$awayAbbrev ${summary.awayWinPct}%", color = TvColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Box(
                            modifier = Modifier
                                .width(110.dp)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color.White.copy(alpha = 0.16f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth((summary.awayWinPct / 100f).coerceIn(0f, 1f))
                                    .background(TvColors.HuluGreen)
                            )
                        }
                        Text("${summary.homeWinPct}% $homeAbbrev", color = TvColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Period Linescore Table
        if (awayLs.isNotEmpty() || homeLs.isNotEmpty()) {
            val maxPeriods = maxOf(awayLs.size, homeLs.size)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(TvColors.SurfaceElevated.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text("TEAM", color = TvColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(72.dp))
                    for (i in 0 until maxPeriods) {
                        val header = if (g.league == "MLB") "${i + 1}" else if (i < 4) "${i + 1}" else "OT${if (i > 4) i - 3 else ""}"
                        Text(header, color = TvColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(34.dp))
                    }
                    Text("T", color = TvColors.HuluGreen, fontSize = 10.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(36.dp))
                }
                LinescoreTeamRow(awayAbbrev, awayLs, maxPeriods, awayScore)
                LinescoreTeamRow(homeAbbrev, homeLs, maxPeriods, homeScore)
            }
        }

        // 2-Column Body: Team Stats | Leaders & Top Players
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(TvColors.SurfaceElevated.copy(alpha = 0.55f))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(awayAbbrev, color = TvColors.HuluGreen, fontSize = 11.sp, fontWeight = FontWeight.Black)
                    Text("TEAM STATS", color = TvColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(homeAbbrev, color = TvColors.HuluGreen, fontSize = 11.sp, fontWeight = FontWeight.Black)
                }
                if (teamStats.isEmpty()) {
                    Text(
                        text = if (isLoading) "Loading box score…" else "Team stats not yet available",
                        color = TvColors.TextMuted,
                        fontSize = 11.sp
                    )
                } else {
                    teamStats.forEach { ts ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(ts.awayValue, color = TvColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(ts.label, color = TvColors.TextSecondary, fontSize = 11.sp)
                            Text(ts.homeValue, color = TvColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(TvColors.SurfaceElevated.copy(alpha = 0.55f))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text("LEADERS & TOP PLAYERS", color = TvColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                if (topPlayers.isEmpty() && leaders.isEmpty()) {
                    Text(
                        text = if (isLoading) "Loading leaders…" else "Player stats not yet available",
                        color = TvColors.TextMuted,
                        fontSize = 11.sp
                    )
                } else {
                    if (leaders.isNotEmpty()) {
                        leaders.take(4).forEach { l ->
                            Text(
                                text = "${l.teamAbbrev} · ${l.category}: ${l.playerName} (${l.displayValue})",
                                color = TvColors.TextPrimary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (topPlayers.isNotEmpty()) {
                        Spacer(Modifier.height(2.dp))
                        topPlayers.take(4).forEach { p ->
                            Text(
                                text = "${p.teamAbbrev} ${p.playerName} — ${p.summaryLine}",
                                color = TvColors.TextSecondary,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Recent Plays Strip
        if (recentPlays.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(TvColors.SurfaceElevated.copy(alpha = 0.45f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text("RECENT PLAYS", color = TvColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                recentPlays.take(3).forEach { play ->
                    val stamp = listOf(play.clock, play.period).filter { it.isNotBlank() }.joinToString(" · ")
                    Text(
                        text = if (stamp.isNotBlank()) "[$stamp]  ${play.text}" else play.text,
                        color = TvColors.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LinescoreTeamRow(
    abbrev: String,
    scores: List<String>,
    maxPeriods: Int,
    total: String
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(abbrev, color = TvColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(72.dp), maxLines = 1)
        for (i in 0 until maxPeriods) {
            Text(scores.getOrElse(i) { "-" }, color = TvColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.width(34.dp))
        }
        Text(total.ifBlank { "-" }, color = TvColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(36.dp))
    }
}

@kotlin.OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PlayerPillButton(
    label: String,
    primary: Boolean = false,
    accent: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        colors = ButtonDefaults.colors(
            containerColor = when {
                primary -> TvColors.HuluGreen
                accent -> TvColors.HuluGreen.copy(alpha = 0.22f)
                else -> TvColors.SurfaceElevated.copy(alpha = 0.88f)
            },
            contentColor = when {
                primary -> TvColors.OnAccent
                accent -> TvColors.HuluGreen
                else -> TvColors.TextPrimary
            },
            focusedContainerColor = TvColors.FocusRing,
            focusedContentColor = TvColors.Background
        )
    ) {
        Text(text = label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SeekProgressBarWithCommercials(
    progressFraction: Float,
    durationMs: Long,
    spans: List<CommercialSpan>,
    activeSpanStartMs: Long,
    currentPosMs: Long,
    highlights: List<TimelineHighlight> = emptyList()
) {
    val amber = Color(0xFFF59E0B)
    val cyan = Color(0xFF38BDF8)
    val progressColor = TvColors.HuluGreen.copy(alpha = 0.90f)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Spacer(
            modifier = Modifier
                .fillMaxWidth(0.50f)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .drawBehind {
                    drawRect(color = Color.White.copy(alpha = 0.18f))
                    val pWidth = size.width * progressFraction.coerceIn(0f, 1f)
                    if (pWidth > 0f) {
                        drawRect(
                            color = progressColor,
                            size = Size(pWidth, size.height)
                        )
                    }
                    if (durationMs > 0L) {
                        val minSegW = (size.width * 0.012f).coerceAtLeast(3f)
                        spans.forEach { span ->
                            val startX = (span.startMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * size.width
                            val endX = (span.endMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * size.width
                            val segW = (endX - startX).coerceAtLeast(minSegW).coerceAtMost(size.width - startX)
                            drawRect(
                                color = amber.copy(alpha = 0.92f),
                                topLeft = Offset(startX, 0f),
                                size = Size(segW, size.height)
                            )
                        }
                        if (activeSpanStartMs >= 0L && currentPosMs > activeSpanStartMs) {
                            val startX = (activeSpanStartMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * size.width
                            val endX = (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * size.width
                            val segW = (endX - startX).coerceAtLeast(minSegW).coerceAtMost(size.width - startX)
                            drawRect(
                                color = amber,
                                topLeft = Offset(startX, 0f),
                                size = Size(segW, size.height)
                            )
                        }
                        val tickW = 2.5.dp.toPx()
                        highlights.forEach { hl ->
                            val x = (hl.timestampMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * size.width
                            drawRect(
                                color = cyan,
                                topLeft = Offset((x - tickW / 2f).coerceAtLeast(0f), 0f),
                                size = Size(tickW, size.height)
                            )
                        }
                    }
                }
        )
        val adCount = spans.size + if (activeSpanStartMs >= 0L) 1 else 0
        if (adCount > 0 || highlights.isNotEmpty()) {
            val parts = buildList {
                if (adCount > 0) add(if (adCount == 1) "1 ad break (amber)" else "$adCount ad breaks (amber)")
                if (highlights.isNotEmpty()) add(if (highlights.size == 1) "1 highlight (cyan)" else "${highlights.size} highlights (cyan)")
            }
            Text(
                text = parts.joinToString(" · "),
                color = if (adCount > 0) amber else cyan,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun AiCaptionLayer(
    aiCcEnabled: Boolean,
    captionLinesFlow: kotlinx.coroutines.flow.StateFlow<List<String>>,
    statusMessageFlow: kotlinx.coroutines.flow.StateFlow<String?>,
    modelState: ModelDownloadState,
    ccNotice: String?,
    replayingCachedCc: Boolean,
    cachedCaptionLines: List<String>,
    captionTextColor: CaptionTextColor,
    captionBackgroundStyle: CaptionBackgroundStyle,
    captionTextSize: CaptionTextSize,
    modifier: Modifier = Modifier
) {
    val aiCaptionLines by captionLinesFlow.collectAsState()
    val aiStatusMessage by statusMessageFlow.collectAsState()

    val activeOverlayBanner = when {
        aiCcEnabled && modelState is ModelDownloadState.Downloading -> {
            "Downloading AI CC model… ${modelState.progressPercent}%"
        }
        aiCcEnabled && modelState is ModelDownloadState.Error -> modelState.message
        aiCcEnabled && !aiStatusMessage.isNullOrBlank() -> aiStatusMessage
        !ccNotice.isNullOrBlank() -> ccNotice
        else -> null
    }
    val captionShadow = remember(captionBackgroundStyle.useTextOutline) {
        if (captionBackgroundStyle.useTextOutline) {
            Shadow(color = Color.Black, offset = Offset(1.5f, 1.5f), blurRadius = 4f)
        } else {
            Shadow(color = Color.Black.copy(alpha = 0.55f), offset = Offset(0.5f, 1f), blurRadius = 2f)
        }
    }
    val displayedAiLines = if (replayingCachedCc) cachedCaptionLines else aiCaptionLines
    if (activeOverlayBanner != null) {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.78f))
                .padding(horizontal = 18.dp, vertical = 8.dp)
        ) {
            Text(
                text = activeOverlayBanner,
                color = TvColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    } else if (aiCcEnabled && displayedAiLines.isNotEmpty()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = modifier
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(captionBackgroundStyle.argb))
                .padding(horizontal = 20.dp, vertical = 9.dp)
        ) {
            displayedAiLines.forEach { line ->
                Text(
                    text = line,
                    color = Color(captionTextColor.argb),
                    fontSize = captionTextSize.spSize.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = captionTextSize.lineHeightSp.sp,
                    style = TextStyle(shadow = captionShadow),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private val EMPTY_CAPTION_LINES_FLOW: kotlinx.coroutines.flow.StateFlow<List<String>> =
    kotlinx.coroutines.flow.MutableStateFlow(emptyList())
private val EMPTY_CAPTION_STATUS_FLOW: kotlinx.coroutines.flow.StateFlow<String?> =
    kotlinx.coroutines.flow.MutableStateFlow(null)

private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) String.format("%d:%02d:%02d", hours, mins, secs)
    else String.format("%d:%02d", mins, secs)
}
