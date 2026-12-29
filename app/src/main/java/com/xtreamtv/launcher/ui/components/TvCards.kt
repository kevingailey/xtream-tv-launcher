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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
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
    modifier: Modifier = Modifier
) {
    val nowMs = System.currentTimeMillis()
    val program = channel.currentProgram
    val progress = program?.progressFraction(nowMs) ?: 0f

    Column(modifier = modifier.width(214.dp)) {
        Surface(
            onClick = onClick,
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = TvColors.SurfaceElevated,
                contentColor = TvColors.TextPrimary,
                focusedContainerColor = TvColors.SurfaceElevated,
                focusedContentColor = TvColors.TextPrimary
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, TvColors.CardBorder.copy(alpha = 0.65f))),
                focusedBorder = Border(BorderStroke(2.5.dp, TvColors.HuluGreen))
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .onFocusChanged { if (it.isFocused) onFocused() }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF1A202C), Color(0xFF0F131A))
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
                            .padding(22.dp)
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
                            .clip(RoundedCornerShape(6.dp))
                            .background(TvColors.Background.copy(alpha = 0.82f))
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Replay,
                            contentDescription = "Catch-Up available",
                            tint = TvColors.HuluGreen,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = if (channel.catchUpDays > 0) "${channel.catchUpDays}d" else "TV",
                            color = TvColors.HuluGreen,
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
                            .size(14.dp)
                    )
                }

                if (progress > 0f) {
                    LinearProgressIndicator(
                        progress = { progress },
                        color = TvColors.HuluGreen,
                        trackColor = Color.White.copy(alpha = 0.2f),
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
            color = TvColors.TextPrimary,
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
    Column(modifier = modifier.width(214.dp)) {
        Surface(
            onClick = onClick,
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = TvColors.SurfaceElevated,
                contentColor = TvColors.TextPrimary
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, TvColors.CardBorder.copy(alpha = 0.65f))),
                focusedBorder = Border(BorderStroke(2.5.dp, TvColors.HuluGreen))
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .onFocusChanged { if (it.isFocused) onFocused() }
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
                LinearProgressIndicator(
                    progress = { item.progressFraction },
                    color = TvColors.HuluGreen,
                    trackColor = Color.White.copy(alpha = 0.2f),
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
            color = TvColors.TextPrimary,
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
    Column(modifier = modifier.width(142.dp)) {
        Surface(
            onClick = onClick,
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = TvColors.SurfaceElevated,
                contentColor = TvColors.TextPrimary
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, TvColors.CardBorder.copy(alpha = 0.65f))),
                focusedBorder = Border(BorderStroke(2.5.dp, TvColors.HuluGreen))
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .onFocusChanged { if (it.isFocused) onFocused() }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(listOf(Color(0xFF1D2433), Color(0xFF0E1117)))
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
                            .background(TvColors.Background.copy(alpha = 0.85f))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "★ $rating",
                            color = TvColors.HuluGreen,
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
            color = TvColors.TextPrimary,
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

    Column(modifier = modifier.width(176.dp)) {
        Surface(
            onClick = onClick,
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = TvColors.SurfaceElevated,
                contentColor = TvColors.TextPrimary
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, TvColors.CardBorder.copy(alpha = 0.65f))),
                focusedBorder = Border(BorderStroke(2.5.dp, TvColors.HuluGreen))
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
            modifier = Modifier
                .fillMaxWidth()
                .height(100.dp)
                .onFocusChanged { if (it.isFocused) onFocused() }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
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
            color = TvColors.TextSecondary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
