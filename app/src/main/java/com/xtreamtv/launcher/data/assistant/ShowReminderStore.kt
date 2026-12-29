package com.xtreamtv.launcher.data.assistant

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

class ShowReminderStore(
    private val storageFile: File? = null,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }
    private val _reminders = MutableStateFlow(loadFromDisk())
    val reminders: StateFlow<List<ShowReminder>> = _reminders.asStateFlow()

    fun addReminder(
        streamId: String,
        channelName: String,
        showTitle: String,
        startTimeMs: Long,
        leadMinutes: Int = 2
    ): ShowReminder = synchronized(lock) {
        val cleanTitle = showTitle.trim().ifBlank { "Upcoming Show" }
        val cleanChannel = channelName.trim().ifBlank { streamId }
        val safeLead = leadMinutes.coerceIn(0, 120)
        val reminder = ShowReminder(
            id = UUID.randomUUID().toString().take(8),
            streamId = streamId.trim(),
            channelName = cleanChannel,
            showTitle = cleanTitle,
            startTimeMs = startTimeMs,
            leadMinutes = safeLead,
            fired = false
        )
        val updated = (_reminders.value + reminder)
            .filter { it.startTimeMs >= nowMsProvider() - EXPIRED_GRACE_MS }
            .sortedBy { it.startTimeMs }
        persist(updated)
        reminder
    }

    fun removeReminder(id: String): ShowReminder? = synchronized(lock) {
        val target = _reminders.value.firstOrNull { it.id == id } ?: return null
        persist(_reminders.value.filterNot { it.id == id })
        target
    }

    fun removeMatching(id: String = "", showTitle: String = ""): ShowReminder? = synchronized(lock) {
        val cleanId = id.trim()
        val cleanTitle = showTitle.trim().lowercase()
        val target = when {
            cleanId.isNotEmpty() -> _reminders.value.firstOrNull { it.id == cleanId }
            cleanTitle.isNotEmpty() -> _reminders.value.firstOrNull {
                it.showTitle.lowercase().contains(cleanTitle) || it.channelName.lowercase().contains(cleanTitle)
            }
            else -> null
        } ?: return null
        persist(_reminders.value.filterNot { it.id == target.id })
        target
    }

    fun markFired(id: String): ShowReminder? = synchronized(lock) {
        var matched: ShowReminder? = null
        val updated = _reminders.value.map { item ->
            if (item.id == id) {
                item.copy(fired = true).also { matched = it }
            } else {
                item
            }
        }
        if (matched != null) {
            persist(updated)
        }
        matched
    }

    fun dueReminders(nowMs: Long = nowMsProvider()): List<ShowReminder> = synchronized(lock) {
        val kept = _reminders.value.filter { it.startTimeMs >= nowMs - EXPIRED_GRACE_MS }
        if (kept.size != _reminders.value.size) {
            persist(kept)
        }
        kept.filter { !it.fired && nowMs >= it.triggerTimeMs }
    }

    fun listActive(nowMs: Long = nowMsProvider()): List<ShowReminder> = synchronized(lock) {
        _reminders.value
            .filter { it.startTimeMs >= nowMs - EXPIRED_GRACE_MS }
            .sortedBy { it.startTimeMs }
    }

    private fun loadFromDisk(): List<ShowReminder> {
        val file = storageFile ?: return emptyList()
        if (!file.exists()) return emptyList()
        return runCatching {
            val raw = file.readText()
            if (raw.isBlank()) emptyList()
            else json.decodeFromString<List<ShowReminder>>(raw)
                .filter { it.startTimeMs >= nowMsProvider() - EXPIRED_GRACE_MS }
                .sortedBy { it.startTimeMs }
        }.getOrDefault(emptyList())
    }

    private fun persist(list: List<ShowReminder>) {
        _reminders.value = list
        val file = storageFile ?: return
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(list))
            if (file.exists()) file.delete()
            tmp.renameTo(file)
        }
    }

    companion object {
        private const val EXPIRED_GRACE_MS = 2 * 60 * 60_000L // keep for 2h past start
    }
}
