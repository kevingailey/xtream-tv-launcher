package com.xtreamtv.launcher.data.assistant

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.util.UUID

@Serializable
data class RecordedToolCall(
    val name: String,
    val argumentsJson: String
)

@Serializable
data class VoiceFeedbackEntry(
    val id: String,
    val timestampMs: Long,
    val userText: String,
    val assistantReply: String,
    val toolCalls: List<RecordedToolCall> = emptyList(),
    val source: String = "remote_api",
    val contextLine: String = "",
    val rating: String = "unrated", // "unrated", "good", "corrected"
    val correctedTool: String = "",
    val correctedArgsJson: String = "",
    val correctedReply: String = ""
)

data class FeedbackCounts(
    val total: Int,
    val good: Int,
    val corrected: Int
)

/**
 * Local-only ring store recording assistant turns + optional 👍/correction labels so real
 * living-room phrasing can be exported as `real_examples.jsonl` for Colab LFM2 fine-tuning.
 */
class VoiceFeedbackStore(private val storageFile: File?) {
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }
    private val entries = mutableListOf<VoiceFeedbackEntry>()

    init {
        loadFromDisk()
    }

    fun recordTurn(
        userText: String,
        assistantReply: String,
        toolCalls: List<RecordedToolCall>,
        source: String,
        contextLine: String = "",
        timestampMs: Long = System.currentTimeMillis()
    ): VoiceFeedbackEntry = synchronized(lock) {
        val entry = VoiceFeedbackEntry(
            id = UUID.randomUUID().toString().take(8),
            timestampMs = timestampMs,
            userText = userText.trim(),
            assistantReply = assistantReply.trim(),
            toolCalls = toolCalls,
            source = source,
            contextLine = contextLine.trim()
        )
        entries.add(entry)
        while (entries.size > MAX_ENTRIES) {
            entries.removeAt(0)
        }
        persistLocked()
        entry
    }

    fun rateEntry(
        id: String,
        rating: String,
        correctedTool: String = "",
        correctedArgsJson: String = "",
        correctedReply: String = ""
    ): Result<VoiceFeedbackEntry> = synchronized(lock) {
        val cleanRating = rating.trim().lowercase()
        if (cleanRating !in setOf("good", "corrected", "unrated")) {
            return Result.failure(IllegalArgumentException("Rating must be 'good', 'corrected', or 'unrated'"))
        }
        val cleanArgs = correctedArgsJson.trim()
        if (cleanArgs.isNotEmpty()) {
            runCatching { json.parseToJsonElement(cleanArgs).jsonObject }.getOrElse {
                return Result.failure(IllegalArgumentException("correctedArgsJson must be a valid JSON object"))
            }
        }
        val idx = entries.indexOfFirst { it.id == id.trim() }
        if (idx < 0) {
            return Result.failure(NoSuchElementException("Feedback entry '$id' not found"))
        }
        val updated = entries[idx].copy(
            rating = cleanRating,
            correctedTool = correctedTool.trim(),
            correctedArgsJson = cleanArgs.ifBlank { "{}" },
            correctedReply = correctedReply.trim()
        )
        entries[idx] = updated
        persistLocked()
        Result.success(updated)
    }

    fun listEntries(limit: Int = 100): List<VoiceFeedbackEntry> = synchronized(lock) {
        entries.asReversed().take(limit.coerceIn(1, MAX_ENTRIES))
    }

    fun counts(): FeedbackCounts = synchronized(lock) {
        FeedbackCounts(
            total = entries.size,
            good = entries.count { it.rating == "good" },
            corrected = entries.count { it.rating == "corrected" }
        )
    }

    fun exportTrainingJsonl(toolsSchema: JsonArray): String = synchronized(lock) {
        val rated = entries.filter { it.rating == "good" || it.rating == "corrected" }
        if (rated.isEmpty()) return ""
        val sb = StringBuilder()
        rated.forEach { entry ->
            val sysContent = buildString {
                append(STATIC_TRAINING_PROMPT)
                if (entry.contextLine.isNotBlank()) {
                    append("\n\nContext:\n")
                    append(entry.contextLine)
                }
            }
            val effectiveTools: List<RecordedToolCall> = if (entry.rating == "corrected" && entry.correctedTool.isNotBlank()) {
                listOf(RecordedToolCall(entry.correctedTool, entry.correctedArgsJson.ifBlank { "{}" }))
            } else {
                entry.toolCalls
            }
            val assistantMsg = buildJsonObject {
                put("role", "assistant")
                if (effectiveTools.isNotEmpty()) {
                    put("content", "")
                    put("tool_calls", buildJsonArray {
                        effectiveTools.forEachIndexed { i, tc ->
                            add(buildJsonObject {
                                put("id", "call_$i")
                                put("type", "function")
                                put("function", buildJsonObject {
                                    put("name", tc.name)
                                    put("arguments", tc.argumentsJson.ifBlank { "{}" })
                                })
                            })
                        }
                    })
                } else {
                    val reply = entry.correctedReply.ifBlank { entry.assistantReply }
                    put("content", reply)
                }
            }
            val record = buildJsonObject {
                put("messages", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "system")
                        put("content", sysContent)
                    })
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", entry.userText)
                    })
                    add(assistantMsg)
                })
                put("tools", toolsSchema)
                put("meta", buildJsonObject {
                    put("category", "real_feedback")
                    put("rating", entry.rating)
                    put("source", entry.source)
                })
            }
            sb.appendLine(record.toString())
        }
        sb.toString()
    }

    fun clear() = synchronized(lock) {
        entries.clear()
        persistLocked()
    }

    private fun loadFromDisk() {
        val file = storageFile ?: return
        if (!file.exists()) return
        runCatching {
            val loaded = json.decodeFromString<List<VoiceFeedbackEntry>>(file.readText())
            synchronized(lock) {
                entries.clear()
                entries.addAll(loaded.takeLast(MAX_ENTRIES))
            }
        }
    }

    private fun persistLocked() {
        val file = storageFile ?: return
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(entries))
            tmp.renameTo(file)
        }
    }

    companion object {
        const val MAX_ENTRIES = 500
        private const val STATIC_TRAINING_PROMPT =
            "You are a concise living-room TV voice assistant inside an Android TV IPTV launcher. " +
                "Use the provided tools to control channels, guide, reminders, sports scores/stats/recaps, " +
                "pinned score bugs, routines, VOD, playback/volume, sleep timer, AI captions, HDMI-CEC power, " +
                "apps, deep links, shortcuts, and tailnet TVs. " +
                "Keep replies short (1-2 sentences) for TV display and speech."
    }
}
