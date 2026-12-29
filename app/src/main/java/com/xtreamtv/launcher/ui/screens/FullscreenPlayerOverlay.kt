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
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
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
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.xtreamtv.launcher.data.captions.AiCaptionModelManager
import com.xtreamtv.launcher.data.captions.CaptionAudioTapProcessor
import com.xtreamtv.launcher.data.captions.CaptionEnginePool
import com.xtreamtv.launcher.data.captions.CaptionTimelineCache
import com.xtreamtv.launcher.data.captions.ModelDownloadState
import java.util.concurrent.atomic.AtomicLong
import com.xtreamtv.launcher.data.captions.OnDeviceCaptionEngine
import com.xtreamtv.launcher.data.model.AiCaptionModel
import com.xtreamtv.launcher.data.model.BufferProfile
import com.xtreamtv.launcher.data.model.FullscreenPlaybackTarget
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.SeriesEpisode
import com.xtreamtv.launcher.data.model.VodSeries
import com.xtreamtv.launcher.data.xtream.XtreamApi
import com.xtreamtv.launcher.ui.theme.TvColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun FullscreenPlayerOverlay(
    target: FullscreenPlaybackTarget,
    bufferProfile: BufferProfile = BufferProfile.FAST_ZAP,
    aiCaptionModel: AiCaptionModel = AiCaptionModel.KROKO_65M,
    aiCcEnabled: Boolean = false,
    nativeCcEnabled: Boolean = false,
    onSetAiCcEnabled: (Boolean) -> Unit = {},
    onSetNativeCcEnabled: (Boolean) -> Unit = {},
    onToggleBufferProfile: () -> Unit = {},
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
    }

    var activeUrl by remember(target) { mutableStateOf(primaryUrl) }
    var triedFallback by remember(target) { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var retryCount by remember(target, activeUrl) { mutableIntStateOf(0) }
    var reconnectingText by remember { mutableStateOf<String?>(null) }
    var showOsd by remember { mutableStateOf(true) }
    var osdTick by remember { mutableIntStateOf(0) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var hasNativeCaptions by remember(target) { mutableStateOf(false) }
    var ccNotice by remember { mutableStateOf<String?>(null) }
    var captionEngine by remember { mutableStateOf<OnDeviceCaptionEngine?>(null) }
    val mediaKey = remember(target) { CaptionTimelineCache.mediaKeyFor(target) }
    val isSeekableStream = target !is FullscreenPlaybackTarget.Live
    val atomicPlaybackPosMs = remember { AtomicLong(0L) }
    var replayingCachedCc by remember(target) { mutableStateOf(false) }
    var cachedCaptionLines by remember(target) { mutableStateOf<List<String>>(emptyList()) }

    val audioTap = remember {
        CaptionAudioTapProcessor { bytes, length, sampleRate, channelCount, isFloat ->
            captionEngine?.submitPcmChunk(
                pcmBytes = bytes,
                length = length,
                sampleRate = sampleRate,
                channelCount = channelCount,
                isFloat = isFloat,
                mediaPosMs = atomicPlaybackPosMs.get()
            )
        }
    }

    var pendingSeekMs by remember(target) {
        mutableLongStateOf(
            when (target) {
                is FullscreenPlaybackTarget.CatchUp -> target.resumePositionMs
                is FullscreenPlaybackTarget.Movie -> target.resumePositionMs
                is FullscreenPlaybackTarget.Episode -> target.resumePositionMs
                is FullscreenPlaybackTarget.Live -> 0L
            }
        )
    }

    val forcePcmForAiCc = aiCcEnabled && modelState is ModelDownloadState.Ready

    val exoPlayer = remember(context, bufferProfile, forcePcmForAiCc) {
        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(XtreamApi.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(if (bufferProfile == BufferProfile.TRAVEL_HIGH) 18_000 else 12_000)
            .setReadTimeoutMs(if (bufferProfile == BufferProfile.TRAVEL_HIGH) 28_000 else 18_000)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                bufferProfile.minBufferMs,
                bufferProfile.maxBufferMs,
                bufferProfile.playbackBufferMs,
                bufferProfile.rebufferMs
            )
            .build()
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
                return builder
                    .setAudioProcessors(arrayOf(audioTap))
                    .build()
            }
        }
        ExoPlayer.Builder(context, renderersFactory)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                volume = 1f
                repeatMode = Player.REPEAT_MODE_OFF
            }
    }

    // Lifecycle for on-device AI caption engine (kept warm in CaptionEnginePool across channel switches)
    DisposableEffect(aiCcEnabled, aiCaptionModel, modelState, mediaKey, isSeekableStream) {
        val ready = modelState as? ModelDownloadState.Ready
        if (aiCcEnabled && ready != null) {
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
            captionEngine = engine
            audioTap.tapEnabled = true
            onDispose {
                audioTap.tapEnabled = false
                engine.onTimedCueCommitted = null
                engine.onSpanTranscribed = null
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

    LaunchedEffect(target, exoPlayer) {
        captionEngine?.resetStream()
    }

    LaunchedEffect(aiCcEnabled, aiCaptionModel, modelState) {
        if (aiCcEnabled && (modelState is ModelDownloadState.NotDownloaded || modelState is ModelDownloadState.Error)) {
            modelManager.downloadModels(aiCaptionModel)
        }
    }

    LaunchedEffect(nativeCcEnabled, exoPlayer) {
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !nativeCcEnabled)
            .build()
    }

    LaunchedEffect(ccNotice) {
        if (ccNotice != null) {
            delay(2_800L)
            ccNotice = null
        }
    }

    val aiCaptionLines by (captionEngine?.captionLines ?: kotlinx.coroutines.flow.MutableStateFlow(emptyList())).collectAsState()
    val aiStatusMessage by (captionEngine?.statusMessage ?: kotlinx.coroutines.flow.MutableStateFlow(null)).collectAsState()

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

            override fun onTracksChanged(tracks: Tracks) {
                hasNativeCaptions = tracks.groups.any { group ->
                    group.type == C.TRACK_TYPE_TEXT && group.length > 0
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
                    if (aiCcEnabled && CaptionTimelineCache.isPositionCached(mediaKey, targetPos)) {
                        replayingCachedCc = true
                        cachedCaptionLines = CaptionTimelineCache.linesAt(mediaKey, targetPos)
                        audioTap.tapEnabled = false
                    } else {
                        replayingCachedCc = false
                        cachedCaptionLines = emptyList()
                        audioTap.tapEnabled = aiCcEnabled && modelState is ModelDownloadState.Ready
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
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
            exoPlayer.release()
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                exoPlayer.pause()
            } else if (event == Lifecycle.Event.ON_RESUME) {
                exoPlayer.playWhenReady = true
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
        errorMessage = null
        isBuffering = true
        showOsd = true
        osdTick++

        val builder = MediaItem.Builder().setUri(activeUrl)
        if (activeUrl.endsWith(".m3u8", ignoreCase = true)) {
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        exoPlayer.setMediaItem(builder.build())
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    LaunchedEffect(Unit) {
        runCatching { rootFocusRequester.requestFocus() }
    }

    LaunchedEffect(osdTick, showOsd) {
        if (showOsd && errorMessage == null) {
            delay(6_500L)
            showOsd = false
            runCatching { rootFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(showOsd, target, errorMessage) {
        if (showOsd && errorMessage == null) {
            delay(120L)
            runCatching { firstOsdFocus.requestFocus() }
        }
    }

    LaunchedEffect(target, exoPlayer, aiCcEnabled, isSeekableStream, mediaKey, modelState) {
        var tick = 0
        val readyModel = modelState is ModelDownloadState.Ready
        while (true) {
            val curPos = exoPlayer.currentPosition.coerceAtLeast(0L)
            atomicPlaybackPosMs.set(if (isSeekableStream) curPos else -1L)

            if (aiCcEnabled && isSeekableStream) {
                val cachedNow = CaptionTimelineCache.isPositionCached(mediaKey, curPos)
                if (cachedNow) {
                    if (!replayingCachedCc) {
                        captionEngine?.resetStream()
                    }
                    replayingCachedCc = true
                    cachedCaptionLines = CaptionTimelineCache.linesAt(mediaKey, curPos)
                    audioTap.tapEnabled = false
                } else {
                    replayingCachedCc = false
                    cachedCaptionLines = emptyList()
                    audioTap.tapEnabled = readyModel
                }
            } else {
                replayingCachedCc = false
                cachedCaptionLines = emptyList()
                audioTap.tapEnabled = aiCcEnabled && readyModel
            }

            if (tick % 5 == 0) {
                positionMs = curPos
                durationMs = exoPlayer.duration.coerceAtLeast(0L)
            }
            if (isSeekableStream && tick > 0 && tick % 50 == 0 && curPos > 0L) {
                onProgressUpdate(target, curPos, exoPlayer.duration.coerceAtLeast(0L))
            }
            tick++
            delay(200L)
        }
    }

    BackHandler { onClose() }

    val isSeekable = target !is FullscreenPlaybackTarget.Live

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
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (showOsd && errorMessage == null) {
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
                view.subtitleView?.visibility = if (nativeCcEnabled) View.VISIBLE else View.GONE
            },
            modifier = Modifier.fillMaxSize()
        )

        // On-device AI / download caption overlay
        val activeOverlayBanner = when {
            aiCcEnabled && modelState is ModelDownloadState.Downloading -> {
                val dl = modelState as ModelDownloadState.Downloading
                "Downloading AI CC model… ${dl.progressPercent}%"
            }
            aiCcEnabled && modelState is ModelDownloadState.Error -> {
                (modelState as ModelDownloadState.Error).message
            }
            aiCcEnabled && !aiStatusMessage.isNullOrBlank() -> aiStatusMessage
            !ccNotice.isNullOrBlank() -> ccNotice
            else -> null
        }
        val captionBottomPad = if (showOsd && errorMessage == null) 210.dp else 44.dp
        val displayedAiLines = if (replayingCachedCc) cachedCaptionLines else aiCaptionLines
        if (activeOverlayBanner != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = captionBottomPad, start = 48.dp, end = 48.dp)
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
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = captionBottomPad, start = 64.dp, end = 64.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                displayedAiLines.forEach { line ->
                    Text(
                        text = line,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 24.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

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
                        label = if (aiCcEnabled) {
                            when (val ms = modelState) {
                                is ModelDownloadState.Downloading -> "AI CC ${ms.progressPercent}%"
                                else -> "AI CC: ON"
                            }
                        } else "AI CC",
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

        AnimatedVisibility(
            visible = showOsd && errorMessage == null,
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
                    when (target) {
                        is FullscreenPlaybackTarget.Live -> {
                            val ch = target.channel
                            val program = ch.currentProgram
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(TvColors.HuluGreen)
                                )
                                Text(
                                    text = "LIVE · ${ch.name.uppercase()}",
                                    color = TvColors.HuluGreen,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 1.0.sp
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = program?.title ?: ch.name,
                                color = TvColors.TextPrimary,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val frac = program?.progressFraction() ?: 0f
                            if (frac > 0f) {
                                Spacer(Modifier.height(8.dp))
                                LinearProgressIndicator(
                                    progress = { frac },
                                    color = TvColors.HuluGreen,
                                    trackColor = Color.White.copy(alpha = 0.18f),
                                    modifier = Modifier
                                        .fillMaxWidth(0.45f)
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(2.dp))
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
                            LinearProgressIndicator(
                                progress = { frac },
                                color = TvColors.HuluGreen,
                                trackColor = Color.White.copy(alpha = 0.18f),
                                modifier = Modifier
                                    .fillMaxWidth(0.45f)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                            )
                        }

                        is FullscreenPlaybackTarget.Movie -> {
                            Text("MOVIE · ON DEMAND", color = TvColors.HuluGreen, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.0.sp)
                            Spacer(Modifier.height(6.dp))
                            Text(target.movie.name, color = TvColors.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            val frac = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                            Text("${formatDuration(positionMs)} / ${formatDuration(durationMs)}", color = TvColors.TextSecondary, fontSize = 12.sp)
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { frac },
                                color = TvColors.HuluGreen,
                                trackColor = Color.White.copy(alpha = 0.18f),
                                modifier = Modifier
                                    .fillMaxWidth(0.45f)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp))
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
                            LinearProgressIndicator(
                                progress = { frac },
                                color = TvColors.HuluGreen,
                                trackColor = Color.White.copy(alpha = 0.18f),
                                modifier = Modifier
                                    .fillMaxWidth(0.45f)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PlayerPillButton(
                            label = if (aiCcEnabled) {
                                when (val ms = modelState) {
                                    is ModelDownloadState.Downloading -> "AI CC ${ms.progressPercent}%"
                                    else -> "AI CC: ON"
                                }
                            } else "AI CC",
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
                        }
                        PlayerPillButton(
                            label = if (bufferProfile == BufferProfile.TRAVEL_HIGH) "Buffer: Travel" else "Buffer: Fast",
                            accent = bufferProfile == BufferProfile.TRAVEL_HIGH
                        ) { onToggleBufferProfile() }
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

private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) String.format("%d:%02d:%02d", hours, mins, secs)
    else String.format("%d:%02d", mins, secs)
}
