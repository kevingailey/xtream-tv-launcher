package com.xtreamtv.launcher.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.LocalContentColor as TvLocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.xtreamtv.launcher.data.model.SeriesEpisode
import com.xtreamtv.launcher.data.model.VodMovie
import com.xtreamtv.launcher.data.model.VodSeries
import com.xtreamtv.launcher.ui.ActiveDetailsOverlay
import com.xtreamtv.launcher.ui.theme.TvColors

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun MediaDetailsOverlay(
    overlay: ActiveDetailsOverlay,
    onPlayMovie: (VodMovie) -> Unit,
    onPlayEpisode: (VodSeries, SeriesEpisode, List<SeriesEpisode>) -> Unit,
    onClose: () -> Unit
) {
    val initialFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { initialFocus.requestFocus() }
    }
    BackHandler { onClose() }

    val backdropUrl = when (overlay) {
        is ActiveDetailsOverlay.Movie -> overlay.movie.backdropUrl ?: overlay.movie.posterUrl
        is ActiveDetailsOverlay.Series -> overlay.series.backdropUrl ?: overlay.series.posterUrl
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TvColors.Background)
    ) {
        if (!backdropUrl.isNullOrBlank()) {
            val ctx = LocalContext.current
            val backdropReq = remember(ctx, backdropUrl) {
                ImageRequest.Builder(ctx).data(backdropUrl).size(1280, 720).build()
            }
            AsyncImage(
                model = backdropReq,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.32f)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to TvColors.Background.copy(alpha = 0.55f),
                        0.6f to TvColors.Background.copy(alpha = 0.90f),
                        1f to TvColors.Background
                    )
                )
        )

        when (overlay) {
            is ActiveDetailsOverlay.Movie -> {
                val movie = overlay.movie
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 56.dp, vertical = 40.dp)
                ) {
                    Text("ON DEMAND MOVIE", color = TvColors.HuluGreen, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp)
                    Text(movie.name, color = TvColors.TextPrimary, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
                    val meta = listOfNotNull(movie.releaseDate, movie.duration, movie.genre, movie.rating?.let { "★ $it" }).joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Text(meta, color = TvColors.TextSecondary, fontSize = 14.sp)
                    }
                    if (!movie.plot.isNullOrBlank()) {
                        Text(
                            text = movie.plot,
                            color = TvColors.TextSecondary,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            modifier = Modifier.fillMaxWidth(0.72f)
                        )
                    }
                    if (!movie.cast.isNullOrBlank()) {
                        Text("Cast: ${movie.cast}", color = TvColors.TextMuted, fontSize = 12.sp, maxLines = 2)
                    }
                    if (overlay.isLoading) {
                        CircularProgressIndicator(color = TvColors.HuluGreen, modifier = Modifier.size(26.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = { onPlayMovie(movie) },
                            colors = ButtonDefaults.colors(
                                containerColor = TvColors.HuluGreen,
                                contentColor = TvColors.OnAccent,
                                focusedContainerColor = TvColors.FocusRing,
                                focusedContentColor = TvColors.Background
                            ),
                            modifier = Modifier.focusRequester(initialFocus)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, tint = TvLocalContentColor.current, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Play Movie", fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = onClose,
                            colors = ButtonDefaults.colors(
                                containerColor = TvColors.SurfaceElevated,
                                contentColor = TvColors.TextPrimary,
                                focusedContainerColor = TvColors.FocusRing,
                                focusedContentColor = TvColors.Background
                            )
                        ) {
                            Text("Back")
                        }
                    }
                }
            }

            is ActiveDetailsOverlay.Series -> {
                val series = overlay.series
                val seasons = overlay.details?.seasons.orEmpty()
                var selectedSeason by remember(seasons.keys) {
                    mutableIntStateOf(seasons.keys.firstOrNull() ?: 1)
                }
                val episodes = seasons[selectedSeason].orEmpty()

                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 48.dp, vertical = 28.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("TV SERIES", color = TvColors.HuluGreen, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp)
                            Text(series.name, color = TvColors.TextPrimary, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                            val meta = listOfNotNull(series.releaseDate, series.genre, series.rating?.let { "★ $it" }).joinToString(" · ")
                            if (meta.isNotBlank()) Text(meta, color = TvColors.TextSecondary, fontSize = 13.sp)
                        }
                        Button(
                            onClick = onClose,
                            colors = ButtonDefaults.colors(
                                containerColor = TvColors.SurfaceElevated,
                                contentColor = TvColors.TextPrimary,
                                focusedContainerColor = TvColors.FocusRing,
                                focusedContentColor = TvColors.Background
                            ),
                            modifier = Modifier.focusRequester(initialFocus)
                        ) {
                            Text("Back")
                        }
                    }

                    if (!series.plot.isNullOrBlank()) {
                        Text(
                            text = series.plot,
                            color = TvColors.TextSecondary,
                            fontSize = 13.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(0.8f)
                        )
                    }

                    if (overlay.isLoading) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            CircularProgressIndicator(color = TvColors.HuluGreen)
                        }
                    } else if (seasons.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(seasons.keys.toList()) { seasonNum ->
                                val active = seasonNum == selectedSeason
                                Surface(
                                    onClick = { selectedSeason = seasonNum },
                                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(999.dp)),
                                    colors = ClickableSurfaceDefaults.colors(
                                        containerColor = if (active) TvColors.HuluGreen else TvColors.SurfaceElevated,
                                        contentColor = if (active) TvColors.OnAccent else TvColors.TextPrimary,
                                        focusedContainerColor = TvColors.FocusRing,
                                        focusedContentColor = TvColors.Background
                                    )
                                ) {
                                    Text(
                                        text = "Season $seasonNum",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }

                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            items(episodes, key = { it.id }) { ep ->
                                Surface(
                                    onClick = { onPlayEpisode(series, ep, episodes) },
                                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                                    colors = ClickableSurfaceDefaults.colors(
                                        containerColor = TvColors.Surface.copy(alpha = 0.86f),
                                        contentColor = TvColors.TextPrimary,
                                        focusedContainerColor = TvColors.FocusRing,
                                        focusedContentColor = TvColors.Background
                                    ),
                                    border = ClickableSurfaceDefaults.border(
                                        border = Border(BorderStroke(1.dp, TvColors.CardBorder)),
                                        focusedBorder = Border(BorderStroke(2.dp, TvColors.HuluGreen))
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp)
                                    ) {
                                        if (!ep.imageUrl.isNullOrBlank()) {
                                            val ctx = LocalContext.current
                                            val thumbReq = remember(ctx, ep.imageUrl) {
                                                ImageRequest.Builder(ctx).data(ep.imageUrl).size(360, 202).build()
                                            }
                                            AsyncImage(
                                                model = thumbReq,
                                                contentDescription = ep.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .width(120.dp)
                                                    .height(68.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "E${ep.episodeNumber} · ${ep.title}",
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (!ep.plot.isNullOrBlank()) {
                                                Text(
                                                    text = ep.plot,
                                                    fontSize = 12.sp,
                                                    color = TvLocalContentColor.current.copy(alpha = 0.72f),
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = "Play",
                                            tint = TvLocalContentColor.current,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Text("No episodes available for this series.", color = TvColors.TextMuted, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
