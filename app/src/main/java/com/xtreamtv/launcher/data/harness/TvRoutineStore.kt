package com.xtreamtv.launcher.data.harness

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class RoutineStep(
    val action: String,
    val arg: String = "",
    val intArg: Int = 0,
    val boolArg: Boolean = false
)

@Serializable
data class TvRoutine(
    val id: String,
    val name: String,
    val description: String = "",
    val steps: List<RoutineStep>,
    val builtIn: Boolean = false
)

data class RoutineRunResult(
    val ok: Boolean,
    val routineId: String,
    val routineName: String,
    val stepSummaries: List<String>,
    val message: String
)

class TvRoutineStore(private val storageFile: File?) {

    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }
    private val customRoutines = mutableListOf<TvRoutine>()

    init {
        loadFromDisk()
    }

    fun listCustom(): List<TvRoutine> = synchronized(lock) { customRoutines.toList() }

    fun listAll(): List<TvRoutine> = synchronized(lock) {
        val merged = LinkedHashMap<String, TvRoutine>()
        defaultRoutines().forEach { merged[it.id] = it }
        customRoutines.forEach { merged[it.id] = it }
        merged.values.toList()
    }

    fun findMatching(query: String): TvRoutine? = synchronized(lock) {
        val q = query.trim().lowercase()
        if (q.isBlank()) return null
        val all = listAll()
        all.firstOrNull { it.id.equals(q, ignoreCase = true) }
            ?: all.firstOrNull { it.name.equals(q, ignoreCase = true) }
            ?: all.firstOrNull { it.name.lowercase().startsWith(q) }
            ?: all.firstOrNull { it.name.lowercase().contains(q) }
    }

    fun upsertCustom(
        name: String,
        description: String = "",
        steps: List<RoutineStep>,
        id: String? = null
    ): Result<TvRoutine> = synchronized(lock) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("Routine name is required"))
        }
        val cleanSteps = steps.mapNotNull { step ->
            val act = step.action.trim().lowercase()
            if (act !in VALID_ACTIONS) null else step.copy(action = act, arg = step.arg.trim())
        }
        if (cleanSteps.isEmpty()) {
            return Result.failure(IllegalArgumentException("Routine must include at least one valid step"))
        }
        val slug = id?.trim()?.takeIf { it.isNotBlank() }
            ?: ("custom_" + cleanName.lowercase().replace(Regex("""[^a-z0-9]+"""), "_").trim('_').ifBlank { "routine" })
        val routine = TvRoutine(
            id = slug,
            name = cleanName,
            description = description.trim(),
            steps = cleanSteps,
            builtIn = false
        )
        customRoutines.removeAll { it.id == routine.id }
        customRoutines.add(routine)
        persistLocked()
        Result.success(routine)
    }

    fun deleteCustom(id: String): Boolean = synchronized(lock) {
        val cleanId = id.trim()
        val removed = customRoutines.removeAll { it.id == cleanId }
        if (removed) persistLocked()
        removed
    }

    private fun loadFromDisk() {
        val file = storageFile ?: return
        if (!file.exists()) return
        runCatching {
            val loaded = json.decodeFromString<List<TvRoutine>>(file.readText())
            synchronized(lock) {
                customRoutines.clear()
                customRoutines.addAll(loaded.filter { !it.builtIn && it.name.isNotBlank() && it.steps.isNotEmpty() })
            }
        }
    }

    private fun persistLocked() {
        val file = storageFile ?: return
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(customRoutines))
            tmp.renameTo(file)
        }
    }

    companion object {
        val VALID_ACTIONS: Set<String> = setOf(
            "wake_tv",
            "sleep_tv",
            "tune_channel",
            "tune_best_sports",
            "ai_cc",
            "sleep_timer",
            "volume_up",
            "volume_down",
            "mute",
            "launch_app",
            "run_shortcut",
            "smart_audio",
            "call_webhook"
        )

        fun defaultRoutines(): List<TvRoutine> = listOf(
            TvRoutine(
                id = "bedtime",
                name = "Bedtime",
                description = "Tune favorite/last channel, enable AI CC, Night Mode audio, and 45-min sleep timer",
                steps = listOf(
                    RoutineStep(action = "tune_channel", arg = ""),
                    RoutineStep(action = "ai_cc", boolArg = true),
                    RoutineStep(action = "smart_audio", arg = "NIGHT_MODE"),
                    RoutineStep(action = "sleep_timer", intArg = 45)
                ),
                builtIn = true
            ),
            TvRoutine(
                id = "game_night",
                name = "Game Night",
                description = "Wake TV via HDMI-CEC and jump to the best live sports game",
                steps = listOf(
                    RoutineStep(action = "wake_tv"),
                    RoutineStep(action = "tune_best_sports")
                ),
                builtIn = true
            ),
            TvRoutine(
                id = "morning",
                name = "Morning Mode",
                description = "Wake TV, turn AI CC off, and tune news/favorite channel",
                steps = listOf(
                    RoutineStep(action = "wake_tv"),
                    RoutineStep(action = "ai_cc", boolArg = false),
                    RoutineStep(action = "tune_channel", arg = "news")
                ),
                builtIn = true
            ),
            TvRoutine(
                id = "quiet",
                name = "Quiet Mode",
                description = "Switch to Night Mode DRC audio and turn on AI closed captions",
                steps = listOf(
                    RoutineStep(action = "smart_audio", arg = "NIGHT_MODE"),
                    RoutineStep(action = "ai_cc", boolArg = true)
                ),
                builtIn = true
            )
        )
    }
}
