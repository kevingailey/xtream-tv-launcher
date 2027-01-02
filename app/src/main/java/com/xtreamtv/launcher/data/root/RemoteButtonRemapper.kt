package com.xtreamtv.launcher.data.root

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class RemoteButtonRemapper(
    private val rootTools: RootToolsManager
) {
    @Volatile
    var isRunning: Boolean = false
        private set

    @Volatile
    var monitoredDevice: String = ""
        private set

    @Volatile
    var lastCapturedSummary: String = ""
        private set

    private var listenerJob: Job? = null
    @Volatile
    private var activeProcess: Process? = null
    @Volatile
    private var activeRootPid: Int? = null
    @Volatile
    private var generation: Long = 0L

    fun start(scope: CoroutineScope, onKeyCaptured: (CapturedRemoteKey) -> Unit) {
        if (listenerJob?.isActive == true) return
        val myGen = ++generation
        listenerJob = scope.launch(Dispatchers.IO) {
            if (!rootTools.checkRootAvailable()) {
                Log.i(TAG, "Remote button remapper requires root — skipping on unrooted device")
                if (generation == myGen) {
                    isRunning = false
                    monitoredDevice = ""
                }
                return@launch
            }
            isRunning = true
            var consecutiveFailures = 0
            try {
                while (isActive && generation == myGen) {
                    val devicesText = rootTools.findInputDevicesText()
                    val devicePath = RootToolsParsers.findRemoteEventPath(devicesText).orEmpty()
                    monitoredDevice = devicePath.ifBlank { "all" }
                    val cmd = if (devicePath.isNotBlank()) {
                        "echo REMAP_PID=\$\$; exec getevent -lt $devicePath"
                    } else {
                        "echo REMAP_PID=\$\$; exec getevent -lt"
                    }
                    Log.i(TAG, "Starting getevent remapper on $monitoredDevice")
                    val proc = runCatching {
                        ProcessBuilder("su", "-c", cmd)
                            .redirectErrorStream(true)
                            .start()
                    }.getOrNull()
                    if (proc == null) {
                        consecutiveFailures++
                        Log.w(TAG, "Failed to spawn su getevent process ($consecutiveFailures/$MAX_CONSECUTIVE_FAILURES)")
                        if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) break
                        delay(4_000L)
                        continue
                    }
                    activeProcess = proc
                    var localPid: Int? = null
                    var sawOutput = false
                    try {
                        proc.inputStream.bufferedReader().useLines { lines ->
                            for (line in lines) {
                                sawOutput = true
                                if (!isActive || generation != myGen) break
                                if (localPid == null && line.startsWith(PID_PREFIX)) {
                                    val parsedPid = line.removePrefix(PID_PREFIX).trim().toIntOrNull()
                                    if (parsedPid != null && parsedPid > 0) {
                                        localPid = parsedPid
                                        if (generation == myGen) {
                                            activeRootPid = parsedPid
                                            consecutiveFailures = 0
                                        } else {
                                            killRootPidAsync(parsedPid)
                                            break
                                        }
                                    }
                                    continue
                                }
                                val captured = RootToolsParsers.parseGetEventKeyDown(line) ?: continue
                                lastCapturedSummary = if (captured.button != null) {
                                    "${captured.button.name} (${captured.rawKeyName})"
                                } else {
                                    "${captured.rawKeyName} (${captured.evdevCode})"
                                }
                                onKeyCaptured(captured)
                            }
                        }
                    } catch (e: Exception) {
                        if (isActive && generation == myGen) Log.w(TAG, "getevent reader ended: ${e.message}")
                    } finally {
                        if (activeRootPid == localPid) activeRootPid = null
                        activeProcess = null
                        runCatching { proc.destroyForcibly() }
                        localPid?.let { killRootPidAsync(it) }
                    }
                    val exitCode = runCatching { proc.exitValue() }.getOrDefault(-1)
                    if (!sawOutput || exitCode != 0) {
                        consecutiveFailures++
                        if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
                            Log.w(TAG, "Stopping getevent remapper after $consecutiveFailures consecutive failures (exit=$exitCode)")
                            break
                        }
                    }
                    if (isActive && generation == myGen) {
                        delay(3_000L)
                    }
                }
            } finally {
                if (generation == myGen) {
                    isRunning = false
                    monitoredDevice = ""
                }
            }
        }
    }

    fun stop() {
        generation++
        val job = listenerJob
        listenerJob = null
        val pid = activeRootPid
        activeRootPid = null
        val proc = activeProcess
        activeProcess = null
        runCatching { proc?.destroyForcibly() }
        if (pid != null) {
            killRootPidAsync(pid)
        }
        job?.cancel()
        isRunning = false
        monitoredDevice = ""
    }

    private fun killRootPidAsync(pid: Int) {
        if (pid <= 0) return
        Thread {
            runCatching { rootTools.runSu("kill $pid 2>/dev/null || kill -9 $pid 2>/dev/null || true", timeoutSec = 3L) }
        }.apply {
            isDaemon = true
            start()
        }
    }

    companion object {
        private const val TAG = "RemoteButtonRemapper"
        private const val PID_PREFIX = "REMAP_PID="
        private const val MAX_CONSECUTIVE_FAILURES = 2
    }
}
