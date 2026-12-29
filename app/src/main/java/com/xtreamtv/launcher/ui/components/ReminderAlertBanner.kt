package com.xtreamtv.launcher.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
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
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.xtreamtv.launcher.data.assistant.AssistantHarness
import com.xtreamtv.launcher.data.assistant.ShowReminder
import com.xtreamtv.launcher.ui.theme.TvColors

@kotlin.OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ReminderAlertBanner(
    reminder: ShowReminder,
    onTuneNow: () -> Unit,
    onDismiss: () -> Unit
) {
    val tuneFocus = remember { FocusRequester() }
    LaunchedEffect(reminder.id) {
        runCatching { tuneFocus.requestFocus() }
    }

    Box(
        contentAlignment = Alignment.TopEnd,
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 24.dp, end = 32.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .widthIn(max = 560.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(TvColors.Surface.copy(alpha = 0.96f))
                .border(BorderStroke(1.5.dp, TvColors.HuluGreen), RoundedCornerShape(16.dp))
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.NotificationsActive,
                contentDescription = null,
                tint = TvColors.HuluGreen,
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "SHOW REMINDER",
                    color = TvColors.HuluGreen,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.8.sp
                )
                Text(
                    text = reminder.showTitle,
                    color = TvColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${reminder.channelName} · ${AssistantHarness.formatLocalTime(reminder.startTimeMs)}",
                    color = TvColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onTuneNow,
                    modifier = Modifier.focusRequester(tuneFocus),
                    colors = ButtonDefaults.colors(
                        containerColor = TvColors.HuluGreen,
                        contentColor = TvColors.OnAccent,
                        focusedContainerColor = TvColors.FocusRing,
                        focusedContentColor = TvColors.Background
                    )
                ) {
                    Text("Tune Now", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(2.dp))
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.colors(
                        containerColor = TvColors.SurfaceElevated,
                        contentColor = TvColors.TextPrimary,
                        focusedContainerColor = TvColors.FocusRing,
                        focusedContentColor = TvColors.Background
                    )
                ) {
                    Text("Dismiss", fontSize = 12.sp)
                }
            }
        }
    }
}
