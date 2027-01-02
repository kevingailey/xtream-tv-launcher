package com.xtreamtv.launcher.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import com.xtreamtv.launcher.ui.components.TvSlimProgressBar
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.xtreamtv.launcher.data.harness.ChannelSportsBadge
import com.xtreamtv.launcher.data.harness.LiveSportsGame
import com.xtreamtv.launcher.data.model.ChannelEpgData
import com.xtreamtv.launcher.data.model.EpgProgram
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.MediaCategory
import com.xtreamtv.launcher.ui.GuideCellStatus
import com.xtreamtv.launcher.ui.GuideProgramCell
import com.xtreamtv.launcher.ui.LiveGuideEngine
import com.xtreamtv.launcher.ui.components.SportsScoreTicker
import com.xtreamtv.launcher.ui.theme.TvColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val CHANNEL_COLUMN_WIDTH = 178.dp
private val ROW_HEIGHT = 68.dp

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LiveTvGuidePane(
    channels: List<LiveChannel>,
    categories: List<MediaCategory>,
    selectedCategoryId: String,
    favoriteIds: Set<String>,
    onSelectCategory: (String) -> Unit,
    onChannelFocused: (LiveChannel) -> Unit,
    onWatchLive: (LiveChannel) -> Unit,
    onRestartShow: (LiveChannel) -> Unit,
    onOpenCatchUp: (LiveChannel) -> Unit,
    onPlayCatchUpProgram: (LiveChannel, EpgProgram) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onHydrateGuideChannels: (List<LiveChannel>) -> Unit,
    onShowBanner: (String) -> Unit,
    onSwitchToGridView: () -> Unit,
    sportsGames: List<LiveSportsGame> = emptyList(),
    sportsByChannelId: Map<String, ChannelSportsBadge> = emptyMap(),
    epgByStreamId: Map<String, ChannelEpgData> = emptyMap(),
    onSportsGameClick: (LiveSportsGame) -> Unit = {}
) {
    val listState = rememberLazyListState()
    val firstCellFocus = remember { FocusRequester() }
    var initialFocusSent by remember { mutableStateOf(false) }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    var windowOffsetSteps by remember { mutableIntStateOf(0) }
    val baseWindowStartMs = remember(nowMs) { LiveGuideEngine.floorToHalfHour(nowMs) }
    val windowStartMs = baseWindowStartMs + windowOffsetSteps * LiveGuideEngine.WINDOW_STEP_MS
    val windowEndMs = windowStartMs + LiveGuideEngine.DEFAULT_SLOT_COUNT * LiveGuideEngine.SLOT_DURATION_MS
    val timeSlots = remember(windowStartMs) {
        LiveGuideEngine.buildTimeSlots(windowStartMs, LiveGuideEngine.DEFAULT_SLOT_COUNT)
    }
    val nowFraction = remember(nowMs, windowStartMs, windowEndMs) {
        LiveGuideEngine.nowIndicatorFraction(nowMs, windowStartMs, windowEndMs)
    }

    var focusedChannelId by remember { mutableStateOf<String?>(null) }
    var focusedCell by remember { mutableStateOf<GuideProgramCell?>(null) }

    val activeChannel = remember(channels, focusedChannelId) {
        channels.firstOrNull { it.streamId == focusedChannelId } ?: channels.firstOrNull()
    }
    val activeCell = remember(activeChannel, focusedCell, windowStartMs, windowEndMs, nowMs, epgByStreamId) {
        val currentFocused = focusedCell
        if (currentFocused != null && activeChannel?.streamId == focusedChannelId) {
            currentFocused
        } else {
            activeChannel?.let { ch ->
                val rowCells = LiveGuideEngine.buildRowCells(ch, windowStartMs, windowEndMs, nowMs, epgByStreamId[ch.streamId])
                rowCells.firstOrNull { it.status == GuideCellStatus.LIVE } ?: rowCells.firstOrNull()
            }
        }
    }

    // Lazily hydrate EPG for currently visible rows when scrolling or switching categories
    LaunchedEffect(listState.firstVisibleItemIndex, channels.size, selectedCategoryId) {
        if (channels.isNotEmpty()) {
            val start = listState.firstVisibleItemIndex.coerceAtLeast(0)
            val end = (start + 11).coerceAtMost(channels.size)
            if (start < end) {
                onHydrateGuideChannels(channels.subList(start, end))
            }
        }
    }

    // Focus first guide cell once when entering Live TV with channels
    LaunchedEffect(channels.isNotEmpty()) {
        if (!initialFocusSent && channels.isNotEmpty()) {
            initialFocusSent = true
            delay(120L)
            runCatching { firstCellFocus.requestFocus() }
        }
    }

    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    val slotFmt = remember { SimpleDateFormat("h:mm", Locale.getDefault()) }
    val accentColor = TvColors.Accent
    val showAccountTag = remember(channels) {
        channels.asSequence().map { it.accountId }.filter { it.isNotBlank() }.distinct().take(2).count() > 1
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TvColors.Background)
    ) {
        // 1. Focused program detail header (Hulu Live TV style)
        GuideDetailHeader(
            channel = activeChannel,
            cell = activeCell,
            isFavorite = activeChannel?.streamId in favoriteIds,
            showAccountTag = showAccountTag,
            sportsBadge = activeChannel?.let { sportsByChannelId[it.streamId] },
            epg = activeChannel?.let { epgByStreamId[it.streamId] },
            nowMs = nowMs,
            timeFmt = timeFmt,
            onWatchLive = { activeChannel?.let(onWatchLive) },
            onRestartShow = { activeChannel?.let(onRestartShow) },
            onOpenCatchUp = { activeChannel?.let(onOpenCatchUp) },
            onToggleFavorite = { activeChannel?.let { onToggleFavorite(it.streamId) } },
            onSwitchToGridView = onSwitchToGridView
        )

        if (sportsGames.any { it.state == "in" || it.state == "pre" }) {
            SportsScoreTicker(
                games = sportsGames,
                onGameClick = onSportsGameClick,
                contentPadding = PaddingValues(horizontal = 24.dp),
                modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
            )
        }

        // 2. Category filter pills + time window controls
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 6.dp)
        ) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                item {
                    GuideFilterPill("All Channels", selectedCategoryId == "all") {
                        onSelectCategory("all")
                    }
                }
                if (sportsByChannelId.isNotEmpty()) {
                    item {
                        GuideFilterPill("● Live Sports", selectedCategoryId == "sports") {
                            onSelectCategory("sports")
                        }
                    }
                }
                item {
                    GuideFilterPill("↺ Catch-Up TV", selectedCategoryId == "catchup") {
                        onSelectCategory("catchup")
                    }
                }
                item {
                    GuideFilterPill("★ Favorites", selectedCategoryId == "favorites") {
                        onSelectCategory("favorites")
                    }
                }
                items(categories, key = { it.id }) { cat ->
                    GuideFilterPill(cat.name, selectedCategoryId == cat.id) {
                        onSelectCategory(cat.id)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GuideTimePill("◀ -1h", selected = false) {
                    windowOffsetSteps -= 1
                }
                GuideTimePill("Now", selected = windowOffsetSteps == 0) {
                    windowOffsetSteps = 0
                }
                GuideTimePill("+1h ▶", selected = false) {
                    windowOffsetSteps += 1
                }
            }
        }

        // 3. Time Axis Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .height(32.dp)
                .background(TvColors.Surface, RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                .border(1.dp, TvColors.CardBorder, RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
        ) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .width(CHANNEL_COLUMN_WIDTH)
                    .fillMaxHeight()
                    .padding(horizontal = 12.dp)
            ) {
                Text(
                    text = "CHANNELS · ${channels.size}",
                    color = TvColors.TextMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .drawWithContent {
                        drawContent()
                        val slotCount = timeSlots.size
                        for (i in 0 until slotCount) {
                            val x = size.width * (i.toFloat() / slotCount.toFloat())
                            drawLine(
                                color = Color(0xFF262C38),
                                start = Offset(x, 0f),
                                end = Offset(x, size.height),
                                strokeWidth = 1.dp.toPx()
                            )
                        }
                        if (nowFraction != null) {
                            val x = size.width * nowFraction
                            drawLine(
                                color = accentColor,
                                start = Offset(x, 0f),
                                end = Offset(x, size.height),
                                strokeWidth = 2.dp.toPx()
                            )
                        }
                    }
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    timeSlots.forEach { slotMs ->
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(horizontal = 10.dp)
                        ) {
                            val isHour = (slotMs / (60 * 60_000L)) * (60 * 60_000L) == slotMs
                            Text(
                                text = if (isHour) timeFmt.format(Date(slotMs)) else slotFmt.format(Date(slotMs)),
                                color = TvColors.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // 4. 2D Channel × Program Grid
        if (channels.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Text(
                    text = "No channels in this category yet.",
                    color = TvColors.TextMuted,
                    fontSize = 14.sp
                )
            }
        } else {
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                itemsIndexed(channels, key = { _, ch -> ch.streamId }) { rowIndex, channel ->
                    val channelEpg = epgByStreamId[channel.streamId]
                    val rowCells = remember(channel, channelEpg, windowStartMs, windowEndMs, nowMs) {
                        LiveGuideEngine.buildRowCells(channel, windowStartMs, windowEndMs, nowMs, channelEpg)
                    }
                    val isRowActive = activeChannel?.streamId == channel.streamId

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(ROW_HEIGHT)
                            .focusGroup()
                    ) {
                        // Left sticky channel header (non-focusable so D-pad Left exits straight to HuluNavRail)
                        GuideChannelCell(
                            channel = channel,
                            isFavorite = channel.streamId in favoriteIds,
                            showAccountTag = showAccountTag,
                            isRowActive = isRowActive,
                            modifier = Modifier
                                .width(CHANNEL_COLUMN_WIDTH)
                                .fillMaxHeight()
                        )

                        Spacer(Modifier.width(4.dp))

                        // Right proportional program cells with subtle NOW line overlay
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .drawWithContent {
                                    drawContent()
                                    if (nowFraction != null) {
                                        val x = size.width * nowFraction
                                        drawLine(
                                            color = accentColor.copy(alpha = 0.85f),
                                            start = Offset(x, 0f),
                                            end = Offset(x, size.height),
                                            strokeWidth = 2.dp.toPx()
                                        )
                                    }
                                }
                        ) {
                            rowCells.forEachIndexed { cellIndex, cell ->
                                val attachInitialFocus = rowIndex == 0 && cellIndex == 0
                                GuideProgramCellCard(
                                    cell = cell,
                                    channel = channel,
                                    sportsBadge = if (cell.status == GuideCellStatus.LIVE) sportsByChannelId[channel.streamId] else null,
                                    nowMs = nowMs,
                                    timeFmt = timeFmt,
                                    onFocused = {
                                        focusedChannelId = channel.streamId
                                        focusedCell = cell
                                        onChannelFocused(channel)
                                    },
                                    onClick = {
                                        when (cell.status) {
                                            GuideCellStatus.LIVE,
                                            GuideCellStatus.PLACEHOLDER -> onWatchLive(channel)
                                            GuideCellStatus.PAST_CATCHUP -> {
                                                val prog = cell.program
                                                if (prog != null) onPlayCatchUpProgram(channel, prog)
                                                else onWatchLive(channel)
                                            }
                                            GuideCellStatus.UPCOMING -> {
                                                onShowBanner(
                                                    "Airs at ${timeFmt.format(Date(cell.startTimeMs))} on ${channel.name} — use Watch Live above"
                                                )
                                            }
                                            GuideCellStatus.PAST_UNAVAILABLE -> {
                                                onShowBanner("Catch-Up archive unavailable for ${cell.title}")
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(cell.weightFraction)
                                        .fillMaxHeight()
                                        .then(
                                            if (attachInitialFocus) Modifier.focusRequester(firstCellFocus) else Modifier
                                        )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GuideDetailHeader(
    channel: LiveChannel?,
    cell: GuideProgramCell?,
    isFavorite: Boolean,
    showAccountTag: Boolean,
    sportsBadge: ChannelSportsBadge?,
    epg: ChannelEpgData?,
    nowMs: Long,
    timeFmt: SimpleDateFormat,
    onWatchLive: () -> Unit,
    onRestartShow: () -> Unit,
    onOpenCatchUp: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSwitchToGridView: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(148.dp)
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        TvColors.BackdropGlow.copy(alpha = 0.62f),
                        TvColors.Surface.copy(alpha = 0.85f),
                        TvColors.Background
                    )
                )
            )
            .padding(start = 24.dp, end = 96.dp, top = 16.dp, bottom = 12.dp)
    ) {
        if (channel == null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxSize()
            ) {
                Column {
                    Text(
                        text = "LIVE GUIDE",
                        color = TvColors.Accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.2.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "No Live Channels Loaded",
                        color = TvColors.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                GuideActionBtn(label = "Grid View", icon = Icons.Rounded.GridView, primary = false, onClick = onSwitchToGridView)
            }
            return@Box
        }

        val fallbackCurrent = epg?.currentProgram ?: channel.currentProgram
        val program = cell?.program ?: fallbackCurrent
        val title = cell?.title ?: program?.title ?: channel.name
        val description = program?.description?.takeIf { it.isNotBlank() }
            ?: fallbackCurrent?.description?.takeIf { it.isNotBlank() }
            ?: "Press Select on any live show to tune in, or pick a past catch-up show to replay from the start."
        val startMs = cell?.startTimeMs ?: program?.startTimeMs ?: 0L
        val endMs = cell?.endTimeMs ?: program?.endTimeMs ?: 0L
        val status = cell?.status ?: GuideCellStatus.PLACEHOLDER

        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxSize()
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 20.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "LIVE GUIDE",
                            color = TvColors.Accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 1.2.sp
                        )
                        Text(
                            text = "·  ${channel.number} ${channel.name}" +
                                if (showAccountTag && channel.accountLabel.isNotBlank()) " (${channel.accountLabel})" else "",
                            color = TvColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        when (status) {
                            GuideCellStatus.LIVE -> StatusChip("● LIVE", TvColors.Accent)
                            GuideCellStatus.PAST_CATCHUP -> StatusChip("↺ CATCH-UP", TvColors.CatchUpBlue)
                            GuideCellStatus.UPCOMING -> StatusChip("UPCOMING", TvColors.TextMuted)
                            else -> Unit
                        }
                        if (sportsBadge != null) {
                            StatusChip(sportsBadge.badgeText, if (sportsBadge.isLive) Color(0xFFEF4444) else TvColors.WarningAmber)
                        }
                    }

                    Spacer(Modifier.height(4.dp))

                    Text(
                        text = title,
                        color = TvColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (startMs > 0L && endMs > startMs) {
                        val rangeText = "${timeFmt.format(Date(startMs))} – ${timeFmt.format(Date(endMs))}"
                        val extraText = if (status == GuideCellStatus.LIVE && program != null) {
                            "  ·  ${program.remainingMinutes(nowMs)}m left"
                        } else ""
                        Text(
                            text = "$rangeText$extraText",
                            color = TvColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }

                    Spacer(Modifier.height(4.dp))

                    Text(
                        text = description,
                        color = TvColors.TextMuted,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 16.sp
                    )
                }

                // Quick actions + Guide/Grid view toggle
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GuideActionBtn(
                            label = "Watch Live",
                            icon = Icons.Rounded.PlayArrow,
                            primary = true,
                            onClick = onWatchLive
                        )
                        if (channel.hasCatchUp) {
                            GuideActionBtn(
                                label = "Restart",
                                icon = Icons.Rounded.Replay,
                                primary = false,
                                onClick = onRestartShow
                            )
                            GuideActionBtn(
                                label = "Catch-Up",
                                icon = Icons.Rounded.History,
                                primary = false,
                                onClick = onOpenCatchUp
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GuideActionBtn(
                            label = if (isFavorite) "Favorited" else "Favorite",
                            icon = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            primary = false,
                            onClick = onToggleFavorite
                        )
                        GuideActionBtn(
                            label = "Grid View",
                            icon = Icons.Rounded.GridView,
                            primary = false,
                            onClick = onSwitchToGridView
                        )
                    }
                }
            }

            if (status == GuideCellStatus.LIVE && program != null) {
                TvSlimProgressBar(
                    progress = program.progressFraction(nowMs),
                    fillColor = TvColors.Accent,
                    trackColor = TvColors.HairlineStrong,
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .height(3.dp)
                )
            }
        }
    }
}

@Composable
private fun GuideChannelCell(
    channel: LiveChannel,
    isFavorite: Boolean,
    showAccountTag: Boolean,
    isRowActive: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (isRowActive) TvColors.SurfaceElevated else TvColors.Surface)
            .border(
                width = 1.dp,
                color = if (isRowActive) TvColors.Accent.copy(alpha = 0.55f) else TvColors.CardBorder,
                shape = RoundedCornerShape(8.dp)
            )
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(if (isRowActive) TvColors.Accent else Color.Transparent)
        )
        Spacer(Modifier.width(8.dp))

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(TvColors.Background)
        ) {
            if (!channel.logoUrl.isNullOrBlank()) {
                val ctx = LocalContext.current
                val req = remember(channel.logoUrl) {
                    ImageRequest.Builder(ctx)
                        .data(channel.logoUrl)
                        .size(72, 72)
                        .crossfade(false)
                        .build()
                }
                AsyncImage(
                    model = req,
                    contentDescription = channel.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(3.dp)
                )
            } else {
                Text(
                    text = channel.name.take(2).uppercase(),
                    color = TvColors.Accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        Spacer(Modifier.width(9.dp))

        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = channel.number,
                    color = TvColors.TextMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                if (isFavorite) {
                    Text("★", color = TvColors.WarningAmber, fontSize = 10.sp)
                }
                if (channel.hasCatchUp) {
                    Text("↺", color = TvColors.CatchUpBlue, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                if (showAccountTag && channel.accountLabel.isNotBlank()) {
                    Text(
                        text = channel.accountLabel,
                        color = TvColors.TextMuted,
                        fontSize = 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = channel.name,
                color = TvColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GuideProgramCellCard(
    cell: GuideProgramCell,
    channel: LiveChannel,
    sportsBadge: ChannelSportsBadge?,
    nowMs: Long,
    timeFmt: SimpleDateFormat,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLive = cell.status == GuideCellStatus.LIVE
    val isCatchUp = cell.status == GuideCellStatus.PAST_CATCHUP
    val baseColor = when (cell.status) {
        GuideCellStatus.LIVE -> TvColors.Accent.copy(alpha = 0.14f)
        GuideCellStatus.PAST_CATCHUP -> TvColors.Surface.copy(alpha = 0.92f)
        GuideCellStatus.PAST_UNAVAILABLE -> TvColors.Surface.copy(alpha = 0.55f)
        GuideCellStatus.UPCOMING -> TvColors.Surface
        GuideCellStatus.PLACEHOLDER -> TvColors.Surface.copy(alpha = 0.65f)
    }
    val borderColor = when (cell.status) {
        GuideCellStatus.LIVE -> TvColors.Accent.copy(alpha = 0.45f)
        else -> TvColors.CardBorder
    }

    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = baseColor,
            contentColor = TvColors.TextPrimary,
            focusedContainerColor = TvColors.SurfaceElevated,
            focusedContentColor = TvColors.TextPrimary
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, borderColor)),
            focusedBorder = Border(BorderStroke(2.dp, TvColors.FocusRing))
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        modifier = modifier.onFocusChanged { if (it.isFocused) onFocused() }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 11.dp, vertical = 6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (isLive) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(TvColors.Accent)
                        )
                    } else if (isCatchUp) {
                        Text(
                            text = "↺",
                            color = TvColors.CatchUpBlue,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = cell.title,
                        fontSize = 12.sp,
                        fontWeight = if (isLive) FontWeight.Bold else FontWeight.Medium,
                        color = if (cell.status == GuideCellStatus.PAST_UNAVAILABLE || cell.status == GuideCellStatus.PLACEHOLDER) {
                            TvColors.TextMuted
                        } else {
                            TvColors.TextPrimary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.height(2.dp))

                val subtitle = when (cell.status) {
                    GuideCellStatus.LIVE -> {
                        if (sportsBadge != null) {
                            sportsBadge.badgeText
                        } else {
                            val rem = cell.program?.remainingMinutes(nowMs)
                            if (rem != null) "${rem}m left" else "On Now"
                        }
                    }
                    GuideCellStatus.PAST_CATCHUP -> "Catch-Up · ${timeFmt.format(Date(cell.startTimeMs))}"
                    GuideCellStatus.UPCOMING -> timeFmt.format(Date(cell.startTimeMs))
                    GuideCellStatus.PAST_UNAVAILABLE -> "Ended"
                    GuideCellStatus.PLACEHOLDER -> if (channel.hasCatchUp) "Tap to watch live" else "Live"
                }
                Text(
                    text = subtitle,
                    fontSize = 10.sp,
                    color = when {
                        isLive && sportsBadge != null -> TvColors.Accent
                        isCatchUp -> TvColors.CatchUpBlue.copy(alpha = 0.85f)
                        else -> TvColors.TextMuted
                    },
                    fontWeight = if (isLive && sportsBadge != null) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isLive && cell.program != null) {
                TvSlimProgressBar(
                    progress = cell.program.progressFraction(nowMs),
                    fillColor = TvColors.Accent,
                    trackColor = Color.White.copy(alpha = 0.16f),
                    cornerRadiusDp = 0f,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                )
            }
        }
    }
}

@Composable
private fun StatusChip(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 9.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.6.sp
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GuideActionBtn(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    primary: Boolean,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        colors = ButtonDefaults.colors(
            containerColor = if (primary) TvColors.Accent else TvColors.SurfaceElevated,
            contentColor = if (primary) TvColors.OnAccent else TvColors.TextPrimary,
            focusedContainerColor = TvColors.FocusRing,
            focusedContentColor = TvColors.Background
        )
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = TvLocalContentColor.current,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GuideFilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(999.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) TvColors.Accent else TvColors.SurfaceElevated,
            contentColor = if (selected) TvColors.OnAccent else TvColors.TextSecondary,
            focusedContainerColor = TvColors.FocusRing,
            focusedContentColor = TvColors.Background
        )
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp)
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GuideTimePill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) TvColors.Accent.copy(alpha = 0.2f) else TvColors.SurfaceElevated,
            contentColor = if (selected) TvColors.Accent else TvColors.TextSecondary,
            focusedContainerColor = TvColors.FocusRing,
            focusedContentColor = TvColors.Background
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(
                    1.dp,
                    if (selected) TvColors.Accent.copy(alpha = 0.6f) else TvColors.CardBorder
                )
            ),
            focusedBorder = Border(BorderStroke(2.dp, TvColors.FocusRing))
        )
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}
