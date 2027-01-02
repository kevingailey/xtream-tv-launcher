package com.xtreamtv.launcher.data.root

enum class RemapButtonAction(val label: String) {
    NONE("Default / Off"),
    VOICE_ASSISTANT("Voice Assistant"),
    LIVE_GUIDE("Live TV Guide"),
    TOGGLE_AI_CC("Toggle AI Captions"),
    HOME("Home Screen"),
    WIFI("Wi-Fi Manager"),
    SETTINGS("Settings"),
    LAST_CHANNEL("Play Last Channel"),
    TV_POWER_WAKE("Wake TV (HDMI-CEC)"),
    TV_POWER_SLEEP("Sleep TV (HDMI-CEC)"),
    ROUTINE_BEDTIME("Routine: Bedtime"),
    ROUTINE_GAME_NIGHT("Routine: Game Night"),
    ROUTINE_MORNING("Routine: Morning Mode"),
    ROUTINE_QUIET("Routine: Quiet Mode")
}

enum class SwappinessProfile(val label: String, val value: Int) {
    DEFAULT("System Default (100)", 100),
    BALANCED("Balanced (60)", 60),
    AI_OPTIMIZED("AI CC / TTS Optimized (30)", 30),
    KEEP_IN_RAM("Keep in RAM (15)", 15)
}

enum class FireTvRemoteButton(val label: String) {
    ALEXA("Alexa / Voice"),
    LIVE_TV("Live TV"),
    APP_1("App 1 (Prime Video)"),
    APP_2("App 2 (Netflix)"),
    APP_3("App 3 (Disney+)"),
    APP_4("App 4 (Hulu)")
}

enum class DevicePlatform(val displayName: String) {
    FIRE_OS("Fire TV"),
    LINEAGE_OS("LineageOS"),
    ANDROID_TV("Android TV")
}

class RootUnavailableException(
    val feature: String,
    val platformLabel: String = DevicePlatform.ANDROID_TV.displayName
) : IllegalStateException("$feature requires root access (not available on this $platformLabel device).")

data class ThermalReading(
    val zone: String,
    val type: String,
    val tempC: Float
)

data class SystemHealthSnapshot(
    val hasRoot: Boolean = false,
    val platform: String = DevicePlatform.ANDROID_TV.name,
    val platformLabel: String = DevicePlatform.ANDROID_TV.displayName,
    val isFireOs: Boolean = false,
    val socTempC: Float? = null,
    val thermalZones: List<ThermalReading> = emptyList(),
    val memTotalMb: Int = 0,
    val memAvailableMb: Int = 0,
    val memUsedMb: Int = 0,
    val zramTotalMb: Int = 0,
    val zramUsedMb: Int = 0,
    val zramCompressedMb: Int = 0,
    val zramAlgorithm: String = "",
    val swappiness: Int = 100,
    val uptimeSec: Long = 0L,
    val loadAvg: String = "",
    val hdmiCecEnabled: Boolean = false,
    val hdmiAutoOffEnabled: Boolean = false,
    val privateDnsMode: String = "off",
    val privateDnsSpecifier: String = "",
    val wifiMacCurrent: String = "",
    val wifiMacFactory: String = "",
    val remapperRunning: Boolean = false,
    val remapperDevice: String = "",
    val lastCapturedKey: String = "",
    val timestampMs: Long = 0L
)

data class SavedWifiCredential(
    val ssid: String,
    val security: String,
    val passphrase: String,
    val randomizedMac: String = ""
)

data class CapturedRemoteKey(
    val evdevCode: Int,
    val rawKeyName: String,
    val button: FireTvRemoteButton?,
    val timestampMs: Long
)

data class AmazonBloatApp(
    val packageName: String,
    val label: String,
    val permanentDisableSafe: Boolean,
    val installed: Boolean = false,
    val enabled: Boolean = false,
    val running: Boolean = false
)
