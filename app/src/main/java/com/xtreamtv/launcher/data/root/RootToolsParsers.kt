package com.xtreamtv.launcher.data.root

import java.util.Random
import kotlin.math.abs

object RootToolsParsers {

    private val thermalLineRegex = Regex("""^([^:\s]+):\s*([^=]+)=(-?\d+)\s*$""")
    private val memTotalRegex = Regex("""MemTotal:\s*(\d+)\s*kB""", RegexOption.IGNORE_CASE)
    private val memAvailableRegex = Regex("""MemAvailable:\s*(\d+)\s*kB""", RegexOption.IGNORE_CASE)
    private val memFreeRegex = Regex("""MemFree:\s*(\d+)\s*kB""", RegexOption.IGNORE_CASE)
    private val memCachedRegex = Regex("""Cached:\s*(\d+)\s*kB""", RegexOption.IGNORE_CASE)
    private val zramSwapRegex = Regex("""^/dev/block/zram\d+\s+\S+\s+(\d+)\s+(\d+)""")
    private val activeAlgoRegex = Regex("""\[([^\]]+)\]""")
    private val xmlStringTagRegex = Regex("""<string\s+name="([^"]+)">(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
    private val networkBlockRegex = Regex("""<Network>(.*?)</Network>""", RegexOption.DOT_MATCHES_ALL)
    private val macRegex = Regex("""^[0-9a-fA-F]{2}([:\-][0-9a-fA-F]{2}){5}$""")
    private val dnsHostnameRegex = Regex("""^[a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?(\.[a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)+$""")
    private val getEventNamedRegex = Regex("""EV_KEY\s+(\S+)\s+DOWN\b""")
    private val getEventRawHexRegex = Regex("""\b0001\s+([0-9a-fA-F]{4})\s+00000001\b""")
    private val eventHandlerRegex = Regex("""\bevent(\d+)\b""")
    private val inputNameRegex = Regex("""^N:\s*Name="([^"]*)"""")

    private val namedKeyCodes: Map<String, Int> = mapOf(
        "KEY_SEARCH" to 217,
        "KEY_VOICECOMMAND" to 582,
        "KEY_ASSISTANT" to 583,
        "KEY_PROGRAM" to 362
    )

    fun parseThermalOutput(output: String): Pair<Float?, List<ThermalReading>> {
        val readings = mutableListOf<ThermalReading>()
        output.lineSequence().forEach { line ->
            val match = thermalLineRegex.matchEntire(line.trim()) ?: return@forEach
            val zone = match.groupValues[1].trim()
            val type = match.groupValues[2].trim()
            val raw = match.groupValues[3].toLongOrNull() ?: return@forEach
            val tempC = if (abs(raw) >= 1000L) raw / 1000f else raw.toFloat()
            readings.add(ThermalReading(zone = zone, type = type, tempC = tempC))
        }
        val socTemp = readings.firstOrNull { it.type.equals("soc_thermal", ignoreCase = true) }?.tempC
            ?: readings.firstOrNull { it.type.equals("socv_thermal", ignoreCase = true) }?.tempC
            ?: readings.firstOrNull {
                it.type.contains("soc", ignoreCase = true) || it.type.contains("cpu", ignoreCase = true)
            }?.tempC
            ?: readings.filterNot { it.type.contains("battery", ignoreCase = true) }
                .maxOfOrNull { it.tempC }
        return socTemp to readings
    }

    fun parseMemInfo(output: String): Triple<Int, Int, Int> {
        val totalKb = memTotalRegex.find(output)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val availKb = memAvailableRegex.find(output)?.groupValues?.get(1)?.toLongOrNull() ?: run {
            val freeKb = memFreeRegex.find(output)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val cachedKb = memCachedRegex.find(output)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            freeKb + cachedKb
        }
        val totalMb = (totalKb / 1024L).toInt()
        val availMb = (availKb / 1024L).toInt().coerceIn(0, totalMb.coerceAtLeast(0))
        val usedMb = (totalMb - availMb).coerceAtLeast(0)
        return Triple(totalMb, availMb, usedMb)
    }

    data class ZramStats(
        val totalMb: Int,
        val usedMb: Int,
        val compressedMb: Int,
        val algorithm: String
    )

    fun parseZramStats(swapsOut: String, mmStatOut: String, compOut: String): ZramStats {
        var totalMb = 0
        var usedMb = 0
        swapsOut.lineSequence().forEach { line ->
            val match = zramSwapRegex.find(line.trim()) ?: return@forEach
            val sizeKb = match.groupValues[1].toLongOrNull() ?: 0L
            val usedKb = match.groupValues[2].toLongOrNull() ?: 0L
            totalMb = (sizeKb / 1024L).toInt()
            usedMb = (usedKb / 1024L).toInt()
        }
        val mmTokens = mmStatOut.trim().split(Regex("""\s+""")).filter { it.isNotBlank() }
        val compressedBytes = mmTokens.getOrNull(1)?.toLongOrNull() ?: 0L
        val compressedMb = (compressedBytes / (1024L * 1024L)).toInt()
        val algo = activeAlgoRegex.find(compOut)?.groupValues?.get(1)?.trim()
            ?: compOut.trim().split(Regex("""\s+""")).firstOrNull().orEmpty()
        return ZramStats(
            totalMb = totalMb,
            usedMb = usedMb,
            compressedMb = compressedMb,
            algorithm = algo
        )
    }

    fun parseWifiConfigStoreXml(xml: String): List<SavedWifiCredential> {
        val result = mutableListOf<SavedWifiCredential>()
        networkBlockRegex.findAll(xml).forEach { blockMatch ->
            val block = blockMatch.groupValues[1]
            val props = mutableMapOf<String, String>()
            xmlStringTagRegex.findAll(block).forEach { tagMatch ->
                val name = tagMatch.groupValues[1]
                val value = unescapeXml(tagMatch.groupValues[2])
                props[name] = value
            }
            val ssid = stripSurroundingQuotes(props["SSID"].orEmpty()).trim()
            if (ssid.isBlank()) return@forEach
            val passphrase = stripSurroundingQuotes(props["PreSharedKey"].orEmpty())
            val configKey = props["ConfigKey"].orEmpty().uppercase()
            val security = when {
                configKey.contains("SAE") -> "WPA3"
                configKey.contains("NONE") || passphrase.isBlank() -> "OPEN"
                else -> "WPA2"
            }
            val randomizedMac = props["RandomizedMacAddress"].orEmpty().trim()
            result.add(
                SavedWifiCredential(
                    ssid = ssid,
                    security = security,
                    passphrase = passphrase,
                    randomizedMac = randomizedMac
                )
            )
        }
        return result
    }

    fun normalizeMacAddress(raw: String): String? {
        val trimmed = raw.trim()
        if (!macRegex.matches(trimmed)) return null
        val normalized = trimmed.replace('-', ':').lowercase()
        if (normalized == "00:00:00:00:00:00" || normalized == "ff:ff:ff:ff:ff:ff") return null
        val firstByte = normalized.substring(0, 2).toIntOrNull(16) ?: return null
        if ((firstByte and 1) != 0) return null
        return normalized
    }

    fun generateRandomMac(random: Random = Random()): String {
        val bytes = ByteArray(6)
        random.nextBytes(bytes)
        bytes[0] = ((bytes[0].toInt() and 0xFE) or 0x02).toByte()
        return bytes.joinToString(":") { "%02x".format(it.toInt() and 0xFF) }
    }

    fun validatePrivateDnsHost(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val lower = trimmed.lowercase()
        if (lower == "auto" || lower == "opportunistic") return "auto"
        return if (dnsHostnameRegex.matches(trimmed)) lower else null
    }

    fun mapEvdevCodeToButton(code: Int): FireTvRemoteButton? = when (code) {
        217, 582, 583 -> FireTvRemoteButton.ALEXA
        362 -> FireTvRemoteButton.LIVE_TV
        249, 744 -> FireTvRemoteButton.APP_1
        250, 745 -> FireTvRemoteButton.APP_2
        251, 746 -> FireTvRemoteButton.APP_3
        253, 747 -> FireTvRemoteButton.APP_4
        else -> null
    }

    fun parseGetEventKeyDown(line: String, nowMs: Long = System.currentTimeMillis()): CapturedRemoteKey? {
        val namedMatch = getEventNamedRegex.find(line)
        if (namedMatch != null) {
            val token = namedMatch.groupValues[1].trim()
            val code = namedKeyCodes[token]
                ?: token.toIntOrNull(16)
                ?: return null
            val button = mapEvdevCodeToButton(code)
            return CapturedRemoteKey(
                evdevCode = code,
                rawKeyName = token,
                button = button,
                timestampMs = nowMs
            )
        }
        val rawMatch = getEventRawHexRegex.find(line) ?: return null
        val hex = rawMatch.groupValues[1]
        val code = hex.toIntOrNull(16) ?: return null
        val button = mapEvdevCodeToButton(code)
        return CapturedRemoteKey(
            evdevCode = code,
            rawKeyName = "0x${hex.lowercase()}",
            button = button,
            timestampMs = nowMs
        )
    }

    fun detectPlatform(
        manufacturer: String,
        brand: String,
        model: String,
        display: String,
        fingerprint: String,
        lineageVersionProp: String = "",
        hasAmazonLauncherPkg: Boolean = false
    ): DevicePlatform {
        // Check LineageOS before FireOS so a Fire TV flashed with LineageOS reports LINEAGE_OS.
        if (lineageVersionProp.isNotBlank() ||
            display.contains("lineage", ignoreCase = true) ||
            fingerprint.contains("lineage", ignoreCase = true)
        ) {
            return DevicePlatform.LINEAGE_OS
        }
        if (manufacturer.equals("amazon", ignoreCase = true) ||
            brand.equals("amazon", ignoreCase = true) ||
            model.startsWith("AFT", ignoreCase = true) ||
            display.contains("fireos", ignoreCase = true) ||
            display.contains("amazon", ignoreCase = true) ||
            fingerprint.contains("fireos", ignoreCase = true) ||
            fingerprint.contains("amazon", ignoreCase = true) ||
            hasAmazonLauncherPkg
        ) {
            return DevicePlatform.FIRE_OS
        }
        return DevicePlatform.ANDROID_TV
    }

    fun findRemoteEventPath(procInputDevices: String): String? {
        val candidates = mutableListOf<Pair<Int, String>>()
        var currentName = ""
        var currentEvent: String? = null

        fun flush() {
            val name = currentName.lowercase()
            val ev = currentEvent ?: return
            val ignored = name.contains("hdmipower") ||
                name.contains("woble") ||
                name.contains("wow_") ||
                name.contains("touch") ||
                name.contains("mouse") ||
                name.contains("virtual")
            if (!ignored) {
                val priority = when {
                    name.contains("amazon fire tv remote") -> 4
                    (name.contains("fire tv") && name.contains("remote")) ||
                        ((name.contains("shield") || name.contains("nvidia")) && (name.contains("remote") || name.contains("controller"))) ||
                        (name.contains("google") && name.contains("remote")) ||
                        name.contains("g10") ||
                        name.contains("g20") ||
                        (name.contains("onn") && name.contains("remote")) ||
                        (name.contains("android tv") && name.contains("remote")) -> 3
                    name.contains("remote") || name.contains("rcu") || name.contains("cec") -> 2
                    name.contains("atv") || name.contains("bt_remote") -> 1
                    else -> 0
                }
                if (priority > 0) {
                    candidates.add(priority to "/dev/input/$ev")
                }
            }
            currentName = ""
            currentEvent = null
        }

        procInputDevices.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) {
                flush()
                return@forEach
            }
            val nameMatch = inputNameRegex.find(trimmed)
            if (nameMatch != null) {
                currentName = nameMatch.groupValues[1]
                return@forEach
            }
            if (trimmed.startsWith("H:")) {
                val evMatch = eventHandlerRegex.find(trimmed)
                if (evMatch != null) {
                    currentEvent = "event${evMatch.groupValues[1]}"
                }
            }
        }
        flush()
        return candidates.maxByOrNull { it.first }?.second
    }

    private fun unescapeXml(value: String): String = value
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")

    private fun stripSurroundingQuotes(value: String): String =
        if (value.length >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            value.substring(1, value.length - 1)
        } else {
            value
        }
}
