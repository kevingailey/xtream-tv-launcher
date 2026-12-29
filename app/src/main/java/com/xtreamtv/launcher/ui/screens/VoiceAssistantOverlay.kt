package com.xtreamtv.launcher.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.LocalContentColor as TvLocalContentColor
import androidx.tv.material3.Text
import com.xtreamtv.launcher.data.assistant.AssistantHarness
import com.xtreamtv.launcher.data.assistant.AssistantPhase
import com.xtreamtv.launcher.data.assistant.AssistantUiState
import com.xtreamtv.launcher.data.assistant.ShowReminder
import com.xtreamtv.launcher.ui.theme.TvColors

@kotlin.OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VoiceAssistantOverlay(
    assistantState: AssistantUiState,
    reminders: List<ShowReminder>,
    onToggleListening: () -> Unit,
    onAskText: (String) -> Unit,
    onClearHistory: () -> Unit,
    onDeleteReminder: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val micFocus = remember { FocusRequester() }
    var textInput by remember { mutableStateOf("") }
    var micPermissionError by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            micPermissionError = null
            onToggleListening()
        } else {
            micPermissionError = "Microphone permission denied — use the text prompt or Web Assistant tab."
        }
    }

    LaunchedEffect(Unit) {
        runCatching { micFocus.requestFocus() }
    }

    BackHandler { onClose() }

    val isListening = assistantState.phase == AssistantPhase.LISTENING
    val targetScale = if (isListening) 1.05f + (assistantState.micLevel * 0.25f) else 1f
    val ringScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(durationMillis = 120),
        label = "AssistantMicScale"
    )

    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.52f))
            .padding(horizontal = 42.dp, vertical = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 920.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(TvColors.Surface.copy(alpha = 0.97f))
                .border(BorderStroke(1.dp, TvColors.HuluGreen.copy(alpha = 0.45f)), RoundedCornerShape(20.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(62.dp)
                        .scale(ringScale)
                        .clip(CircleShape)
                        .background(
                            if (isListening) TvColors.HuluGreen else TvColors.HuluGreen.copy(alpha = 0.18f)
                        )
                        .border(
                            BorderStroke(2.dp, TvColors.HuluGreen.copy(alpha = 0.85f)),
                            CircleShape
                        )
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = null,
                        tint = if (isListening) TvColors.OnAccent else TvColors.HuluGreen,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = when (assistantState.phase) {
                            AssistantPhase.IDLE -> "Voice Assistant"
                            AssistantPhase.LISTENING -> "Listening… Press OK when done"
                            AssistantPhase.THINKING -> "Thinking…"
                            AssistantPhase.SPEAKING -> "Speaking…"
                            AssistantPhase.ERROR -> "Assistant Error"
                        },
                        color = TvColors.HuluGreen,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (assistantState.lastTranscript.isNotBlank()) {
                        Text(
                            text = "“${assistantState.lastTranscript}”",
                            color = TvColors.TextSecondary,
                            fontSize = 14.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val bodyText = micPermissionError
                        ?: assistantState.errorMessage
                        ?: assistantState.lastReply.ifBlank {
                            "Ask to switch channels, search upcoming showtimes, or set a show reminder."
                        }
                    Text(
                        text = bodyText,
                        color = if (micPermissionError != null || assistantState.errorMessage != null) {
                            TvColors.ErrorRed
                        } else {
                            TvColors.TextPrimary
                        },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        if (isListening) {
                            onToggleListening()
                        } else {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                micPermissionError = null
                                onToggleListening()
                            } else {
                                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                    modifier = Modifier.focusRequester(micFocus),
                    colors = ButtonDefaults.colors(
                        containerColor = TvColors.HuluGreen,
                        contentColor = TvColors.OnAccent,
                        focusedContainerColor = TvColors.FocusRing,
                        focusedContentColor = TvColors.Background
                    )
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = null,
                        tint = TvLocalContentColor.current,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(if (isListening) "Stop & Send" else "Press OK to Talk", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }

                AssistantActionBtn("Clear") { onClearHistory() }
                AssistantActionBtn("Close") { onClose() }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it },
                    singleLine = true,
                    label = { Text("Or type a request (e.g. Switch to CNN)", color = TvColors.TextMuted) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TvColors.TextPrimary,
                        unfocusedTextColor = TvColors.TextPrimary,
                        focusedBorderColor = TvColors.HuluGreen,
                        unfocusedBorderColor = TvColors.CardBorder,
                        focusedContainerColor = TvColors.SurfaceElevated,
                        unfocusedContainerColor = TvColors.SurfaceElevated
                    ),
                    modifier = Modifier.weight(1f)
                )
                AssistantActionBtn("Ask") {
                    val clean = textInput.trim()
                    if (clean.isNotEmpty()) {
                        textInput = ""
                        onAskText(clean)
                    }
                }
            }

            if (reminders.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Upcoming Reminders (${reminders.size})",
                    color = TvColors.TextMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    reminders.take(6).forEach { r ->
                        val whenStr = AssistantHarness.formatLocalTime(r.startTimeMs)
                        AssistantActionBtn("${r.showTitle} · ${r.channelName} ($whenStr) ✕") {
                            onDeleteReminder(r.id)
                        }
                    }
                }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AssistantActionBtn(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.colors(
            containerColor = TvColors.SurfaceElevated,
            contentColor = TvColors.TextPrimary,
            focusedContainerColor = TvColors.FocusRing,
            focusedContentColor = TvColors.Background
        )
    ) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
