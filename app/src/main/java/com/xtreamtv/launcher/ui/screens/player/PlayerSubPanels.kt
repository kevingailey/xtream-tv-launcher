package com.xtreamtv.launcher.ui.screens.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.xtreamtv.launcher.data.captions.CaptionTimelineCache
import com.xtreamtv.launcher.data.captions.TimelineHighlight
import com.xtreamtv.launcher.data.harness.CatchMeUpResult
import com.xtreamtv.launcher.ui.theme.TvColors

@Composable
internal fun PlayerSmartRecapOverlay(
    visible: Boolean,
    activeSmartRecap: CatchMeUpResult?,
    isLoadingSmartRecap: Boolean,
    closeFocusRequester: FocusRequester,
    onRefreshCloud: () -> Unit,
    onClose: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.58f)),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(TvColors.Background.copy(alpha = 0.95f))
                    .border(1.dp, TvColors.HuluGreen.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "SMART RECAP",
                                color = TvColors.HuluGreen,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.0.sp
                            )
                            activeSmartRecap?.source?.takeIf { it.isNotBlank() }?.let { src ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color.White.copy(alpha = 0.12f))
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(src, color = TvColors.TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            if (isLoadingSmartRecap) {
                                CircularProgressIndicator(
                                    color = TvColors.HuluGreen,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        Text(
                            text = activeSmartRecap?.headline ?: "Building Smart Recap…",
                            color = TvColors.TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        activeSmartRecap?.subtitle?.takeIf { it.isNotBlank() && it != activeSmartRecap.headline }?.let { sub ->
                            Text(
                                text = sub,
                                color = TvColors.TextMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PlayerPillButton(
                            label = if (isLoadingSmartRecap) "Loading…" else "Refresh (Cloud)",
                            accent = true
                        ) {
                            if (!isLoadingSmartRecap) onRefreshCloud()
                        }
                        PlayerPillButton(
                            label = "Close",
                            primary = true,
                            modifier = Modifier.focusRequester(closeFocusRequester),
                            onClick = onClose
                        )
                    }
                }

                if (isLoadingSmartRecap && activeSmartRecap == null) {
                    Text(
                        text = "Pulling stats, captions, and live context…",
                        color = TvColors.TextSecondary,
                        fontSize = 14.sp
                    )
                } else if (activeSmartRecap != null) {
                    Text(
                        text = activeSmartRecap.summary,
                        color = TvColors.TextPrimary,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (activeSmartRecap.bullets.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(TvColors.SurfaceElevated.copy(alpha = 0.65f))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = "HIGHLIGHTS & STATS",
                                color = TvColors.TextMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            )
                            activeSmartRecap.bullets.forEach { bullet ->
                                Text(
                                    text = "•  $bullet",
                                    color = TvColors.TextSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (activeSmartRecap.entities.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(TvColors.SurfaceElevated)
                                .border(1.dp, TvColors.Hairline, RoundedCornerShape(10.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "ON SCREEN & MENTIONED",
                                color = TvColors.Accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            )
                            activeSmartRecap.entities.forEach { entity ->
                                Column {
                                    Text(entity.name, color = TvColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    if (entity.detail.isNotBlank()) {
                                        Text(entity.detail, color = TvColors.TextMuted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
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

@kotlin.OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun PlayerMomentsOverlay(
    visible: Boolean,
    mediaKey: String,
    highlights: List<TimelineHighlight>,
    closeFocusRequester: FocusRequester,
    onAddBookmark: () -> Unit,
    onJumpToPosition: (Long) -> Unit,
    onClose: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.fillMaxSize()
    ) {
        val recentQuotes = remember(visible, mediaKey) {
            if (visible) CaptionTimelineCache.recentCues(mediaKey, limit = 14).reversed() else emptyList()
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.62f))
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxWidth(0.46f)
                    .padding(24.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(TvColors.Surface.copy(alpha = 0.96f))
                    .border(1.dp, TvColors.HairlineStrong, RoundedCornerShape(14.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Highlights & Quotes", color = TvColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlayerPillButton("+ Bookmark", onClick = onAddBookmark)
                        PlayerPillButton(
                            label = "Close",
                            primary = true,
                            modifier = Modifier.focusRequester(closeFocusRequester),
                            onClick = onClose
                        )
                    }
                }

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().height(380.dp)
                ) {
                    if (highlights.isNotEmpty()) {
                        item {
                            Text("TIMELINE MARKERS", color = Color(0xFF38BDF8), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.9.sp)
                        }
                        items(highlights.reversed(), key = { "hl_${it.timestampMs}_${it.label}" }) { hl ->
                            Surface(
                                onClick = { onJumpToPosition(hl.timestampMs) },
                                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = TvColors.SurfaceElevated,
                                    contentColor = TvColors.TextPrimary,
                                    focusedContainerColor = TvColors.FocusRing,
                                    focusedContentColor = TvColors.Background
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(formatDuration(hl.timestampMs), color = Color(0xFF38BDF8), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    Text(hl.label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    if (recentQuotes.isNotEmpty()) {
                        item {
                            Spacer(Modifier.height(6.dp))
                            Text("RECENT CAPTIONS (PRESS OK TO JUMP)", color = TvColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.9.sp)
                        }
                        items(recentQuotes, key = { "q_${it.startMs}_${it.text.hashCode()}" }) { cue ->
                            Surface(
                                onClick = { onJumpToPosition(cue.startMs) },
                                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = TvColors.SurfaceElevated.copy(alpha = 0.7f),
                                    contentColor = TvColors.TextPrimary,
                                    focusedContainerColor = TvColors.FocusRing,
                                    focusedContentColor = TvColors.Background
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text(formatDuration(cue.startMs), color = TvColors.Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    Text(cue.text, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    if (highlights.isEmpty() && recentQuotes.isEmpty()) {
                        item {
                            Text(
                                text = "No markers yet. Tap + Bookmark or turn on AI CC to detect plays, segment shifts, and searchable quotes.",
                                color = TvColors.TextSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
