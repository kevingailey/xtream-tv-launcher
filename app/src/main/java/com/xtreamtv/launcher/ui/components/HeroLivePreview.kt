package com.xtreamtv.launcher.ui.components

import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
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
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.LocalContentColor as TvLocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.StreamFormat
import com.xtreamtv.launcher.data.model.VodMovie
import com.xtreamtv.launcher.data.model.VodSeries
import com.xtreamtv.launcher.data.xtream.XtreamApi
import com.xtreamtv.launcher.ui.ConnectionState
import com.xtreamtv.launcher.ui.FocusedTarget
import com.xtreamtv.launcher.ui.theme.TvColors

@OptIn(UnstableApi::class)
@Composable
fun HeroBackdropLayer(
    focusedTarget: FocusedTarget,
    activePreviewChannel: LiveChannel?,
    streamFormat: StreamFormat,
    mutePreview: Boolean,
    onLivePreviewStateChanged: (isPlaying: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val previewUrl = remember(activePreviewChannel, streamFormat) {
        activePreviewChannel?.let { channel ->
            when (streamFormat) {
                StreamFormat.HLS -> channel.streamUrlHls.ifBlank { channel.streamUrlTs }
                StreamFormat.MPEG_TS -> channel.streamUrlTs.ifBlank { channel.streamUrlHls }
            }.takeIf { it.isNotBlank() }
        }
    }

    var isFirstFrameRendered by remember(previewUrl) { mutableStateOf(false) }

    LaunchedEffect(previewUrl, isFirstFrameRendered) {
        onLivePreviewStateChanged(previewUrl != null && isFirstFrameRendered)
    }

    val videoAlpha by animateFloatAsState(
        targetValue = if (previewUrl != null && isFirstFrameRendered) 1f else 0f,
        animationSpec = tween(durationMillis = 360),
        label = "HeroVideoCrossfade"
    )

    val heroImageUrl = when (focusedTarget) {
        is FocusedTarget.Channel -> focusedTarget.channel.logoUrl
        is FocusedTarget.Movie -> focusedTarget.movie.backdropUrl ?: focusedTarget.movie.posterUrl
        is FocusedTarget.Series -> focusedTarget.series.backdropUrl ?: focusedTarget.series.posterUrl
        is FocusedTarget.History -> focusedTarget.item.imageUrl
        else -> null
    }

    val glowColor = TvColors.BackdropGlow
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(330.dp)
            .background(TvColors.Background)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor.copy(alpha = 0.85f), Color.Transparent),
                        center = Offset(size.width * 0.78f, size.height * 0.2f),
                        radius = size.width * 0.65f
                    )
                )
            }
    ) {
        if (!heroImageUrl.isNullOrBlank()) {
            val ctx = LocalContext.current
            val heroReq = remember(heroImageUrl) {
                ImageRequest.Builder(ctx)
                    .data(heroImageUrl)
                    .size(960, 540)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = heroReq,
                contentDescription = null,
                contentScale = if (focusedTarget is FocusedTarget.Channel) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = if (focusedTarget is FocusedTarget.Channel) 360.dp else 0.dp)
                    .alpha(if (focusedTarget is FocusedTarget.Channel) 0.28f else 0.65f)
            )
        }

        if (previewUrl != null) {
            HeroPreviewVideoSurface(
                previewUrl = previewUrl,
                streamFormat = streamFormat,
                mutePreview = mutePreview,
                videoAlpha = videoAlpha,
                onFirstFrame = { isFirstFrameRendered = true },
                onError = { isFirstFrameRendered = false },
                modifier = Modifier.fillMaxSize()
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to TvColors.Background.copy(alpha = 0.96f),
                        0.42f to TvColors.Background.copy(alpha = 0.78f),
                        0.72f to TvColors.Background.copy(alpha = 0.24f),
                        1.0f to Color.Transparent
                    )
                )
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to TvColors.Background.copy(alpha = 0.28f),
                        0.28f to Color.Transparent,
                        0.72f to TvColors.Background.copy(alpha = 0.80f),
                        1.0f to TvColors.Background
                    )
                )
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun HeroPreviewVideoSurface(
    previewUrl: String,
    streamFormat: StreamFormat,
    mutePreview: Boolean,
    videoAlpha: Float,
    onFirstFrame: () -> Unit,
    onError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val exoPlayer = remember(context) {
        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(XtreamApi.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(10_000)
        val previewLoadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(1_500, 4_000, 800, 1_200)
            .setTargetBufferBytes(6 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        ExoPlayer.Builder(context)
            .setLoadControl(previewLoadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_OFF
            }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() = onFirstFrame()
            override fun onPlayerError(error: PlaybackException) = onError()
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            exoPlayer.release()
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                exoPlayer.stop()
                exoPlayer.clearMediaItems()
                onError()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(mutePreview, exoPlayer) {
        exoPlayer.volume = if (mutePreview) 0f else 1f
    }

    LaunchedEffect(previewUrl, streamFormat, exoPlayer) {
        val builder = MediaItem.Builder().setUri(previewUrl)
        if (streamFormat == StreamFormat.HLS || previewUrl.endsWith(".m3u8", ignoreCase = true)) {
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        exoPlayer.volume = if (mutePreview) 0f else 1f
        exoPlayer.setMediaItem(builder.build())
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                player = exoPlayer
            }
        },
        update = { view ->
            if (view.player !== exoPlayer) {
                view.player = exoPlayer
            }
            view.visibility = if (videoAlpha > 0.05f) android.view.View.VISIBLE else android.view.View.INVISIBLE
        },
        onRelease = { view ->
            view.player = null
        },
        modifier = modifier
    )
}

@kotlin.OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HeroMetadataOverlay(
    focusedTarget: FocusedTarget,
    favoriteChannelIds: Set<String>,
    isLiveVideoPlaying: Boolean,
    mutePreview: Boolean,
    connectionState: ConnectionState,
    onWatchLive: (LiveChannel) -> Unit,
    onRestartShow: (LiveChannel) -> Unit,
    onOpenCatchUp: (LiveChannel) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onPlayMovie: (VodMovie) -> Unit,
    onOpenMovieDetails: (VodMovie) -> Unit,
    onOpenSeriesDetails: (VodSeries) -> Unit,
    onConfigureServerClick: () -> Unit,
    onEnableDemoMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.Bottom,
        modifier = modifier
            .fillMaxWidth(0.68f)
            .heightIn(min = 192.dp)
            .padding(start = 28.dp, top = 14.dp, bottom = 6.dp)
    ) {
        when (focusedTarget) {
            is FocusedTarget.Channel -> {
                val channel = focusedTarget.channel
                val program = channel.currentProgram
                val nowMs = System.currentTimeMillis()
                val progress = program?.progressFraction(nowMs) ?: 0f
                val isFavorite = channel.streamId in favoriteChannelIds

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TvLivePill("LIVE")

                    Text(
                        text = channel.name.uppercase(),
                        color = TvColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.2.sp,
                        maxLines = 1
                    )

                    if (channel.hasCatchUp) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(TvColors.Accent.copy(alpha = 0.14f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Replay,
                                contentDescription = null,
                                tint = TvColors.Accent,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = "CATCH-UP${if (channel.catchUpDays > 0) " · ${channel.catchUpDays}D" else ""}",
                                color = TvColors.Accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp
                            )
                        }
                    }

                    if (isLiveVideoPlaying) {
                        Icon(
                            imageVector = if (mutePreview) Icons.AutoMirrored.Rounded.VolumeOff
                            else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = null,
                            tint = TvColors.TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                Spacer(Modifier.height(7.dp))
                Text(
                    text = program?.title ?: channel.name,
                    color = TvColors.TextPrimary,
                    fontSize = 32.sp,
                    lineHeight = 36.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.6).sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                val metaLine = if (program != null) {
                    buildString {
                        append("${program.elapsedMinutes(nowMs)}m elapsed · ${program.remainingMinutes(nowMs)}m left")
                        channel.nextProgram?.takeIf {
                            !it.title.equals(program.title, ignoreCase = true)
                        }?.let { append("  ·  Next: ${it.title}") }
                    }
                } else {
                    "Live broadcast · Channel ${channel.number}"
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = metaLine,
                    color = TvColors.TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (progress > 0f) {
                    Spacer(Modifier.height(8.dp))
                    TvSlimProgressBar(
                        progress = progress,
                        fillColor = TvColors.Accent,
                        trackColor = Color.White.copy(alpha = 0.16f),
                        modifier = Modifier
                            .width(220.dp)
                            .height(3.dp)
                    )
                }

                if (!program?.description.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = program!!.description,
                        color = TvColors.TextMuted,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.height(12.dp))
                if (connectionState is ConnectionState.Unconfigured) {
                    UnconfiguredButtons(
                        onConfigureServerClick = onConfigureServerClick,
                        onEnableDemoMode = onEnableDemoMode
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        HeroActionPill(
                            label = "Watch Live",
                            icon = Icons.Rounded.PlayArrow,
                            primary = true,
                            onClick = { onWatchLive(channel) }
                        )
                        if (channel.hasCatchUp) {
                            HeroActionPill(
                                label = "Restart Show",
                                icon = Icons.Rounded.Replay,
                                accent = true,
                                onClick = { onRestartShow(channel) }
                            )
                            HeroActionPill(
                                label = "Catch-Up",
                                icon = Icons.Rounded.History,
                                onClick = { onOpenCatchUp(channel) }
                            )
                        }
                        HeroActionPill(
                            label = if (isFavorite) "Favorited" else "Favorite",
                            icon = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            onClick = { onToggleFavorite(channel.streamId) }
                        )
                    }
                }
            }

            is FocusedTarget.Movie -> {
                val movie = focusedTarget.movie
                Text(
                    text = "ON DEMAND MOVIE",
                    color = TvColors.HuluGreen,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.0.sp
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = movie.name,
                    color = TvColors.TextPrimary,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = listOfNotNull(movie.releaseDate, movie.duration, movie.genre, movie.rating?.let { "★ $it" }).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(text = meta, color = TvColors.TextSecondary, fontSize = 13.sp, maxLines = 1)
                }
                if (!movie.plot.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(text = movie.plot, color = TvColors.TextMuted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HeroActionPill("Play", Icons.Rounded.PlayArrow, primary = true) { onPlayMovie(movie) }
                    HeroActionPill("Details", Icons.Rounded.Settings) { onOpenMovieDetails(movie) }
                }
            }

            is FocusedTarget.Series -> {
                val series = focusedTarget.series
                Text(
                    text = "ON DEMAND SERIES",
                    color = TvColors.HuluGreen,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.0.sp
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = series.name,
                    color = TvColors.TextPrimary,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = listOfNotNull(series.releaseDate, series.genre, series.rating?.let { "★ $it" }).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(text = meta, color = TvColors.TextSecondary, fontSize = 13.sp, maxLines = 1)
                }
                if (!series.plot.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(text = series.plot, color = TvColors.TextMuted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(12.dp))
                HeroActionPill("Browse Episodes", Icons.Rounded.PlayArrow, primary = true) {
                    onOpenSeriesDetails(series)
                }
            }

            is FocusedTarget.History -> {
                val item = focusedTarget.item
                Text(
                    text = "CONTINUE WATCHING · ${item.kind.name}",
                    color = TvColors.HuluGreen,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.0.sp
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = item.title,
                    color = TvColors.TextPrimary,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = listOfNotNull(item.subtitle, item.remainingMinutes?.let { "${it}m remaining" }).joinToString(" · ")
                if (sub.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(text = sub, color = TvColors.TextSecondary, fontSize = 13.sp)
                }
                Spacer(Modifier.height(8.dp))
                TvSlimProgressBar(
                    progress = item.progressFraction,
                    fillColor = TvColors.Accent,
                    trackColor = Color.White.copy(alpha = 0.16f),
                    modifier = Modifier
                        .width(220.dp)
                        .height(3.dp)
                )
            }

            is FocusedTarget.App -> {
                Text(
                    text = "INSTALLED APP",
                    color = TvColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.0.sp
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = focusedTarget.app.label,
                    color = TvColors.TextPrimary,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Press OK to launch",
                    color = TvColors.TextMuted,
                    fontSize = 13.sp
                )
            }

            FocusedTarget.None -> {
                Text(
                    text = "XTREAM TV",
                    color = TvColors.HuluGreen,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.2.sp
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Live TV, Catch-Up & On Demand",
                    color = TvColors.TextPrimary,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.height(12.dp))
                if (connectionState is ConnectionState.Unconfigured) {
                    UnconfiguredButtons(
                        onConfigureServerClick = onConfigureServerClick,
                        onEnableDemoMode = onEnableDemoMode
                    )
                }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun UnconfiguredButtons(
    onConfigureServerClick: () -> Unit,
    onEnableDemoMode: () -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        HeroActionPill(
            label = "Connect Xtream Server",
            icon = Icons.Rounded.Settings,
            primary = true,
            onClick = onConfigureServerClick
        )
        HeroActionPill(
            label = "Explore Demo",
            icon = Icons.Rounded.PlayArrow,
            onClick = onEnableDemoMode
        )
    }
}

@kotlin.OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HeroActionPill(
    label: String,
    icon: ImageVector,
    primary: Boolean = false,
    accent: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = when {
                primary -> TvColors.FocusRing
                accent -> TvColors.Accent.copy(alpha = 0.16f)
                else -> Color.White.copy(alpha = 0.08f)
            },
            contentColor = when {
                primary -> TvColors.Background
                accent -> TvColors.Accent
                else -> TvColors.TextPrimary
            },
            focusedContainerColor = if (primary) TvColors.Accent else TvColors.FocusRing,
            focusedContentColor = if (primary) TvColors.OnAccent else TvColors.Background
        ),
        border = ClickableSurfaceDefaults.border(
            border = when {
                primary -> Border.None
                accent -> Border(BorderStroke(1.dp, TvColors.Accent.copy(alpha = 0.45f)))
                else -> Border(BorderStroke(1.dp, TvColors.HairlineStrong))
            },
            focusedBorder = Border(BorderStroke(1.5.dp, TvColors.FocusRing))
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        modifier = Modifier.height(36.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 15.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = TvLocalContentColor.current,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(text = label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
