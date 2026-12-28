package com.xtreamtv.launcher.ui.screens

import android.view.KeyEvent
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.xtreamtv.launcher.data.model.BufferProfile
import com.xtreamtv.launcher.data.model.FullscreenPlaybackTarget
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.SeriesEpisode
import com.xtreamtv.launcher.data.model.VodSeries
import com.xtreamtv.launcher.data.xtream.XtreamApi
import com.xtreamtv.launcher.ui.theme.TvColors
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun FullscreenPlayerOverlay(
    target: FullscreenPlaybackTarget,
    bufferProfile: BufferProfile = BufferProfile.FAST_ZAP,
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

    val exoPlayer = remember(context, bufferProfile) {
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
        ExoPlayer.Builder(context)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                volume = 1f
                repeatMode = Player.REPEAT_MODE_OFF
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
                onProgressUpdate(target, pos, dur)
            }
            exoPlayer.removeListener(listener)
        }
    }

    DisposableEffect(Unit) {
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

    LaunchedEffect(activeUrl, reloadNonce) {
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
            delay(4_500L)
            showOsd = false
        }
    }

    LaunchedEffect(target) {
        var tick = 0
        while (true) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            tick++
            if (target !is FullscreenPlaybackTarget.Live && tick % 10 == 0 && positionMs > 0L) {
                onProgressUpdate(target, positionMs, durationMs)
            }
            delay(1_000L)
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
            .onKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (keyEvent.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> {
                        if (target is FullscreenPlaybackTarget.Live) {
                            onTuneAdjacentChannel(+1)
                            showOsd = true
                            osdTick++
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                        if (target is FullscreenPlaybackTarget.Live) {
                            onTuneAdjacentChannel(-1)
                            showOsd = true
                            osdTick++
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> {
                        if (isSeekable) {
                            val nextPos = (exoPlayer.currentPosition - 15_000L).coerceAtLeast(0L)
                            exoPlayer.seekTo(nextPos)
                            positionMs = nextPos
                            showOsd = true
                            osdTick++
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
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
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        showOsd = true
                        osdTick++
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        showOsd = !showOsd
                        if (showOsd) osdTick++
                        true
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
            },
            modifier = Modifier.fillMaxSize()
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 24.dp, end = 36.dp)
                ) {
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

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.4f to TvColors.Background.copy(alpha = 0.72f),
                                1f to TvColors.Background.copy(alpha = 0.95f)
                            )
                        )
                        .padding(horizontal = 42.dp, vertical = 28.dp)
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
                            Spacer(Modifier.height(8.dp))
                            Text("▲▼ Channel  •  OK Info  •  Back Exit", color = TvColors.TextMuted, fontSize = 11.sp)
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
                            Spacer(Modifier.height(8.dp))
                            Text("◀▶ Seek (-15s/+30s)  •  OK Info  •  Back Exit", color = TvColors.TextMuted, fontSize = 11.sp)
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
                            Spacer(Modifier.height(8.dp))
                            Text("◀▶ Seek (-15s/+30s)  •  OK Info  •  Back Exit", color = TvColors.TextMuted, fontSize = 11.sp)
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
                            Text("◀▶ Seek (-15s/+30s)  •  OK Info  •  Back Exit", color = TvColors.TextMuted, fontSize = 11.sp)
                        }
                    }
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
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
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
