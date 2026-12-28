package com.xtreamtv.launcher.data.network

import com.xtreamtv.launcher.data.model.EmbeddedTailscaleState
import com.xtreamtv.launcher.data.model.EmbeddedTailscaleStatus
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.xtream.XtreamApi
import com.xtreamtv.launcher.data.xtream.XtreamUrlBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URI

enum class DiagnosticStatus {
    OK,
    WARN,
    FAIL
}

data class DiagnosticStep(
    val name: String,
    val status: DiagnosticStatus,
    val detail: String,
    val latencyMs: Long? = null
)

data class ConnectionDiagnosticsReport(
    val timestampMs: Long = System.currentTimeMillis(),
    val steps: List<DiagnosticStep> = emptyList(),
    val summary: String = ""
)

object ConnectionDiagnosticsRunner {

    suspend fun run(
        wifiManager: WifiNetworkManager,
        tailscaleState: EmbeddedTailscaleState,
        settings: LauncherSettings,
        api: XtreamApi,
        resolveBaseUrl: suspend (String) -> String?
    ): ConnectionDiagnosticsReport = withContext(Dispatchers.IO) {
        val steps = mutableListOf<DiagnosticStep>()

        // 1. Wi-Fi
        val wifi = wifiManager.refreshState().status
        val wifiStep = when {
            !wifi.isWifiEnabled -> DiagnosticStep(
                name = "Wi-Fi",
                status = DiagnosticStatus.FAIL,
                detail = "Wi-Fi is turned off"
            )
            !wifi.isConnected -> DiagnosticStep(
                name = "Wi-Fi",
                status = DiagnosticStatus.FAIL,
                detail = "Not connected to any network"
            )
            else -> {
                val band = when {
                    wifi.frequencyMhz >= 5000 -> "5 GHz"
                    wifi.frequencyMhz in 2400..2500 -> "2.4 GHz"
                    else -> ""
                }
                val bars = if (wifi.rssi != 0) "${WifiNetworkParser.signalBars(wifi.rssi)}/4 bars" else ""
                val details = listOfNotNull(
                    wifi.connectedSsid.ifBlank { "Connected" },
                    wifi.ipAddress.takeIf { it.isNotBlank() },
                    band.takeIf { it.isNotBlank() },
                    bars.takeIf { it.isNotBlank() },
                    if (wifi.linkSpeedMbps > 0) "${wifi.linkSpeedMbps} Mbps" else null
                ).joinToString(" · ")
                DiagnosticStep(
                    name = "Wi-Fi",
                    status = if (wifi.rssi != 0 && wifi.rssi < -80) DiagnosticStatus.WARN else DiagnosticStatus.OK,
                    detail = details
                )
            }
        }
        steps.add(wifiStep)

        // 2. Internet & Captive Portal
        val portal = wifiManager.probeCaptivePortal()
        val internetStep = when {
            portal.internetReachable -> DiagnosticStep(
                name = "Internet & Captive Portal",
                status = DiagnosticStatus.OK,
                detail = portal.detail.ifBlank { "Online" },
                latencyMs = portal.latencyMs
            )
            portal.isCaptivePortal -> DiagnosticStep(
                name = "Internet & Captive Portal",
                status = DiagnosticStatus.WARN,
                detail = "Hotel/captive login required (${portal.portalUrl})",
                latencyMs = portal.latencyMs
            )
            else -> DiagnosticStep(
                name = "Internet & Captive Portal",
                status = DiagnosticStatus.FAIL,
                detail = portal.detail.ifBlank { "No internet connectivity" },
                latencyMs = portal.latencyMs
            )
        }
        steps.add(internetStep)

        // 3. Built-in Tailscale
        val normalizedUrl = XtreamUrlBuilder.normalizeServerUrl(settings.serverUrl)
        val host = runCatching { URI(normalizedUrl).host.orEmpty() }.getOrDefault("")
        val needsTailscale = host.startsWith("100.") || host.endsWith(".ts.net", ignoreCase = true)
        val tsStep = when (tailscaleState.status) {
            EmbeddedTailscaleStatus.RUNNING -> DiagnosticStep(
                name = "Built-in Tailscale",
                status = DiagnosticStatus.OK,
                detail = listOfNotNull(
                    "Connected",
                    tailscaleState.selfIp.takeIf { it.isNotBlank() },
                    tailscaleState.tailnetName.takeIf { it.isNotBlank() }
                ).joinToString(" · ")
            )
            EmbeddedTailscaleStatus.STARTING,
            EmbeddedTailscaleStatus.NEEDS_LOGIN -> DiagnosticStep(
                name = "Built-in Tailscale",
                status = DiagnosticStatus.WARN,
                detail = tailscaleState.status.label
            )
            EmbeddedTailscaleStatus.ERROR -> DiagnosticStep(
                name = "Built-in Tailscale",
                status = if (needsTailscale) DiagnosticStatus.FAIL else DiagnosticStatus.WARN,
                detail = tailscaleState.errorMessage ?: "Tailscale error"
            )
            EmbeddedTailscaleStatus.STOPPED -> DiagnosticStep(
                name = "Built-in Tailscale",
                status = if (needsTailscale) DiagnosticStatus.FAIL else DiagnosticStatus.OK,
                detail = if (needsTailscale) "Disconnected (required for $host)" else "Disconnected (not required for current server)"
            )
        }
        steps.add(tsStep)

        // 4. Xtream Server
        val xtreamStep = when {
            settings.demoMode -> DiagnosticStep(
                name = "Xtream Server",
                status = DiagnosticStatus.OK,
                detail = "Demo mode active"
            )
            normalizedUrl.isBlank() || settings.username.isBlank() || settings.password.isBlank() -> DiagnosticStep(
                name = "Xtream Server",
                status = DiagnosticStatus.WARN,
                detail = "Xtream credentials not configured"
            )
            else -> {
                val startMs = System.currentTimeMillis()
                val effective = resolveBaseUrl(settings.serverUrl)
                if (effective.isNullOrBlank()) {
                    DiagnosticStep(
                        name = "Xtream Server",
                        status = DiagnosticStatus.FAIL,
                        detail = "Cannot route to $host until Tailscale connects"
                    )
                } else {
                    val result = api.authenticate(effective, settings.username, settings.password)
                    val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                    DiagnosticStep(
                        name = "Xtream Server",
                        status = if (result.success) DiagnosticStatus.OK else DiagnosticStatus.FAIL,
                        detail = result.message,
                        latencyMs = latency
                    )
                }
            }
        }
        steps.add(xtreamStep)

        val failCount = steps.count { it.status == DiagnosticStatus.FAIL }
        val warnCount = steps.count { it.status == DiagnosticStatus.WARN }
        val summary = when {
            failCount > 0 -> "$failCount issue(s) blocking playback"
            warnCount > 0 -> "Connected with $warnCount warning(s)"
            else -> "All systems healthy"
        }

        ConnectionDiagnosticsReport(
            timestampMs = System.currentTimeMillis(),
            steps = steps,
            summary = summary
        )
    }
}
