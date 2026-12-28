package com.xtreamtv.launcher.data.network

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.NetworkInterface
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
    val frequencyMhz: Int = 0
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
}

class WifiNetworkManager(private val context: Context) {

    private val wifiManager: WifiManager? =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun refreshState(): WifiUiState = withContext(Dispatchers.IO) {
        val localIp = resolveLanIpv4()
        val hasLoc = hasLocationPermission()

        // Android WifiManager baseline
        val wmEnabled = runCatching { wifiManager?.isWifiEnabled ?: true }.getOrDefault(true)
        @Suppress("DEPRECATION")
        val info = runCatching { wifiManager?.connectionInfo }.getOrNull()
        val wmSsid = info?.ssid?.trim('"').orEmpty()
            .takeIf { it.isNotBlank() && !it.equals("<unknown ssid>", ignoreCase = true) }
            .orEmpty()
        var status = WifiConnectionStatus(
            isWifiEnabled = wmEnabled,
            isConnected = wmEnabled && (wmSsid.isNotBlank() || localIp.isNotBlank()),
            connectedSsid = wmSsid,
            ipAddress = localIp,
            rssi = info?.rssi ?: 0,
            linkSpeedMbps = info?.linkSpeed ?: 0,
            frequencyMhz = info?.frequency ?: 0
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

    fun openSystemWifiSettings(): Boolean {
        val intent = Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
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

    private fun runSuCommand(command: String, timeoutSec: Long = 3L): ShellResult? {
        return runCatching {
            val process = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()
            val finished = process.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return@runCatching null
            }
            val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
            ShellResult(exitCode = process.exitValue(), output = output)
        }.getOrNull()
    }
}
