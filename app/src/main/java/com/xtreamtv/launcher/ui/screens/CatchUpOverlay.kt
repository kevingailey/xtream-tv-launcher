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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import com.xtreamtv.launcher.data.model.ChannelEpgData
import com.xtreamtv.launcher.data.model.EpgProgram
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.ui.CatchUpOverlayState
import com.xtreamtv.launcher.ui.theme.TvColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun CatchUpOverlay(
    overlayState: CatchUpOverlayState,
    epg: ChannelEpgData? = null,
    onWatchLive: (LiveChannel) -> Unit,
    onPlayProgram: (LiveChannel, EpgProgram) -> Unit,
    onClose: () -> Unit
) {
    val channel = overlayState.channel
    val catchUpPrograms = remember(channel, epg) {
        epg?.catchUpPrograms?.takeIf { it.isNotEmpty() } ?: channel.catchUpPrograms
    }
    val nowMs = System.currentTimeMillis()
    val initialFocus = remember { FocusRequester() }
    val timeFormatter = remember { SimpleDateFormat("EEE h:mm a", Locale.getDefault()) }

    LaunchedEffect(Unit) {
        runCatching { initialFocus.requestFocus() }
    }

    BackHandler { onClose() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(TvColors.Background.copy(alpha = 0.94f))
            .padding(horizontal = 48.dp, vertical = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.78f)
                .clip(RoundedCornerShape(16.dp))
                .background(TvColors.Surface)
                .border(1.dp, TvColors.CardBorder, RoundedCornerShape(16.dp))
                .padding(24.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${channel.name} · Catch-Up & Restart",
                        color = TvColors.TextPrimary,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (channel.catchUpDays > 0) {
                            "Restart the live show or replay programs from the last ${channel.catchUpDays} day(s)"
                        } else {
                            "Select a program to play from the beginning"
                        },
                        color = TvColors.TextMuted,
                        fontSize = 12.sp
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { onWatchLive(channel) },
                        colors = ButtonDefaults.colors(
                            containerColor = TvColors.HuluGreen,
                            contentColor = TvColors.OnAccent,
                            focusedContainerColor = TvColors.FocusRing,
                            focusedContentColor = TvColors.Background
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = TvLocalContentColor.current,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Watch Live", fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                        Text("Close", fontSize = 12.sp)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            if (overlayState.isLoading && catchUpPrograms.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                ) {
                    CircularProgressIndicator(color = TvColors.HuluGreen)
                }
            } else if (catchUpPrograms.isEmpty()) {
                Text(
                    text = "No archived guide listings returned for this channel yet. You can still restart 30 minutes back using Restart Show on Home.",
                    color = TvColors.TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 20.dp)
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                ) {
                    items(items = catchUpPrograms, key = { it.id }) { program ->
                        val isLive = program.isLiveAt(nowMs)
                        Surface(
                            onClick = { onPlayProgram(channel, program) },
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = if (isLive) TvColors.HuluGreen.copy(alpha = 0.14f) else TvColors.SurfaceElevated,
                                contentColor = TvColors.TextPrimary,
                                focusedContainerColor = TvColors.FocusRing,
                                focusedContentColor = TvColors.Background
                            ),
                            border = ClickableSurfaceDefaults.border(
                                border = Border(
                                    BorderStroke(
                                        1.dp,
                                        if (isLive) TvColors.HuluGreen.copy(alpha = 0.6f) else TvColors.CardBorder
                                    )
                                ),
                                focusedBorder = Border(BorderStroke(2.dp, TvColors.HuluGreen))
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Replay,
                                    contentDescription = null,
                                    tint = TvLocalContentColor.current,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isLive) "↺ Restart: ${program.title}" else program.title,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val timeLabel = "${timeFormatter.format(Date(program.startTimeMs))} · ${program.durationMinutes} min"
                                    Text(
                                        text = if (isLive) "IN PROGRESS · $timeLabel" else timeLabel,
                                        fontSize = 11.sp,
                                        color = TvLocalContentColor.current.copy(alpha = 0.72f)
                                    )
                                    if (program.description.isNotBlank()) {
                                        Text(
                                            text = program.description,
                                            fontSize = 11.sp,
                                            color = TvLocalContentColor.current.copy(alpha = 0.65f),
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
        }
    }
}
