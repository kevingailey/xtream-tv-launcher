package com.xtreamtv.launcher.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.xtreamtv.launcher.data.harness.LiveSportsGame
import com.xtreamtv.launcher.data.harness.SportsEpgEnricher
import com.xtreamtv.launcher.ui.theme.TvColors

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SportsScoreTicker(
    games: List<LiveSportsGame>,
    onGameClick: (LiveSportsGame) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 0.dp)
) {
    val activeGames = remember(games) {
        games.filter { it.state == "in" || it.state == "pre" }
            .sortedBy { if (it.state == "in") 0 else 1 }
            .take(12)
    }
    if (activeGames.isEmpty()) return

    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = contentPadding,
        modifier = modifier
            .fillMaxWidth()
            .focusGroup()
    ) {
        items(activeGames, key = { "${it.league}_${it.id}" }) { game ->
            val isLive = game.state == "in"
            val scoreText = SportsEpgEnricher.formatScoreText(game)
            val broadcastTag = game.broadcasts.firstOrNull().orEmpty()
            Surface(
                onClick = { onGameClick(game) },
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(7.dp)),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (isLive) Color(0xFF1A1418) else TvColors.Surface,
                    contentColor = TvColors.TextPrimary,
                    focusedContainerColor = TvColors.SurfaceElevated,
                    focusedContentColor = TvColors.TextPrimary
                ),
                border = ClickableSurfaceDefaults.border(
                    border = Border(
                        BorderStroke(
                            1.dp,
                            if (isLive) TvColors.LiveRed.copy(alpha = 0.35f) else TvColors.Hairline
                        )
                    ),
                    focusedBorder = Border(BorderStroke(1.5.dp, TvColors.FocusRing))
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (isLive) TvColors.LiveRed.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        if (isLive) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(TvColors.LiveRed)
                            )
                        }
                        Text(
                            text = game.league,
                            color = if (isLive) Color(0xFFFF8A8A) else TvColors.TextSecondary,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = scoreText,
                        color = TvColors.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (game.statusDetail.isNotBlank()) {
                        Text(
                            text = "· ${game.statusDetail}",
                            color = TvColors.TextMuted,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (broadcastTag.isNotBlank() && broadcastTag.length <= 12) {
                        Text(
                            text = "· $broadcastTag",
                            color = TvColors.TextSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
