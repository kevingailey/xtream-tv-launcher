package com.xtreamtv.launcher.ui.coordinators

import com.xtreamtv.launcher.data.model.ChannelEpgData
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.xtream.XtreamApi
import com.xtreamtv.launcher.ui.LauncherUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe coordinator owning EPG LRU caches, in-flight deduplication, semaphore throttling,
 * and batched UI state emission across `Dispatchers.Main` and `Dispatchers.IO`.
 */
class EpgCacheCoordinator(
    private val scope: CoroutineScope,
    private val api: XtreamApi,
    private val stateProvider: () -> LauncherUiState,
    private val onFlushBatch: (epgSnapshot: Map<String, ChannelEpgData>, batch: Map<String, ChannelEpgData>) -> Unit,
    private val cacheTtlMs: Long = 5 * 60_000L,
    private val batchFlushMs: Long = 350L
) {
    private val cacheLock = Any()
    private val epgCache = object : LinkedHashMap<String, Pair<Long, ChannelEpgData>>(97, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, ChannelEpgData>>?): Boolean {
            return size > 96
        }
    }
    private val uiEpgLruLock = Any()
    private val uiEpgLru = object : LinkedHashMap<String, ChannelEpgData>(201, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ChannelEpgData>?): Boolean {
            return size > 200
        }
    }
    private val inFlightIds: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val pendingData = LinkedHashMap<String, ChannelEpgData>()
    private val fetchSemaphore = Semaphore(4)
    private var flushJob: Job? = null

    fun clearCache() {
        synchronized(cacheLock) { epgCache.clear() }
    }

    fun clearAllForTrim() {
        synchronized(cacheLock) {
            epgCache.clear()
            pendingData.clear()
            flushJob?.cancel()
            flushJob = null
        }
        synchronized(uiEpgLruLock) { uiEpgLru.clear() }
    }

    fun cancelFlush() {
        synchronized(cacheLock) {
            flushJob?.cancel()
            flushJob = null
        }
    }

    fun prefetchInitialEpg(channels: List<LiveChannel>) {
        val state = stateProvider()
        if (state.settings.demoMode || channels.isEmpty()) return
        scope.launch {
            channels.take(8).forEach { ch ->
                if (ch.streamId.isNotBlank()) {
                    hydrateChannelEpg(ch, forceRefresh = false)
                }
            }
        }
    }

    suspend fun hydrateChannelEpg(channel: LiveChannel, forceRefresh: Boolean): LiveChannel {
        val state = stateProvider()
        val settings = state.settings
        val creds = state.resolveCredentialsFor(channel.accountId)
        if (settings.demoMode || creds.baseUrl.isBlank() || creds.username.isBlank() || creds.password.isBlank()) {
            return channel
        }

        val nowMs = System.currentTimeMillis()
        val cached = synchronized(cacheLock) { epgCache[channel.streamId] }
        val epgData = if (!forceRefresh && cached != null && (nowMs - cached.first) < cacheTtlMs) {
            cached.second
        } else {
            fetchSemaphore.withPermit {
                runCatching {
                    api.fetchChannelEpg(
                        rawServerUrl = creds.baseUrl,
                        username = creds.username,
                        password = creds.password,
                        streamId = channel.providerStreamId,
                        serverTimezone = creds.serverTimezone,
                        catchUpDays = channel.catchUpDays,
                        nowMs = nowMs
                    )
                }.onSuccess { fetched ->
                    synchronized(cacheLock) { epgCache[channel.streamId] = nowMs to fetched }
                }.getOrNull()
            } ?: return channel
        }

        enqueue(channel.streamId, epgData, immediate = forceRefresh)
        return channel.withEpg(epgData)
    }

    fun hydrateGuideChannels(channels: List<LiveChannel>) {
        val state = stateProvider()
        if (state.settings.demoMode) return
        val hasAnyBase = state.activeBaseUrl.isNotBlank() ||
            state.resolvedAccountsById.values.any { it.baseUrl.isNotBlank() } ||
            state.xtreamAccounts.any { it.enabled && it.hasCredentials }
        if (!hasAnyBase) return
        val nowMs = System.currentTimeMillis()
        val toFetch = channels.filter { ch ->
            val cached = synchronized(cacheLock) { epgCache[ch.streamId] }
            val isFresh = cached != null && (nowMs - cached.first) < cacheTtlMs
            !isFresh && ch.streamId !in inFlightIds
        }
        toFetch.forEach { ch ->
            inFlightIds.add(ch.streamId)
            scope.launch {
                try {
                    hydrateChannelEpg(ch, forceRefresh = false)
                } finally {
                    inFlightIds.remove(ch.streamId)
                }
            }
        }
    }

    private fun enqueue(streamId: String, epgData: ChannelEpgData, immediate: Boolean) {
        val shouldScheduleFlush = synchronized(cacheLock) {
            pendingData[streamId] = epgData
            when {
                immediate -> {
                    flushJob?.cancel()
                    flushJob = null
                    false
                }
                flushJob?.isActive == true -> false
                else -> true
            }
        }
        if (immediate) {
            flushPending()
            return
        }
        if (shouldScheduleFlush) {
            val job = scope.launch {
                delay(batchFlushMs)
                flushPending()
            }
            synchronized(cacheLock) { flushJob = job }
        }
    }

    private fun flushPending() {
        val batch = synchronized(cacheLock) {
            if (pendingData.isEmpty()) return
            LinkedHashMap(pendingData).also { pendingData.clear() }
        }
        val epgSnapshot = synchronized(uiEpgLruLock) {
            batch.forEach { (id, data) -> uiEpgLru[id] = data }
            uiEpgLru.toMap()
        }
        onFlushBatch(epgSnapshot, batch)
    }
}
