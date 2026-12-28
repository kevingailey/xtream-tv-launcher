package com.xtreamtv.launcher.ui.screens

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
import com.xtreamtv.launcher.data.network.ConnectionDiagnosticsReport
import com.xtreamtv.launcher.data.network.DiagnosticStatus
import com.xtreamtv.launcher.data.network.SavedWifiNetwork
import com.xtreamtv.launcher.data.network.ScannedWifiNetwork
import com.xtreamtv.launcher.data.network.WifiNetworkParser
import com.xtreamtv.launcher.data.network.WifiSecurityType
import com.xtreamtv.launcher.data.network.WifiUiState
import com.xtreamtv.launcher.ui.theme.TvColors

@kotlin.OptIn(ExperimentalLayoutApi::class, ExperimentalTvMaterial3Api::class)
@Composable
fun WifiOverlay(
    wifiState: WifiUiState,
    travelWifiPriority: List<String> = emptyList(),
    diagnosticsReport: ConnectionDiagnosticsReport? = null,
    isRunningDiagnostics: Boolean = false,
    onScan: () -> Unit,
    onPermissionGranted: () -> Unit,
    onConnect: (ssid: String, security: WifiSecurityType, passphrase: String) -> Unit,
    onForget: (networkId: Int) -> Unit,
    onOpenCaptivePortal: (String) -> Unit = {},
    onTryTravelFallback: () -> Unit = {},
    onRunDiagnostics: () -> Unit = {},
    onOpenSystemWifi: () -> Unit,
    onClose: () -> Unit
) {
    val initialFocus = remember { FocusRequester() }
    var showConnectForm by remember { mutableStateOf(false) }
    var ssidInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var securityInput by remember { mutableStateOf(WifiSecurityType.WPA2) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onPermissionGranted()
    }

    LaunchedEffect(Unit) { runCatching { initialFocus.requestFocus() } }
    BackHandler { onClose() }

    val status = wifiState.status
    val subtitle = buildString {
        if (!status.isWifiEnabled) {
            append("Wi-Fi is turned off")
        } else if (status.isConnected) {
            append("Connected")
            if (status.connectedSsid.isNotBlank()) append(" to ${status.connectedSsid}")
            if (status.ipAddress.isNotBlank()) append(" · ${status.ipAddress}")
            if (status.frequencyMhz >= 5000) append(" · 5 GHz")
            else if (status.frequencyMhz in 2400..2500) append(" · 2.4 GHz")
            if (status.linkSpeedMbps > 0) append(" · ${status.linkSpeedMbps} Mbps")
        } else {
            append("Not connected to Wi-Fi")
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(TvColors.Background.copy(alpha = 0.96f))
            .padding(horizontal = 48.dp, vertical = 28.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .clip(RoundedCornerShape(16.dp))
                .background(TvColors.Surface)
                .border(1.dp, TvColors.CardBorder, RoundedCornerShape(16.dp))
                .padding(26.dp)
                .verticalScroll(rememberScrollState())
        ) {
            // Header
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (status.isConnected) TvColors.Accent.copy(alpha = 0.18f)
                                else TvColors.ErrorRed.copy(alpha = 0.18f)
                            )
                    ) {
                        Icon(
                            imageVector = if (status.isConnected) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                            contentDescription = null,
                            tint = if (status.isConnected) TvColors.Accent else TvColors.ErrorRed,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Wi-Fi Networks",
                            color = TvColors.TextPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = subtitle,
                            color = TvColors.TextMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WifiBtn(
                        label = if (isRunningDiagnostics) "Checking…" else "Health Check",
                        onClick = onRunDiagnostics
                    )
                    WifiBtn(
                        label = if (wifiState.isScanning) "Scanning…" else "Scan",
                        onClick = onScan
                    )
                    WifiBtn(
                        label = "System Wi-Fi",
                        primary = !wifiState.hasRootWifiControl,
                        onClick = onOpenSystemWifi
                    )
                    Button(
                        onClick = onClose,
                        colors = ButtonDefaults.colors(
                            containerColor = TvColors.SurfaceElevated,
                            contentColor = TvColors.TextPrimary,
                            focusedContainerColor = TvColors.FocusRing,
                            focusedContentColor = TvColors.Background
                        ),
                        modifier = Modifier.focusRequester(initialFocus)
                    ) { Text("Done", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                }
            }

            // Status / error banners
            wifiState.statusMessage?.let { msg ->
                Text(msg, color = TvColors.Accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            wifiState.errorMessage?.let { msg ->
                Text(msg, color = TvColors.ErrorRed, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }

            // Captive Portal Alert
            if (status.captivePortalDetected) {
                WifiCard("Hotel / Captive Portal Sign-In Required") {
                    Text(
                        text = "This Wi-Fi network is redirecting traffic to a login page. Sign in once to unlock streaming and Tailscale.",
                        color = TvColors.WarningAmber,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    WifiBtn("Open Hotel Login Page", primary = true) {
                        onOpenCaptivePortal(status.captivePortalUrl)
                    }
                }
            }

            // Diagnostics Checklist
            diagnosticsReport?.let { report ->
                WifiCard("Connection Health Check · ${report.summary}") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        report.steps.forEach { step ->
                            val badgeColor = when (step.status) {
                                DiagnosticStatus.OK -> TvColors.Accent
                                DiagnosticStatus.WARN -> TvColors.WarningAmber
                                DiagnosticStatus.FAIL -> TvColors.ErrorRed
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(TvColors.SurfaceElevated.copy(alpha = 0.6f))
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = step.name + if (step.latencyMs != null) " (${step.latencyMs}ms)" else "",
                                        color = TvColors.TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(step.detail, color = TvColors.TextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(
                                    text = step.status.name,
                                    color = badgeColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }
                    }
                }
            }

            // Inline Connect Form
            if (showConnectForm) {
                WifiCard("Connect to Network") {
                    OutlinedTextField(
                        value = ssidInput,
                        onValueChange = { ssidInput = it },
                        singleLine = true,
                        label = { Text("Network Name (SSID)", color = TvColors.TextMuted) },
                        colors = wifiFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WifiSecurityType.entries.forEach { sec ->
                            WifiPill(sec.label, securityInput == sec) { securityInput = sec }
                        }
                    }
                    if (securityInput != WifiSecurityType.OPEN) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = passwordInput,
                            onValueChange = { passwordInput = it },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            label = { Text("Wi-Fi Password", color = TvColors.TextMuted) },
                            colors = wifiFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        WifiBtn(
                            label = if (wifiState.isConnecting) "Connecting…" else "Connect",
                            primary = true
                        ) {
                            onConnect(ssidInput, securityInput, passwordInput)
                        }
                        WifiBtn("Cancel") {
                            showConnectForm = false
                            passwordInput = ""
                        }
                        if (wifiState.isConnecting) {
                            CircularProgressIndicator(
                                color = TvColors.Accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WifiBtn("Join Other Network", primary = wifiState.hasRootWifiControl) {
                        ssidInput = ""
                        passwordInput = ""
                        securityInput = WifiSecurityType.WPA2
                        showConnectForm = true
                    }
                    if (travelWifiPriority.isNotEmpty()) {
                        WifiBtn("Try Travel Wi-Fi", onClick = onTryTravelFallback)
                    }
                }
            }

            // Saved Networks
            if (wifiState.savedNetworks.isNotEmpty()) {
                WifiCard("Saved Networks") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        wifiState.savedNetworks.forEach { net ->
                            val isConnected = status.isConnected && net.ssid == status.connectedSsid
                            SavedNetworkRow(
                                network = net,
                                isConnected = isConnected,
                                onSelect = {
                                    if (net.security == WifiSecurityType.OPEN && wifiState.hasRootWifiControl) {
                                        onConnect(net.ssid, WifiSecurityType.OPEN, "")
                                    } else {
                                        ssidInput = net.ssid
                                        passwordInput = ""
                                        securityInput = net.security
                                        showConnectForm = true
                                    }
                                },
                                onForget = { onForget(net.networkId) }
                            )
                        }
                    }
                }
            }

            // Nearby Scanned Networks
            WifiCard("Nearby Networks") {
                if (!wifiState.hasLocationPermission) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Grant Location permission to scan nearby Wi-Fi networks right here, or open System Wi-Fi to switch between any saved or nearby network immediately.",
                            color = TvColors.TextSecondary,
                            fontSize = 12.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            WifiBtn("Allow Scan Permission", primary = true) {
                                permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                            }
                            WifiBtn("Open System Wi-Fi Settings", onClick = onOpenSystemWifi)
                        }
                    }
                } else if (wifiState.scannedNetworks.isEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (wifiState.isScanning) {
                            CircularProgressIndicator(
                                color = TvColors.Accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            Text("Scanning for Wi-Fi networks…", color = TvColors.TextMuted, fontSize = 12.sp)
                        } else {
                            Text("No nearby networks found yet. Tap Scan to refresh.", color = TvColors.TextMuted, fontSize = 12.sp)
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        wifiState.scannedNetworks.take(15).forEach { net ->
                            ScannedNetworkRow(
                                network = net,
                                onClick = {
                                    if (net.security == WifiSecurityType.OPEN && wifiState.hasRootWifiControl) {
                                        onConnect(net.ssid, WifiSecurityType.OPEN, "")
                                    } else {
                                        ssidInput = net.ssid
                                        passwordInput = ""
                                        securityInput = net.security
                                        showConnectForm = true
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SavedNetworkRow(
    network: SavedWifiNetwork,
    isConnected: Boolean,
    onSelect: () -> Unit,
    onForget: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isConnected) TvColors.Accent.copy(alpha = 0.14f) else TvColors.SurfaceElevated.copy(alpha = 0.6f))
            .border(
                1.dp,
                if (isConnected) TvColors.Accent.copy(alpha = 0.55f) else TvColors.CardBorder,
                RoundedCornerShape(10.dp)
            )
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = Icons.Rounded.Wifi,
                contentDescription = null,
                tint = if (isConnected) TvColors.Accent else TvColors.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
            Column {
                Text(
                    text = network.ssid,
                    color = TvColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = if (isConnected) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isConnected) "CONNECTED · ${network.security.label}" else "Saved · ${network.security.label}",
                    color = if (isConnected) TvColors.Accent else TvColors.TextMuted,
                    fontSize = 11.sp
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!isConnected) {
                WifiBtn("Switch", onClick = onSelect)
            }
            WifiBtn("Forget", onClick = onForget)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ScannedNetworkRow(
    network: ScannedWifiNetwork,
    onClick: () -> Unit
) {
    val band = when {
        network.frequencyMhz >= 5000 -> "5 GHz"
        network.frequencyMhz in 2400..2500 -> "2.4 GHz"
        else -> ""
    }
    val bars = WifiNetworkParser.signalBars(network.rssi)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (network.isConnected) TvColors.Accent.copy(alpha = 0.14f) else TvColors.SurfaceElevated,
            contentColor = TvColors.TextPrimary,
            focusedContainerColor = TvColors.FocusRing,
            focusedContentColor = TvColors.Background
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(
                    1.dp,
                    if (network.isConnected) TvColors.Accent.copy(alpha = 0.55f) else TvColors.CardBorder
                )
            ),
            focusedBorder = Border(BorderStroke(2.dp, TvColors.Accent))
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Wifi,
                    contentDescription = null,
                    tint = TvLocalContentColor.current,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = network.ssid,
                        fontSize = 13.sp,
                        fontWeight = if (network.isConnected) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = listOfNotNull(
                        band.takeIf { it.isNotBlank() },
                        network.security.label,
                        "$bars/4 bars",
                        "Connected".takeIf { network.isConnected },
                        "Saved".takeIf { network.isSaved && !network.isConnected }
                    ).joinToString(" · ")
                    Text(
                        text = meta,
                        fontSize = 11.sp,
                        color = TvLocalContentColor.current.copy(alpha = 0.72f)
                    )
                }
            }
            if (network.security != WifiSecurityType.OPEN) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = "Secured",
                    tint = TvLocalContentColor.current.copy(alpha = 0.7f),
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun wifiFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = TvColors.TextPrimary,
    unfocusedTextColor = TvColors.TextPrimary,
    focusedBorderColor = TvColors.Accent,
    unfocusedBorderColor = TvColors.CardBorder,
    cursorColor = TvColors.Accent
)

@Composable
private fun WifiCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(TvColors.Background.copy(alpha = 0.6f))
            .border(1.dp, TvColors.CardBorder, RoundedCornerShape(12.dp))
            .padding(16.dp)
    ) {
        Text(title, color = TvColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun WifiBtn(label: String, primary: Boolean = false, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.colors(
            containerColor = if (primary) TvColors.Accent else TvColors.SurfaceElevated,
            contentColor = if (primary) TvColors.OnAccent else TvColors.TextPrimary,
            focusedContainerColor = TvColors.FocusRing,
            focusedContentColor = TvColors.Background
        )
    ) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun WifiPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(999.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) TvColors.Accent.copy(alpha = 0.2f) else TvColors.SurfaceElevated,
            contentColor = if (selected) TvColors.Accent else TvColors.TextSecondary,
            focusedContainerColor = TvColors.FocusRing,
            focusedContentColor = TvColors.Background
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, if (selected) TvColors.Accent.copy(alpha = 0.6f) else TvColors.CardBorder)),
            focusedBorder = Border(BorderStroke(2.dp, TvColors.FocusRing))
        )
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
        )
    }
}
