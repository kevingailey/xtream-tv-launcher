package com.xtreamtv.launcher.ui.coordinators

import android.app.Application
import android.content.Context
import android.media.AudioManager
import android.net.nsd.NsdManager
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import com.xtreamtv.launcher.data.cast.AirPlayPlaybackState
import com.xtreamtv.launcher.data.cast.AirPlayReceiver
import com.xtreamtv.launcher.data.cast.CachedCastMedia
import com.xtreamtv.launcher.data.cast.CastMediaCache
import com.xtreamtv.launcher.data.cast.CastRouteDecision
import com.xtreamtv.launcher.data.cast.CastUrlRouter
import com.xtreamtv.launcher.data.cast.DlnaPlaybackState
import com.xtreamtv.launcher.data.cast.DlnaSoapHandler
import com.xtreamtv.launcher.data.cast.DlnaSsdpResponder
import com.xtreamtv.launcher.data.harness.DeepLinkExecutor
import com.xtreamtv.launcher.data.model.FullscreenPlaybackTarget
import com.xtreamtv.launcher.data.model.TvAppInfo
import com.xtreamtv.launcher.data.web.CastActionResult
import com.xtreamtv.launcher.data.web.CastReceiversStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.InputStream
import java.util.Locale
import java.util.Random
import java.util.UUID

/**
 * Owns AirPlay video receiver, DLNA/UPnP MediaRenderer + SSDP responder, streaming upload cache,
 * and URL routing so `LauncherViewModel` stays focused on state orchestration.
 */
class CastPlaybackCoordinator(
    private val app: Application,
    private val scope: CoroutineScope,
    private val deepLinkExecutor: DeepLinkExecutor,
    private val friendlyNameProvider: () -> String,
    private val httpPortProvider: () -> Int,
    private val installedAppsProvider: () -> List<TvAppInfo>,
    private val activePlaybackProvider: () -> FullscreenPlaybackTarget?,
    private val activeTargetLabelProvider: (FullscreenPlaybackTarget) -> String,
    private val playbackPositionMsProvider: () -> Long,
    private val playbackDurationMsProvider: () -> Long,
    private val playbackPausedProvider: () -> Boolean,
    private val onStartCastTarget: (FullscreenPlaybackTarget.Cast) -> Unit,
    private val onCloseActiveCast: () -> Unit,
    private val onSeekMs: (Long, String) -> Unit,
    private val onSetPaused: (Boolean) -> Unit,
    private val onBanner: (String) -> Unit
) {
    private val castMediaCache = CastMediaCache(app.cacheDir)
    private val castPrefs = app.getSharedPreferences("xtream_cast_prefs", Context.MODE_PRIVATE)

    private val castDeviceId: String by lazy {
        castPrefs.getString("device_id", null) ?: run {
            val bytes = ByteArray(6).also { Random().nextBytes(it) }
            bytes[0] = ((bytes[0].toInt() and 0xFC) or 0x02).toByte()
            val mac = bytes.joinToString(":") { String.format(Locale.US, "%02X", it) }
            castPrefs.edit().putString("device_id", mac).apply()
            mac
        }
    }

    private val dlnaUdn: String by lazy {
        castPrefs.getString("dlna_udn", null) ?: run {
            val id = UUID.randomUUID().toString()
            castPrefs.edit().putString("dlna_udn", id).apply()
            id
        }
    }

    private val airPlayReceiver: AirPlayReceiver by lazy {
        AirPlayReceiver(
            deviceNameProvider = friendlyNameProvider,
            deviceId = castDeviceId,
            nsdManager = app.getSystemService(Context.NSD_SERVICE) as? NsdManager,
            playbackStateProvider = {
                val playing = activePlaybackProvider() != null
                AirPlayPlaybackState(
                    isPlaying = playing,
                    isPaused = playbackPausedProvider(),
                    positionSec = playbackPositionMsProvider().coerceAtLeast(0L) / 1000.0,
                    durationSec = playbackDurationMsProvider().coerceAtLeast(0L) / 1000.0,
                    readyToPlay = playing
                )
            },
            onPlay = { url, startFrac ->
                scope.launch {
                    val durMs = playbackDurationMsProvider()
                    val posSec = if (startFrac > 0.0 && durMs > 0L) (durMs * startFrac) / 1000.0 else 0.0
                    startCastPlayback(
                        url = url,
                        title = "",
                        source = "AirPlay",
                        positionSec = posSec,
                        forcePlayer = true
                    )
                }
            },
            onSeekSec = { posSec ->
                if (posSec >= 0.0) onSeekMs((posSec * 1000.0).toLong(), "AirPlay Seek")
            },
            onSetRate = { rate -> onSetPaused(rate <= 0.01) },
            onStop = { stopCasting() }
        )
    }

    private val dlnaHandler: DlnaSoapHandler by lazy {
        DlnaSoapHandler(
            friendlyNameProvider = friendlyNameProvider,
            udn = dlnaUdn,
            stateProvider = {
                val target = activePlaybackProvider()
                val am = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                val maxV = am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
                val curV = am?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 8
                val muted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am?.isStreamMute(AudioManager.STREAM_MUSIC) == true
                } else {
                    curV == 0
                }
                val transport = when {
                    target == null -> "STOPPED"
                    playbackPausedProvider() -> "PAUSED_PLAYBACK"
                    else -> "PLAYING"
                }
                DlnaPlaybackState(
                    transportState = transport,
                    currentUri = (target as? FullscreenPlaybackTarget.Cast)?.streamUrl.orEmpty(),
                    currentTitle = target?.let(activeTargetLabelProvider).orEmpty(),
                    positionMs = playbackPositionMsProvider().coerceAtLeast(0L),
                    durationMs = playbackDurationMsProvider().coerceAtLeast(0L),
                    volumePercent = ((curV * 100) / maxV).coerceIn(0, 100),
                    muted = muted
                )
            },
            onPlay = { uri, title ->
                scope.launch {
                    val cur = activePlaybackProvider()
                    if (uri.isNotBlank() && (cur !is FullscreenPlaybackTarget.Cast || cur.streamUrl != uri)) {
                        startCastPlayback(url = uri, title = title, source = "DLNA", forcePlayer = true)
                    } else if (cur != null) {
                        onSetPaused(false)
                    }
                }
            },
            onPause = { onSetPaused(true) },
            onStop = { stopCasting() },
            onSeekMs = { ms -> onSeekMs(ms, "DLNA Seek") },
            onSetVolumePercent = { pct ->
                val am = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return@DlnaSoapHandler
                val maxV = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val targetVol = ((pct.coerceIn(0, 100) * maxV) / 100).coerceIn(0, maxV)
                runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, AudioManager.FLAG_SHOW_UI) }
            },
            onSetMute = { muted ->
                val am = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return@DlnaSoapHandler
                val dir = if (muted) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
                runCatching { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, 0) }
            }
        )
    }

    private val dlnaSsdpResponder: DlnaSsdpResponder by lazy {
        DlnaSsdpResponder(
            udn = dlnaUdn,
            httpPortProvider = httpPortProvider,
            wifiManager = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        )
    }

    fun currentStatus(): CastReceiversStatus {
        val airplayEnabled = castPrefs.getBoolean("airplay_enabled", true)
        val dlnaEnabled = castPrefs.getBoolean("dlna_enabled", true)
        return CastReceiversStatus(
            airplayEnabled = airplayEnabled,
            airplayRunning = airPlayReceiver.isRunning,
            airplayPort = if (airPlayReceiver.port > 0) airPlayReceiver.port else AirPlayReceiver.DEFAULT_PORT,
            dlnaEnabled = dlnaEnabled,
            dlnaRunning = dlnaSsdpResponder.isRunning,
            deviceName = friendlyNameProvider()
        )
    }

    fun applyReceiverState() {
        val airplayEnabled = castPrefs.getBoolean("airplay_enabled", true)
        val dlnaEnabled = castPrefs.getBoolean("dlna_enabled", true)
        if (airplayEnabled && !airPlayReceiver.isRunning) {
            runCatching { airPlayReceiver.start() }
                .onFailure { Log.w(TAG, "AirPlay receiver failed to start: ${it.message}") }
        } else if (!airplayEnabled && airPlayReceiver.isRunning) {
            airPlayReceiver.stop()
        }
        if (dlnaEnabled && !dlnaSsdpResponder.isRunning) {
            runCatching { dlnaSsdpResponder.start() }
                .onFailure { Log.w(TAG, "DLNA SSDP responder failed to start: ${it.message}") }
        } else if (!dlnaEnabled && dlnaSsdpResponder.isRunning) {
            dlnaSsdpResponder.stop()
        }
    }

    fun updateReceivers(airplayEnabled: Boolean?, dlnaEnabled: Boolean?): CastReceiversStatus {
        val ed = castPrefs.edit()
        if (airplayEnabled != null) ed.putBoolean("airplay_enabled", airplayEnabled)
        if (dlnaEnabled != null) ed.putBoolean("dlna_enabled", dlnaEnabled)
        ed.apply()
        applyReceiverState()
        return currentStatus()
    }

    fun dlnaHandlerIfEnabled(): DlnaSoapHandler? =
        if (castPrefs.getBoolean("dlna_enabled", true)) dlnaHandler else null

    fun getCachedMediaByToken(token: String): CachedCastMedia? =
        castMediaCache.getByToken(token)

    suspend fun startCastPlayback(
        url: String,
        title: String = "",
        source: String = "Web Cast",
        positionSec: Double = 0.0,
        forcePlayer: Boolean = false
    ): CastActionResult {
        return when (val decision = CastUrlRouter.route(url, titleOverride = title, forcePlayer = forcePlayer)) {
            is CastRouteDecision.Rejected -> CastActionResult(ok = false, mode = "error", message = decision.reason)
            is CastRouteDecision.HandoffToApp -> {
                val installed = installedAppsProvider()
                val pkg = decision.packageCandidates.firstOrNull { cand ->
                    installed.any { it.packageName.equals(cand, ignoreCase = true) }
                }.orEmpty()
                val res = deepLinkExecutor.openDeepLink(uri = decision.url, packageName = pkg, installed = installed)
                CastActionResult(
                    ok = res.ok,
                    mode = "app_handoff",
                    title = decision.appName,
                    app = decision.appName,
                    message = if (res.ok) "Opened in ${decision.appName}" else res.message
                )
            }
            is CastRouteDecision.PlayInPlayer -> {
                val target = FullscreenPlaybackTarget.Cast(
                    id = UUID.randomUUID().toString().take(8),
                    title = decision.title,
                    subtitle = source,
                    streamUrl = decision.url,
                    source = source,
                    mimeType = decision.mimeType,
                    resumePositionMs = (positionSec * 1000.0).toLong().coerceAtLeast(0L),
                    isLocalFile = false
                )
                onStartCastTarget(target)
                onBanner("Casting: ${decision.title}")
                CastActionResult(
                    ok = true,
                    mode = "player",
                    title = decision.title,
                    message = "Playing ${decision.title} on TV"
                )
            }
        }
    }

    fun castLocalUpload(
        input: InputStream,
        contentLength: Long,
        fileName: String,
        contentType: String
    ): CastActionResult {
        val saved = castMediaCache.saveFromStream(input, contentLength, fileName, contentType)
            .getOrElse { err ->
                return CastActionResult(ok = false, mode = "error", message = err.message ?: "Upload failed")
            }
        val webPort = httpPortProvider()
        if (webPort <= 0) {
            castMediaCache.clear()
            return CastActionResult(ok = false, mode = "error", message = "Local web server not ready")
        }
        val localUrl = "http://127.0.0.1:$webPort/cast-media/${saved.token}"
        val target = FullscreenPlaybackTarget.Cast(
            id = saved.token.take(8),
            title = saved.fileName.substringBeforeLast('.').ifBlank { saved.fileName },
            subtitle = "Phone Upload",
            streamUrl = localUrl,
            source = "Upload",
            mimeType = saved.mimeType,
            resumePositionMs = 0L,
            isLocalFile = true
        )
        onStartCastTarget(target)
        onBanner("Playing upload: ${target.title}")
        return CastActionResult(
            ok = true,
            mode = "player",
            title = target.title,
            message = "Playing ${target.title} (${saved.sizeBytes / (1024L * 1024L).coerceAtLeast(1L)} MB)"
        )
    }

    fun stopCasting() {
        castMediaCache.clear()
        if (activePlaybackProvider() is FullscreenPlaybackTarget.Cast) {
            onCloseActiveCast()
        }
    }

    fun shutdown() {
        airPlayReceiver.stop()
        dlnaSsdpResponder.stop()
        castMediaCache.clear()
    }

    companion object {
        private const val TAG = "XtreamCast"
    }
}
