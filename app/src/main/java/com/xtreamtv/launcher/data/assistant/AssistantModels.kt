package com.xtreamtv.launcher.data.assistant

import kotlinx.serialization.Serializable

@Serializable
data class ShowReminder(
    val id: String,
    val streamId: String,
    val channelName: String,
    val showTitle: String,
    val startTimeMs: Long,
    val leadMinutes: Int = 2,
    val fired: Boolean = false
) {
    val triggerTimeMs: Long
        get() = (startTimeMs - leadMinutes.coerceAtLeast(0) * 60_000L).coerceAtLeast(0L)
}

data class AssistantTurn(
    val role: String,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val actions: List<AssistantActionResult> = emptyList()
)

data class AssistantActionResult(
    val tool: String,
    val summary: String
)

data class AssistantReply(
    val transcript: String,
    val reply: String,
    val actions: List<AssistantActionResult> = emptyList(),
    val audioMp3: ByteArray? = null,
    val audioMimeType: String = "audio/mpeg",
    val error: String? = null,
    val routingSource: String = "",
    val routingReason: String = ""
)

enum class AssistantPhase {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    ERROR
}

data class AssistantUiState(
    val phase: AssistantPhase = AssistantPhase.IDLE,
    val micLevel: Float = 0f,
    val lastTranscript: String = "",
    val lastReply: String = "",
    val errorMessage: String? = null,
    val history: List<AssistantTurn> = emptyList(),
    val availableModels: List<String> = emptyList(),
    val isLoadingModels: Boolean = false,
    val localTtsState: LocalTtsState = LocalTtsState.NotDownloaded,
    val localLlmState: LocalLlmState = LocalLlmState.NotDownloaded
)
