package com.xtreamtv.launcher.data.root

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit

data class SuCommandResult(
    val exitCode: Int,
    val output: String
)

class RootToolsManager(private val context: Context) {

    private val factoryMacFile: File by lazy {
        File(context.filesDir, "factory_wifi_mac.txt")
    }

    suspend fun readSystemHealth(
        remapperRunning: Boolean = false,
        remapperDevice: String = "",
        lastCapturedKey: String = ""
    ): SystemHealthSnapshot = withContext(Dispatchers.IO) {
        val script = buildString {
            appendLine("echo '===THERMAL==='")
            appendLine("for z in /sys/class/thermal/thermal_zone*; do echo \"\$(basename \$z): \$(cat \$z/type 2>/dev/null)=\$(cat \$z/temp 2>/dev/null)\"; done")
            appendLine("echo '===MEMINFO==='")
            appendLine("head -n 8 /proc/meminfo 2>/dev/null")
            appendLine("echo '===SWAPS==='")
            appendLine("cat /proc/swaps 2>/dev/null")
            appendLine("echo '===ZRAM_MM==='")
            appendLine("cat /sys/block/zram0/mm_stat 2>/dev/null")
            appendLine("echo '===ZRAM_COMP==='")
            appendLine("cat /sys/block/zram0/comp_algorithm 2>/dev/null")
            appendLine("echo '===SWAPPINESS==='")
            appendLine("cat /proc/sys/vm/swappiness 2>/dev/null")
            appendLine("echo '===UPTIME==='")
            appendLine("cat /proc/uptime 2>/dev/null")
            appendLine("echo '===LOADAVG==='")
            appendLine("cat /proc/loadavg 2>/dev/null")
            appendLine("echo '===HDMI_CEC==='")
            appendLine("settings get global hdmi_control_enabled 2>/dev/null")
            appendLine("echo '===HDMI_OFF==='")
            appendLine("settings get global hdmi_control_auto_device_off_enabled 2>/dev/null")
            appendLine("echo '===DNS_MODE==='")
            appendLine("settings get global private_dns_mode 2>/dev/null")
            appendLine("echo '===DNS_SPEC==='")
            appendLine("settings get global private_dns_specifier 2>/dev/null")
            appendLine("echo '===WIFI_MAC==='")
            appendLine("cat /sys/class/net/wlan0/address 2>/dev/null")
        }

        val res = runSu(script, timeoutSec = 5L)
        if (res == null || res.exitCode != 0) {
            return@withContext SystemHealthSnapshot(
                hasRoot = false,
                wifiMacFactory = readStoredFactoryMac(),
                remapperRunning = remapperRunning,
                remapperDevice = remapperDevice,
                lastCapturedKey = lastCapturedKey,
                timestampMs = System.currentTimeMillis()
            )
        }

        val sections = splitSections(res.output)
        val (socTemp, zones) = RootToolsParsers.parseThermalOutput(sections["THERMAL"].orEmpty())
        val (memTotal, memAvail, memUsed) = RootToolsParsers.parseMemInfo(sections["MEMINFO"].orEmpty())
        val zram = RootToolsParsers.parseZramStats(
            swapsOut = sections["SWAPS"].orEmpty(),
            mmStatOut = sections["ZRAM_MM"].orEmpty(),
            compOut = sections["ZRAM_COMP"].orEmpty()
        )
        val swappiness = sections["SWAPPINESS"].orEmpty().trim().toIntOrNull() ?: 100
        val uptimeSec = sections["UPTIME"].orEmpty().trim()
            .substringBefore(' ').toDoubleOrNull()?.toLong() ?: 0L
        val loadAvg = sections["LOADAVG"].orEmpty().trim()
            .split(Regex("""\s+""")).take(3).joinToString(" ")
        val hdmiCec = sections["HDMI_CEC"].orEmpty().trim() == "1"
        val hdmiAutoOff = sections["HDMI_OFF"].orEmpty().trim() == "1"
        val rawDnsMode = sections["DNS_MODE"].orEmpty().trim()
        val dnsMode = if (rawDnsMode.isBlank() || rawDnsMode == "null") "off" else rawDnsMode
        val rawDnsSpec = sections["DNS_SPEC"].orEmpty().trim()
        val dnsSpec = if (rawDnsSpec == "null") "" else rawDnsSpec
        val currentMac = RootToolsParsers.normalizeMacAddress(sections["WIFI_MAC"].orEmpty()).orEmpty()
        val factoryMac = ensureFactoryMacBackedUp(currentMac)

        SystemHealthSnapshot(
            hasRoot = true,
            socTempC = socTemp,
            thermalZones = zones,
            memTotalMb = memTotal,
            memAvailableMb = memAvail,
            memUsedMb = memUsed,
            zramTotalMb = zram.totalMb,
            zramUsedMb = zram.usedMb,
            zramCompressedMb = zram.compressedMb,
            zramAlgorithm = zram.algorithm,
            swappiness = swappiness,
            uptimeSec = uptimeSec,
            loadAvg = loadAvg,
            hdmiCecEnabled = hdmiCec,
            hdmiAutoOffEnabled = hdmiAutoOff,
            privateDnsMode = dnsMode,
            privateDnsSpecifier = dnsSpec,
            wifiMacCurrent = currentMac,
            wifiMacFactory = factoryMac,
            remapperRunning = remapperRunning,
            remapperDevice = remapperDevice,
            lastCapturedKey = lastCapturedKey,
            timestampMs = System.currentTimeMillis()
        )
    }

    suspend fun captureScreenPng(): Result<ByteArray> = withContext(Dispatchers.IO) {
        val bytes = runSuBytes("screencap -p", timeoutSec = 6L)
            ?: return@withContext Result.failure(IllegalStateException("Root screencap unavailable or timed out"))
        val isPng = bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte()
        if (!isPng) {
            return@withContext Result.failure(IllegalStateException("Captured output was not a valid PNG (${bytes.size} bytes)"))
        }
        Result.success(bytes)
    }

    suspend fun hdmiCecPower(action: String): Result<String> = withContext(Dispatchers.IO) {
        when (action.trim().lowercase()) {
            "wake" -> {
                val cmdRes = runSu("cmd hdmi_control onetouchplay", timeoutSec = 4L)
                if (cmdRes != null && cmdRes.exitCode == 0 && !cmdRes.output.contains("No shell command", ignoreCase = true)) {
                    Result.success("Sent HDMI-CEC One Touch Play (wake TV)")
                } else {
                    val fallback = runSu("settings put global hdmi_control_enabled 1 && input keyevent 224", timeoutSec = 4L)
                    if (fallback != null && fallback.exitCode == 0) {
                        Result.success("Sent Wake keyevent (HDMI-CEC enabled)")
                    } else {
                        Result.failure(IllegalStateException(fallback?.output?.ifBlank { "Root wake failed" } ?: "Root unavailable"))
                    }
                }
            }
            "sleep" -> {
                val cmdRes = runSu("cmd hdmi_control standby", timeoutSec = 4L)
                if (cmdRes != null && cmdRes.exitCode == 0 && !cmdRes.output.contains("No shell command", ignoreCase = true)) {
                    Result.success("Sent HDMI-CEC Standby (sleep TV)")
                } else {
                    val fallback = runSu(
                        "settings put global hdmi_control_enabled 1 && settings put global hdmi_control_auto_device_off_enabled 1 && input keyevent 223",
                        timeoutSec = 4L
                    )
                    if (fallback != null && fallback.exitCode == 0) {
                        Result.success("Sent Sleep keyevent (HDMI-CEC auto-off enabled)")
                    } else {
                        Result.failure(IllegalStateException(fallback?.output?.ifBlank { "Root sleep failed" } ?: "Root unavailable"))
                    }
                }
            }
            "toggle" -> {
                val res = runSu("input keyevent 177", timeoutSec = 4L)
                if (res != null && res.exitCode == 0) {
                    Result.success("Sent TV Power toggle keyevent")
                } else {
                    Result.failure(IllegalStateException(res?.output?.ifBlank { "Root power toggle failed" } ?: "Root unavailable"))
                }
            }
            else -> Result.failure(IllegalArgumentException("Invalid CEC action '$action'"))
        }
    }

    suspend fun applySwappiness(value: Int): Result<String> = withContext(Dispatchers.IO) {
        val clamped = value.coerceIn(0, 100)
        val res = runSu("sysctl -w vm.swappiness=$clamped", timeoutSec = 4L)
        if (res != null && res.exitCode == 0) {
            Result.success("Applied vm.swappiness=$clamped")
        } else {
            Result.failure(IllegalStateException(res?.output?.ifBlank { "Failed to set swappiness" } ?: "Root unavailable"))
        }
    }

    suspend fun resizeZram(sizeMb: Int): Result<String> = withContext(Dispatchers.IO) {
        if (sizeMb !in ALLOWED_ZRAM_SIZES_MB) {
            return@withContext Result.failure(
                IllegalArgumentException("Invalid ZRAM size ${sizeMb} MB. Allowed: ${ALLOWED_ZRAM_SIZES_MB.sorted()}")
            )
        }
        val cmd = "swapoff /dev/block/zram0 && echo 1 > /sys/block/zram0/reset && " +
            "echo ${sizeMb}M > /sys/block/zram0/disksize && mkswap /dev/block/zram0 && " +
            "swapon /dev/block/zram0 -p 32758"
        val res = runSu(cmd, timeoutSec = 15L)
        if (res != null && res.exitCode == 0) {
            Result.success("Resized ZRAM to ${sizeMb} MB")
        } else {
            Result.failure(IllegalStateException(res?.output?.ifBlank { "Failed to resize ZRAM" } ?: "Root unavailable or timed out"))
        }
    }

    suspend fun applyPrivateDns(hostname: String): Result<String> = withContext(Dispatchers.IO) {
        val clean = RootToolsParsers.validatePrivateDnsHost(hostname)
            ?: return@withContext Result.failure(
                IllegalArgumentException("Invalid Private DNS hostname '$hostname'")
            )
        val cmd = when (clean) {
            "" -> "settings put global private_dns_mode off && settings delete global private_dns_specifier"
            "auto" -> "settings put global private_dns_mode opportunistic && settings delete global private_dns_specifier"
            else -> "settings put global private_dns_mode hostname && settings put global private_dns_specifier '$clean'"
        }
        val res = runSu(cmd, timeoutSec = 4L)
        if (res != null && res.exitCode == 0) {
            val label = when (clean) {
                "" -> "Private DNS turned off"
                "auto" -> "Private DNS set to automatic"
                else -> "Private DNS set to $clean"
            }
            Result.success(label)
        } else {
            Result.failure(IllegalStateException(res?.output?.ifBlank { "Failed to apply Private DNS" } ?: "Root unavailable"))
        }
    }

    suspend fun spoofWifiMac(mac: String): Result<String> = withContext(Dispatchers.IO) {
        val cleanMac = RootToolsParsers.normalizeMacAddress(mac)
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid unicast MAC address '$mac'"))
        val currentMac = RootToolsParsers.normalizeMacAddress(
            runSu("cat /sys/class/net/wlan0/address", timeoutSec = 3L)?.output.orEmpty()
        ).orEmpty()
        ensureFactoryMacBackedUp(currentMac)
        val cmd = "settings put global wifi_connected_mac_randomization_enabled 0; " +
            "ip link set wlan0 down && ip link set wlan0 address $cleanMac && ip link set wlan0 up"
        val res = runSu(cmd, timeoutSec = 8L)
        if (res != null && res.exitCode == 0) {
            Result.success("MAC set to $cleanMac (Wi-Fi may reconnect briefly)")
        } else {
            Result.failure(IllegalStateException(res?.output?.ifBlank { "Failed to spoof wlan0 MAC" } ?: "Root unavailable"))
        }
    }

    suspend fun restoreFactoryMac(): Result<String> = withContext(Dispatchers.IO) {
        val factoryMac = RootToolsParsers.normalizeMacAddress(readStoredFactoryMac())
            ?: return@withContext Result.failure(IllegalStateException("No factory MAC backup found yet"))
        val cmd = "settings put global wifi_connected_mac_randomization_enabled 1; " +
            "ip link set wlan0 down && ip link set wlan0 address $factoryMac && ip link set wlan0 up"
        val res = runSu(cmd, timeoutSec = 8L)
        if (res != null && res.exitCode == 0) {
            Result.success("Restored factory MAC $factoryMac")
        } else {
            Result.failure(IllegalStateException(res?.output?.ifBlank { "Failed to restore factory MAC" } ?: "Root unavailable"))
        }
    }

    suspend fun readSavedWifiCredentials(): Result<List<SavedWifiCredential>> = withContext(Dispatchers.IO) {
        val res = runSu("cat /data/misc/apexdata/com.android.wifi/WifiConfigStore.xml", timeoutSec = 5L)
            ?: return@withContext Result.failure(IllegalStateException("Root unavailable"))
        if (res.exitCode != 0 || res.output.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Could not read WifiConfigStore.xml"))
        }
        Result.success(RootToolsParsers.parseWifiConfigStoreXml(res.output))
    }

    suspend fun killBackgroundApps(): Result<String> = withContext(Dispatchers.IO) {
        val beforeAvailMb = RootToolsParsers.parseMemInfo(
            runSu("head -n 8 /proc/meminfo", timeoutSec = 3L)?.output.orEmpty()
        ).second
        val pkgs = listOf(
            "com.netflix.ninja",
            "com.disney.disneyplus",
            "com.hulu.plus",
            "com.amazon.avod",
            "com.amazon.kso.blackbird",
            "com.amazon.tv.launcher"
        ).joinToString(" ")
        val cmd = "am kill-all; for p in $pkgs; do am force-stop \$p 2>/dev/null; done; true"
        runSu(cmd, timeoutSec = 8L)
            ?: return@withContext Result.failure(IllegalStateException("Root unavailable"))
        val afterAvailMb = RootToolsParsers.parseMemInfo(
            runSu("head -n 8 /proc/meminfo", timeoutSec = 3L)?.output.orEmpty()
        ).second
        val freed = (afterAvailMb - beforeAvailMb).coerceAtLeast(0)
        Result.success("Freed $freed MB (available: $afterAvailMb MB)")
    }

    suspend fun bringLauncherToFront(packageName: String) = withContext(Dispatchers.IO) {
        val safePkg = packageName.trim().ifBlank { context.packageName }
        runSu("am start -n $safePkg/.MainActivity --activity-reorder-to-front", timeoutSec = 3L)
    }

    suspend fun rebootDevice(): Result<String> = withContext(Dispatchers.IO) {
        val res = runSu("svc power reboot || reboot", timeoutSec = 5L)
        if (res != null && res.exitCode == 0) {
            Result.success("Rebooting device…")
        } else {
            Result.failure(IllegalStateException(res?.output?.ifBlank { "Reboot failed" } ?: "Root unavailable"))
        }
    }

    suspend fun findInputDevicesText(): String = withContext(Dispatchers.IO) {
        runSu("cat /proc/bus/input/devices", timeoutSec = 3L)?.output.orEmpty()
    }

    fun readStoredFactoryMac(): String = runCatching {
        if (factoryMacFile.exists()) factoryMacFile.readText().trim() else ""
    }.getOrDefault("")

    private fun ensureFactoryMacBackedUp(currentMac: String): String {
        val stored = RootToolsParsers.normalizeMacAddress(readStoredFactoryMac())
        if (stored != null) return stored
        val validCurrent = RootToolsParsers.normalizeMacAddress(currentMac) ?: return ""
        runCatching { factoryMacFile.writeText(validCurrent) }
        return validCurrent
    }

    private fun splitSections(output: String): Map<String, String> {
        val map = mutableMapOf<String, StringBuilder>()
        var currentKey: String? = null
        output.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("===") && trimmed.endsWith("===") && trimmed.length > 6) {
                currentKey = trimmed.removePrefix("===").removeSuffix("===")
                map[currentKey!!] = StringBuilder()
            } else if (currentKey != null) {
                map[currentKey!!]?.appendLine(line)
            }
        }
        return map.mapValues { it.value.toString().trim() }
    }

    internal fun runSu(command: String, timeoutSec: Long = 4L): SuCommandResult? {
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
            SuCommandResult(exitCode = process.exitValue(), output = output)
        }.getOrNull()
    }

    private fun runSuBytes(command: String, timeoutSec: Long = 6L): ByteArray? {
        return runCatching {
            val process = ProcessBuilder("su", "-c", command).start()
            val out = ByteArrayOutputStream()
            val readerThread = Thread {
                runCatching {
                    process.inputStream.copyTo(out)
                }
            }.apply { start() }
            val finished = process.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                readerThread.join(500L)
                return@runCatching null
            }
            readerThread.join(1_000L)
            if (process.exitValue() != 0) return@runCatching null
            out.toByteArray()
        }.getOrNull()
    }

    companion object {
        val ALLOWED_ZRAM_SIZES_MB: Set<Int> = setOf(512, 768, 1024, 1280)
    }
}
