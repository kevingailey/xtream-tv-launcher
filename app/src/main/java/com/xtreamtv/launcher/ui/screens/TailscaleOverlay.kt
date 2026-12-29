package com.xtreamtv.launcher.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.xtreamtv.launcher.data.model.EmbeddedTailscaleStatus
import com.xtreamtv.launcher.ui.LauncherUiState
import com.xtreamtv.launcher.ui.components.QrCodeImage
import com.xtreamtv.launcher.ui.theme.TvColors

@kotlin.OptIn(ExperimentalLayoutApi::class, ExperimentalTvMaterial3Api::class)
@Composable
fun TailscaleOverlay(
    state: LauncherUiState,
    onConnectOrSignIn: () -> Unit,
    onRefreshLoginQr: () -> Unit,
    onLoginWithAuthKey: (String) -> Unit,
    onDisconnect: () -> Unit,
    onLogout: () -> Unit,
    onScanServices: () -> Unit = {},
    onToggleRemoteAdb: (Boolean) -> Unit = {},
    onRefreshTaildrop: () -> Unit = {},
    onClose: () -> Unit
) {
    val ts = state.embeddedTailscaleState
    var showAuthKeyForm by remember { mutableStateOf(false) }
    var authKeyInput by remember { mutableStateOf("") }
    val initialFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) { runCatching { initialFocus.requestFocus() } }
    BackHandler { onClose() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(TvColors.Background.copy(alpha = 0.96f))
            .padding(horizontal = 48.dp, vertical = 28.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth(0.82f)
                .clip(RoundedCornerShape(16.dp))
                .background(TvColors.Surface)
                .border(1.dp, TvColors.CardBorder, RoundedCornerShape(16.dp))
                .padding(28.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text("Built-in Tailscale", color = TvColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("Direct remote access embedded in Xtream TV — no separate Tailscale APK required", color = TvColors.TextMuted, fontSize = 13.sp)
                }
                Button(
                    onClick = onClose,
                    colors = ButtonDefaults.colors(
                        containerColor = TvColors.SurfaceElevated,
                        contentColor = TvColors.TextPrimary,
                        focusedContainerColor = TvColors.HuluGreen,
                        focusedContentColor = TvColors.OnAccent
                    ),
                    modifier = Modifier.focusRequester(initialFocus)
                ) { Text("Done") }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(TvColors.Background.copy(alpha = 0.6f))
                    .border(1.dp, TvColors.CardBorder, RoundedCornerShape(12.dp))
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val dotColor = when (ts.status) {
                        EmbeddedTailscaleStatus.RUNNING -> TvColors.HuluGreen
                        EmbeddedTailscaleStatus.STARTING, EmbeddedTailscaleStatus.NEEDS_LOGIN -> TvColors.WarningAmber
                        EmbeddedTailscaleStatus.ERROR -> TvColors.ErrorRed
                        EmbeddedTailscaleStatus.STOPPED -> TvColors.TextMuted
                    }
                    Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(dotColor))
                    Text(
                        text = buildString {
                            append("Status: ")
                            append(ts.status.label)
                            if (ts.selfIp.isNotBlank()) append(" · ${ts.selfIp}")
                            if (ts.tailnetName.isNotBlank()) append(" · ${ts.tailnetName}")
                        },
                        color = TvColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (!ts.errorMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(ts.errorMessage, color = TvColors.ErrorRed, fontSize = 12.sp)
                }
                if (ts.status == EmbeddedTailscaleStatus.RUNNING) {
                    Spacer(Modifier.height(8.dp))
                    if (ts.tailnetWebUrl.isNotBlank()) {
                        Text("Web Portal: ${ts.tailnetWebUrl}", color = TvColors.HuluGreen, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                    if (ts.remoteAdbEnabled && ts.remoteAdbAddress.isNotBlank()) {
                        Text("Remote ADB: adb connect ${ts.remoteAdbAddress}", color = TvColors.TextSecondary, fontSize = 12.sp)
                    }
                    val extras = buildList {
                        if (ts.activeExitNodeId.isNotBlank()) add("Exit node active")
                        if (ts.tvPeers.isNotEmpty()) add("${ts.tvPeers.size} other TV(s)")
                        if (ts.discoveredServices.isNotEmpty()) add("${ts.discoveredServices.size} service(s)")
                        if (ts.waitingTaildropFiles.isNotEmpty()) add("${ts.waitingTaildropFiles.size} Taildrop file(s)")
                    }
                    if (extras.isNotEmpty()) {
                        Text(extras.joinToString(" · "), color = TvColors.TextMuted, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (ts.status) {
                        EmbeddedTailscaleStatus.RUNNING -> {
                            TsBtn("Scan Services", onClick = onScanServices)
                            TsBtn(if (ts.remoteAdbEnabled) "Disable Remote ADB" else "Enable Remote ADB") {
                                onToggleRemoteAdb(!ts.remoteAdbEnabled)
                            }
                            TsBtn("Refresh Taildrop", onClick = onRefreshTaildrop)
                            TsBtn("Disconnect", onClick = onDisconnect)
                            TsBtn("Sign Out", onClick = onLogout)
                        }
                        EmbeddedTailscaleStatus.STARTING -> {
                            TsBtn("Cancel", onClick = onDisconnect)
                            TsBtn(if (showAuthKeyForm) "Hide Pre-Auth Key" else "Use Pre-Auth Key") { showAuthKeyForm = !showAuthKeyForm }
                        }
                        EmbeddedTailscaleStatus.NEEDS_LOGIN -> {
                            TsBtn("Refresh QR", primary = true, onClick = onRefreshLoginQr)
                            TsBtn(if (showAuthKeyForm) "Hide Pre-Auth Key" else "Use Pre-Auth Key") { showAuthKeyForm = !showAuthKeyForm }
                            TsBtn("Stop", onClick = onDisconnect)
                        }
                        EmbeddedTailscaleStatus.STOPPED, EmbeddedTailscaleStatus.ERROR -> {
                            TsBtn(if (ts.hasSavedState) "Connect Tailscale" else "Sign in with QR Code", primary = true, onClick = onConnectOrSignIn)
                            TsBtn(if (showAuthKeyForm) "Hide Pre-Auth Key" else "Use Pre-Auth Key") { showAuthKeyForm = !showAuthKeyForm }
                        }
                    }
                }
            }

            if (ts.status == EmbeddedTailscaleStatus.NEEDS_LOGIN) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(TvColors.Background.copy(alpha = 0.6f))
                        .border(1.dp, TvColors.CardBorder, RoundedCornerShape(12.dp))
                        .padding(18.dp)
                ) {
                    if (ts.authUrl.isBlank()) {
                        Text("Requesting Tailscale sign-in link...", color = TvColors.TextSecondary, fontSize = 14.sp)
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                            QrCodeImage(content = ts.authUrl, size = 185.dp)
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                                Text("Scan to Sign In", color = TvColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "1. Point your phone camera at this QR code.\n2. Sign in and approve this TV on your tailnet.\n3. Tailscale will connect automatically.",
                                    color = TvColors.TextSecondary,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp
                                )
                                Text(ts.authUrl, color = TvColors.HuluGreen, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            if (showAuthKeyForm) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(TvColors.Background.copy(alpha = 0.6f))
                        .border(1.dp, TvColors.CardBorder, RoundedCornerShape(12.dp))
                        .padding(16.dp)
                ) {
                    OutlinedTextField(
                        value = authKeyInput,
                        onValueChange = { authKeyInput = it },
                        singleLine = true,
                        label = { Text("Pre-Auth Key (tskey-auth-...)", color = TvColors.TextMuted) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TvColors.TextPrimary,
                            unfocusedTextColor = TvColors.TextPrimary,
                            focusedBorderColor = TvColors.HuluGreen,
                            unfocusedBorderColor = TvColors.CardBorder,
                            cursorColor = TvColors.HuluGreen
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    TsBtn("Connect with Auth Key", primary = true) {
                        if (authKeyInput.isNotBlank()) onLoginWithAuthKey(authKeyInput)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TsBtn(label: String, primary: Boolean = false, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.colors(
            containerColor = if (primary) TvColors.HuluGreen else TvColors.SurfaceElevated,
            contentColor = if (primary) TvColors.OnAccent else TvColors.TextPrimary,
            focusedContainerColor = TvColors.FocusRing,
            focusedContentColor = TvColors.Background
        )
    ) { Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
}
