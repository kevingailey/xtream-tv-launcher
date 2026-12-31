package com.xtreamtv.launcher.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.xtreamtv.launcher.data.apps.AppArtwork
import com.xtreamtv.launcher.data.model.ChannelEpgData
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.TvAppInfo
import com.xtreamtv.launcher.data.model.VodMovie
import com.xtreamtv.launcher.data.model.VodSeries
import com.xtreamtv.launcher.data.model.WatchHistoryItem
import com.xtreamtv.launcher.ui.theme.TvColors

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LiveChannelCard(
    channel: LiveChannel,
    isFavorite: Boolean = false,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    epg: ChannelEpgData? = null
) {
    val nowMs = System.currentTimeMillis()
    val program = epg?.currentProgram ?: channel.currentProgram
    val progress = program?.progressFraction(nowMs) ?: 0f
    var isFocused by remember { mutableStateOf(false) }

    Column(modifier = modifier.width(214.dp)) {
        Surface(
            onClick = onClick,
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = TvColors.Surface,
                contentColor = TvColors.TextPrimary,
                focusedContainerColor = TvColors.SurfaceElevated,
                focusedContentColor = TvColors.TextPrimary
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, TvColors.Hairline)),
                focusedBorder = Border(BorderStroke(2.dp, TvColors.FocusRing))
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .onFocusChanged {
                    isFocused = it.isFocused
                    if (it.isFocused) onFocused()
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF18181F), Color(0xFF101014))
                        )
                    )
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color.White.copy(alpha = 0.05f), Color.Transparent)
                        )
                    )
            ) {
                if (!channel.logoUrl.isNullOrBlank()) {
                    val ctx = LocalContext.current
                    val req = remember(channel.logoUrl) {
                        ImageRequest.Builder(ctx)
                            .data(channel.logoUrl)
                            .size(360, 200)
                            .crossfade(false)
                            .build()
                    }
                    AsyncImage(
                        model = req,
                        contentDescription = channel.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp, vertical = 18.dp)
                            .clip(RoundedCornerShape(6.dp))
                    )
                } else {
                    Text(
                        text = channel.name,
                        color = TvColors.TextSecondary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 14.dp)
                    )
                }

                // Subtle catch-up / restart badge
                if (channel.hasCatchUp) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(7.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Replay,
                            contentDescription = "Catch-Up available",
                            tint = TvColors.Accent,
                            modifier = Modifier.size(10.dp)
                        )
                        Text(
                            text = if (channel.catchUpDays > 0) "${channel.catchUpDays}d" else "TV",
                            color = TvColors.Accent,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (isFavorite) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = "Favorite",
                        tint = TvColors.WarningAmber,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(7.dp)
                            .size(13.dp)
                    )
                }

                if (channel.number.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 7.dp, bottom = if (progress > 0f) 7.dp else 6.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black.copy(alpha = 0.56f))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "ch ${channel.number}",
                            color = TvColors.TextSecondary,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                if (progress > 0f) {
                    TvSlimProgressBar(
                        progress = progress,
                        fillColor = TvColors.Accent,
                        trackColor = Color.White.copy(alpha = 0.16f),
                        cornerRadiusDp = 0f,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(3.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            text = program?.title ?: channel.name,
            color = if (isFocused) TvColors.TextPrimary else TvColors.TextPrimary.copy(alpha = 0.82f),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = buildString {
                append(channel.name)
                if (program != null) {
                    append(" · ")
                    append(program.remainingMinutes(nowMs))
                    append("m left")
                }
            },
            color = TvColors.TextMuted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ContinueWatchingCard(
    item: WatchHistoryItem,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    Column(modifier = modifier.width(214.dp)) {
        Surface(
            onClick = onClick,
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = TvColors.Surface,
                contentColor = TvColors.TextPrimary
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, TvColors.Hairline)),
                focusedBorder = Border(BorderStroke(2.dp, TvColors.FocusRing))
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .onFocusChanged {
                    isFocused = it.isFocused
                    if (it.isFocused) onFocused()
                }
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (!item.imageUrl.isNullOrBlank()) {
                    val ctx = LocalContext.current
                    val req = remember(item.imageUrl) {
                        ImageRequest.Builder(ctx)
                            .data(item.imageUrl)
                            .size(380, 214)
                            .crossfade(false)
                            .build()
                    }
                    AsyncImage(
                        model = req,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = item.title,
                        color = TvColors.TextSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(12.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(34.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))
                            )
                        )
                )
                TvSlimProgressBar(
                    progress = item.progressFraction,
                    fillColor = TvColors.Accent,
                    trackColor = Color.White.copy(alpha = 0.22f),
                    cornerRadiusDp = 0f,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.title,
            color = if (isFocused) TvColors.TextPrimary else TvColors.TextPrimary.copy(alpha = 0.82f),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = listOfNotNull(
                item.subtitle?.takeIf { it.isNotBlank() },
                item.remainingMinutes?.let { "${it}m left" }
            ).joinToString(" · "),
            color = TvColors.TextMuted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun VodPosterCard(
    title: String,
    posterUrl: String?,
    rating: String?,
    subtitle: String? = null,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    Column(modifier = modifier.width(142.dp)) {
        Surface(
            onClick = onClick,
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = TvColors.Surface,
                contentColor = TvColors.TextPrimary
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, TvColors.Hairline)),
                focusedBorder = Border(BorderStroke(2.dp, TvColors.FocusRing))
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .onFocusChanged {
                    isFocused = it.isFocused
                    if (it.isFocused) onFocused()
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(listOf(Color(0xFF1A1A22), Color(0xFF101014)))
                    )
            ) {
                if (!posterUrl.isNullOrBlank()) {
                    val ctx = LocalContext.current
                    val req = remember(posterUrl) {
                        ImageRequest.Builder(ctx)
                            .data(posterUrl)
                            .size(220, 330)
                            .crossfade(false)
                            .build()
                    }
                    AsyncImage(
                        model = req,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = title,
                        color = TvColors.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(12.dp)
                    )
                }

                if (!rating.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "★ $rating",
                            color = TvColors.WarningAmber,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = title,
            color = if (isFocused) TvColors.TextPrimary else TvColors.TextPrimary.copy(alpha = 0.82f),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                color = TvColors.TextMuted,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun MoviePosterCard(
    movie: VodMovie,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    VodPosterCard(
        title = movie.name,
        posterUrl = movie.posterUrl,
        rating = movie.rating,
        subtitle = movie.releaseDate,
        onFocused = onFocused,
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
fun SeriesPosterCard(
    series: VodSeries,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    VodPosterCard(
        title = series.name,
        posterUrl = series.posterUrl,
        rating = series.rating,
        subtitle = series.genre?.substringBefore(','),
        onFocused = onFocused,
        onClick = onClick,
        modifier = modifier
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvAppCard(
    app: TvAppInfo,
    loadArtwork: (String) -> AppArtwork,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val artwork by produceState<AppArtwork?>(initialValue = null, key1 = app.packageName) {
        value = withContext(Dispatchers.IO) { loadArtwork(app.packageName) }
    }

    var isFocused by remember { mutableStateOf(false) }

    Column(modifier = modifier.width(176.dp)) {
        Surface(
            onClick = onClick,
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = TvColors.Surface,
                contentColor = TvColors.TextPrimary
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, TvColors.Hairline)),
                focusedBorder = Border(BorderStroke(2.dp, TvColors.FocusRing))
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
            modifier = Modifier
                .fillMaxWidth()
                .height(100.dp)
                .onFocusChanged {
                    isFocused = it.isFocused
                    if (it.isFocused) onFocused()
                }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.04f), Color.Transparent)
                        )
                    )
            ) {
                val loadedArt = artwork
                if (loadedArt?.drawable != null) {
                    AsyncImage(
                        model = loadedArt.drawable,
                        contentDescription = app.label,
                        contentScale = if (loadedArt.isBanner) ContentScale.Crop else ContentScale.Fit,
                        modifier = if (loadedArt.isBanner) Modifier.fillMaxSize() else Modifier.size(56.dp)
                    )
                } else {
                    Text(
                        text = app.label,
                        color = TvColors.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = app.label,
            color = if (isFocused) TvColors.TextPrimary else TvColors.TextSecondary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
