package com.xtreamtv.launcher.data.settings

import android.content.Context
import com.xtreamtv.launcher.data.model.WatchHistoryItem
import com.xtreamtv.launcher.data.model.WatchHistoryKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

object WatchHistoryReducer {
    const val WATCHED_THRESHOLD = 0.92f
    const val MIN_RESUME_MS = 10_000L
    const val MAX_HISTORY_ITEMS = 40

    fun upsert(
        current: List<WatchHistoryItem>,
        updated: WatchHistoryItem
    ): List<WatchHistoryItem> {
        val frac = if (updated.durationMs > 0L) {
            updated.positionMs.toFloat() / updated.durationMs.toFloat()
        } else {
            0f
        }
        val normalized = updated.copy(
            watched = updated.watched || (updated.durationMs > 0L && frac >= WATCHED_THRESHOLD)
        )
        return (listOf(normalized) + current.filterNot { it.key == normalized.key })
            .sortedByDescending { it.updatedAtMs }
            .take(MAX_HISTORY_ITEMS)
    }

    fun activeContinueWatching(items: List<WatchHistoryItem>): List<WatchHistoryItem> {
        return items
            .filter { !it.watched && it.positionMs >= MIN_RESUME_MS }
            .sortedByDescending { it.updatedAtMs }
    }
}

class WatchHistoryRepository(context: Context) {

    private val file = File(context.applicationContext.filesDir, "watch_history.json")
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private var lastDiskWriteMs = 0L
    private var lastDiskSavedKey = ""
    private var lastDiskSavedPosMs = -1L

    private val _history = MutableStateFlow<List<WatchHistoryItem>>(emptyList())
    val history: StateFlow<List<WatchHistoryItem>> = _history.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!file.exists()) {
                _history.value = emptyList()
                return@withLock
            }
            val parsed = runCatching {
                val raw = file.readText()
                json.decodeFromString<List<WatchHistoryDto>>(raw).mapNotNull { it.toModel() }
            }.getOrDefault(emptyList())
            _history.value = parsed
        }
    }

    suspend fun recordProgress(item: WatchHistoryItem, forcePersist: Boolean = false) = withContext(Dispatchers.IO) {
        if (item.positionMs < WatchHistoryReducer.MIN_RESUME_MS && !item.watched) return@withContext
        mutex.withLock {
            val next = WatchHistoryReducer.upsert(_history.value, item)
            _history.value = next
            val nowMs = System.currentTimeMillis()
            val deltaPos = kotlin.math.abs(item.positionMs - lastDiskSavedPosMs)
            val shouldPersist = forcePersist ||
                item.watched ||
                item.key != lastDiskSavedKey ||
                (nowMs - lastDiskWriteMs >= 60_000L && deltaPos >= 15_000L)
            if (shouldPersist) {
                persistLocked(next)
                lastDiskWriteMs = nowMs
                lastDiskSavedKey = item.key
                lastDiskSavedPosMs = item.positionMs
            }
        }
    }

    suspend fun remove(key: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val next = _history.value.filterNot { it.key == key }
            _history.value = next
            persistLocked(next)
        }
    }

    private fun persistLocked(items: List<WatchHistoryItem>) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(items.map { WatchHistoryDto.fromModel(it) }))
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
    }

    @Serializable
    private data class WatchHistoryDto(
        val key: String,
        val kind: String,
        val mediaId: String,
        val seriesId: String? = null,
        val title: String,
        val subtitle: String? = null,
        val imageUrl: String? = null,
        val streamUrl: String,
        val positionMs: Long = 0L,
        val durationMs: Long = 0L,
        val updatedAtMs: Long = 0L,
        val watched: Boolean = false
    ) {
        fun toModel(): WatchHistoryItem? {
            val parsedKind = runCatching { WatchHistoryKind.valueOf(kind) }.getOrNull() ?: return null
            return WatchHistoryItem(
                key = key,
                kind = parsedKind,
                mediaId = mediaId,
                seriesId = seriesId,
                title = title,
                subtitle = subtitle,
                imageUrl = imageUrl,
                streamUrl = streamUrl,
                positionMs = positionMs,
                durationMs = durationMs,
                updatedAtMs = updatedAtMs,
                watched = watched
            )
        }

        companion object {
            fun fromModel(item: WatchHistoryItem) = WatchHistoryDto(
                key = item.key,
                kind = item.kind.name,
                mediaId = item.mediaId,
                seriesId = item.seriesId,
                title = item.title,
                subtitle = item.subtitle,
                imageUrl = item.imageUrl,
                streamUrl = item.streamUrl,
                positionMs = item.positionMs,
                durationMs = item.durationMs,
                updatedAtMs = item.updatedAtMs,
                watched = item.watched
            )
        }
    }
}
