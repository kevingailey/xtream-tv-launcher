package com.xtreamtv.launcher.data.vpn

import android.content.Context
import android.os.Build
import android.util.Log
import com.xtreamtv.launcher.data.model.DiscoveredTailscaleServer
import com.xtreamtv.launcher.data.model.EmbeddedTailscaleState
import com.xtreamtv.launcher.data.model.EmbeddedTailscaleStatus
import com.xtreamtv.launcher.data.model.TaildropWaitingFile
import com.xtreamtv.launcher.data.model.TailscaleExitNode
import com.xtreamtv.launcher.data.model.TailscaleServicePeer
import com.xtreamtv.launcher.data.model.TailscaleTvPeer
import com.xtreamtv.launcher.data.xtream.XtreamUrlBuilder
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit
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
    fun getSelfDnsName(): String = ""
    fun startWebPortalForward(localPort: Int, enableHttps: Boolean): String = ""
    fun stopWebPortalForward() {}
    fun setRemoteAdbEnabled(enabled: Boolean, localAdbPort: Int): String = ""
    fun startForwardProxy(): String = ""
    fun stopForwardProxy() {}
    fun listExitNodesJson(): String = "[]"
    fun getActiveExitNodeId(): String = ""
    fun setExitNode(nodeIdOrIp: String) {}
    fun listXtreamTvPeersJson(): String = "[]"
    fun discoverServicesJson(timeoutMs: Long): String = "[]"
    fun listTaildropFilesJson(): String = "[]"
    fun receiveTaildropFile(baseName: String, destDir: String): String = ""
    fun deleteTaildropFile(baseName: String) {}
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

    override fun getSelfDnsName(): String =
        bridge?.selfDnsName.orEmpty()

    override fun startWebPortalForward(localPort: Int, enableHttps: Boolean): String =
        getOrCreateBridge().startWebPortalForward(localPort.toLong(), enableHttps)

    override fun stopWebPortalForward() {
        bridge?.stopWebPortalForward()
    }

    override fun setRemoteAdbEnabled(enabled: Boolean, localAdbPort: Int): String =
        getOrCreateBridge().setRemoteAdbEnabled(enabled, localAdbPort.toLong())

    override fun startForwardProxy(): String =
        getOrCreateBridge().startForwardProxy()

    override fun stopForwardProxy() {
        bridge?.stopForwardProxy()
    }

    override fun listExitNodesJson(): String =
        bridge?.listExitNodesJson().orEmpty().ifBlank { "[]" }

    override fun getActiveExitNodeId(): String =
        bridge?.activeExitNodeId.orEmpty()

    override fun setExitNode(nodeIdOrIp: String) {
        getOrCreateBridge().setExitNode(nodeIdOrIp)
    }

    override fun listXtreamTvPeersJson(): String =
        bridge?.listXtreamTvPeersJson().orEmpty().ifBlank { "[]" }

    override fun discoverServicesJson(timeoutMs: Long): String =
        getOrCreateBridge().discoverServicesJson(timeoutMs)

    override fun listTaildropFilesJson(): String =
        bridge?.listTaildropFilesJson().orEmpty().ifBlank { "[]" }

    override fun receiveTaildropFile(baseName: String, destDir: String): String =
        getOrCreateBridge().receiveTaildropFile(baseName, destDir)

    override fun deleteTaildropFile(baseName: String) {
        getOrCreateBridge().deleteTaildropFile(baseName)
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
    @Volatile
    private var localWebPort: Int = 0
    @Volatile
    private var tailnetBootstrapped: Boolean = false

    fun configureWebServerPort(port: Int) {
        localWebPort = port
        if (port > 0 && _state.value.status == EmbeddedTailscaleStatus.RUNNING) {
            scope.launch {
                val url = runCatching { engine.startWebPortalForward(port, true) }.getOrDefault("")
                if (url.isNotBlank()) {
                    _state.update { it.copy(tailnetWebUrl = url) }
                }
            }
        }
    }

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
            tailnetBootstrapped = false
            runCatching { engine.stop() }
            _state.update {
                it.copy(
                    status = EmbeddedTailscaleStatus.STOPPED,
                    authUrl = "",
                    selfIp = "",
                    selfDnsName = "",
                    tailnetWebUrl = "",
                    forwardProxyAddr = "",
                    remoteAdbEnabled = false,
                    remoteAdbAddress = "",
                    activeExitNodeId = "",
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
            tailnetBootstrapped = false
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

    suspend fun refreshTailnetMetadata() = withContext(Dispatchers.IO) {
        if (_state.value.status != EmbeddedTailscaleStatus.RUNNING) return@withContext
        val selfDns = runCatching { engine.getSelfDnsName() }.getOrDefault("")
        val exitNodes = runCatching { parseExitNodesJson(engine.listExitNodesJson()) }.getOrDefault(emptyList())
        val activeExit = runCatching { engine.getActiveExitNodeId() }.getOrDefault("")
        val tvPeers = runCatching { parseTvPeersJson(engine.listXtreamTvPeersJson()) }.getOrDefault(emptyList())
        val waiting = runCatching { parseTaildropFilesJson(engine.listTaildropFilesJson()) }.getOrDefault(emptyList())
        _state.update {
            it.copy(
                selfDnsName = selfDns.ifBlank { it.selfDnsName },
                exitNodes = exitNodes,
                activeExitNodeId = activeExit,
                tvPeers = tvPeers,
                waitingTaildropFiles = waiting
            )
        }
    }

    suspend fun discoverServices(timeoutMs: Long = 2_500L): List<TailscaleServicePeer> =
        withContext(Dispatchers.IO) {
            if (_state.value.status != EmbeddedTailscaleStatus.RUNNING) {
                return@withContext emptyList()
            }
            _state.update { it.copy(isScanningServices = true) }
            try {
                val raw = runCatching { engine.discoverServicesJson(timeoutMs) }.getOrDefault("[]")
                val parsed = parseServicePeersJson(raw)
                val channels = parsed
                    .filter { it.kind == "channels" }
                    .map { DiscoveredTailscaleServer(it.url, it.hostName, it.dnsName, it.version) }
                _state.update {
                    it.copy(
                        discoveredServices = parsed,
                        discoveredPeers = if (channels.isNotEmpty()) channels else it.discoveredPeers,
                        isScanningServices = false
                    )
                }
                refreshTailnetMetadata()
                parsed
            } catch (_: Throwable) {
                _state.update { it.copy(isScanningServices = false) }
                emptyList()
            }
        }

    suspend fun setExitNode(nodeIdOrIp: String): Result<String> = withContext(Dispatchers.IO) {
        if (_state.value.status != EmbeddedTailscaleStatus.RUNNING) {
            return@withContext Result.failure(IllegalStateException("Tailscale is not connected"))
        }
        runCatching {
            engine.setExitNode(nodeIdOrIp.trim())
            refreshTailnetMetadata()
            val clean = nodeIdOrIp.trim()
            if (clean.isBlank() || clean.equals("off", ignoreCase = true) || clean.equals("none", ignoreCase = true)) {
                "Exit node disabled"
            } else {
                "Exit node set to $clean"
            }
        }
    }

    suspend fun setRemoteAdbEnabled(enabled: Boolean, localAdbPort: Int = 5555): Result<String> =
        withContext(Dispatchers.IO) {
            if (enabled && _state.value.status != EmbeddedTailscaleStatus.RUNNING) {
                return@withContext Result.failure(IllegalStateException("Tailscale is not connected"))
            }
            runCatching {
                val addr = engine.setRemoteAdbEnabled(enabled, localAdbPort)
                _state.update {
                    it.copy(
                        remoteAdbEnabled = enabled,
                        remoteAdbAddress = if (enabled) addr else ""
                    )
                }
                if (enabled) "Remote ADB listening at $addr" else "Remote ADB disabled"
            }
        }

    suspend fun refreshTaildropFiles(): List<TaildropWaitingFile> = withContext(Dispatchers.IO) {
        if (_state.value.status != EmbeddedTailscaleStatus.RUNNING) return@withContext emptyList()
        val files = runCatching { parseTaildropFilesJson(engine.listTaildropFilesJson()) }.getOrDefault(emptyList())
        _state.update { it.copy(waitingTaildropFiles = files) }
        files
    }

    suspend fun receiveTaildropFile(baseName: String, destDir: File): Result<File> = withContext(Dispatchers.IO) {
        if (_state.value.status != EmbeddedTailscaleStatus.RUNNING) {
            return@withContext Result.failure(IllegalStateException("Tailscale is not connected"))
        }
        runCatching {
            val savedPath = engine.receiveTaildropFile(baseName, destDir.absolutePath)
            refreshTaildropFiles()
            File(savedPath)
        }
    }

    suspend fun deleteTaildropFile(baseName: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            engine.deleteTaildropFile(baseName)
            refreshTaildropFiles()
            Unit
        }
    }

    suspend fun sendPeerHttpPost(peer: TailscaleTvPeer, path: String, jsonBody: String): Result<String> =
        withContext(Dispatchers.IO) {
            val proxyAddr = _state.value.forwardProxyAddr.trim()
            if (proxyAddr.isBlank()) {
                return@withContext Result.failure(IllegalStateException("Tailnet forward proxy is not active"))
            }
            val host = peer.ip.ifBlank { peer.dnsName }
            if (host.isBlank()) {
                return@withContext Result.failure(IllegalStateException("Peer has no reachable IP or DNS name"))
            }
            val normalizedPath = if (path.startsWith("/")) path else "/$path"
            val targetUrl = "http://$host:8765$normalizedPath"
            runCatching {
                val pHost = proxyAddr.substringBefore(':')
                val pPort = proxyAddr.substringAfter(':', "80").toIntOrNull() ?: 80
                val client = OkHttpClient.Builder()
                    .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(pHost, pPort)))
                    .connectTimeout(6, TimeUnit.SECONDS)
                    .readTimeout(15, TimeUnit.SECONDS)
                    .build()
                val req = Request.Builder()
                    .url(targetUrl)
                    .post(jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        error("Peer ${peer.hostName} returned HTTP ${resp.code}: ${body.take(140)}")
                    }
                    body
                }
            }
        }

    private fun bootstrapRunningServices() {
        if (tailnetBootstrapped) return
        tailnetBootstrapped = true
        scope.launch {
            val fwd = runCatching { engine.startForwardProxy() }.getOrDefault("")
            val webUrl = if (localWebPort > 0) {
                runCatching { engine.startWebPortalForward(localWebPort, true) }.getOrDefault("")
            } else ""
            _state.update {
                it.copy(
                    forwardProxyAddr = fwd.ifBlank { it.forwardProxyAddr },
                    tailnetWebUrl = webUrl.ifBlank { it.tailnetWebUrl }
                )
            }
            refreshTailnetMetadata()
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
        if (mapped == EmbeddedTailscaleStatus.RUNNING) {
            bootstrapRunningServices()
        } else if (mapped == EmbeddedTailscaleStatus.STOPPED || mapped == EmbeddedTailscaleStatus.ERROR) {
            tailnetBootstrapped = false
        }
    }

    @Serializable
    private data class PeerDto(
        val url: String = "",
        val hostName: String = "",
        val dnsName: String = "",
        val version: String? = null
    )

    @Serializable
    private data class ExitNodeDto(
        val id: String = "",
        val hostName: String = "",
        val dnsName: String = "",
        val ip: String = "",
        val os: String = "",
        val online: Boolean = false,
        val active: Boolean = false
    )

    @Serializable
    private data class ServicePeerDto(
        val kind: String = "",
        val name: String = "",
        val url: String = "",
        val hostName: String = "",
        val dnsName: String = "",
        val version: String? = null
    )

    @Serializable
    private data class TvPeerDto(
        val id: String = "",
        val hostName: String = "",
        val dnsName: String = "",
        val ip: String = "",
        val online: Boolean = false,
        val webUrl: String = ""
    )

    @Serializable
    private data class TaildropDto(
        val name: String = "",
        val size: Long = 0L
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

        internal fun parseExitNodesJson(rawJson: String): List<TailscaleExitNode> {
            if (rawJson.isBlank()) return emptyList()
            val dtos = runCatching { json.decodeFromString<List<ExitNodeDto>>(rawJson) }
                .getOrDefault(emptyList())
            return dtos.filter { it.id.isNotBlank() }.map { dto ->
                TailscaleExitNode(
                    id = dto.id,
                    hostName = dto.hostName.ifBlank { dto.dnsName.substringBefore('.').ifBlank { dto.id } },
                    dnsName = dto.dnsName,
                    ip = dto.ip,
                    os = dto.os,
                    online = dto.online,
                    active = dto.active
                )
            }
        }

        internal fun parseServicePeersJson(rawJson: String): List<TailscaleServicePeer> {
            if (rawJson.isBlank()) return emptyList()
            val dtos = runCatching { json.decodeFromString<List<ServicePeerDto>>(rawJson) }
                .getOrDefault(emptyList())
            return dtos.filter { it.url.isNotBlank() }.map { dto ->
                TailscaleServicePeer(
                    kind = dto.kind,
                    name = dto.name.ifBlank { dto.kind },
                    url = dto.url,
                    hostName = dto.hostName.ifBlank { dto.dnsName.substringBefore('.').ifBlank { dto.url } },
                    dnsName = dto.dnsName,
                    version = dto.version
                )
            }
        }

        internal fun parseTvPeersJson(rawJson: String): List<TailscaleTvPeer> {
            if (rawJson.isBlank()) return emptyList()
            val dtos = runCatching { json.decodeFromString<List<TvPeerDto>>(rawJson) }
                .getOrDefault(emptyList())
            return dtos.filter { it.id.isNotBlank() || it.ip.isNotBlank() }.map { dto ->
                TailscaleTvPeer(
                    id = dto.id.ifBlank { dto.ip },
                    hostName = dto.hostName.ifBlank { dto.dnsName.substringBefore('.').ifBlank { dto.ip } },
                    dnsName = dto.dnsName,
                    ip = dto.ip,
                    online = dto.online,
                    webUrl = dto.webUrl
                )
            }
        }

        internal fun parseTaildropFilesJson(rawJson: String): List<TaildropWaitingFile> {
            if (rawJson.isBlank()) return emptyList()
            val dtos = runCatching { json.decodeFromString<List<TaildropDto>>(rawJson) }
                .getOrDefault(emptyList())
            return dtos.filter { it.name.isNotBlank() }.map { dto ->
                TaildropWaitingFile(name = dto.name, sizeBytes = dto.size.coerceAtLeast(0L))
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
