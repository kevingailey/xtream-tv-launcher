package com.xtreamtv.launcher.ui.screens.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.xtreamtv.launcher.data.captions.CommercialSpan
import com.xtreamtv.launcher.data.captions.ModelDownloadState
import com.xtreamtv.launcher.data.captions.TimelineHighlight
import com.xtreamtv.launcher.data.harness.GameStatsSummary
import com.xtreamtv.launcher.data.harness.MatchedPlayingGame
import com.xtreamtv.launcher.data.harness.SportsStatLeader
import com.xtreamtv.launcher.data.model.CaptionBackgroundStyle
import com.xtreamtv.launcher.data.model.CaptionTextColor
import com.xtreamtv.launcher.data.model.CaptionTextSize
import com.xtreamtv.launcher.ui.theme.TvColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

@kotlin.OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun HudLiveGameStrip(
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
internal fun GameBoxScoreOverlay(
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
internal fun LinescoreTeamRow(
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
internal fun PlayerPillButton(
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
internal fun SeekProgressBarWithCommercials(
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
internal fun AiCaptionLayer(
    aiCcEnabled: Boolean,
    captionLinesFlow: StateFlow<List<String>>,
    statusMessageFlow: StateFlow<String?>,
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

internal val EMPTY_CAPTION_LINES_FLOW: StateFlow<List<String>> = MutableStateFlow(emptyList())
internal val EMPTY_CAPTION_STATUS_FLOW: StateFlow<String?> = MutableStateFlow(null)

internal fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) String.format("%d:%02d:%02d", hours, mins, secs)
    else String.format("%d:%02d", mins, secs)
}
