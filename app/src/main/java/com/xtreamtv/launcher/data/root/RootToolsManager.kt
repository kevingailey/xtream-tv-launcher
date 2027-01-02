package com.xtreamtv.launcher.data.root

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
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

    private val rootProbeLock = Any()
    @Volatile
    private var cachedRootAvailable: Boolean? = null
    @Volatile
    private var cachedRootCheckedAtMs: Long = 0L

    val platform: DevicePlatform by lazy {
        val lineageProp = readSystemPropertyNoRoot("ro.lineage.version")
        val hasAmazonLauncher = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo("com.amazon.tv.launcher", 0)
            true
        }.getOrDefault(false)
        RootToolsParsers.detectPlatform(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            model = Build.MODEL.orEmpty(),
            display = Build.DISPLAY.orEmpty(),
            fingerprint = Build.FINGERPRINT.orEmpty(),
            lineageVersionProp = lineageProp,
            hasAmazonLauncherPkg = hasAmazonLauncher
        )
    }

    val isFireOs: Boolean
        get() = platform == DevicePlatform.FIRE_OS

    private val factoryMacFile: File by lazy {
        File(context.filesDir, "factory_wifi_mac.txt")
    }

    private fun readSystemPropertyNoRoot(key: String): String {
        val reflected = runCatching {
            val clazz = Class.forName("android.os.SystemProperties")
            val get = clazz.getMethod("get", String::class.java, String::class.java)
            (get.invoke(null, key, "") as? String).orEmpty().trim()
        }.getOrDefault("")
        if (reflected.isNotBlank()) return reflected
        return runCatching {
            val process = ProcessBuilder("getprop", key)
                .redirectErrorStream(true)
                .start()
            val out = ByteArrayOutputStream()
            val reader = Thread { runCatching { process.inputStream.copyTo(out) } }.apply {
                isDaemon = true
                start()
            }
            val finished = process.waitFor(2L, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                reader.join(300L)
                return@runCatching ""
            }
            reader.join(300L)
            out.toString(Charsets.UTF_8.name()).trim()
        }.getOrDefault("")
    }

    fun hasSuBinaryOnDevice(): Boolean {
        val fixedCandidates = listOf(
            "/system/xbin/su",
            "/system/bin/su",
            "/sbin/su",
            "/su/bin/su",
            "/vendor/bin/su",
            "/debug_ramdisk/su"
        )
        if (fixedCandidates.any { path ->
                val f = File(path)
                f.exists() && f.canExecute()
            }
        ) {
            return true
        }
        val pathEnv = System.getenv("PATH").orEmpty()
        return pathEnv.split(File.pathSeparatorChar).any { dir ->
            if (dir.isBlank()) return@any false
            val f = File(dir, "su")
            f.exists() && f.canExecute()
        }
    }

    fun isRootCachedUnavailable(): Boolean =
        cachedRootAvailable == false || !hasSuBinaryOnDevice()

    fun checkRootAvailable(forceRefresh: Boolean = false): Boolean {
        val now = System.currentTimeMillis()
        val existing = cachedRootAvailable
        val ttlMs = if (existing == true) ROOT_CACHE_TRUE_TTL_MS else ROOT_CACHE_FALSE_TTL_MS
        if (!forceRefresh && existing != null && (now - cachedRootCheckedAtMs) < ttlMs) {
            return existing
        }
        synchronized(rootProbeLock) {
            val nowLocked = System.currentTimeMillis()
            val existingLocked = cachedRootAvailable
            val ttlLocked = if (existingLocked == true) ROOT_CACHE_TRUE_TTL_MS else ROOT_CACHE_FALSE_TTL_MS
            if (!forceRefresh && existingLocked != null && (nowLocked - cachedRootCheckedAtMs) < ttlLocked) {
                return existingLocked
            }
            val available = if (!hasSuBinaryOnDevice()) {
                false
            } else {
                val res = runSuRaw("id -u", timeoutSec = 3L)
                res != null && res.exitCode == 0 && res.output.lineSequence().any { it.trim() == "0" }
            }
            cachedRootAvailable = available
            cachedRootCheckedAtMs = nowLocked
            return available
        }
    }

    private fun noRoot(feature: String): Result<Nothing> =
        Result.failure(RootUnavailableException(feature, platform.displayName))

    suspend fun readSystemHealth(
        remapperRunning: Boolean = false,
        remapperDevice: String = "",
        lastCapturedKey: String = "",
        forceRootProbe: Boolean = false
    ): SystemHealthSnapshot = withContext(Dispatchers.IO) {
        if (!checkRootAvailable(forceRefresh = forceRootProbe)) {
            return@withContext readNonRootSystemHealth(
                remapperRunning = remapperRunning,
                remapperDevice = remapperDevice,
                lastCapturedKey = lastCapturedKey
            )
        }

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
            return@withContext readNonRootSystemHealth(
                remapperRunning = remapperRunning,
                remapperDevice = remapperDevice,
                lastCapturedKey = lastCapturedKey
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
            platform = platform.name,
            platformLabel = platform.displayName,
            isFireOs = isFireOs,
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

    private fun readNonRootSystemHealth(
        remapperRunning: Boolean,
        remapperDevice: String,
        lastCapturedKey: String
    ): SystemHealthSnapshot {
        var memTotalMb = 0
        var memAvailMb = 0
        var memUsedMb = 0
        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am != null) {
                val mi = ActivityManager.MemoryInfo()
                am.getMemoryInfo(mi)
                memTotalMb = (mi.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(0)
                memAvailMb = (mi.availMem / (1024L * 1024L)).toInt().coerceIn(0, memTotalMb)
                memUsedMb = (memTotalMb - memAvailMb).coerceAtLeast(0)
            }
        }
        if (memTotalMb == 0) {
            runCatching {
                val text = File("/proc/meminfo").readText()
                val (t, a, u) = RootToolsParsers.parseMemInfo(text)
                memTotalMb = t
                memAvailMb = a
                memUsedMb = u
            }
        }

        val uptimeSec = runCatching { SystemClock.elapsedRealtime() / 1000L }.getOrDefault(0L)

        val (socTemp, zones) = runCatching {
            val dir = File("/sys/class/thermal")
            val entries = dir.listFiles { f -> f.name.startsWith("thermal_zone") }.orEmpty()
            val lines = entries.mapNotNull { z ->
                runCatching {
                    val type = File(z, "type").readText().trim()
                    val temp = File(z, "temp").readText().trim()
                    if (type.isNotEmpty() && temp.isNotEmpty()) "${z.name}: $type=$temp" else null
                }.getOrNull()
            }
            RootToolsParsers.parseThermalOutput(lines.joinToString("\n"))
        }.getOrDefault(null to emptyList())

        val loadAvg = runCatching {
            File("/proc/loadavg").readText().trim().split(Regex("""\s+""")).take(3).joinToString(" ")
        }.getOrDefault("")

        val zram = runCatching {
            val swaps = File("/proc/swaps").readText()
            val mmStat = runCatching { File("/sys/block/zram0/mm_stat").readText() }.getOrDefault("")
            val comp = runCatching { File("/sys/block/zram0/comp_algorithm").readText() }.getOrDefault("")
            RootToolsParsers.parseZramStats(swaps, mmStat, comp)
        }.getOrDefault(RootToolsParsers.ZramStats(0, 0, 0, ""))

        val resolver = context.contentResolver
        val hdmiCec = runCatching {
            Settings.Global.getInt(resolver, "hdmi_control_enabled", 0) == 1
        }.getOrDefault(false)
        val hdmiAutoOff = runCatching {
            Settings.Global.getInt(resolver, "hdmi_control_auto_device_off_enabled", 0) == 1
        }.getOrDefault(false)
        val rawDnsMode = runCatching { Settings.Global.getString(resolver, "private_dns_mode").orEmpty().trim() }.getOrDefault("")
        val dnsMode = if (rawDnsMode.isBlank() || rawDnsMode == "null") "off" else rawDnsMode
        val rawDnsSpec = runCatching { Settings.Global.getString(resolver, "private_dns_specifier").orEmpty().trim() }.getOrDefault("")
        val dnsSpec = if (rawDnsSpec == "null") "" else rawDnsSpec

        return SystemHealthSnapshot(
            hasRoot = false,
            platform = platform.name,
            platformLabel = platform.displayName,
            isFireOs = isFireOs,
            socTempC = socTemp,
            thermalZones = zones,
            memTotalMb = memTotalMb,
            memAvailableMb = memAvailMb,
            memUsedMb = memUsedMb,
            zramTotalMb = zram.totalMb,
            zramUsedMb = zram.usedMb,
            zramCompressedMb = zram.compressedMb,
            zramAlgorithm = zram.algorithm,
            swappiness = 0,
            uptimeSec = uptimeSec,
            loadAvg = loadAvg,
            hdmiCecEnabled = hdmiCec,
            hdmiAutoOffEnabled = hdmiAutoOff,
            privateDnsMode = dnsMode,
            privateDnsSpecifier = dnsSpec,
            wifiMacFactory = readStoredFactoryMac(),
            remapperRunning = remapperRunning,
            remapperDevice = remapperDevice,
            lastCapturedKey = lastCapturedKey,
            timestampMs = System.currentTimeMillis()
        )
    }

    suspend fun captureScreenPng(): Result<ByteArray> = withContext(Dispatchers.IO) {
        if (!checkRootAvailable()) return@withContext noRoot("Full UI screenshot")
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

    suspend fun captureScreenJpeg(quality: Int = 72): Result<ByteArray> = withContext(Dispatchers.IO) {
        val png = captureScreenPng().getOrElse { return@withContext Result.failure(it) }
        val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
        val bitmap = BitmapFactory.decodeByteArray(png, 0, png.size, opts)
            ?: return@withContext Result.failure(IllegalStateException("Failed to decode screenshot PNG"))
        try {
            val out = ByteArrayOutputStream(64 * 1024)
            val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(40, 92), out)
            if (!ok || out.size() == 0) {
                Result.failure(IllegalStateException("Failed to encode screenshot JPEG"))
            } else {
                Result.success(out.toByteArray())
            }
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun installApkSilently(apkFile: File): Result<String> = withContext(Dispatchers.IO) {
        if (!checkRootAvailable()) return@withContext noRoot("Silent OTA install")
        if (!apkFile.exists() || apkFile.length() < 100_000L) {
            return@withContext Result.failure(IllegalArgumentException("OTA APK missing or too small"))
        }
        val escapedPath = apkFile.absolutePath.replace("'", "'\\''")
        val tmpApk = "/data/local/tmp/xtream_ota.apk"
        // Copy to /data/local/tmp and delete app cache copy BEFORE detached pm install kills this process.
        val prepCmd = "cp '$escapedPath' $tmpApk && chmod 644 $tmpApk && rm -f '$escapedPath'"
        val prep = runSu(prepCmd, timeoutSec = 20L)
            ?: return@withContext Result.failure(IllegalStateException("Root su unavailable preparing OTA APK"))
        if (prep.exitCode != 0) {
            return@withContext Result.failure(IllegalStateException("Failed staging OTA APK: ${prep.output.take(180)}"))
        }
        val detachedCmd = "nohup sh -c 'pm install -r -d $tmpApk >/data/local/tmp/xtream_ota.log 2>&1; RC=\$?; rm -f $tmpApk; if [ \$RC -eq 0 ]; then sleep 1; am start -n com.xtreamtv.launcher/.MainActivity; fi' </dev/null >/dev/null 2>&1 &"
        val launched = runSu(detachedCmd, timeoutSec = 5L)
            ?: return@withContext Result.failure(IllegalStateException("Root su unavailable launching OTA installer"))
        if (launched.exitCode != 0) {
            return@withContext Result.failure(IllegalStateException("Failed starting detached install: ${launched.output.take(180)}"))
        }
        Result.success("OTA install started — app will relaunch shortly")
    }

    suspend fun hdmiCecPower(action: String): Result<String> = withContext(Dispatchers.IO) {
        if (!checkRootAvailable()) return@withContext noRoot("HDMI-CEC power control")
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
        if (!checkRootAvailable()) return@withContext noRoot("Memory swappiness tuning")
        val clamped = value.coerceIn(0, 100)
        val res = runSu("sysctl -w vm.swappiness=$clamped", timeoutSec = 4L)
        if (res != null && res.exitCode == 0) {
            Result.success("Applied vm.swappiness=$clamped")
        } else {
            Result.failure(IllegalStateException(res?.output?.ifBlank { "Failed to set swappiness" } ?: "Root unavailable"))
        }
    }

    suspend fun restartAudioServer(): Result<String> = withContext(Dispatchers.IO) {
        if (!checkRootAvailable()) return@withContext noRoot("Audio service restart")
        // Match exact comm names across FireOS, LineageOS, and Stock Android TV so su -c never kills itself via pkill -f.
        val procs = "audioserver audio.service android.hardware.audio.service android.hardware.audio.service-aidl android.hardware.audio.service_64"
        val res = runSu(
            "killall -9 $procs 2>/dev/null || (for p in $procs; do pkill -9 -x \"\$p\" 2>/dev/null || true; done); sleep 1; pgrep -x audioserver >/dev/null && echo OK || echo RESTARTING",
            timeoutSec = 8L
        )
        if (res != null && (res.exitCode == 0 || res.output.contains("OK") || res.output.contains("RESTARTING"))) {
            Result.success("Restarted system audio service — retune channel if playback paused")
        } else {
            Result.failure(IllegalStateException(res?.output?.ifBlank { "Failed to restart audio service" } ?: "Root unavailable"))
        }
    }

    suspend fun resizeZram(sizeMb: Int): Result<String> = withContext(Dispatchers.IO) {
        if (!checkRootAvailable()) return@withContext noRoot("ZRAM resize")
        if (sizeMb !in ALLOWED_ZRAM_SIZES_MB) {
            return@withContext Result.failure(
                IllegalArgumentException("Invalid ZRAM size ${sizeMb} MB. Allowed: ${ALLOWED_ZRAM_SIZES_MB.sorted()}")
            )
        }
        // Guard swapoff with MemAvailable check so resizing ZRAM cannot OOM-kill the launcher.
        val memInfo = RootToolsParsers.parseMemInfo(runSu("head -n 8 /proc/meminfo", timeoutSec = 3L)?.output.orEmpty())
        val availMb = memInfo.second
        val usedZramKb = runSu("awk 'NR>1{s+=\$4} END{print s+0}' /proc/swaps", timeoutSec = 3L)?.output?.trim()?.toLongOrNull() ?: 0L
        val usedZramMb = (usedZramKb / 1024L).toInt()
        if (availMb > 0 && usedZramMb > 0 && availMb < usedZramMb + 150) {
            return@withContext Result.failure(
                IllegalStateException("Not enough free RAM ($availMb MB) to safely swap off $usedZramMb MB ZRAM")
            )
        }
        val cmd = "swapoff /dev/block/zram0 && echo 1 > /sys/block/zram0/reset && " +
            "(grep -qw lz4 /sys/block/zram0/comp_algorithm 2>/dev/null && echo lz4 > /sys/block/zram0/comp_algorithm || true) && " +
            "echo ${sizeMb}M > /sys/block/zram0/disksize && mkswap /dev/block/zram0 && " +
            "swapon /dev/block/zram0 -p 32758"
        val res = runSu(cmd, timeoutSec = 15L)
        if (res != null && res.exitCode == 0) {
            Result.success("Resized ZRAM to ${sizeMb} MB (lz4 when available)")
        } else {
            Result.failure(IllegalStateException(res?.output?.ifBlank { "Failed to resize ZRAM" } ?: "Root unavailable or timed out"))
        }
    }

    suspend fun applyPrivateDns(hostname: String): Result<String> = withContext(Dispatchers.IO) {
        if (!checkRootAvailable()) return@withContext noRoot("Private DNS override")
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
        if (!checkRootAvailable()) return@withContext noRoot("Wi-Fi MAC spoofing")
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
        if (!checkRootAvailable()) return@withContext noRoot("Restore factory Wi-Fi MAC")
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
        if (!checkRootAvailable()) return@withContext noRoot("Saved Wi-Fi credentials")
        val res = runSu(
            "cat /data/misc/apexdata/com.android.wifi/WifiConfigStore.xml 2>/dev/null || cat /data/misc/wifi/WifiConfigStore.xml 2>/dev/null",
            timeoutSec = 5L
        ) ?: return@withContext noRoot("Saved Wi-Fi credentials")
        if (res.exitCode != 0 || res.output.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Could not read WifiConfigStore.xml"))
        }
        Result.success(RootToolsParsers.parseWifiConfigStoreXml(res.output))
    }

    suspend fun killBackgroundApps(): Result<String> = withContext(Dispatchers.IO) {
        if (!checkRootAvailable()) return@withContext noRoot("Kill background apps")
        val beforeAvailMb = RootToolsParsers.parseMemInfo(
            runSu("head -n 8 /proc/meminfo", timeoutSec = 3L)?.output.orEmpty()
        ).second
        val basePkgs = mutableListOf(
            "com.netflix.ninja",
            "com.disney.disneyplus",
            "com.hulu.plus",
            "com.bamnetworks.mobile.android.gameday.atbat",
            "com.amazon.amazonvideo.livingroom"
        )
        if (isFireOs) {
            basePkgs.addAll(
                listOf(
                    "com.amazon.avod",
                    "com.amazon.firebat",
                    "com.amazon.diode",
                    "com.amazon.wirelessmetrics.service",
                    "com.amazon.device.sale.service",
                    "com.amazon.kso.blackbird",
                    "com.amazon.tv.launcher"
                )
            )
        }
        val pkgs = basePkgs.joinToString(" ")
        val cmd = "am kill-all; for p in $pkgs; do am force-stop \$p 2>/dev/null; done; true"
        runSu(cmd, timeoutSec = 8L)
            ?: return@withContext noRoot("Kill background apps")
        val afterAvailMb = RootToolsParsers.parseMemInfo(
            runSu("head -n 8 /proc/meminfo", timeoutSec = 3L)?.output.orEmpty()
        ).second
        val freed = (afterAvailMb - beforeAvailMb).coerceAtLeast(0)
        Result.success("Freed $freed MB (available: $afterAvailMb MB)")
    }

    suspend fun bringLauncherToFront(packageName: String) = withContext(Dispatchers.IO) {
        if (!checkRootAvailable()) return@withContext null
        val safePkg = packageName.trim().ifBlank { context.packageName }
        runSu("am start -n $safePkg/.MainActivity --activity-reorder-to-front", timeoutSec = 3L)
    }

    suspend fun rebootDevice(): Result<String> = withContext(Dispatchers.IO) {
        if (!checkRootAvailable()) return@withContext noRoot("Device reboot")
        val res = runSu("svc power reboot || reboot", timeoutSec = 5L)
        if (res != null && res.exitCode == 0) {
            Result.success("Rebooting device…")
        } else {
            Result.failure(IllegalStateException(res?.output?.ifBlank { "Reboot failed" } ?: "Root unavailable"))
        }
    }

    suspend fun compileAppAotSpeed(packageName: String = context.packageName): Result<String> = withContext(Dispatchers.IO) {
        if (!checkRootAvailable()) return@withContext noRoot("AOT speed compilation")
        val safePkg = packageName.trim().ifBlank { context.packageName }
        if (!Regex("""^[a-zA-Z0-9_.]+$""").matches(safePkg)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid package name '$safePkg'"))
        }
        val res = runSu(
            "cmd package compile -m speed-profile -f $safePkg || cmd package compile -m speed -f $safePkg",
            timeoutSec = 90L
        )
            ?: return@withContext Result.failure(IllegalStateException("AOT compile timed out or root unavailable"))
        if (res.exitCode == 0) {
            Result.success("AOT speed-profile compiled $safePkg")
        } else {
            Result.failure(IllegalStateException(res.output.ifBlank { "AOT compile failed" }))
        }
    }

    suspend fun reniceLlamaServer(): Result<String> = withContext(Dispatchers.IO) {
        if (!checkRootAvailable()) return@withContext noRoot("llama-server I/O priority tuning")
        // LocalLlmManager already launches llama-server at `nice -n 4` (Android Toybox `renice -n`
        // adds a relative offset, so running renice +10 here previously slammed it to nice 19).
        val cmd = "for p in \$(pidof libllama_server.so 2>/dev/null); do ionice -c2 -n4 -p \"\$p\" 2>/dev/null || true; done; true"
        val res = runSu(cmd, timeoutSec = 4L)
            ?: return@withContext Result.failure(IllegalStateException("Root unavailable"))
        if (res.exitCode == 0) {
            Result.success("Set llama-server I/O priority to best-effort (nice 4 preserved)")
        } else {
            Result.failure(IllegalStateException(res.output.ifBlank { "Failed to tune llama-server I/O priority" }))
        }
    }

    suspend fun applyAnimationScale(scale: Float = 0.25f): Result<String> = withContext(Dispatchers.IO) {
        if (!checkRootAvailable()) return@withContext noRoot("Animation scale tuning")
        val clamped = scale.coerceIn(0f, 1f)
        val formatted = String.format(java.util.Locale.US, "%.2f", clamped).trimEnd('0').trimEnd('.').ifBlank { "0" }
        val cmd = "settings put global window_animation_scale $formatted; " +
            "settings put global transition_animation_scale $formatted; " +
            "settings put global animator_duration_scale $formatted"
        val res = runSu(cmd, timeoutSec = 5L)
            ?: return@withContext Result.failure(IllegalStateException("Root unavailable"))
        if (res.exitCode == 0) {
            Result.success("Animations set to ${formatted}x")
        } else {
            Result.failure(IllegalStateException(res.output.ifBlank { "Failed to set animation scale" }))
        }
    }

    suspend fun applyKernelVmTuning(swappiness: Int = 30): Result<String> = withContext(Dispatchers.IO) {
        if (!checkRootAvailable()) return@withContext noRoot("Kernel VM tuning")
        val swapClamped = swappiness.coerceIn(0, 100)
        val cmd = buildString {
            append("(sysctl -w vm.vfs_cache_pressure=150 vm.dirty_background_ratio=5 vm.dirty_ratio=10 vm.page-cluster=0 vm.swappiness=$swapClamped 2>/dev/null || ")
            append("(echo 150 > /proc/sys/vm/vfs_cache_pressure; echo 5 > /proc/sys/vm/dirty_background_ratio; echo 10 > /proc/sys/vm/dirty_ratio; echo 0 > /proc/sys/vm/page-cluster; echo $swapClamped > /proc/sys/vm/swappiness)); ")
            // Safe eMMC queue tuning to reduce flash CPU overhead and write-stall latency
            append("if [ -d /sys/block/mmcblk0/queue ]; then ")
            append("echo 0 > /sys/block/mmcblk0/queue/iostats 2>/dev/null; ")
            append("echo 0 > /sys/block/mmcblk0/queue/add_random 2>/dev/null; ")
            append("echo 512 > /sys/block/mmcblk0/queue/read_ahead_kb 2>/dev/null; ")
            append("(grep -qw mq-deadline /sys/block/mmcblk0/queue/scheduler 2>/dev/null && echo mq-deadline > /sys/block/mmcblk0/queue/scheduler 2>/dev/null || true); ")
            append("fi; true")
        }
        val res = runSu(cmd, timeoutSec = 5L)
            ?: return@withContext Result.failure(IllegalStateException("Root unavailable"))
        if (res.exitCode == 0) {
            Result.success("VM & eMMC tuned (vfs=150, dirty=5/10, swap=$swapClamped, ra=512)")
        } else {
            Result.failure(IllegalStateException(res.output.ifBlank { "Kernel VM tuning failed" }))
        }
    }

    suspend fun runTurboOptimize(
        packageName: String = context.packageName,
        animScale: Float = 0.25f
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!checkRootAvailable()) return@withContext noRoot("Turbo Optimize")
        val parts = mutableListOf<String>()
        applyKernelVmTuning().onSuccess { parts.add(it) }
        applyAnimationScale(animScale).onSuccess { parts.add(it) }
        killBackgroundApps().onSuccess { parts.add(it) }
        compileAppAotSpeed(packageName).onSuccess { parts.add(it) }
            .onFailure { err -> parts.add("AOT failed: ${err.message}") }
        if (parts.isEmpty()) {
            Result.failure(IllegalStateException("Root unavailable for turbo optimize"))
        } else {
            Result.success(parts.joinToString(" · "))
        }
    }

    suspend fun inspectAmazonBloat(): Result<List<AmazonBloatApp>> = withContext(Dispatchers.IO) {
        if (!isFireOs) return@withContext Result.success(emptyList())
        if (!checkRootAvailable()) return@withContext noRoot("Amazon bloat management")
        val script = buildString {
            appendLine("echo '===INSTALLED==='")
            appendLine("pm list packages 2>/dev/null")
            appendLine("echo '===DISABLED==='")
            appendLine("pm list packages -d 2>/dev/null")
            appendLine("echo '===RUNNING==='")
            appendLine("ps -A -o NAME 2>/dev/null")
        }
        val res = runSu(script, timeoutSec = 6L)
            ?: return@withContext Result.failure(IllegalStateException("Root unavailable"))
        if (res.exitCode != 0) {
            return@withContext Result.failure(IllegalStateException("Failed to inspect Amazon packages"))
        }
        val sections = splitSections(res.output)
        val installed = sections["INSTALLED"].orEmpty().lineSequence()
            .map { it.trim().removePrefix("package:") }
            .filter { it.isNotBlank() }
            .toSet()
        val disabled = sections["DISABLED"].orEmpty().lineSequence()
            .map { it.trim().removePrefix("package:") }
            .filter { it.isNotBlank() }
            .toSet()
        val running = sections["RUNNING"].orEmpty().lineSequence()
            .map { it.trim().substringBefore(':') }
            .filter { it.isNotBlank() }
            .toSet()

        val allSpecs = PERMANENT_DISABLE_SAFE_BLOAT.map { (pkg, label) ->
            AmazonBloatApp(
                packageName = pkg,
                label = label,
                permanentDisableSafe = true,
                installed = pkg in installed,
                enabled = pkg in installed && pkg !in disabled,
                running = pkg in running
            )
        } + BOOT_FORCE_STOP_ONLY.map { (pkg, label) ->
            AmazonBloatApp(
                packageName = pkg,
                label = label,
                permanentDisableSafe = false,
                installed = pkg in installed,
                enabled = pkg in installed && pkg !in disabled,
                running = pkg in running
            )
        }
        Result.success(allSpecs)
    }

    suspend fun trimAmazonAppsNow(): Result<String> = withContext(Dispatchers.IO) {
        if (!isFireOs) return@withContext Result.success("Amazon bloat tools only apply to Fire TV devices.")
        if (!checkRootAvailable()) return@withContext noRoot("Amazon bloat management")
        val beforeAvailMb = RootToolsParsers.parseMemInfo(
            runSu("head -n 8 /proc/meminfo", timeoutSec = 3L)?.output.orEmpty()
        ).second
        val targets = (PERMANENT_DISABLE_SAFE_BLOAT.map { it.first } + BOOT_FORCE_STOP_ONLY.map { it.first })
            .distinct()
            .joinToString(" ")
        val cmd = "for p in $targets; do am force-stop \$p 2>/dev/null; done; am kill-all; true"
        runSu(cmd, timeoutSec = 10L)
            ?: return@withContext Result.failure(IllegalStateException("Root unavailable"))
        val afterAvailMb = RootToolsParsers.parseMemInfo(
            runSu("head -n 8 /proc/meminfo", timeoutSec = 3L)?.output.orEmpty()
        ).second
        val freed = (afterAvailMb - beforeAvailMb).coerceAtLeast(0)
        Result.success("Trimmed Amazon apps · freed $freed MB (available: $afterAvailMb MB)")
    }

    suspend fun setSafeAmazonBloatDisabled(disable: Boolean): Result<String> = withContext(Dispatchers.IO) {
        if (!isFireOs) return@withContext Result.success("Amazon bloat tools only apply to Fire TV devices.")
        if (!checkRootAvailable()) return@withContext noRoot("Amazon bloat management")
        val beforeAvailMb = RootToolsParsers.parseMemInfo(
            runSu("head -n 8 /proc/meminfo", timeoutSec = 3L)?.output.orEmpty()
        ).second
        val inspection = inspectAmazonBloat().getOrElse { return@withContext Result.failure(it) }
        val targets = inspection.filter { it.permanentDisableSafe && it.installed }
        if (targets.isEmpty()) {
            return@withContext Result.success("No matching Amazon bloat packages found.")
        }
        val script = buildString {
            targets.forEach { app ->
                if (disable) {
                    appendLine("pm disable-user --user 0 ${app.packageName} >/dev/null 2>&1 && echo OK:${app.packageName} || echo ERR:${app.packageName}")
                    appendLine("am force-stop ${app.packageName} >/dev/null 2>&1 || true")
                } else {
                    appendLine("pm enable ${app.packageName} >/dev/null 2>&1 && echo OK:${app.packageName} || echo ERR:${app.packageName}")
                }
            }
            appendLine("true")
        }
        val res = runSu(script, timeoutSec = 15L)
            ?: return@withContext Result.failure(IllegalStateException("Root unavailable or timed out"))
        val okCount = res.output.lineSequence().count { it.trim().startsWith("OK:") }
        val afterAvailMb = RootToolsParsers.parseMemInfo(
            runSu("head -n 8 /proc/meminfo", timeoutSec = 3L)?.output.orEmpty()
        ).second
        val freed = (afterAvailMb - beforeAvailMb).coerceAtLeast(0)
        if (disable) {
            Result.success("Disabled $okCount/${targets.size} safe Amazon bloat apps · freed $freed MB (available: $afterAvailMb MB)")
        } else {
            Result.success("Re-enabled $okCount/${targets.size} Amazon packages")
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
        if (!checkRootAvailable()) return null
        return runSuRaw(command, timeoutSec)
    }

    private fun runSuRaw(command: String, timeoutSec: Long = 4L): SuCommandResult? {
        return runCatching {
            val process = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()
            // Drain stdout on a daemon thread BEFORE waitFor() to avoid the 64 KB pipe deadlock.
            val out = ByteArrayOutputStream()
            val readerThread = Thread {
                runCatching { process.inputStream.copyTo(out) }
            }.apply {
                isDaemon = true
                start()
            }
            val finished = process.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                readerThread.join(500L)
                return@runCatching null
            }
            readerThread.join(1_000L)
            val output = out.toString(Charsets.UTF_8.name()).trim()
            SuCommandResult(exitCode = process.exitValue(), output = output)
        }.getOrNull()
    }

    private fun runSuBytes(command: String, timeoutSec: Long = 6L): ByteArray? {
        if (!checkRootAvailable()) return null
        return runCatching {
            val process = ProcessBuilder("su", "-c", command).start()
            val out = ByteArrayOutputStream()
            val readerThread = Thread {
                runCatching {
                    process.inputStream.copyTo(out)
                }
            }.apply {
                isDaemon = true
                start()
            }
            val errDrainThread = Thread {
                runCatching {
                    val buf = ByteArray(1024)
                    while (process.errorStream.read(buf) != -1) {
                        // discard stderr so pipe cannot deadlock
                    }
                }
            }.apply {
                isDaemon = true
                start()
            }
            val finished = process.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                readerThread.join(500L)
                errDrainThread.join(300L)
                return@runCatching null
            }
            readerThread.join(1_000L)
            errDrainThread.join(300L)
            if (process.exitValue() != 0) return@runCatching null
            out.toByteArray()
        }.getOrNull()
    }

    companion object {
        private const val ROOT_CACHE_TRUE_TTL_MS = 5 * 60_000L
        private const val ROOT_CACHE_FALSE_TTL_MS = 60_000L
        val ALLOWED_ZRAM_SIZES_MB: Set<Int> = setOf(512, 768, 1024, 1280)

        /**
         * Fire OS bloat daemons safe to disable reversibly via `pm disable-user --user 0`.
         * Explicitly excludes Prime Video (`com.amazon.firebat`), settings, IME, and core services.
         */
        val PERMANENT_DISABLE_SAFE_BLOAT: List<Pair<String, String>> = listOf(
            "com.amazon.bueller.photos" to "Amazon Photos Screensaver",
            "com.amazon.bueller.music" to "Amazon Music",
            "com.amazon.shoptv.client" to "Amazon Live Shopping",
            "com.amazon.shoptv.firetv.client" to "Amazon Fire TV Shopping",
            "com.amazon.imdb.tv.android.app" to "Freevee / IMDb TV",
            "com.amazon.kso.blackbird" to "Fire TV Home Ads / KSO",
            "com.amazon.tv.livetv" to "Amazon Live TV Aggregator",
            "com.amazon.adep" to "Amazon Ad Telemetry",
            "com.amazon.ceviche" to "Amazon Ambient Promos",
            "com.amazon.aca" to "Amazon Recommendations Overlay",
            "com.amazon.tv.alexaalerts" to "Amazon Alexa Alerts",
            "com.amazon.tv.alexanotifications" to "Amazon Alexa Notifications",
            "com.amazon.diode" to "Amazon Diagnostics / Diode",
            "com.amazon.wirelessmetrics.service" to "Amazon Wireless Metrics",
            "com.amazon.device.sale.service" to "Amazon Device Sale Promos",
            "com.amazon.smarthomemapviewapp" to "Amazon Smart Home Map View",
            "com.amazon.whad" to "Amazon Audio Discovery (WHAD)"
        )

        /**
         * Force-stopped on boot/trim for RAM savings, but NEVER permanently disabled.
         */
        val BOOT_FORCE_STOP_ONLY: List<Pair<String, String>> = listOf(
            "com.amazon.tv.launcher" to "Amazon Fire TV Home",
            "com.amazon.venezia" to "Amazon Appstore"
        )
    }
}
