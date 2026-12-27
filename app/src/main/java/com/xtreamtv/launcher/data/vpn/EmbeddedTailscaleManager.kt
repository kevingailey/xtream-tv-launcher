package com.xtreamtv.launcher.data.vpn

import android.content.Context
import android.os.Build
import android.util.Log
import com.xtreamtv.launcher.data.model.DiscoveredTailscaleServer
import com.xtreamtv.launcher.data.model.EmbeddedTailscaleState
import com.xtreamtv.launcher.data.model.EmbeddedTailscaleStatus
import com.xtreamtv.launcher.data.xtream.XtreamUrlBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import tsbridge.Bridge
import tsbridge.StateListener
import tsbridge.Tsbridge
import java.io.File

interface TailscaleEngine {
    fun hasSavedState(): Boolean
    fun start()
    fun setAuthKeyAndStart(authKey: String)
    fun startLoginInteractive()
    fun logout()
    fun stop()
    fun setUpstream(targetBaseUrl: String): String
    fun discoverChannelsPeers(timeoutMs: Long): String
}

class GoTsbridgeEngine(
    private val stateDir: String,
    private val hostname: String,
    private val interfaceLister: AndroidInterfaceLister,
    private val onStateChangedCallback: (
        state: String,
        authUrl: String,
        selfIp: String,
        tailnetName: String,
        errorMsg: String
    ) -> Unit
) : TailscaleEngine {

    private var bridge: Bridge? = null

    @Synchronized
    private fun getOrCreateBridge(): Bridge {
        bridge?.let { return it }
        Tsbridge.registerInterfaceLister(interfaceLister)
        Tsbridge.setDnsServers(interfaceLister.resolveActiveDnsServersCsv())
        val listener = StateListener { state, authUrl, selfIp, tailnetName, errorMsg ->
            onStateChangedCallback(
                state.orEmpty(),
                authUrl.orEmpty(),
                selfIp.orEmpty(),
                tailnetName.orEmpty(),
                errorMsg.orEmpty()
            )
        }
        return Tsbridge.newBridge(stateDir, hostname, "", listener).also { created ->
            bridge = created
        }
    }

    override fun hasSavedState(): Boolean {
        val stateFile = File(stateDir, "tailscaled.state")
        return stateFile.exists() && stateFile.length() > 16L
    }

    override fun start() {
        Tsbridge.setDnsServers(interfaceLister.resolveActiveDnsServersCsv())
        getOrCreateBridge().start()
    }

    override fun setAuthKeyAndStart(authKey: String) {
        Tsbridge.setDnsServers(interfaceLister.resolveActiveDnsServersCsv())
        getOrCreateBridge().setAuthKeyAndStart(authKey)
    }

    override fun startLoginInteractive() {
        Tsbridge.setDnsServers(interfaceLister.resolveActiveDnsServersCsv())
        getOrCreateBridge().startLoginInteractive()
    }

    override fun logout() {
        getOrCreateBridge().logout()
    }

    override fun stop() {
        bridge?.stop()
    }

    override fun setUpstream(targetBaseUrl: String): String {
        return getOrCreateBridge().setUpstream(targetBaseUrl)
    }

    override fun discoverChannelsPeers(timeoutMs: Long): String {
        return getOrCreateBridge().discoverChannelsPeers(timeoutMs)
    }
}

class EmbeddedTailscaleManager(
    private val engineFactory: (
        onStateChanged: (state: String, authUrl: String, selfIp: String, tailnetName: String, errorMsg: String) -> Unit
    ) -> TailscaleEngine
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val proxyMutex = Mutex()

    private val engine: TailscaleEngine by lazy {
        engineFactory(::handleEngineStateChanged)
    }

    private val _state = MutableStateFlow(EmbeddedTailscaleState())
    val state: StateFlow<EmbeddedTailscaleState> = _state.asStateFlow()

    private var lastUpstreamUrl: String? = null
    private var lastLocalProxyUrl: String? = null

    fun refreshSavedStateFlag() {
        val saved = runCatching { engine.hasSavedState() }.getOrDefault(false)
        _state.update { it.copy(hasSavedState = saved) }
    }

    fun startIfSavedState() {
        scope.launch {
            val saved = runCatching { engine.hasSavedState() }.getOrDefault(false)
            _state.update { it.copy(hasSavedState = saved) }
            if (saved && _state.value.status == EmbeddedTailscaleStatus.STOPPED) {
                startInternal()
            }
        }
    }

    fun start() {
        scope.launch {
            startInternal()
        }
    }

    private fun startInternal() {
        runCatching {
            _state.update {
                it.copy(
                    status = if (it.status == EmbeddedTailscaleStatus.RUNNING) it.status else EmbeddedTailscaleStatus.STARTING,
                    errorMessage = null
                )
            }
            engine.start()
        }.onFailure { err ->
            Log.e(TAG, "Failed to start embedded Tailscale: ${err.message}", err)
            _state.update {
                it.copy(
                    status = EmbeddedTailscaleStatus.ERROR,
                    errorMessage = err.message ?: "Failed to start Tailscale"
                )
            }
        }
    }

    fun startInteractiveLogin() {
        scope.launch {
            runCatching {
                _state.update { it.copy(errorMessage = null) }
                engine.startLoginInteractive()
            }.onFailure { err ->
                Log.e(TAG, "Interactive login failed: ${err.message}", err)
                _state.update {
                    it.copy(
                        status = EmbeddedTailscaleStatus.ERROR,
                        errorMessage = err.message ?: "Could not start Tailscale login"
                    )
                }
            }
        }
    }

    fun loginWithAuthKey(authKey: String) {
        val trimmed = authKey.trim()
        if (trimmed.isBlank()) return
        scope.launch {
            runCatching {
                _state.update {
                    it.copy(
                        status = EmbeddedTailscaleStatus.STARTING,
                        authUrl = "",
                        errorMessage = null
                    )
                }
                engine.setAuthKeyAndStart(trimmed)
            }.onFailure { err ->
                Log.e(TAG, "AuthKey login failed: ${err.message}", err)
                _state.update {
                    it.copy(
                        status = EmbeddedTailscaleStatus.ERROR,
                        errorMessage = err.message ?: "Auth key sign-in failed"
                    )
                }
            }
        }
    }

    fun disconnect() {
        scope.launch {
            proxyMutex.withLock {
                lastUpstreamUrl = null
                lastLocalProxyUrl = null
            }
            runCatching { engine.stop() }
            _state.update {
                it.copy(
                    status = EmbeddedTailscaleStatus.STOPPED,
                    authUrl = "",
                    selfIp = "",
                    errorMessage = null
                )
            }
        }
    }

    fun logout() {
        scope.launch {
            proxyMutex.withLock {
                lastUpstreamUrl = null
                lastLocalProxyUrl = null
            }
            runCatching { engine.logout() }
            _state.update {
                EmbeddedTailscaleState(
                    status = EmbeddedTailscaleStatus.STOPPED,
                    hasSavedState = false
                )
            }
        }
    }

    suspend fun setProxyUpstream(rawTargetUrl: String): String? = withContext(Dispatchers.IO) {
        val normalized = XtreamUrlBuilder.normalizeServerUrl(rawTargetUrl)
        if (normalized.isBlank()) return@withContext null
        if (_state.value.status != EmbeddedTailscaleStatus.RUNNING) return@withContext null

        proxyMutex.withLock {
            if (lastUpstreamUrl == normalized && !lastLocalProxyUrl.isNullOrBlank()) {
                return@withLock lastLocalProxyUrl
            }
            val proxyUrl = runCatching { engine.setUpstream(normalized) }
                .onFailure { err -> Log.w(TAG, "setUpstream($normalized) failed: ${err.message}", err) }
                .getOrNull()
            if (!proxyUrl.isNullOrBlank()) {
                lastUpstreamUrl = normalized
                lastLocalProxyUrl = proxyUrl
            }
            proxyUrl
        }
    }

    suspend fun discoverChannelsPeers(timeoutMs: Long = 2_500L): List<DiscoveredTailscaleServer> =
        withContext(Dispatchers.IO) {
            if (_state.value.status != EmbeddedTailscaleStatus.RUNNING) {
                return@withContext emptyList()
            }
            _state.update { it.copy(isScanningPeers = true) }
            try {
                val rawJson = runCatching { engine.discoverChannelsPeers(timeoutMs) }.getOrDefault("[]")
                val parsed = parseDiscoveredPeersJson(rawJson)
                _state.update { it.copy(discoveredPeers = parsed, isScanningPeers = false) }
                parsed
            } catch (t: Throwable) {
                _state.update { it.copy(isScanningPeers = false) }
                emptyList()
            }
        }

    internal fun handleEngineStateChanged(
        rawState: String,
        authUrl: String,
        selfIp: String,
        tailnetName: String,
        errorMsg: String
    ) {
        val mapped = when (rawState) {
            "Running" -> EmbeddedTailscaleStatus.RUNNING
            "NeedsLogin" -> EmbeddedTailscaleStatus.NEEDS_LOGIN
            "Starting" -> EmbeddedTailscaleStatus.STARTING
            "Error" -> EmbeddedTailscaleStatus.ERROR
            else -> EmbeddedTailscaleStatus.STOPPED
        }
        val saved = runCatching { engine.hasSavedState() }.getOrDefault(_state.value.hasSavedState)

        _state.update { current ->
            current.copy(
                status = mapped,
                authUrl = when (mapped) {
                    EmbeddedTailscaleStatus.RUNNING -> ""
                    EmbeddedTailscaleStatus.NEEDS_LOGIN -> authUrl.ifBlank { current.authUrl }
                    else -> authUrl
                },
                selfIp = if (selfIp.isNotBlank()) selfIp else if (mapped == EmbeddedTailscaleStatus.STOPPED) "" else current.selfIp,
                tailnetName = if (tailnetName.isNotBlank()) tailnetName else current.tailnetName,
                errorMessage = errorMsg.takeIf { it.isNotBlank() },
                hasSavedState = saved || mapped == EmbeddedTailscaleStatus.RUNNING
            )
        }
    }

    @Serializable
    private data class PeerDto(
        val url: String = "",
        val hostName: String = "",
        val dnsName: String = "",
        val version: String? = null
    )

    companion object {
        private const val TAG = "EmbeddedTailscale"
        private val json = Json { ignoreUnknownKeys = true }

        fun forContext(context: Context): EmbeddedTailscaleManager {
            val appContext = context.applicationContext
            val stateDir = File(appContext.filesDir, "tsnet").absolutePath
            val lister = AndroidInterfaceLister(appContext)
            val hostname = buildDeviceHostname()
            return EmbeddedTailscaleManager { onStateChanged ->
                GoTsbridgeEngine(
                    stateDir = stateDir,
                    hostname = hostname,
                    interfaceLister = lister,
                    onStateChangedCallback = onStateChanged
                )
            }
        }

        internal fun parseDiscoveredPeersJson(rawJson: String): List<DiscoveredTailscaleServer> {
            if (rawJson.isBlank()) return emptyList()
            val dtos = runCatching { json.decodeFromString<List<PeerDto>>(rawJson) }
                .getOrDefault(emptyList())
            return dtos
                .filter { it.url.isNotBlank() }
                .map { dto ->
                    DiscoveredTailscaleServer(
                        url = dto.url,
                        hostName = dto.hostName.ifBlank { dto.dnsName.substringBefore('.').ifBlank { dto.url } },
                        dnsName = dto.dnsName,
                        version = dto.version
                    )
                }
        }

        internal fun buildDeviceHostname(rawModel: String = Build.MODEL.orEmpty()): String {
            val sanitized = rawModel
                .lowercase()
                .replace(Regex("[^a-z0-9]+"), "-")
                .trim('-')
                .take(24)
            return if (sanitized.isBlank()) "xtream-tv" else "xtream-$sanitized"
        }
    }
}
