package com.xtreamtv.launcher.data.network

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.xtreamtv.launcher.data.root.RootToolsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URL
import java.util.concurrent.TimeUnit

enum class WifiSecurityType(val label: String, val cmdWifiArg: String) {
    WPA2("WPA2", "wpa2"),
    WPA3("WPA3", "wpa3"),
    OPEN("Open", "open")
}

data class SavedWifiNetwork(
    val networkId: Int,
    val ssid: String,
    val security: WifiSecurityType
)

data class ScannedWifiNetwork(
    val ssid: String,
    val rssi: Int,
    val frequencyMhz: Int,
    val security: WifiSecurityType,
    val isSaved: Boolean = false,
    val isConnected: Boolean = false
)

data class WifiConnectionStatus(
    val isWifiEnabled: Boolean = true,
    val isConnected: Boolean = false,
    val connectedSsid: String = "",
    val ipAddress: String = "",
    val rssi: Int = 0,
    val linkSpeedMbps: Int = 0,
    val frequencyMhz: Int = 0,
    val captivePortalDetected: Boolean = false,
    val captivePortalUrl: String = ""
)

data class CaptivePortalCheckResult(
    val isCaptivePortal: Boolean,
    val portalUrl: String = "",
    val internetReachable: Boolean = false,
    val latencyMs: Long = 0L,
    val detail: String = ""
)

data class WifiUiState(
    val status: WifiConnectionStatus = WifiConnectionStatus(),
    val savedNetworks: List<SavedWifiNetwork> = emptyList(),
    val scannedNetworks: List<ScannedWifiNetwork> = emptyList(),
    val hasRootWifiControl: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val isScanning: Boolean = false,
    val isConnecting: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

object WifiNetworkParser {

    private val connectedSsidRegex = Regex("""Wifi is connected to "([^"]*)"""")
    private val rssiRegex = Regex("""RSSI:\s*(-?\d+)""")
    private val linkSpeedRegex = Regex("""Link speed:\s*(\d+)\s*Mbps""", RegexOption.IGNORE_CASE)
    private val frequencyRegex = Regex("""Frequency:\s*(\d+)\s*MHz""", RegexOption.IGNORE_CASE)
    private val savedNetworkLineRegex = Regex("""^\s*(\d+)\s+(.+?)\s+(wpa3|wpa2|wpa|owe|open)\s*$""", RegexOption.IGNORE_CASE)

    fun parseCmdWifiStatus(output: String, fallbackIp: String = ""): WifiConnectionStatus {
        val enabled = !output.contains("Wifi is disabled", ignoreCase = true)
        val connectedMatch = connectedSsidRegex.find(output)
        val ssid = connectedMatch?.groupValues?.get(1).orEmpty().trim()
        val isConnected = enabled && ssid.isNotBlank() && !ssid.equals("<unknown ssid>", ignoreCase = true)
        val rssi = rssiRegex.find(output)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val speed = linkSpeedRegex.find(output)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val freq = frequencyRegex.find(output)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        return WifiConnectionStatus(
            isWifiEnabled = enabled,
            isConnected = isConnected,
            connectedSsid = if (isConnected) ssid else "",
            ipAddress = if (isConnected) fallbackIp else "",
            rssi = if (isConnected) rssi else 0,
            linkSpeedMbps = if (isConnected) speed else 0,
            frequencyMhz = if (isConnected) freq else 0
        )
    }

    fun parseCmdWifiNetworks(output: String): List<SavedWifiNetwork> {
        val result = mutableListOf<SavedWifiNetwork>()
        output.lineSequence().forEach { line ->
            val match = savedNetworkLineRegex.matchEntire(line) ?: return@forEach
            val id = match.groupValues[1].toIntOrNull() ?: return@forEach
            val ssid = match.groupValues[2].trim()
            if (ssid.isBlank()) return@forEach
            val rawSec = match.groupValues[3].lowercase()
            val sec = when {
                rawSec.contains("wpa3") -> WifiSecurityType.WPA3
                rawSec.contains("open") || rawSec.contains("owe") -> WifiSecurityType.OPEN
                else -> WifiSecurityType.WPA2
            }
            result.add(SavedWifiNetwork(networkId = id, ssid = ssid, security = sec))
        }
        return result
    }

    fun securityFromCapabilities(capabilities: String): WifiSecurityType {
        val upper = capabilities.uppercase()
        return when {
            upper.contains("SAE") || upper.contains("WPA3") -> WifiSecurityType.WPA3
            upper.contains("WPA") || upper.contains("WEP") || upper.contains("EAP") || upper.contains("PSK") -> WifiSecurityType.WPA2
            else -> WifiSecurityType.OPEN
        }
    }

    fun dedupeAndSortScanResults(
        raw: List<ScannedWifiNetwork>,
        connectedSsid: String,
        savedSsids: Set<String>
    ): List<ScannedWifiNetwork> {
        val bestBySsid = LinkedHashMap<String, ScannedWifiNetwork>()
        raw.forEach { item ->
            val cleanSsid = item.ssid.trim()
            if (cleanSsid.isBlank()) return@forEach
            val existing = bestBySsid[cleanSsid]
            if (existing == null || item.rssi > existing.rssi) {
                bestBySsid[cleanSsid] = item.copy(
                    ssid = cleanSsid,
                    isConnected = connectedSsid.isNotBlank() && cleanSsid == connectedSsid,
                    isSaved = cleanSsid in savedSsids
                )
            }
        }
        return bestBySsid.values.sortedWith(
            compareByDescending<ScannedWifiNetwork> { it.isConnected }
                .thenByDescending { it.isSaved }
                .thenByDescending { it.rssi }
        )
    }

    fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    fun buildConnectCommand(
        ssid: String,
        security: WifiSecurityType,
        passphrase: String?
    ): String {
        val qSsid = shellQuote(ssid.trim())
        return if (security == WifiSecurityType.OPEN) {
            "cmd wifi connect-network $qSsid open"
        } else {
            val qPass = shellQuote(passphrase.orEmpty())
            "cmd wifi connect-network $qSsid ${security.cmdWifiArg} $qPass"
        }
    }

    fun signalBars(rssi: Int): Int = when {
        rssi >= -55 -> 4
        rssi >= -67 -> 3
        rssi >= -77 -> 2
        rssi >= -88 -> 1
        else -> 0
    }

    const val DEFAULT_PORTAL_PROBE_URL = "http://connectivitycheck.gstatic.com/generate_204"

    fun interpretCaptivePortalResponse(
        httpCode: Int,
        locationHeader: String?,
        latencyMs: Long = 0L
    ): CaptivePortalCheckResult = when {
        httpCode == 204 -> CaptivePortalCheckResult(
            isCaptivePortal = false,
            internetReachable = true,
            latencyMs = latencyMs,
            detail = "Online (${latencyMs}ms)"
        )
        httpCode in listOf(301, 302, 303, 307, 308) -> {
            val target = locationHeader?.trim().takeUnless { it.isNullOrBlank() } ?: DEFAULT_PORTAL_PROBE_URL
            CaptivePortalCheckResult(
                isCaptivePortal = true,
                portalUrl = target,
                internetReachable = false,
                latencyMs = latencyMs,
                detail = "Captive portal login detected"
            )
        }
        httpCode == 200 -> CaptivePortalCheckResult(
            isCaptivePortal = true,
            portalUrl = DEFAULT_PORTAL_PROBE_URL,
            internetReachable = false,
            latencyMs = latencyMs,
            detail = "Captive portal intercepted connectivity check"
        )
        else -> CaptivePortalCheckResult(
            isCaptivePortal = false,
            internetReachable = false,
            latencyMs = latencyMs,
            detail = "Unexpected HTTP $httpCode"
        )
    }
}

class WifiNetworkManager(
    private val context: Context,
    private val rootTools: RootToolsManager? = null
) {

    private val wifiManager: WifiManager? =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun refreshState(
        probePortal: Boolean = true,
        previousPortalDetected: Boolean = false,
        previousPortalUrl: String = ""
    ): WifiUiState = withContext(Dispatchers.IO) {
        val localIp = resolveLanIpv4()
        val hasLoc = hasLocationPermission()

        // Android WifiManager baseline (+ NetworkCapabilities.transportInfo WifiInfo on Android 12+)
        val wmEnabled = runCatching { wifiManager?.isWifiEnabled ?: true }.getOrDefault(true)
        val capsWifiInfo: WifiInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                val active = cm?.activeNetwork
                val caps = if (active != null) cm.getNetworkCapabilities(active) else null
                caps?.transportInfo as? WifiInfo
            }.getOrNull()
        } else {
            null
        }
        @Suppress("DEPRECATION")
        val legacyInfo = runCatching { wifiManager?.connectionInfo }.getOrNull()
        val info = capsWifiInfo ?: legacyInfo
        val wmSsid = info?.ssid?.trim('"').orEmpty()
            .takeIf { it.isNotBlank() && !it.equals("<unknown ssid>", ignoreCase = true) }
            .orEmpty()
            .ifBlank {
                legacyInfo?.ssid?.trim('"').orEmpty()
                    .takeIf { it.isNotBlank() && !it.equals("<unknown ssid>", ignoreCase = true) }
                    .orEmpty()
            }
        var status = WifiConnectionStatus(
            isWifiEnabled = wmEnabled,
            isConnected = wmEnabled && (wmSsid.isNotBlank() || localIp.isNotBlank()),
            connectedSsid = wmSsid,
            ipAddress = localIp,
            rssi = info?.rssi ?: legacyInfo?.rssi ?: 0,
            linkSpeedMbps = info?.linkSpeed ?: legacyInfo?.linkSpeed ?: 0,
            frequencyMhz = info?.frequency ?: legacyInfo?.frequency ?: 0
        )

        // Root cmd wifi enrichment (real SSID/RSSI/saved networks on rooted Fire TV)
        var hasRoot = false
        var saved = emptyList<SavedWifiNetwork>()
        val statusCmd = runSuCommand("cmd wifi status")
        if (statusCmd != null && statusCmd.exitCode == 0) {
            hasRoot = true
            val parsed = WifiNetworkParser.parseCmdWifiStatus(statusCmd.output, fallbackIp = localIp)
            status = if (parsed.isConnected) parsed else status.copy(
                isWifiEnabled = parsed.isWifiEnabled,
                ipAddress = localIp
            )
            val netsCmd = runSuCommand("cmd wifi list-networks")
            if (netsCmd != null && netsCmd.exitCode == 0) {
                saved = WifiNetworkParser.parseCmdWifiNetworks(netsCmd.output)
            }
        }

        val savedSsids = saved.map { it.ssid }.toSet()
        if (probePortal && status.isConnected) {
            val portalCheck = runCatching { probeCaptivePortal() }.getOrNull()
            if (portalCheck != null) {
                status = status.copy(
                    captivePortalDetected = portalCheck.isCaptivePortal,
                    captivePortalUrl = portalCheck.portalUrl
                )
            }
        } else if (status.isConnected && previousPortalDetected) {
            status = status.copy(
                captivePortalDetected = true,
                captivePortalUrl = previousPortalUrl
            )
        }
        val scanned = if (hasLoc) {
            runCatching {
                @Suppress("DEPRECATION")
                val rawList = wifiManager?.scanResults.orEmpty().map { sr ->
                    ScannedWifiNetwork(
                        ssid = sr.SSID.orEmpty(),
                        rssi = sr.level,
                        frequencyMhz = sr.frequency,
                        security = WifiNetworkParser.securityFromCapabilities(sr.capabilities.orEmpty())
                    )
                }
                WifiNetworkParser.dedupeAndSortScanResults(
                    raw = rawList,
                    connectedSsid = status.connectedSsid,
                    savedSsids = savedSsids
                )
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        WifiUiState(
            status = status,
            savedNetworks = saved,
            scannedNetworks = scanned,
            hasRootWifiControl = hasRoot,
            hasLocationPermission = hasLoc
        )
    }

    suspend fun triggerScan(): WifiUiState = withContext(Dispatchers.IO) {
        runCatching {
            @Suppress("DEPRECATION")
            wifiManager?.startScan()
        }
        runSuCommand("cmd wifi start-scan", timeoutSec = 2L)
        delay(1_500L)
        refreshState()
    }

    suspend fun connectToNetwork(
        ssid: String,
        security: WifiSecurityType,
        passphrase: String?
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanSsid = ssid.trim()
        if (cleanSsid.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Enter a Wi-Fi network name (SSID)."))
        }
        if (security != WifiSecurityType.OPEN && (passphrase.isNullOrEmpty() || passphrase.length < 8)) {
            return@withContext Result.failure(
                IllegalArgumentException("Enter a password (at least 8 characters) or tap System Wi-Fi to switch saved networks.")
            )
        }

        val cmd = WifiNetworkParser.buildConnectCommand(cleanSsid, security, passphrase)
        val rootResult = runSuCommand(cmd, timeoutSec = 6L)
        if (rootResult != null && rootResult.exitCode == 0) {
            return@withContext Result.success("Connecting to $cleanSsid…")
        }

        // Non-rooted Android 10+ fallback: add WifiNetworkSuggestion
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && wifiManager != null) {
            val builder = WifiNetworkSuggestion.Builder().setSsid(cleanSsid)
            when (security) {
                WifiSecurityType.WPA2 -> builder.setWpa2Passphrase(passphrase.orEmpty())
                WifiSecurityType.WPA3 -> builder.setWpa3Passphrase(passphrase.orEmpty())
                WifiSecurityType.OPEN -> Unit
            }
            val code = wifiManager.addNetworkSuggestions(listOf(builder.build()))
            return@withContext if (code == WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS) {
                Result.success("Suggested $cleanSsid. Open System Wi-Fi to finish switching if needed.")
            } else {
                Result.failure(IllegalStateException("Could not switch directly on this device. Tap System Wi-Fi."))
            }
        }

        Result.failure(IllegalStateException("Direct Wi-Fi switching requires root. Tap System Wi-Fi to switch."))
    }

    suspend fun forgetSavedNetwork(networkId: Int): Result<String> = withContext(Dispatchers.IO) {
        val res = runSuCommand("cmd wifi forget-network $networkId", timeoutSec = 4L)
        if (res != null && res.exitCode == 0) {
            Result.success("Removed saved network.")
        } else {
            Result.failure(IllegalStateException(res?.output?.ifBlank { "Could not forget network." } ?: "Root Wi-Fi control unavailable."))
        }
    }

    suspend fun probeCaptivePortal(): CaptivePortalCheckResult = withContext(Dispatchers.IO) {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val systemPortalFlag = runCatching {
            val network = cm?.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
        }.getOrDefault(false)

        val startMs = System.currentTimeMillis()
        val httpResult = runCatching {
            val conn = (URL(WifiNetworkParser.DEFAULT_PORTAL_PROBE_URL).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 3_000
                readTimeout = 3_000
                requestMethod = "GET"
                useCaches = false
            }
            val code = conn.responseCode
            val loc = conn.getHeaderField("Location")
            conn.disconnect()
            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            WifiNetworkParser.interpretCaptivePortalResponse(code, loc, latency)
        }.getOrElse { err ->
            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            CaptivePortalCheckResult(
                isCaptivePortal = systemPortalFlag,
                portalUrl = if (systemPortalFlag) WifiNetworkParser.DEFAULT_PORTAL_PROBE_URL else "",
                internetReachable = false,
                latencyMs = latency,
                detail = err.message ?: "Internet unreachable"
            )
        }

        if (systemPortalFlag && !httpResult.isCaptivePortal) {
            httpResult.copy(
                isCaptivePortal = true,
                portalUrl = WifiNetworkParser.DEFAULT_PORTAL_PROBE_URL,
                internetReachable = false,
                detail = "Captive portal flagged by system"
            )
        } else {
            httpResult
        }
    }

    suspend fun tryConnectTravelPriority(prioritySsids: List<String>): Result<String> = withContext(Dispatchers.IO) {
        val cleaned = prioritySsids.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (cleaned.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Add at least one Travel Wi-Fi SSID first."))
        }
        val state = refreshState()
        if (state.status.isConnected && state.status.connectedSsid in cleaned) {
            return@withContext Result.success("Already connected to priority network ${state.status.connectedSsid}.")
        }
        val scannedBySsid = state.scannedNetworks.associateBy { it.ssid }
        val savedBySsid = state.savedNetworks.associateBy { it.ssid }

        for (ssid in cleaned) {
            if (ssid == state.status.connectedSsid) continue
            val scanned = scannedBySsid[ssid]
            val saved = savedBySsid[ssid]
            val isOpen = scanned?.security == WifiSecurityType.OPEN || saved?.security == WifiSecurityType.OPEN
            if (state.hasRootWifiControl && isOpen && (scanned != null || saved != null)) {
                val cmd = WifiNetworkParser.buildConnectCommand(ssid, WifiSecurityType.OPEN, null)
                val res = runSuCommand(cmd, timeoutSec = 6L)
                if (res != null && res.exitCode == 0) {
                    return@withContext Result.success("Connecting to priority open network $ssid…")
                }
            }
            if (saved != null) {
                if (state.hasRootWifiControl) {
                    runSuCommand("cmd wifi start-scan", timeoutSec = 2L)
                }
                return@withContext Result.success("Found saved priority network '$ssid'. Open System Wi-Fi to switch without re-entering its password.")
            }
            if (scanned != null) {
                return@withContext Result.success("Detected priority network '$ssid'. Tap it to enter its password and connect.")
            }
        }
        Result.failure(IllegalStateException("None of your ${cleaned.size} priority network(s) are currently saved or in range."))
    }

    fun openUrlInBrowser(url: String): Boolean {
        val safeUrl = url.trim().ifBlank { WifiNetworkParser.DEFAULT_PORTAL_PROBE_URL }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    fun openSystemWifiSettings(): Boolean {
        val candidates = listOf(
            Settings.ACTION_WIFI_SETTINGS,
            Settings.ACTION_WIRELESS_SETTINGS,
            Settings.ACTION_SETTINGS
        )
        for (action in candidates) {
            val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val ok = runCatching { context.startActivity(intent); true }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    private fun resolveLanIpv4(): String {
        return runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching ""
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback || iface.name.startsWith("tun")) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                            return@runCatching ip
                        }
                    }
                }
            }
            ""
        }.getOrDefault("")
    }

    private data class ShellResult(val exitCode: Int, val output: String)

    private fun hasSuBinary(): Boolean {
        val fixed = listOf(
            "/system/xbin/su",
            "/system/bin/su",
            "/sbin/su",
            "/su/bin/su",
            "/vendor/bin/su",
            "/debug_ramdisk/su"
        )
        if (fixed.any { val f = File(it); f.exists() && f.canExecute() }) return true
        val pathEnv = System.getenv("PATH").orEmpty()
        return pathEnv.split(File.pathSeparatorChar).any { dir ->
            if (dir.isBlank()) return@any false
            val f = File(dir, "su")
            f.exists() && f.canExecute()
        }
    }

    private fun runSuCommand(command: String, timeoutSec: Long = 3L): ShellResult? {
        if (rootTools != null) {
            val res = rootTools.runSu(command, timeoutSec) ?: return null
            return ShellResult(exitCode = res.exitCode, output = res.output)
        }
        if (!hasSuBinary()) return null
        return runCatching {
            val process = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()
            val out = ByteArrayOutputStream()
            val reader = Thread {
                runCatching { process.inputStream.copyTo(out) }
            }.apply {
                isDaemon = true
                start()
            }
            val finished = process.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                reader.join(500L)
                return@runCatching null
            }
            reader.join(1_000L)
            ShellResult(exitCode = process.exitValue(), output = out.toString(Charsets.UTF_8.name()).trim())
        }.getOrNull()
    }
}
