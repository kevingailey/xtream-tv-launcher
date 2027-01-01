package com.xtreamtv.launcher.data.assistant

import com.xtreamtv.launcher.data.harness.CatchMeUpResult
import com.xtreamtv.launcher.data.harness.DeepLinkLaunchResult
import com.xtreamtv.launcher.data.harness.DeepLinkShortcut
import com.xtreamtv.launcher.data.harness.GameStatsSummary
import com.xtreamtv.launcher.data.harness.RoutineRunResult
import com.xtreamtv.launcher.data.harness.SoulProfile
import com.xtreamtv.launcher.data.harness.SportsMatchSuggestion
import com.xtreamtv.launcher.data.harness.TvRoutine
import com.xtreamtv.launcher.data.harness.TvWebhook
import com.xtreamtv.launcher.data.harness.WebLookupResult
import com.xtreamtv.launcher.data.harness.WebhookExecutionResult
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.TailscaleTvPeer
import com.xtreamtv.launcher.data.model.TvAppInfo
import com.xtreamtv.launcher.data.model.VodMovie
import com.xtreamtv.launcher.data.model.VodSeries
import com.xtreamtv.launcher.data.model.WatchHistoryItem
import com.xtreamtv.launcher.data.web.RemoteNowPlaying
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AssistantHarness(
    private val client: OpenAiAssistantClient,
    private val reminderStore: ShowReminderStore,
    private val settingsProvider: () -> LauncherSettings,
    private val channelsProvider: () -> List<LiveChannel>,
    private val hydrateChannels: suspend (List<LiveChannel>) -> List<LiveChannel>,
    private val nowPlayingProvider: () -> RemoteNowPlaying,
    private val onTuneChannel: (LiveChannel) -> Unit,
    private val onToggleAiCc: ((Boolean) -> Unit)? = null,
    private val onTvPower: (suspend (action: String) -> Result<String>)? = null,
    private val onListApps: (() -> List<TvAppInfo>)? = null,
    private val onLaunchApp: (suspend (query: String) -> DeepLinkLaunchResult)? = null,
    private val onOpenDeepLink: (suspend (uri: String, packageName: String) -> DeepLinkLaunchResult)? = null,
    private val onListShortcuts: (() -> List<DeepLinkShortcut>)? = null,
    private val onRunShortcut: (suspend (query: String, param: String) -> DeepLinkLaunchResult)? = null,
    private val onListTvPeers: (() -> List<TailscaleTvPeer>)? = null,
    private val onControlTvPeer: (suspend (tvQuery: String, action: String, arg: String) -> Result<String>)? = null,
    private val onPlaybackControl: ((action: String, steps: Int) -> Result<String>)? = null,
    private val onRestartShow: ((channelQuery: String) -> Result<String>)? = null,
    private val onSleepTimer: (suspend (action: String, minutes: Int?, whenShowEnds: Boolean) -> Result<String>)? = null,
    private val onPreviousChannel: (() -> Result<String>)? = null,
    private val onToggleFavorite: ((channelQuery: String) -> Result<String>)? = null,
    private val vodMoviesProvider: () -> List<VodMovie> = { emptyList() },
    private val vodSeriesProvider: () -> List<VodSeries> = { emptyList() },
    private val continueWatchingProvider: () -> List<WatchHistoryItem> = { emptyList() },
    private val onPlayVod: ((kind: String, idOrQuery: String, resumeLatest: Boolean) -> Result<String>)? = null,
    private val onFindLiveSports: (suspend (league: String, team: String, liveOnly: Boolean) -> List<SportsMatchSuggestion>)? = null,
    private val onGetGameStats: (suspend (query: String, league: String, eventId: String) -> GameStatsSummary?)? = null,
    private val onCatchMeUp: (suspend (query: String, minutes: Int) -> CatchMeUpResult)? = null,
    private val onGetRecentCaptions: ((seconds: Int) -> Pair<Boolean, String>)? = null,
    private val onListRoutines: (() -> List<TvRoutine>)? = null,
    private val onRunRoutine: (suspend (query: String) -> RoutineRunResult)? = null,
    private val onPinGameScore: (suspend (query: String, action: String) -> Result<String>)? = null,
    private val onSeekRelative: ((deltaSeconds: Int) -> Result<String>)? = null,
    private val onJumpToMoment: ((action: String, query: String) -> Result<String>)? = null,
    private val onPlayerSettings: (suspend (
        audioProfile: String?,
        nativeCc: Boolean?,
        captionSize: String?,
        captionColor: String?,
        captionPosition: String?,
        audioLang: String?,
        subtitleLang: String?
    ) -> Result<String>)? = null,
    private val onTvIntelligence: (suspend (mode: String, mood: String, openUi: Boolean) -> Result<JsonObject>)? = null,
    private val onDeviceNetwork: (suspend (action: String, arg: String) -> Result<JsonObject>)? = null,
    private val onPlayInApp: (suspend (app: String, query: String, mode: String) -> DeepLinkLaunchResult)? = null,
    private val onWatchAutomation: (suspend (
        action: String,
        ruleId: String,
        name: String,
        triggerType: String,
        cronExpr: String,
        intervalMinutes: Int?,
        teamOrLeague: String,
        pointMargin: Int?,
        actionType: String,
        actionArg: String,
        oneShot: Boolean?
    ) -> Result<JsonObject>)? = null,
    private val onListWebhooks: (() -> List<TvWebhook>)? = null,
    private val onCallWebhook: (suspend (name: String, payload: String) -> WebhookExecutionResult)? = null,
    private val onWebLookup: (suspend (query: String, kind: String) -> WebLookupResult)? = null,
    private val soulProfileProvider: (() -> SoulProfile)? = null,
    private val onUpdateSoul: ((section: String, entry: String, mode: String) -> Result<String>)? = null,
    private val ambientContextProvider: (() -> String)? = null,
    private val onRecallHistory: ((kind: String, query: String, minutes: Int) -> Result<JsonObject>)? = null,
    private val isLocalVisionReadyProvider: () -> Boolean = { false },
    private val isLocalLlmReadyProvider: () -> Boolean = { true },
    private val isLocalLlmWarmProvider: () -> Boolean = { false },
    private val system1Router: System1Router = System1Router,
    private val onCaptureLocalVisionFrame: (suspend () -> String?)? = null,
    private val onGetRecentVisionFrames: ((maxFrames: Int, lookbackQuery: Boolean) -> List<Pair<String, String>>)? = null,
    private val enableLocalFastPath: Boolean = true,
    private val onLocalTts: (suspend (text: String) -> Result<ByteArray>)? = null,
    private val onSystemTts: (suspend (text: String, voice: String) -> Result<ByteArray>)? = null,
    private val onLocalStt: (suspend (audioBytes: ByteArray, mimeType: String) -> Result<String>)? = null,
    private val onLocalChatCompletion: (suspend (messages: JsonArray, tools: JsonArray) -> Result<ChatCompletionChoice>)? = null,
    private val onLocalSubagentCompletion: (suspend (messages: JsonArray, maxTokens: Int) -> Result<ChatCompletionChoice>)? = null,
    private val onCaptureScreenFrame: (suspend () -> String?)? = null,
    private val onRecordFeedback: ((userText: String, reply: String, toolCalls: List<RecordedToolCall>, source: String, contextLine: String) -> Unit)? = null,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val historyLock = Any()
    private val history = ArrayDeque<AssistantTurn>()
    private val cachedToolsSchema: JsonArray by lazy { buildToolsSchema() }

    fun currentHistory(): List<AssistantTurn> = synchronized(historyLock) { history.toList() }

    fun clearHistory() = synchronized(historyLock) { history.clear() }

    fun toolsSchema(): JsonArray = cachedToolsSchema

    suspend fun handleAudioTurn(
        audioBytes: ByteArray,
        filename: String = "voice.wav",
        mimeType: String = "audio/wav",
        synthesizeTts: Boolean = true
    ): AssistantReply {
        val settings = settingsProvider()
        val sttResult = when {
            settings.assistantSttModel.equals(SYSTEM_MODEL_ID, ignoreCase = true) -> {
                Result.failure(
                    IllegalStateException(
                        "Android system STT runs directly from the TV mic — use 'on-device' or an OpenAI STT model for uploaded audio."
                    )
                )
            }
            settings.assistantSttModel.equals(LocalTtsManager.LOCAL_MODEL_ID, ignoreCase = true) && onLocalStt != null -> {
                onLocalStt.invoke(audioBytes, mimeType)
            }
            else -> {
                client.transcribeAudio(
                    baseUrl = settings.assistantBaseUrl,
                    apiKey = settings.assistantApiKey,
                    model = settings.assistantSttModel,
                    audioBytes = audioBytes,
                    filename = filename,
                    mimeType = mimeType
                )
            }
        }
        val transcript = sttResult.getOrElse { err ->
            return AssistantReply(
                transcript = "",
                reply = "Sorry, speech transcription failed: ${err.message}",
                error = err.message
            )
        }
        if (transcript.isBlank()) {
            return AssistantReply(
                transcript = "",
                reply = "I didn't catch that. Try speaking again.",
                error = "Empty transcript"
            )
        }
        return handleTextTurn(transcript, synthesizeTts = synthesizeTts)
    }

    suspend fun handleTextTurn(
        userText: String,
        synthesizeTts: Boolean = true,
        includeScreen: Boolean = false
    ): AssistantReply {
        val cleanInput = userText.trim()
        if (cleanInput.isBlank()) {
            return AssistantReply(transcript = "", reply = "Please ask a question or give a command.", error = "Blank input")
        }

        val settings = settingsProvider()
        val baseUrl = settings.assistantBaseUrl
        val apiKey = settings.assistantApiKey
        val chatModel = settings.assistantChatModel
        val wantsVisualLookback = com.xtreamtv.launcher.data.player.VideoFrameGrabber.isRecentVisualLookbackQuery(cleanInput)
        val wantsVision = includeScreen ||
            com.xtreamtv.launcher.data.player.VideoFrameGrabber.isVisualIntentQuery(cleanInput) ||
            wantsVisualLookback
        val effectiveChatModel = if (wantsVision && settings.assistantVisionModel.isNotBlank()) {
            settings.assistantVisionModel.trim()
        } else {
            chatModel
        }
        val explicitLocal = effectiveChatModel.equals(LocalLlmManager.LOCAL_MODEL_ID, ignoreCase = true)
        val cloudReady = !explicitLocal && effectiveChatModel.isNotBlank() &&
            (apiKey.isNotBlank() || isLocalOrPrivateEndpoint(baseUrl))
        val localReady = onLocalChatCompletion != null && isLocalLlmReadyProvider()
        val nowMs = nowMsProvider()
        val nowPlaying = nowPlayingProvider()
        val wantsVisionSupplement = !wantsVision && isLocalVisionReadyProvider() && nowPlaying.isPlaying &&
            com.xtreamtv.launcher.data.player.VideoFrameGrabber.isScreenContextSupplementalQuery(cleanInput)

        // Tier-0: Deterministic <50 ms direct app API execution (zero LLM overhead)
        if (enableLocalFastPath && !wantsVision) {
            val fastMatch = LocalVoiceIntentRouter.match(
                rawInput = cleanInput,
                channels = channelsProvider(),
                apps = onListApps?.invoke().orEmpty(),
                routines = onListRoutines?.invoke().orEmpty(),
                webhooks = onListWebhooks?.invoke().orEmpty()
            )
            if (fastMatch != null) {
                val (_, fastSummary) = executeTool(
                    ChatToolCall("local_fast", fastMatch.toolName, fastMatch.argumentsJson),
                    useLocalLlm = true
                )
                if (fastSummary != null) {
                    val replyText = fastSummary.trimEnd('.') + "."
                    val actionResult = AssistantActionResult(tool = fastMatch.toolName, summary = fastSummary)
                    synchronized(historyLock) {
                        history.addLast(AssistantTurn("user", cleanInput, nowMs))
                        history.addLast(AssistantTurn("assistant", replyText, nowMsProvider(), actions = listOf(actionResult)))
                        while (history.size > MAX_HISTORY_TURNS) {
                            history.removeFirst()
                        }
                    }
                    if (settings.assistantFeedbackLogging) {
                        val ctxLine = if (nowPlaying.isPlaying) {
                            "Currently playing: ${nowPlaying.title} (${nowPlaying.subtitle})."
                        } else {
                            "Current screen: ${nowPlaying.screen}."
                        }
                        onRecordFeedback?.invoke(
                            cleanInput,
                            replyText,
                            listOf(RecordedToolCall(fastMatch.toolName, fastMatch.argumentsJson)),
                            "local_fast",
                            ctxLine
                        )
                    }
                    val audioResult: Pair<ByteArray?, String> = if (synthesizeTts) {
                        synthesizeReplyAudio(replyText)
                    } else {
                        null to "audio/mpeg"
                    }
                    return AssistantReply(
                        transcript = cleanInput,
                        reply = replyText,
                        actions = listOf(actionResult),
                        audioMp3 = audioResult.first,
                        audioMimeType = audioResult.second,
                        routingSource = "local_fast",
                        routingReason = "instant_app_command"
                    )
                }
            }
        }

        val preliminaryShortlist = if (settings.assistantSmartRouting && !explicitLocal) {
            LocalToolShortlister.selectToolNames(cleanInput)
        } else {
            null
        }
        val routingDecision: System1RoutingDecision? = if (settings.assistantSmartRouting && !explicitLocal) {
            val histDepth = synchronized(historyLock) { history.size }
            val hasLongTranscript = (nowPlaying.aiCcListening || nowPlaying.aiCcEnabled) &&
                Regex("""(?i)\b(?:last\s+\d+\s*(?:min|minute)|summarize|recap|main\s+arguments)\b""").containsMatchIn(cleanInput)
            val features = system1Router.extractFeatures(
                query = cleanInput,
                shortlistedToolCount = preliminaryShortlist?.size ?: 14,
                isVisualQuery = wantsVision,
                isMultiFrameLookback = wantsVisualLookback,
                historyDepth = histDepth,
                hasLongTranscriptContext = hasLongTranscript,
                isLocalServerWarm = isLocalLlmWarmProvider()
            )
            system1Router.decide(
                query = cleanInput,
                features = features,
                localReady = localReady,
                cloudReady = cloudReady
            )
        } else {
            null
        }
        var useLocalLlm = if (routingDecision != null) {
            routingDecision.target == RoutingTarget.LOCAL_LFM
        } else {
            explicitLocal
        }
        val localVisionReady = useLocalLlm && isLocalVisionReadyProvider()
        val wantsLocalSupplementalVision = localVisionReady && (nowPlaying.isPlaying || wantsVisualLookback) && (
            wantsVision || com.xtreamtv.launcher.data.player.VideoFrameGrabber.isScreenContextSupplementalQuery(cleanInput)
        )

        val activeToolNames: Set<String>? = if (useLocalLlm) {
            preliminaryShortlist ?: LocalToolShortlister.selectToolNames(cleanInput)
        } else {
            null
        }
        val conversation = mutableListOf<JsonObject>()
        conversation.add(
            buildJsonObject {
                put("role", "system")
                put(
                    "content",
                    buildSystemPrompt(
                        nowMs = nowMs,
                        nowPlaying = nowPlaying,
                        useLocalLlm = useLocalLlm,
                        activeToolNames = activeToolNames
                    )
                )
            }
        )
        synchronized(historyLock) {
            val maxHist = if (useLocalLlm) LOCAL_HISTORY_TURNS else MAX_HISTORY_TURNS
            history.takeLast(maxHist).forEach { turn ->
                val text = if (useLocalLlm && turn.text.length > LOCAL_HISTORY_TURN_MAX_CHARS) {
                    turn.text.take(LOCAL_HISTORY_TURN_MAX_CHARS - 1).trimEnd() + "…"
                } else {
                    turn.text
                }
                conversation.add(
                    buildJsonObject {
                        put("role", turn.role)
                        put("content", text)
                    }
                )
            }
        }
        val recentFramesProvider = onGetRecentVisionFrames
        val lookbackFrames: List<Pair<String, String>> = if (wantsVisualLookback && recentFramesProvider != null) {
            when {
                !useLocalLlm -> runCatching { recentFramesProvider.invoke(3, true) }.getOrDefault(emptyList())
                localVisionReady -> runCatching { recentFramesProvider.invoke(1, true) }.getOrDefault(emptyList())
                else -> emptyList()
            }
        } else {
            emptyList()
        }
        val rawPromptText: String
        val rawAttachedFrameUrls: List<String>
        if (lookbackFrames.isNotEmpty()) {
            val labels = lookbackFrames.joinToString(", ") { it.first }
            rawPromptText = "[Recent TV frames: $labels] $cleanInput"
            rawAttachedFrameUrls = lookbackFrames.map { it.second }
        } else {
            val singleFrameUrl = when {
                wantsVision && !useLocalLlm -> runCatching { onCaptureScreenFrame?.invoke() }.getOrNull()
                wantsLocalSupplementalVision -> runCatching { (onCaptureLocalVisionFrame ?: onCaptureScreenFrame)?.invoke() }.getOrNull()
                else -> null
            }
            rawPromptText = cleanInput
            rawAttachedFrameUrls = if (singleFrameUrl.isNullOrBlank()) emptyList() else listOf(singleFrameUrl)
        }

        // Subagent #1: Local Vision-to-Text specialist (0 tools, isolated ~180-tok call -> pure text summary)
        val userPromptText: String
        val attachedFrameUrls: List<String>
        val subagentHandler = onLocalSubagentCompletion
        val rawUserWithCtx = if (useLocalLlm) {
            val volatileCtx = buildLocalVolatileContext(nowMs, nowPlaying, activeToolNames)
            if (volatileCtx.isNotBlank()) "[$volatileCtx]\n$rawPromptText" else rawPromptText
        } else {
            rawPromptText
        }
        if (useLocalLlm && rawAttachedFrameUrls.isNotEmpty() && subagentHandler != null) {
            val screenDesc = runLocalVisionSubagent(
                subagent = subagentHandler,
                frameDataUrl = rawAttachedFrameUrls.first(),
                userQuestion = cleanInput
            )
            if (!screenDesc.isNullOrBlank()) {
                val frameLabel = lookbackFrames.firstOrNull()?.first
                val tag = if (!frameLabel.isNullOrBlank()) "[Screen ($frameLabel): $screenDesc]" else "[Screen: $screenDesc]"
                val volatileCtx = buildLocalVolatileContext(nowMs, nowPlaying, activeToolNames)
                userPromptText = if (volatileCtx.isNotBlank()) "$tag [$volatileCtx]\n$cleanInput" else "$tag $cleanInput"
                attachedFrameUrls = emptyList()
            } else {
                userPromptText = rawUserWithCtx
                attachedFrameUrls = rawAttachedFrameUrls
            }
        } else {
            userPromptText = rawUserWithCtx
            attachedFrameUrls = rawAttachedFrameUrls
        }
        val userMessageIdx = conversation.size
        conversation.add(
            OpenAiAssistantClient.buildUserMessage(userPromptText, attachedFrameUrls, detail = "low")
        )

        val tools = if (useLocalLlm && activeToolNames != null) {
            LocalToolShortlister.compactToolsSchema(
                LocalToolShortlister.filterToolsSchema(cachedToolsSchema, activeToolNames)
            )
        } else {
            cachedToolsSchema
        }
        val maxRoundsInit = if (useLocalLlm) MAX_LOCAL_TOOL_ROUNDS else MAX_TOOL_ROUNDS
        var maxRounds = maxRoundsInit
        val actions = mutableListOf<AssistantActionResult>()
        val recordedCalls = mutableListOf<RecordedToolCall>()
        var finalReply: String? = null
        var activeModel = effectiveChatModel
        var triedVisionFallback = false
        var triedCloudToLocalFailover = false
        var triedLocalToCloudFailover = false
        var activeTools = tools

        var round = 0
        while (round < maxRounds) {
            var result = if (useLocalLlm) {
                val localHandler = onLocalChatCompletion
                if (localHandler == null) {
                    Result.failure(
                        IllegalStateException("On-device LLM is not configured. Download LFM2.5-VL-450M in Settings → Voice Assistant.")
                    )
                } else {
                    enforceLocalContextBudget(
                        conversation = conversation,
                        tools = activeTools,
                        hasImage = attachedFrameUrls.isNotEmpty(),
                        maxContextTokens = LocalLlmManager.CONTEXT_SIZE
                    )
                    localHandler.invoke(JsonArray(conversation), activeTools)
                }
            } else {
                client.chatCompletion(
                    baseUrl = baseUrl,
                    apiKey = apiKey,
                    model = activeModel,
                    messages = JsonArray(conversation),
                    tools = activeTools
                )
            }
            if (!useLocalLlm && round == 0 && !triedVisionFallback && attachedFrameUrls.isNotEmpty() &&
                OpenAiAssistantClient.isUnsupportedVisionError(result.exceptionOrNull())
            ) {
                triedVisionFallback = true
                val curUserIdx = conversation.indexOfLast { it["role"]?.jsonPrimitive?.contentOrNull == "user" }
                if (curUserIdx >= 0) {
                    conversation[curUserIdx] = OpenAiAssistantClient.buildUserMessage(cleanInput)
                }
                activeModel = chatModel
                if (!activeModel.equals(LocalLlmManager.LOCAL_MODEL_ID, ignoreCase = true)) {
                    result = client.chatCompletion(
                        baseUrl = baseUrl,
                        apiKey = apiKey,
                        model = activeModel,
                        messages = JsonArray(conversation),
                        tools = activeTools
                    )
                }
            }
            // Seamless cloud-to-local failover when Smart Hybrid Routing is enabled
            if (!useLocalLlm && round == 0 && !triedCloudToLocalFailover && result.isFailure &&
                settings.assistantSmartRouting && localReady
            ) {
                val localHandler = onLocalChatCompletion
                if (localHandler != null) {
                    triedCloudToLocalFailover = true
                    useLocalLlm = true
                    maxRounds = MAX_LOCAL_TOOL_ROUNDS
                    val fallbackNames = preliminaryShortlist ?: LocalToolShortlister.selectToolNames(cleanInput)
                    activeTools = LocalToolShortlister.compactToolsSchema(
                        LocalToolShortlister.filterToolsSchema(cachedToolsSchema, fallbackNames)
                    )
                    conversation[0] = buildJsonObject {
                        put("role", "system")
                        put(
                            "content",
                            buildSystemPrompt(
                                nowMs = nowMs,
                                nowPlaying = nowPlaying,
                                useLocalLlm = true,
                                activeToolNames = fallbackNames
                            )
                        )
                    }
                    enforceLocalContextBudget(
                        conversation = conversation,
                        tools = activeTools,
                        hasImage = attachedFrameUrls.isNotEmpty(),
                        maxContextTokens = LocalLlmManager.CONTEXT_SIZE
                    )
                    result = localHandler.invoke(JsonArray(conversation), activeTools)
                }
            }
            // Seamless local-to-cloud backup failover when Smart Hybrid Routing is enabled
            else if (useLocalLlm && round == 0 && !triedLocalToCloudFailover && result.isFailure &&
                settings.assistantSmartRouting && cloudReady
            ) {
                triedLocalToCloudFailover = true
                useLocalLlm = false
                maxRounds = MAX_TOOL_ROUNDS
                activeTools = cachedToolsSchema
                conversation[0] = buildJsonObject {
                    put("role", "system")
                    put(
                        "content",
                        buildSystemPrompt(
                            nowMs = nowMs,
                            nowPlaying = nowPlaying,
                            useLocalLlm = false,
                            activeToolNames = null
                        )
                    )
                }
                val curUserIdx = conversation.indexOfLast { it["role"]?.jsonPrimitive?.contentOrNull == "user" }
                val restoredUser = OpenAiAssistantClient.buildUserMessage(
                    rawPromptText,
                    rawAttachedFrameUrls,
                    detail = "low"
                )
                if (curUserIdx >= 0) {
                    conversation[curUserIdx] = restoredUser
                } else {
                    conversation.add(restoredUser)
                }
                result = client.chatCompletion(
                    baseUrl = baseUrl,
                    apiKey = apiKey,
                    model = activeModel,
                    messages = JsonArray(conversation),
                    tools = activeTools
                )
            }
            val choice = result.getOrElse { err ->
                val prefix = if (useLocalLlm) "On-device LLM error" else "Sorry, I couldn't reach the assistant API"
                return AssistantReply(
                    transcript = cleanInput,
                    reply = "$prefix: ${err.message}",
                    actions = actions,
                    error = err.message
                )
            }

            if (choice.toolCalls.isEmpty()) {
                finalReply = choice.content?.trim().orEmpty().ifBlank { "Done." }
                break
            }

            conversation.add(choice.rawMessage)
            val roundSummaries = mutableListOf<String>()
            val roundToolOutputs = mutableListOf<Pair<String, String>>()
            var allDirectActions = true
            for (tc in choice.toolCalls) {
                recordedCalls.add(RecordedToolCall(tc.name, tc.argumentsJson))
                val (rawToolOutput, actionSummary) = executeTool(tc, useLocalLlm = useLocalLlm)
                val toolOutput = if (useLocalLlm) {
                    compactLocalToolOutput(rawToolOutput, MAX_LOCAL_TOOL_OUTPUT_CHARS)
                } else {
                    rawToolOutput
                }
                roundToolOutputs.add(tc.name to toolOutput)
                if (actionSummary != null) {
                    actions.add(AssistantActionResult(tool = tc.name, summary = actionSummary))
                    if (tc.name in DIRECT_ACTION_TOOLS) {
                        roundSummaries.add(actionSummary)
                    } else {
                        allDirectActions = false
                    }
                } else {
                    allDirectActions = false
                }
                conversation.add(
                    buildJsonObject {
                        put("role", "tool")
                        put("tool_call_id", tc.id)
                        put("content", toolOutput)
                    }
                )
            }
            if (allDirectActions && roundSummaries.isNotEmpty()) {
                finalReply = roundSummaries.joinToString(". ") { it.trimEnd('.') } + "."
                break
            }
            // Subagent #2: Zero-Tool Round-2 Synthesizer (isolated ~300-500 tok call, zero tool schemas)
            // Skip extra LLM pass if single tool already produced a concise self-contained summary.
            val singleActionSummary = if (roundToolOutputs.size == 1) actions.lastOrNull()?.summary?.trim() else null
            if (useLocalLlm && !singleActionSummary.isNullOrBlank() && singleActionSummary.length <= 160) {
                finalReply = singleActionSummary
                break
            }
            if (useLocalLlm && subagentHandler != null && roundToolOutputs.isNotEmpty()) {
                val synthReply = runLocalSynthesizerSubagent(
                    subagent = subagentHandler,
                    userQuestion = cleanInput,
                    toolOutputs = roundToolOutputs,
                    vibe = soulProfileProvider?.invoke()?.vibe.orEmpty()
                )
                if (!synthReply.isNullOrBlank()) {
                    finalReply = synthReply
                    break
                }
            }
            round++
        }

        val replyText = finalReply ?: actions.lastOrNull()?.summary ?: "Done."

        synchronized(historyLock) {
            history.addLast(AssistantTurn("user", cleanInput, nowMs))
            history.addLast(AssistantTurn("assistant", replyText, nowMsProvider(), actions = actions.toList()))
            while (history.size > MAX_HISTORY_TURNS) {
                history.removeFirst()
            }
        }

        val sourceTag = when {
            triedCloudToLocalFailover -> "system1_failover_local"
            triedLocalToCloudFailover -> "system1_failover_cloud"
            routingDecision != null -> {
                val pct = if (routingDecision.target == RoutingTarget.LOCAL_LFM) {
                    (routingDecision.pLocal * 100f).toInt()
                } else {
                    ((1f - routingDecision.pLocal) * 100f).toInt()
                }
                val tgt = if (routingDecision.target == RoutingTarget.LOCAL_LFM) "local" else "cloud"
                "system1_${tgt}($pct%)"
            }
            useLocalLlm -> "on_device_lfm2"
            else -> "remote_api"
        }
        val routingReason = when {
            triedCloudToLocalFailover -> "cloud_error_failover_local"
            triedLocalToCloudFailover -> "local_error_failover_cloud"
            routingDecision != null -> routingDecision.reason
            useLocalLlm -> "explicit_local"
            else -> if (settings.assistantSmartRouting) "smart_routing_bypassed" else "smart_routing_off"
        }

        if (settings.assistantFeedbackLogging) {
            val ctxLine = if (nowPlaying.isPlaying) {
                "Currently playing: ${nowPlaying.title} (${nowPlaying.subtitle})."
            } else {
                "Current screen: ${nowPlaying.screen}."
            }
            onRecordFeedback?.invoke(
                cleanInput,
                replyText,
                recordedCalls.toList(),
                sourceTag,
                ctxLine
            )
        }

        val audioResult: Pair<ByteArray?, String> = if (synthesizeTts) {
            synthesizeReplyAudio(replyText)
        } else {
            null to "audio/mpeg"
        }

        return AssistantReply(
            transcript = cleanInput,
            reply = replyText,
            actions = actions,
            audioMp3 = audioResult.first,
            audioMimeType = audioResult.second,
            routingSource = sourceTag,
            routingReason = routingReason
        )
    }

    suspend fun synthesizeReplyAudio(replyText: String): Pair<ByteArray?, String> {
        val settings = settingsProvider()
        val useLocalTts = settings.assistantTtsModel.equals(LocalTtsManager.LOCAL_MODEL_ID, ignoreCase = true) &&
            onLocalTts != null
        val useSystemTts = settings.assistantTtsModel.equals(SYSTEM_MODEL_ID, ignoreCase = true) &&
            onSystemTts != null
        return when {
            useLocalTts -> onLocalTts!!.invoke(replyText).getOrNull() to "audio/wav"
            useSystemTts -> onSystemTts!!.invoke(replyText, settings.assistantTtsVoice).getOrNull() to "audio/wav"
            settings.assistantTtsModel.isNotBlank() -> client.synthesizeSpeech(
                baseUrl = settings.assistantBaseUrl,
                apiKey = settings.assistantApiKey,
                model = settings.assistantTtsModel,
                voice = settings.assistantTtsVoice,
                text = replyText
            ).getOrNull() to "audio/mpeg"
            else -> null to "audio/mpeg"
        }
    }

    private suspend fun executeTool(call: ChatToolCall, useLocalLlm: Boolean = false): Pair<String, String?> {
        val args = runCatching { json.parseToJsonElement(call.argumentsJson).jsonObject }
            .getOrElse { buildJsonObject {} }
        return when (call.name) {
            "change_channel" -> {
                val query = args.str("query")
                val match = findBestChannel(channelsProvider(), query)
                if (match == null) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "No channel found matching '$query'")
                    }.toString() to null
                } else {
                    onTuneChannel(match)
                    val summary = "Switched to ${match.name}"
                    buildJsonObject {
                        put("ok", true)
                        put("streamId", match.streamId)
                        put("number", match.number)
                        put("channelName", match.name)
                        put("currentProgram", match.currentProgram?.title ?: "")
                    }.toString() to summary
                }
            }

            "search_guide" -> {
                val query = args.str("query")
                val hoursAhead = (args.int("hours_ahead") ?: 24).coerceIn(1, 168)
                val nowMs = nowMsProvider()
                val horizonMs = nowMs + hoursAhead * 3_600_000L
                val allChannels = channelsProvider()
                val candidates = pickGuideCandidates(allChannels, query)
                val needHydration = candidates.filter { it.guidePrograms.isEmpty() }.take(8)
                val hydratedMap = if (needHydration.isNotEmpty()) {
                    hydrateChannels(needHydration).associateBy { it.streamId }
                } else {
                    emptyMap()
                }
                val mergedChannels = allChannels.map { hydratedMap[it.streamId] ?: it }
                val qLower = query.trim().lowercase()
                val hits = mutableListOf<JsonObject>()
                for (ch in mergedChannels) {
                    val chMatch = qLower.isNotBlank() && (
                        ch.name.lowercase().contains(qLower) || ch.number == qLower
                    )
                    val programs = if (ch.guidePrograms.isNotEmpty()) {
                        ch.guidePrograms
                    } else {
                        listOfNotNull(ch.currentProgram, ch.nextProgram)
                    }
                    for (prog in programs) {
                        if (prog.endTimeMs > 0L && prog.endTimeMs < nowMs) continue
                        if (prog.startTimeMs > horizonMs) continue
                        val progMatch = qLower.isBlank() ||
                            prog.title.lowercase().contains(qLower) ||
                            prog.description.lowercase().contains(qLower)
                        if (chMatch || progMatch) {
                            val minsUntil = ((prog.startTimeMs - nowMs) / 60_000L).coerceAtLeast(0L)
                            hits.add(
                                buildJsonObject {
                                    if (!useLocalLlm) put("streamId", ch.streamId)
                                    put("channelName", ch.name)
                                    put("channelNumber", ch.number)
                                    put("title", prog.title)
                                    val descLimit = if (useLocalLlm) 60 else 120
                                    if (!useLocalLlm || prog.description.isNotBlank()) {
                                        put("description", prog.description.take(descLimit))
                                    }
                                    if (!useLocalLlm) put("startTimeMs", prog.startTimeMs)
                                    put("startTimeLocal", formatLocalTime(prog.startTimeMs))
                                    put("isLiveNow", prog.isLiveAt(nowMs))
                                    put("minutesUntilStart", minsUntil)
                                }
                            )
                        }
                    }
                }
                val guideLimit = if (useLocalLlm) 5 else 15
                val sorted = hits
                    .sortedBy { it["minutesUntilStart"]?.jsonPrimitive?.longOrNull ?: Long.MAX_VALUE }
                    .take(guideLimit)
                val summary = if (sorted.isEmpty()) {
                    "No guide matches for '$query' in the next ${hoursAhead} hours"
                } else if (useLocalLlm) {
                    val formatted = sorted.take(2).joinToString("; ") { h ->
                        val chName = h["channelName"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val title = h["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val isLive = h["isLiveNow"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() == true
                        val whenStr = if (isLive) "live now" else "at ${h["startTimeLocal"]?.jsonPrimitive?.contentOrNull.orEmpty()}"
                        "$title on $chName $whenStr"
                    }
                    formatted.take(155)
                } else {
                    "Found ${sorted.size} guide results for '$query'"
                }
                buildJsonObject {
                    put("ok", true)
                    put("query", query)
                    put("count", sorted.size)
                    put("results", JsonArray(sorted))
                }.toString() to summary
            }

            "set_reminder" -> {
                val channelQuery = args.str("channel_query")
                var showTitle = args.str("show_title")
                var startTimeMs = args.long("start_time_ms") ?: 0L
                val leadMinutes = (args.int("lead_minutes") ?: 2).coerceIn(0, 60)
                val nowMs = nowMsProvider()

                var channel = if (channelQuery.isNotBlank()) findBestChannel(channelsProvider(), channelQuery) else null
                if (startTimeMs <= 0L) {
                    val searchTargets = if (channel != null) listOf(channel) else pickGuideCandidates(channelsProvider(), showTitle)
                    val needHydration = searchTargets.filter { it.guidePrograms.isEmpty() }.take(8)
                    val hydratedMap = if (needHydration.isNotEmpty()) {
                        hydrateChannels(needHydration).associateBy { it.streamId }
                    } else {
                        emptyMap()
                    }
                    val resolvedList = searchTargets.map { hydratedMap[it.streamId] ?: it }
                    val qLower = showTitle.trim().lowercase()
                    var foundCh: LiveChannel? = null
                    var foundStart = 0L
                    var foundTitle = ""
                    outer@ for (ch in resolvedList) {
                        val progs = (if (ch.guidePrograms.isNotEmpty()) ch.guidePrograms else listOfNotNull(ch.currentProgram, ch.nextProgram))
                            .sortedBy { it.startTimeMs }
                        for (prog in progs) {
                            if (prog.startTimeMs <= nowMs) continue
                            if (qLower.isBlank() || prog.title.lowercase().contains(qLower) || prog.description.lowercase().contains(qLower)) {
                                foundCh = ch
                                foundStart = prog.startTimeMs
                                foundTitle = prog.title
                                break@outer
                            }
                        }
                    }
                    if (foundCh != null && foundStart > 0L) {
                        channel = foundCh
                        startTimeMs = foundStart
                        showTitle = foundTitle
                    }
                }

                if (startTimeMs <= 0L) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "Could not find an upcoming start time for '$showTitle' on '$channelQuery'.")
                    }.toString() to null
                } else {
                    val saved = reminderStore.addReminder(
                        streamId = channel?.streamId ?: "",
                        channelName = channel?.name ?: channelQuery.ifBlank { "Live TV" },
                        showTitle = showTitle.ifBlank { "Upcoming Show" },
                        startTimeMs = startTimeMs,
                        leadMinutes = leadMinutes
                    )
                    val whenText = formatLocalTime(saved.startTimeMs)
                    val summary = "Reminder set for ${saved.showTitle} on ${saved.channelName} ($whenText)"
                    buildJsonObject {
                        put("ok", true)
                        put("id", saved.id)
                        put("channelName", saved.channelName)
                        put("showTitle", saved.showTitle)
                        put("startTimeMs", saved.startTimeMs)
                        put("startTimeLocal", whenText)
                        put("leadMinutes", saved.leadMinutes)
                    }.toString() to summary
                }
            }

            "list_reminders" -> {
                val active = reminderStore.listActive(nowMsProvider())
                val summary = if (active.isEmpty()) {
                    "You have no active reminders"
                } else {
                    ("Reminders (${active.size}): " + active.take(3).joinToString("; ") {
                        "${it.showTitle} (${formatLocalTime(it.startTimeMs)})"
                    }).let { if (it.length > 155) it.take(154).trimEnd() + "…" else it }
                }
                buildJsonObject {
                    put("ok", true)
                    put("count", active.size)
                    put("reminders", buildJsonArray {
                        active.forEach { r ->
                            add(buildJsonObject {
                                put("id", r.id)
                                put("streamId", r.streamId)
                                put("channelName", r.channelName)
                                put("showTitle", r.showTitle)
                                put("startTimeMs", r.startTimeMs)
                                put("startTimeLocal", formatLocalTime(r.startTimeMs))
                                put("leadMinutes", r.leadMinutes)
                                put("fired", r.fired)
                            })
                        }
                    })
                }.toString() to summary
            }

            "cancel_reminder" -> {
                val id = args.str("reminder_id")
                val title = args.str("show_title")
                val removed = reminderStore.removeMatching(id = id, showTitle = title)
                if (removed == null) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "No matching reminder found.")
                    }.toString() to null
                } else {
                    val summary = "Cancelled reminder for ${removed.showTitle}"
                    buildJsonObject {
                        put("ok", true)
                        put("id", removed.id)
                        put("showTitle", removed.showTitle)
                    }.toString() to summary
                }
            }

            "toggle_ai_cc" -> {
                val enabled = args["enabled"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: true
                onToggleAiCc?.invoke(enabled)
                val alwaysListen = settingsProvider().aiCcAlwaysListen
                val summary = when {
                    enabled -> "AI subtitles shown"
                    alwaysListen -> "AI subtitles hidden (background listening still on)"
                    else -> "Turned AI captions off"
                }
                buildJsonObject {
                    put("ok", onToggleAiCc != null)
                    put("aiCcEnabled", enabled)
                    put("aiCcListening", enabled || alwaysListen)
                }.toString() to if (onToggleAiCc != null) summary else null
            }

            "tv_power" -> {
                val rawAction = args.str("action").trim().lowercase().ifBlank { "toggle" }
                val action = when (rawAction) {
                    "on", "wake", "wakeup" -> "wake"
                    "off", "sleep", "standby" -> "sleep"
                    else -> "toggle"
                }
                val handler = onTvPower
                if (handler == null) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "HDMI-CEC TV power control unavailable")
                    }.toString() to null
                } else {
                    val res = handler.invoke(action)
                    res.fold(
                        onSuccess = { msg ->
                            val summary = when (action) {
                                "wake" -> "Woke up the TV"
                                "sleep" -> "Put the TV to sleep"
                                else -> "Toggled TV power"
                            }
                            buildJsonObject {
                                put("ok", true)
                                put("action", action)
                                put("message", msg)
                            }.toString() to summary
                        },
                        onFailure = { err ->
                            buildJsonObject {
                                put("ok", false)
                                put("error", err.message ?: "HDMI-CEC command failed")
                            }.toString() to null
                        }
                    )
                }
            }

            "list_apps" -> {
                val apps = onListApps?.invoke().orEmpty()
                val shortcuts = onListShortcuts?.invoke().orEmpty()
                if (useLocalLlm) {
                    val topNames = apps.take(6).joinToString(", ") { it.label }
                    val summary = if (apps.isEmpty()) "No TV apps installed" else "${apps.size} apps installed: $topNames"
                    buildJsonObject {
                        put("ok", true)
                        put("appNames", buildJsonArray {
                            apps.take(15).forEach { add(kotlinx.serialization.json.JsonPrimitive(it.label)) }
                        })
                        put("shortcutNames", buildJsonArray {
                            shortcuts.take(10).forEach { add(kotlinx.serialization.json.JsonPrimitive(it.name)) }
                        })
                    }.toString() to summary.take(155)
                } else {
                    buildJsonObject {
                        put("ok", true)
                        put("apps", buildJsonArray {
                            apps.take(40).forEach { app ->
                                add(buildJsonObject {
                                    put("label", app.label)
                                    put("packageName", app.packageName)
                                })
                            }
                        })
                        put("shortcuts", buildJsonArray {
                            shortcuts.take(40).forEach { sc ->
                                add(buildJsonObject {
                                    put("id", sc.id)
                                    put("name", sc.name)
                                    put("uriTemplate", sc.uriTemplate)
                                    put("description", sc.description)
                                })
                            }
                        })
                    }.toString() to null
                }
            }

            "launch_app" -> {
                val appQuery = args.str("app")
                val handler = onLaunchApp
                if (handler == null) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "App launching unavailable")
                    }.toString() to null
                } else {
                    val res = handler.invoke(appQuery)
                    buildJsonObject {
                        put("ok", res.ok)
                        put("packageName", res.packageName)
                        put("message", res.message)
                    }.toString() to if (res.ok) res.message else null
                }
            }

            "open_deep_link" -> {
                val uri = args.str("uri")
                val appPackage = args.str("app_package")
                val handler = onOpenDeepLink
                if (handler == null) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "Deep links unavailable")
                    }.toString() to null
                } else {
                    val res = handler.invoke(uri, appPackage)
                    buildJsonObject {
                        put("ok", res.ok)
                        put("resolvedUri", res.resolvedUri)
                        put("packageName", res.packageName)
                        put("message", res.message)
                    }.toString() to if (res.ok) res.message else null
                }
            }

            "run_shortcut" -> {
                val shortcutQuery = args.str("shortcut")
                val param = args.str("param")
                val handler = onRunShortcut
                if (handler == null) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "Shortcuts unavailable")
                    }.toString() to null
                } else {
                    val res = handler.invoke(shortcutQuery, param)
                    buildJsonObject {
                        put("ok", res.ok)
                        put("resolvedUri", res.resolvedUri)
                        put("packageName", res.packageName)
                        put("message", res.message)
                    }.toString() to if (res.ok) res.message else null
                }
            }

            "control_other_tv" -> {
                val tvQuery = args.str("tv")
                val action = args.str("action").trim().lowercase()
                val arg = args.str("arg")
                val handler = onControlTvPeer
                if (handler == null) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "Multi-room TV control unavailable")
                    }.toString() to null
                } else {
                    handler.invoke(tvQuery, action, arg).fold(
                        onSuccess = { msg ->
                            buildJsonObject {
                                put("ok", true)
                                put("message", msg)
                            }.toString() to msg
                        },
                        onFailure = { err ->
                            buildJsonObject {
                                put("ok", false)
                                put("error", err.message ?: "Peer control failed")
                            }.toString() to null
                        }
                    )
                }
            }

            "playback_control" -> {
                val action = args.str("action").trim().lowercase()
                val steps = (args.int("steps") ?: 1).coerceIn(1, 5)
                val seconds = args.int("seconds")
                if (action == "seek_relative" && seconds != null) {
                    val seekHandler = onSeekRelative
                    if (seekHandler != null) {
                        seekHandler.invoke(seconds).fold(
                            onSuccess = { msg ->
                                buildJsonObject { put("ok", true); put("message", msg) }.toString() to msg
                            },
                            onFailure = { err ->
                                buildJsonObject { put("ok", false); put("error", err.message ?: "Seek failed") }.toString() to null
                            }
                        )
                    } else {
                        buildJsonObject { put("ok", false); put("error", "Relative seek unavailable") }.toString() to null
                    }
                } else {
                    val handler = onPlaybackControl
                    if (handler == null) {
                        buildJsonObject {
                            put("ok", false)
                            put("error", "Playback control unavailable")
                        }.toString() to null
                    } else {
                        handler.invoke(action, steps).fold(
                            onSuccess = { msg ->
                                buildJsonObject { put("ok", true); put("message", msg) }.toString() to msg
                            },
                            onFailure = { err ->
                                buildJsonObject { put("ok", false); put("error", err.message ?: "Control failed") }.toString() to null
                            }
                        )
                    }
                }
            }

            "restart_show" -> {
                val channelQuery = args.str("channel")
                val handler = onRestartShow
                if (handler == null) {
                    buildJsonObject { put("ok", false); put("error", "Catch-up restart unavailable") }.toString() to null
                } else {
                    handler.invoke(channelQuery).fold(
                        onSuccess = { msg ->
                            buildJsonObject { put("ok", true); put("message", msg) }.toString() to msg
                        },
                        onFailure = { err ->
                            buildJsonObject { put("ok", false); put("error", err.message ?: "Restart failed") }.toString() to null
                        }
                    )
                }
            }

            "sleep_timer" -> {
                val action = args.str("action").trim().lowercase().ifBlank { "status" }
                val minutes = args.int("minutes")
                val whenShowEnds = args["when_show_ends"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false
                val handler = onSleepTimer
                if (handler == null) {
                    buildJsonObject { put("ok", false); put("error", "Sleep timer unavailable") }.toString() to null
                } else {
                    handler.invoke(action, minutes, whenShowEnds).fold(
                        onSuccess = { msg ->
                            buildJsonObject { put("ok", true); put("message", msg) }.toString() to msg
                        },
                        onFailure = { err ->
                            buildJsonObject { put("ok", false); put("error", err.message ?: "Sleep timer failed") }.toString() to null
                        }
                    )
                }
            }

            "whats_on_favorites" -> {
                val favIds = settingsProvider().favoriteChannelIds
                val favChannels = channelsProvider().filter { it.streamId in favIds }
                if (favChannels.isEmpty()) {
                    buildJsonObject {
                        put("ok", true)
                        put("count", 0)
                        put("favorites", buildJsonArray {})
                        put("note", "No favorite channels pinned yet.")
                    }.toString() to null
                } else {
                    val needHydration = favChannels.filter { it.currentProgram == null }.take(10)
                    val hydratedMap = if (needHydration.isNotEmpty()) {
                        hydrateChannels(needHydration).associateBy { it.streamId }
                    } else {
                        emptyMap()
                    }
                    val nowMs = nowMsProvider()
                    val favLimit = if (useLocalLlm) 6 else 15
                    val items = favChannels.take(favLimit).map { ch ->
                        val resolved = hydratedMap[ch.streamId] ?: ch
                        buildJsonObject {
                            if (!useLocalLlm) put("streamId", resolved.streamId)
                            if (!useLocalLlm) put("number", resolved.number)
                            put("name", resolved.name)
                            put("currentProgram", resolved.currentProgram?.title ?: "")
                            put("remainingMinutes", resolved.currentProgram?.remainingMinutes(nowMs) ?: -1)
                            put("nextProgram", resolved.nextProgram?.title ?: "")
                        }
                    }
                    val favSummary = if (useLocalLlm) {
                        items.take(3).joinToString("; ") { obj ->
                            val nm = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            val prog = obj["currentProgram"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            if (prog.isNotBlank()) "$nm: $prog" else nm
                        }.take(155)
                    } else null
                    buildJsonObject {
                        put("ok", true)
                        put("count", items.size)
                        put("favorites", JsonArray(items))
                    }.toString() to favSummary
                }
            }

            "previous_channel" -> {
                val handler = onPreviousChannel
                if (handler == null) {
                    buildJsonObject { put("ok", false); put("error", "Previous channel unavailable") }.toString() to null
                } else {
                    handler.invoke().fold(
                        onSuccess = { msg ->
                            buildJsonObject { put("ok", true); put("message", msg) }.toString() to msg
                        },
                        onFailure = { err ->
                            buildJsonObject { put("ok", false); put("error", err.message ?: "No previous channel") }.toString() to null
                        }
                    )
                }
            }

            "toggle_favorite" -> {
                val channelQuery = args.str("channel")
                val handler = onToggleFavorite
                if (handler == null) {
                    buildJsonObject { put("ok", false); put("error", "Favorite toggle unavailable") }.toString() to null
                } else {
                    handler.invoke(channelQuery).fold(
                        onSuccess = { msg ->
                            buildJsonObject { put("ok", true); put("message", msg) }.toString() to msg
                        },
                        onFailure = { err ->
                            buildJsonObject { put("ok", false); put("error", err.message ?: "Could not toggle favorite") }.toString() to null
                        }
                    )
                }
            }

            "search_vod" -> {
                val query = args.str("query").trim().lowercase()
                val kind = args.str("kind").trim().lowercase().ifBlank { "all" }
                val results = mutableListOf<JsonObject>()
                if (kind == "all" || kind == "continue") {
                    continueWatchingProvider().filter { item ->
                        query.isBlank() || item.title.lowercase().contains(query) || item.subtitle.orEmpty().lowercase().contains(query)
                    }.take(4).forEach { item ->
                        results.add(buildJsonObject {
                            put("kind", "continue")
                            put("id", item.key)
                            put("title", item.title)
                            put("subtitle", item.subtitle ?: "")
                            put("remainingMinutes", item.remainingMinutes ?: -1)
                        })
                    }
                }
                if (kind == "all" || kind == "movie") {
                    vodMoviesProvider().filter { m ->
                        query.isBlank() || m.name.lowercase().contains(query) || m.genre.orEmpty().lowercase().contains(query)
                    }.take(6).forEach { m ->
                        results.add(buildJsonObject {
                            put("kind", "movie")
                            put("id", m.streamId)
                            put("title", m.name)
                            put("year", m.releaseDate ?: "")
                        })
                    }
                }
                if (kind == "all" || kind == "series") {
                    vodSeriesProvider().filter { s ->
                        query.isBlank() || s.name.lowercase().contains(query) || s.genre.orEmpty().lowercase().contains(query)
                    }.take(6).forEach { s ->
                        results.add(buildJsonObject {
                            put("kind", "series")
                            put("id", s.seriesId)
                            put("title", s.name)
                            put("year", s.releaseDate ?: "")
                        })
                    }
                }
                val vodLimit = if (useLocalLlm) 6 else 12
                val capped = results.take(vodLimit)
                buildJsonObject {
                    put("ok", true)
                    put("count", capped.size)
                    put("results", JsonArray(capped))
                }.toString() to null
            }

            "play_vod" -> {
                val query = args.str("query")
                val kind = args.str("kind").trim().lowercase().ifBlank { "auto" }
                val resumeLatest = args["resume_latest"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false
                val handler = onPlayVod
                if (handler == null) {
                    buildJsonObject { put("ok", false); put("error", "VOD playback unavailable") }.toString() to null
                } else {
                    handler.invoke(kind, query, resumeLatest).fold(
                        onSuccess = { msg ->
                            buildJsonObject { put("ok", true); put("message", msg) }.toString() to msg
                        },
                        onFailure = { err ->
                            buildJsonObject { put("ok", false); put("error", err.message ?: "VOD item not found") }.toString() to null
                        }
                    )
                }
            }

            "now_playing_status" -> {
                val np = nowPlayingProvider()
                val summary = if (np.isPlaying) {
                    val gameNote = if (np.isLive) {
                        onGetGameStats?.invoke("", "", "")?.let { gs ->
                            " — ${gs.awayAbbrev.ifBlank { gs.awayTeam }} ${gs.awayScore}, ${gs.homeAbbrev.ifBlank { gs.homeTeam }} ${gs.homeScore} (${gs.statusDetail})"
                        }.orEmpty()
                    } else ""
                    val sub = np.subtitle.takeIf { it.isNotBlank() && !it.equals("Live Channel", ignoreCase = true) }?.let { " ($it)" }.orEmpty()
                    "You're watching ${np.title}$sub$gameNote"
                } else {
                    "Nothing is playing right now — currently on ${np.screen}"
                }
                buildJsonObject {
                    put("ok", true)
                    put("screen", np.screen)
                    put("title", np.title)
                    put("subtitle", np.subtitle)
                    put("isPlaying", np.isPlaying)
                    put("isLive", np.isLive)
                }.toString() to summary
            }

            "find_live_sports" -> {
                val league = args.str("league").ifBlank { "all" }
                val team = args.str("team")
                val liveOnly = args["live_only"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false
                val handler = onFindLiveSports
                if (handler == null) {
                    buildJsonObject { put("ok", false); put("error", "Live sports lookup unavailable") }.toString() to null
                } else {
                    val sportsLimit = if (useLocalLlm) 5 else 12
                    val games = handler.invoke(league, team, liveOnly).take(sportsLimit)
                    val isFastPath = call.id == "local_fast"
                    val summary = when {
                        team.isNotBlank() && games.isEmpty() -> "No live or scheduled games found for $team"
                        isFastPath && games.isEmpty() -> "No live sports games are on right now"
                        games.isNotEmpty() && (team.isNotBlank() || games.size <= 2) -> {
                            games.take(2).joinToString("; ") { s ->
                                val g = s.game
                                val sc = if (g.awayTeam.isNotBlank() && g.homeTeam.isNotBlank()) {
                                    "${g.awayTeam} ${g.awayScore} - ${g.homeTeam} ${g.homeScore}"
                                } else {
                                    g.shortName
                                }
                                val ch = s.matchedChannels.firstOrNull()?.second?.let { " on $it" }
                                    ?: g.broadcasts.firstOrNull()?.let { " on $it" }
                                    ?: ""
                                "$sc (${g.statusDetail})$ch"
                            }.let { if (it.length > 155) it.take(154).trimEnd() + "…" else it }
                        }
                        isFastPath && games.isNotEmpty() -> {
                            val top = games.take(3).joinToString("; ") { s ->
                                val g = s.game
                                val sc = if (g.awayAbbrev.isNotBlank() && g.homeAbbrev.isNotBlank()) {
                                    "${g.awayAbbrev} ${g.awayScore}-${g.homeAbbrev} ${g.homeScore}"
                                } else if (g.awayTeam.isNotBlank() && g.homeTeam.isNotBlank()) {
                                    "${g.awayTeam} ${g.awayScore}-${g.homeTeam} ${g.homeScore}"
                                } else {
                                    g.shortName
                                }
                                val ch = s.matchedChannels.firstOrNull()?.second?.let { " ($it)" }
                                    ?: g.broadcasts.firstOrNull()?.let { " ($it)" }
                                    ?: ""
                                "$sc [${g.statusDetail}]$ch"
                            }
                            val more = if (games.size > 3) " (+${games.size - 3} more)" else ""
                            "Live now: $top$more"
                        }
                        else -> null
                    }
                    buildJsonObject {
                        put("ok", true)
                        put("count", games.size)
                        put("games", buildJsonArray {
                            games.forEach { s ->
                                val g = s.game
                                add(buildJsonObject {
                                    put("league", g.league)
                                    put("shortName", g.shortName)
                                    if (!useLocalLlm) put("name", g.name)
                                    put("state", g.state)
                                    put("status", g.statusDetail)
                                    put("score", if (g.awayTeam.isNotBlank() && g.homeTeam.isNotBlank()) "${g.awayTeam} ${g.awayScore} - ${g.homeTeam} ${g.homeScore}" else "")
                                    if (!useLocalLlm || s.matchedChannels.isEmpty()) {
                                        put("broadcasts", buildJsonArray { g.broadcasts.take(if (useLocalLlm) 2 else 10).forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
                                    }
                                    put("matchedChannels", buildJsonArray {
                                        s.matchedChannels.take(if (useLocalLlm) 2 else 10).forEach { (sid, cname) ->
                                            if (useLocalLlm) {
                                                add(kotlinx.serialization.json.JsonPrimitive(cname))
                                            } else {
                                                add(buildJsonObject {
                                                    put("streamId", sid)
                                                    put("name", cname)
                                                })
                                            }
                                        }
                                    })
                                    if (!useLocalLlm || s.matchedChannels.isEmpty()) {
                                        put("suggestedApps", buildJsonArray { s.suggestedApps.take(if (useLocalLlm) 2 else 10).forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
                                    }
                                })
                            }
                        })
                    }.toString() to summary
                }
            }

            "what_did_they_say" -> {
                val seconds = (args.int("seconds") ?: 60).coerceIn(10, 1_800)
                val (enabled, rawTranscript) = onGetRecentCaptions?.invoke(seconds) ?: (false to "")
                val cap = if (useLocalLlm) 750 else 2_800
                val transcript = if (rawTranscript.length > cap) {
                    val sliced = rawTranscript.takeLast(cap)
                    val sp = sliced.indexOf(' ')
                    if (sp in 1 until (sliced.length / 2)) "…" + sliced.substring(sp + 1) else "…$sliced"
                } else {
                    rawTranscript
                }
                val directSummary = if (call.id == "local_fast") {
                    when {
                        transcript.isNotBlank() -> {
                            val snippet = transcript.takeLast(220).trim()
                            "Just said: \"$snippet\""
                        }
                        !enabled -> "AI captions are currently off"
                        else -> "No recent speech captured in the last ${seconds}s"
                    }
                } else null
                buildJsonObject {
                    put("ok", true)
                    put("aiCcEnabled", enabled)
                    put("windowSeconds", seconds)
                    put("transcript", transcript)
                    if (!enabled && transcript.isBlank()) {
                        put("note", "AI captions are currently off. Offer to turn AI captions on with toggle_ai_cc.")
                    } else if (transcript.isBlank()) {
                        put("note", "No recent speech captured in the last ${seconds}s.")
                    }
                }.toString() to directSummary
            }

            "get_game_stats" -> {
                val query = args.str("query")
                val league = args.str("league")
                val eventId = args.str("event_id")
                val handler = onGetGameStats
                if (handler == null) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "Game stats lookup unavailable")
                    }.toString() to null
                } else {
                    val summary = handler.invoke(query, league, eventId)
                    if (summary == null) {
                        val fallbackSummary = if (call.id == "local_fast" && query.isBlank()) {
                            val live = onFindLiveSports?.invoke("all", "", true).orEmpty().take(3)
                            if (live.isNotEmpty()) {
                                "Live scores: " + live.joinToString("; ") { s ->
                                    val g = s.game
                                    "${g.awayAbbrev.ifBlank { g.awayTeam }} ${g.awayScore}, ${g.homeAbbrev.ifBlank { g.homeTeam }} ${g.homeScore} (${g.statusDetail})"
                                }
                            } else {
                                "No live sports game is active right now"
                            }
                        } else null
                        buildJsonObject {
                            put("ok", false)
                            put("error", "No active or matching sports game found.")
                        }.toString() to fallbackSummary
                    } else {
                        val statsSummary = if (useLocalLlm) {
                            val base = "${summary.awayAbbrev.ifBlank { summary.awayTeam }} ${summary.awayScore}, ${summary.homeAbbrev.ifBlank { summary.homeTeam }} ${summary.homeScore} (${summary.statusDetail})"
                            val lead = summary.leaders.firstOrNull()?.let { " · ${it.playerName} ${it.displayValue}" }.orEmpty()
                            (base + lead).take(155)
                        } else null
                        gameStatsSummaryToJsonObject(summary, compact = useLocalLlm).toString() to statsSummary
                    }
                }
            }

            "catch_me_up" -> {
                val query = args.str("query")
                val minutes = (args.int("minutes") ?: 5).coerceIn(1, 10)
                val handler = onCatchMeUp
                if (handler == null) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "Catch me up recap unavailable")
                    }.toString() to null
                } else {
                    val recap = handler.invoke(query, minutes)
                    val directSummary = if (call.id == "local_fast") recap.summary.ifBlank { recap.headline } else null
                    buildJsonObject {
                        put("ok", true)
                        put("headline", recap.headline)
                        put("summary", recap.summary)
                        put("source", recap.source)
                        put("usedLlm", recap.usedLlm)
                        put("bullets", buildJsonArray { recap.bullets.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
                    }.toString() to directSummary
                }
            }

            "run_routine" -> {
                val routineQuery = args.str("routine")
                val handler = onRunRoutine
                if (handler == null) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "Routines unavailable")
                    }.toString() to null
                } else {
                    val res = handler.invoke(routineQuery)
                    buildJsonObject {
                        put("ok", res.ok)
                        put("routineId", res.routineId)
                        put("routineName", res.routineName)
                        put("message", res.message)
                        put("steps", buildJsonArray { res.stepSummaries.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
                    }.toString() to if (res.ok) res.message else null
                }
            }

            "pin_game_score" -> {
                val query = args.str("query")
                val action = args.str("action").trim().lowercase().ifBlank { "toggle" }
                val handler = onPinGameScore
                if (handler == null) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "Pin game score unavailable")
                    }.toString() to null
                } else {
                    handler.invoke(query, action).fold(
                        onSuccess = { msg ->
                            buildJsonObject {
                                put("ok", true)
                                put("message", msg)
                            }.toString() to msg
                        },
                        onFailure = { err ->
                            buildJsonObject {
                                put("ok", false)
                                put("error", err.message ?: "Failed to pin score")
                            }.toString() to null
                        }
                    )
                }
            }

            "jump_to_moment" -> {
                val action = args.str("action").trim().lowercase().ifBlank { "list" }
                val query = args.str("query")
                val handler = onJumpToMoment
                if (handler == null) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "Moments jump unavailable")
                    }.toString() to null
                } else {
                    handler.invoke(action, query).fold(
                        onSuccess = { msg ->
                            buildJsonObject {
                                put("ok", true)
                                put("action", action)
                                put("message", msg)
                            }.toString() to if (action == "list") null else msg
                        },
                        onFailure = { err ->
                            buildJsonObject {
                                put("ok", false)
                                put("error", err.message ?: "Moment action failed")
                            }.toString() to null
                        }
                    )
                }
            }

            "player_settings" -> {
                val handler = onPlayerSettings
                if (handler == null) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "Player settings unavailable")
                    }.toString() to null
                } else {
                    val nativeCc = args["native_cc"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
                    handler.invoke(
                        args.str("audio_profile").takeIf { it.isNotBlank() },
                        nativeCc,
                        args.str("caption_size").takeIf { it.isNotBlank() },
                        args.str("caption_color").takeIf { it.isNotBlank() },
                        args.str("caption_position").takeIf { it.isNotBlank() },
                        args.str("audio_language").takeIf { it.isNotBlank() },
                        args.str("subtitle_language").takeIf { it.isNotBlank() }
                    ).fold(
                        onSuccess = { msg ->
                            buildJsonObject {
                                put("ok", true)
                                put("message", msg)
                            }.toString() to msg
                        },
                        onFailure = { err ->
                            buildJsonObject {
                                put("ok", false)
                                put("error", err.message ?: "Failed to update player settings")
                            }.toString() to null
                        }
                    )
                }
            }

            "tv_intelligence" -> {
                val mode = args.str("mode").trim().lowercase().ifBlank { "curate" }
                val mood = args.str("mood")
                val openUi = args["open_ui"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: true
                val handler = onTvIntelligence
                if (handler == null) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "TV intelligence unavailable")
                    }.toString() to null
                } else {
                    handler.invoke(mode, mood, openUi).fold(
                        onSuccess = { obj -> obj.toString() to null },
                        onFailure = { err ->
                            buildJsonObject {
                                put("ok", false)
                                put("error", err.message ?: "TV intelligence failed")
                            }.toString() to null
                        }
                    )
                }
            }

            "device_network" -> {
                val action = args.str("action").trim().lowercase().ifBlank { "diagnostics" }
                val arg = args.str("arg")
                val handler = onDeviceNetwork
                if (handler == null) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "Device/network controls unavailable")
                    }.toString() to null
                } else {
                    handler.invoke(action, arg).fold(
                        onSuccess = { obj ->
                            val summary = when {
                                obj.str("message").isNotBlank() -> obj.str("message")
                                action == "wifi_status" -> {
                                    val connected = obj["connected"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() == true
                                    if (connected) {
                                        "Wi-Fi connected to ${obj.str("ssid").ifBlank { "network" }} (${obj.int("rssiDbm") ?: 0} dBm)"
                                    } else {
                                        "Wi-Fi is disconnected"
                                    }
                                }
                                action == "tailscale_status" -> {
                                    val connected = obj["connected"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() == true
                                    if (connected) {
                                        "Tailscale connected (${obj.str("ip").ifBlank { "active" }})"
                                    } else {
                                        "Tailscale is disconnected"
                                    }
                                }
                                action == "diagnostics" -> {
                                    val base = obj.str("summary").ifBlank { "Diagnostics complete" }
                                    val memAvail = obj.int("memAvailableMb")
                                    val memTotal = obj.int("memTotalMb")
                                    val full = if (memAvail != null && memTotal != null) {
                                        "$base · RAM $memAvail/$memTotal MB"
                                    } else {
                                        base
                                    }
                                    if (full.length > 155) full.take(154).trimEnd() + "…" else full
                                }
                                else -> null
                            }
                            obj.toString() to summary
                        },
                        onFailure = { err ->
                            buildJsonObject {
                                put("ok", false)
                                put("error", err.message ?: "Device/network action failed")
                            }.toString() to null
                        }
                    )
                }
            }

            "play_in_app" -> {
                val app = args.str("app")
                val query = args.str("query")
                val mode = args.str("mode").trim().lowercase().ifBlank {
                    if (query.isNotBlank()) "search" else "open"
                }
                val handler = onPlayInApp
                if (handler == null) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "In-app search launcher unavailable")
                    }.toString() to null
                } else {
                    val res = handler.invoke(app, query, mode)
                    buildJsonObject {
                        put("ok", res.ok)
                        put("resolvedUri", res.resolvedUri)
                        put("packageName", res.packageName)
                        put("message", res.message)
                    }.toString() to if (res.ok) res.message else null
                }
            }

            "watch_automation" -> {
                val handler = onWatchAutomation
                if (handler == null) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "Watch automations unavailable")
                    }.toString() to null
                } else {
                    val oneShot = args["one_shot"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
                    handler.invoke(
                        args.str("action").trim().lowercase().ifBlank { "list" },
                        args.str("rule_id"),
                        args.str("name"),
                        args.str("trigger_type"),
                        args.str("cron_expr"),
                        args.int("interval_minutes"),
                        args.str("team_or_league"),
                        args.int("point_margin"),
                        args.str("action_type"),
                        args.str("action_arg"),
                        oneShot
                    ).fold(
                        onSuccess = { obj -> obj.toString() to null },
                        onFailure = { err ->
                            buildJsonObject {
                                put("ok", false)
                                put("error", err.message ?: "Watch automation failed")
                            }.toString() to null
                        }
                    )
                }
            }

            "call_webhook" -> {
                val name = args.str("name")
                val payload = args.str("payload")
                val handler = onCallWebhook
                if (handler == null) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "Webhooks unavailable")
                    }.toString() to null
                } else {
                    val res = handler.invoke(name, payload)
                    buildJsonObject {
                        put("ok", res.ok)
                        put("webhookId", res.webhookId)
                        put("webhookName", res.webhookName)
                        put("httpCode", res.httpCode)
                        put("message", res.message)
                        if (res.responsePreview.isNotBlank()) put("response", res.responsePreview)
                    }.toString() to if (res.ok) res.message else null
                }
            }

            "web_lookup" -> {
                val query = args.str("query")
                val kind = args.str("kind").trim().lowercase().ifBlank { "auto" }
                val handler = onWebLookup
                if (handler == null) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "Web lookup unavailable")
                    }.toString() to null
                } else {
                    val res = handler.invoke(query, kind)
                    buildJsonObject {
                        put("ok", res.ok)
                        put("kind", res.kind)
                        put("title", res.title)
                        put("summary", res.summary)
                        put("source", res.source)
                        if (res.details.isNotEmpty()) {
                            put("details", buildJsonObject {
                                res.details.forEach { (k, v) -> put(k, v) }
                            })
                        }
                    }.toString() to null
                }
            }

            "update_soul" -> {
                val section = args.str("section")
                val entry = args.str("entry")
                val mode = args.str("mode").trim().lowercase().ifBlank { "add" }
                val handler = onUpdateSoul
                if (handler == null) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "SOUL.md profile unavailable")
                    }.toString() to null
                } else {
                    handler.invoke(section, entry, mode).fold(
                        onSuccess = { msg ->
                            buildJsonObject {
                                put("ok", true)
                                put("message", msg)
                            }.toString() to msg
                        },
                        onFailure = { err ->
                            buildJsonObject {
                                put("ok", false)
                                put("error", err.message ?: "Failed to update SOUL.md")
                            }.toString() to null
                        }
                    )
                }
            }

            "recall_history" -> {
                val kind = args.str("kind").trim().lowercase().ifBlank { "channels" }
                val query = args.str("query")
                val minutes = (args.int("minutes") ?: 60).coerceIn(5, 360)
                val handler = onRecallHistory
                if (handler == null) {
                    buildJsonObject {
                        put("ok", false)
                        put("error", "Session history unavailable")
                    }.toString() to null
                } else {
                    handler.invoke(kind, query, minutes).fold(
                        onSuccess = { obj -> obj.toString() to null },
                        onFailure = { err ->
                            buildJsonObject {
                                put("ok", false)
                                put("error", err.message ?: "History lookup failed")
                            }.toString() to null
                        }
                    )
                }
            }

            else -> buildJsonObject {
                put("ok", false)
                put("error", "Unknown tool '${call.name}'")
            }.toString() to null
        }
    }

    private fun findBestChannel(channels: List<LiveChannel>, query: String): LiveChannel? {
        val q = query.trim().lowercase()
        if (q.isBlank() || channels.isEmpty()) return null
        return channels.firstOrNull { it.number.equals(q, ignoreCase = true) }
            ?: channels.firstOrNull { it.name.equals(q, ignoreCase = true) }
            ?: channels.firstOrNull { it.name.lowercase().startsWith(q) }
            ?: channels.firstOrNull { it.name.lowercase().contains(q) }
            ?: channels.firstOrNull { it.currentProgram?.title?.lowercase()?.contains(q) == true }
    }

    private fun pickGuideCandidates(channels: List<LiveChannel>, query: String): List<LiveChannel> {
        val q = query.trim().lowercase()
        if (q.isBlank()) return channels.take(12)
        val matched = channels.filter { ch ->
            ch.name.lowercase().contains(q) ||
                ch.number == q ||
                ch.currentProgram?.title?.lowercase()?.contains(q) == true ||
                ch.nextProgram?.title?.lowercase()?.contains(q) == true ||
                ch.guidePrograms.any { it.title.lowercase().contains(q) }
        }
        return (matched + channels.filterNot { it in matched }).take(15)
    }

    fun buildLocalWarmupSpec(nowMs: Long = System.currentTimeMillis()): LocalPromptWarmupSpec {
        val coreNames = LocalToolShortlister.CORE_TOOLS.toSet()
        val sysPrompt = buildSystemPrompt(
            nowMs = nowMs,
            nowPlaying = RemoteNowPlaying(),
            useLocalLlm = true,
            activeToolNames = coreNames
        )
        val coreTools = LocalToolShortlister.compactToolsSchema(
            LocalToolShortlister.filterToolsSchema(cachedToolsSchema, coreNames)
        )
        val dayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
        val cacheKey = LocalLlmManager.sha256Hex16("$dayKey\n$sysPrompt\n$coreTools")
        return LocalPromptWarmupSpec(
            systemPrompt = sysPrompt,
            tools = coreTools,
            cacheKey = cacheKey
        )
    }

    private fun buildSystemPrompt(
        nowMs: Long,
        nowPlaying: RemoteNowPlaying,
        useLocalLlm: Boolean = false,
        activeToolNames: Set<String>? = null
    ): String {
        val nowStr = SimpleDateFormat("EEE, MMM d, yyyy h:mm a", Locale.getDefault()).format(Date(nowMs))
        val playingLine = if (nowPlaying.isPlaying) {
            "Currently playing: ${nowPlaying.title} (${nowPlaying.subtitle})."
        } else {
            "Current screen: ${nowPlaying.screen}."
        }
        val includeApps = !useLocalLlm || activeToolNames == null ||
            ("launch_app" in activeToolNames || "play_in_app" in activeToolNames || "list_apps" in activeToolNames)
        val includeShortcuts = !useLocalLlm || activeToolNames == null ||
            ("run_shortcut" in activeToolNames || "open_deep_link" in activeToolNames)
        val includeRoutines = !useLocalLlm || activeToolNames == null || "run_routine" in activeToolNames
        val includeWebhooks = !useLocalLlm || activeToolNames == null || "call_webhook" in activeToolNames
        val includePeers = !useLocalLlm || activeToolNames == null || "control_other_tv" in activeToolNames

        val appNames = if (includeApps) onListApps?.invoke().orEmpty().take(if (useLocalLlm) 12 else 20).map { it.label } else emptyList()
        val shortcutNames = if (includeShortcuts) onListShortcuts?.invoke().orEmpty().take(if (useLocalLlm) 10 else 25).map { it.name } else emptyList()
        val routineNames = if (includeRoutines) onListRoutines?.invoke().orEmpty().take(if (useLocalLlm) 8 else 15).map { it.name } else emptyList()
        val webhookNames = if (includeWebhooks) onListWebhooks?.invoke().orEmpty().take(if (useLocalLlm) 8 else 20).map { it.name } else emptyList()
        val tvPeerNames = if (includePeers) onListTvPeers?.invoke().orEmpty().filter { it.online }.take(if (useLocalLlm) 6 else 10).map { it.hostName } else emptyList()
        val appsLine = if (appNames.isNotEmpty()) "\nInstalled apps: ${appNames.joinToString(", ")}." else ""
        val shortcutsLine = if (shortcutNames.isNotEmpty()) "\nSaved deep-link shortcuts: ${shortcutNames.joinToString(", ")}." else ""
        val routinesLine = if (routineNames.isNotEmpty()) "\nSaved routines: ${routineNames.joinToString(", ")}." else ""
        val webhooksLine = if (webhookNames.isNotEmpty()) "\nSaved webhooks: ${webhookNames.joinToString(", ")}." else ""
        val peersLine = if (tvPeerNames.isNotEmpty()) "\nOther online TVs on tailnet: ${tvPeerNames.joinToString(", ")}." else ""
        val rawCustom = settingsProvider().assistantCustomPrompt.trim()
        val customNote = if (useLocalLlm && rawCustom.length > 200) rawCustom.take(199).trimEnd() + "…" else rawCustom
        val customLine = if (customNote.isNotBlank()) "\nUser preferences: $customNote" else ""
        val soul = soulProfileProvider?.invoke()
        val soulText = if (soul != null && !soul.isEmpty) {
            if (useLocalLlm) soul.toCompactDigest(260) else soul.toCloudContext(2_000)
        } else ""
        val soulLine = if (soulText.isNotBlank()) "\nViewer profile (SOUL.md):\n$soulText" else ""
        val ambientLineRaw = ambientContextProvider?.invoke()?.trim().orEmpty()
        val ambientLine = if (ambientLineRaw.isNotBlank()) "\n$ambientLineRaw" else ""
        val liveTailRaw = if (nowPlaying.aiCcListening || nowPlaying.aiCcEnabled) {
            onGetRecentCaptions?.invoke(25)?.second.orEmpty().trim()
        } else ""
        val tailMax = if (useLocalLlm) 100 else 240
        val liveTail = if (liveTailRaw.length > tailMax) {
            val s = liveTailRaw.takeLast(tailMax)
            val sp = s.indexOf(' ')
            if (sp in 1 until (s.length / 2)) s.substring(sp + 1).trim() else s.trim()
        } else liveTailRaw
        val captionsLine = if (liveTail.isNotBlank()) "\nLive captions (last 25s): $liveTail" else ""
        val basePrompt = if (useLocalLlm) {
            LOCAL_BASE_SYSTEM_PROMPT
        } else {
            "You are a concise living-room TV voice assistant inside an Android TV IPTV launcher. " +
                "Use the provided tools to control channels, guide, reminders, sports scores/stats/recaps, pinned score bugs, routines, VOD, playback/volume/seeking, moments/bookmarks, audio/caption settings, Live X-Ray/Tonight curation, device/network diagnostics, AI captions, HDMI-CEC power, apps, in-app search, deep links, shortcuts, watch automations/cron schedules, smart-home webhooks, web/weather lookup, SOUL.md preferences, session/quote history, and tailnet TVs. " +
                "Keep replies short (1-2 sentences) for TV display and speech."
        }
        // Layer 1 (stable prefix for KV cache reuse) -> Layer 2 (compact volatile footer for cloud only; local moves volatile context to user msg)
        if (useLocalLlm) {
            return basePrompt + soulLine + customLine + appsLine + shortcutsLine + routinesLine + webhooksLine
        }
        return basePrompt +
            soulLine + customLine + appsLine + shortcutsLine + routinesLine + webhooksLine +
            "\n\nContext:\nLocal time: $nowStr\n$playingLine$ambientLine$captionsLine$peersLine"
    }

    private fun buildLocalVolatileContext(
        nowMs: Long,
        nowPlaying: RemoteNowPlaying,
        activeToolNames: Set<String>?
    ): String {
        val nowStr = SimpleDateFormat("EEE, MMM d, yyyy h:mm a", Locale.getDefault()).format(Date(nowMs))
        val playingLine = if (nowPlaying.isPlaying) {
            "Playing: ${nowPlaying.title} (${nowPlaying.subtitle})"
        } else {
            "Screen: ${nowPlaying.screen}"
        }
        val includePeers = activeToolNames == null || "control_other_tv" in activeToolNames
        val tvPeerNames = if (includePeers) onListTvPeers?.invoke().orEmpty().filter { it.online }.take(6).map { it.hostName } else emptyList()
        val ambientLine = ambientContextProvider?.invoke()?.trim().orEmpty()
        val liveTailRaw = if (nowPlaying.aiCcListening || nowPlaying.aiCcEnabled) {
            onGetRecentCaptions?.invoke(25)?.second.orEmpty().trim()
        } else ""
        val liveTail = if (liveTailRaw.length > 100) {
            val s = liveTailRaw.takeLast(100)
            val sp = s.indexOf(' ')
            if (sp in 1 until (s.length / 2)) s.substring(sp + 1).trim() else s.trim()
        } else liveTailRaw
        return buildList {
            add("Time: $nowStr")
            add(playingLine)
            if (ambientLine.isNotBlank()) add(ambientLine)
            if (liveTail.isNotBlank()) add("Captions: $liveTail")
            if (tvPeerNames.isNotEmpty()) add("TVs: ${tvPeerNames.joinToString(", ")}")
        }.joinToString(" | ")
    }

    private fun buildToolsSchema(): JsonArray = buildJsonArray {
        add(toolDef(
            name = "change_channel",
            description = "Tune live TV by channel name or number.",
            properties = buildJsonObject {
                put("query", propString("Channel name or number"))
            },
            required = listOf("query")
        ))
        add(toolDef(
            name = "search_guide",
            description = "Search TV guide for current/upcoming show times.",
            properties = buildJsonObject {
                put("query", propString("Show or channel keyword"))
                put("hours_ahead", propInt("Hours ahead (default 24)"))
            },
            required = listOf("query")
        ))
        add(toolDef(
            name = "set_reminder",
            description = "Set reminder for an upcoming show.",
            properties = buildJsonObject {
                put("channel_query", propString("Channel name/number"))
                put("show_title", propString("Show title"))
                put("start_time_ms", propInt("Optional epoch ms"))
                put("lead_minutes", propInt("Minutes before start (default 2)"))
            },
            required = listOf("show_title")
        ))
        add(toolDef(
            name = "list_reminders",
            description = "List upcoming show reminders.",
            properties = buildJsonObject {},
            required = emptyList()
        ))
        add(toolDef(
            name = "cancel_reminder",
            description = "Cancel a show reminder by ID or title.",
            properties = buildJsonObject {
                put("reminder_id", propString("Reminder ID"))
                put("show_title", propString("Show title"))
            },
            required = emptyList()
        ))
        add(toolDef(
            name = "toggle_ai_cc",
            description = "Toggle on-device AI captions.",
            properties = buildJsonObject {
                put("enabled", buildJsonObject {
                    put("type", "boolean")
                    put("description", "true=on, false=off")
                })
            },
            required = listOf("enabled")
        ))
        add(toolDef(
            name = "tv_power",
            description = "HDMI-CEC TV power control.",
            properties = buildJsonObject {
                put("action", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        add(kotlinx.serialization.json.JsonPrimitive("wake"))
                        add(kotlinx.serialization.json.JsonPrimitive("sleep"))
                        add(kotlinx.serialization.json.JsonPrimitive("toggle"))
                    })
                    put("description", "Power action")
                })
            },
            required = listOf("action")
        ))
        add(toolDef(
            name = "list_apps",
            description = "List installed apps and deep-link shortcuts.",
            properties = buildJsonObject {},
            required = emptyList()
        ))
        add(toolDef(
            name = "launch_app",
            description = "Launch an installed TV app.",
            properties = buildJsonObject {
                put("app", propString("App name or package ID"))
            },
            required = listOf("app")
        ))
        add(toolDef(
            name = "open_deep_link",
            description = "Open a deep-link URI.",
            properties = buildJsonObject {
                put("uri", propString("Deep-link URI"))
                put("app_package", propString("Optional app/package"))
            },
            required = listOf("uri")
        ))
        add(toolDef(
            name = "run_shortcut",
            description = "Run a saved deep-link shortcut.",
            properties = buildJsonObject {
                put("shortcut", propString("Shortcut name or ID"))
                put("param", propString("Optional parameter"))
            },
            required = listOf("shortcut")
        ))
        add(toolDef(
            name = "control_other_tv",
            description = "Control another Xtream TV on Tailscale.",
            properties = buildJsonObject {
                put("tv", propString("Target TV hostname"))
                put("action", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("pause", "stop", "sleep", "wake", "tune_channel", "ask").forEach {
                            add(kotlinx.serialization.json.JsonPrimitive(it))
                        }
                    })
                    put("description", "Action")
                })
                put("arg", propString("Optional argument"))
            },
            required = listOf("tv", "action")
        ))
        add(toolDef(
            name = "playback_control",
            description = "Playback, seek, skip ad, or volume.",
            properties = buildJsonObject {
                put("action", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf(
                            "play_pause",
                            "rewind",
                            "fast_forward",
                            "stop",
                            "mute",
                            "volume_up",
                            "volume_down",
                            "skip_commercial",
                            "go_live",
                            "seek_relative"
                        ).forEach {
                            add(kotlinx.serialization.json.JsonPrimitive(it))
                        }
                    })
                })
                put("steps", propInt("1-5"))
                put("seconds", propInt("+/-s"))
            },
            required = listOf("action")
        ))
        add(toolDef(
            name = "restart_show",
            description = "Restart live show from start via Catch-Up.",
            properties = buildJsonObject {
                put("channel", propString("Optional channel"))
            },
            required = emptyList()
        ))
        add(toolDef(
            name = "sleep_timer",
            description = "Set, check, or cancel HDMI-CEC sleep timer.",
            properties = buildJsonObject {
                put("action", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("set", "status", "cancel").forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    })
                    put("description", "Action")
                })
                put("minutes", propInt("Minutes from now"))
                put("when_show_ends", buildJsonObject {
                    put("type", "boolean")
                    put("description", "Sleep when show ends")
                })
            },
            required = listOf("action")
        ))
        add(toolDef(
            name = "whats_on_favorites",
            description = "Show what is on pinned favorite channels.",
            properties = buildJsonObject {},
            required = emptyList()
        ))
        add(toolDef(
            name = "previous_channel",
            description = "Switch to previous live channel.",
            properties = buildJsonObject {},
            required = emptyList()
        ))
        add(toolDef(
            name = "toggle_favorite",
            description = "Favorite or unfavorite a live channel.",
            properties = buildJsonObject {
                put("channel", propString("Optional channel"))
            },
            required = emptyList()
        ))
        add(toolDef(
            name = "search_vod",
            description = "Search movies, series, and Continue Watching.",
            properties = buildJsonObject {
                put("query", propString("Title or genre"))
                put("kind", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("all", "continue", "movie", "series").forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    })
                })
            },
            required = listOf("query")
        ))
        add(toolDef(
            name = "play_vod",
            description = "Resume or play a movie/series.",
            properties = buildJsonObject {
                put("query", propString("Title or ID"))
                put("kind", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("auto", "continue", "movie", "series").forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    })
                })
                put("resume_latest", buildJsonObject {
                    put("type", "boolean")
                    put("description", "Resume latest item")
                })
            },
            required = emptyList()
        ))
        add(toolDef(
            name = "find_live_sports",
            description = "Find live/upcoming games, scores, and channels.",
            properties = buildJsonObject {
                put("league", propString("all/nfl/nba/mlb/nhl/ncaaf/ncaab/mls/epl"))
                put("team", propString("Optional team"))
                put("live_only", buildJsonObject {
                    put("type", "boolean")
                    put("description", "Live only")
                })
            },
            required = emptyList()
        ))
        add(toolDef(
            name = "what_did_they_say",
            description = "Read recent AI CC captions.",
            properties = buildJsonObject {
                put("seconds", propInt("Lookback seconds (10-1800)"))
            },
            required = emptyList()
        ))
        add(toolDef(
            name = "get_game_stats",
            description = "Get live box score, stats, and plays for current or specified game.",
            properties = buildJsonObject {
                put("query", propString("Optional team"))
                put("league", propString("Optional league"))
                put("event_id", propString("Optional event ID"))
            },
            required = emptyList()
        ))
        add(toolDef(
            name = "catch_me_up",
            description = "Recap recent action in current game or show.",
            properties = buildJsonObject {
                put("query", propString("Optional team"))
                put("minutes", propInt("Lookback minutes (1-10)"))
            },
            required = emptyList()
        ))
        add(toolDef(
            name = "run_routine",
            description = "Run a saved TV routine/macro (e.g. Bedtime, Game Night).",
            properties = buildJsonObject {
                put("routine", propString("Routine name or ID"))
            },
            required = listOf("routine")
        ))
        add(toolDef(
            name = "pin_game_score",
            description = "Pin, unpin, or clear live game score bug in TV corner.",
            properties = buildJsonObject {
                put("query", propString("Optional team or event ID"))
                put("action", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("toggle", "pin", "unpin", "clear").forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    })
                })
            },
            required = emptyList()
        ))
        add(toolDef(
            name = "jump_to_moment",
            description = "Search quote, jump highlight, or bookmark.",
            properties = buildJsonObject {
                put("action", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("search_quote", "next_highlight", "prev_highlight", "bookmark", "list").forEach {
                            add(kotlinx.serialization.json.JsonPrimitive(it))
                        }
                    })
                })
                put("query", propString("Keyword/label"))
            },
            required = listOf("action")
        ))
        add(toolDef(
            name = "player_settings",
            description = "Audio, CC style, or track language.",
            properties = buildJsonObject {
                put("audio_profile", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("off", "smart_tv_2_1", "night_mode").forEach {
                            add(kotlinx.serialization.json.JsonPrimitive(it))
                        }
                    })
                })
                put("native_cc", buildJsonObject {
                    put("type", "boolean")
                })
                put("caption_size", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("small", "medium", "large", "extra_large").forEach {
                            add(kotlinx.serialization.json.JsonPrimitive(it))
                        }
                    })
                })
                put("caption_color", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("white", "yellow", "cyan", "green", "amber", "magenta").forEach {
                            add(kotlinx.serialization.json.JsonPrimitive(it))
                        }
                    })
                })
                put("caption_position", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("bottom", "bottom_high", "top_lower", "top").forEach {
                            add(kotlinx.serialization.json.JsonPrimitive(it))
                        }
                    })
                })
                put("audio_language", propString("e.g. en/es"))
                put("subtitle_language", propString("e.g. en/es"))
            },
            required = emptyList()
        ))
        add(toolDef(
            name = "tv_intelligence",
            description = "Live X-Ray or Tonight picks.",
            properties = buildJsonObject {
                put("mode", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("xray", "curate").forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    })
                })
                put("mood", propString("Mood"))
                put("open_ui", buildJsonObject {
                    put("type", "boolean")
                })
            },
            required = listOf("mode")
        ))
        add(toolDef(
            name = "device_network",
            description = "Diagnostics, Wi-Fi, Tailscale, or free RAM.",
            properties = buildJsonObject {
                put("action", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf(
                            "diagnostics",
                            "wifi_status",
                            "wifi_connect",
                            "tailscale_status",
                            "tailscale_connect",
                            "tailscale_disconnect",
                            "tailscale_exit_node",
                            "free_memory"
                        ).forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    })
                })
                put("arg", propString("SSID/node"))
            },
            required = listOf("action")
        ))
        add(toolDef(
            name = "play_in_app",
            description = "Search or open streaming app.",
            properties = buildJsonObject {
                put("app", propString("App"))
                put("query", propString("Title/ch"))
                put("mode", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("search", "open", "live").forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    })
                })
            },
            required = listOf("app")
        ))
        add(toolDef(
            name = "watch_automation",
            description = "Alerts, heartbeats, and cron rules.",
            properties = buildJsonObject {
                put("action", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("create", "list", "delete", "toggle", "run_now").forEach {
                            add(kotlinx.serialization.json.JsonPrimitive(it))
                        }
                    })
                })
                put("rule_id", propString("ID/name"))
                put("name", propString("Name"))
                put("trigger_type", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("close_game", "commercial_end", "game_start", "cron", "heartbeat").forEach {
                            add(kotlinx.serialization.json.JsonPrimitive(it))
                        }
                    })
                })
                put("cron_expr", propString("5-field"))
                put("interval_minutes", propInt("5-1440"))
                put("team_or_league", propString("Team/lg"))
                put("point_margin", propInt("1-30"))
                put("action_type", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("notify", "tune_channel", "tune_game", "run_routine", "call_webhook", "ask_assistant", "curate_tonight").forEach {
                            add(kotlinx.serialization.json.JsonPrimitive(it))
                        }
                    })
                })
                put("action_arg", propString("Target"))
                put("one_shot", buildJsonObject {
                    put("type", "boolean")
                })
            },
            required = listOf("action")
        ))
        add(toolDef(
            name = "call_webhook",
            description = "Trigger saved webhook.",
            properties = buildJsonObject {
                put("name", propString("Name/ID"))
                put("payload", propString("Payload"))
            },
            required = listOf("name")
        ))
        add(toolDef(
            name = "web_lookup",
            description = "Weather or fact lookup.",
            properties = buildJsonObject {
                put("query", propString("Query"))
                put("kind", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("auto", "weather", "fact").forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    })
                })
            },
            required = listOf("query")
        ))
        add(toolDef(
            name = "update_soul",
            description = "Save or remove a preference in SOUL.md (teams, leagues, taste, vibe).",
            properties = buildJsonObject {
                put("section", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("favorite_teams", "favorite_leagues", "viewing_taste", "spoilers_alerts", "curator_guidance", "vibe", "notes")
                            .forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    })
                })
                put("entry", propString("Preference"))
                put("mode", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("add", "remove").forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    })
                })
            },
            required = listOf("section", "entry")
        ))
        add(toolDef(
            name = "recall_history",
            description = "Search quotes across channels or recall recent channels/actions.",
            properties = buildJsonObject {
                put("kind", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("quote", "channels", "interactions").forEach {
                            add(kotlinx.serialization.json.JsonPrimitive(it))
                        }
                    })
                })
                put("query", propString("Quote/keyword"))
                put("minutes", propInt("Lookback min"))
            },
            required = listOf("kind")
        ))
    }

    private fun gameStatsSummaryToJsonObject(s: GameStatsSummary, compact: Boolean = false): JsonObject = buildJsonObject {
        put("ok", true)
        if (!compact) put("eventId", s.eventId)
        put("league", s.league)
        put("state", s.state)
        put("status", s.statusDetail)
        if (!compact) {
            put("awayTeam", s.awayTeam)
            put("awayAbbrev", s.awayAbbrev)
            put("awayScore", s.awayScore)
            put("homeTeam", s.homeTeam)
            put("homeAbbrev", s.homeAbbrev)
            put("homeScore", s.homeScore)
        }
        put("score", "${s.awayAbbrev.ifBlank { s.awayTeam }} ${s.awayScore} - ${s.homeScore} ${s.homeAbbrev.ifBlank { s.homeTeam }}")
        if (s.situationText.isNotBlank() || !compact) put("situation", s.situationText)
        if (!compact) {
            put("awayLinescores", buildJsonArray { s.awayLinescores.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
            put("homeLinescores", buildJsonArray { s.homeLinescores.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        }
        if (s.awayWinPct != null && s.homeWinPct != null) {
            put("winProbability", buildJsonObject {
                put("awayPct", s.awayWinPct)
                put("homePct", s.homeWinPct)
            })
        }
        put("teamStats", buildJsonArray {
            s.teamStats.take(if (compact) 4 else s.teamStats.size).forEach { ts ->
                add(buildJsonObject {
                    put("label", ts.label)
                    put("away", ts.awayValue)
                    put("home", ts.homeValue)
                })
            }
        })
        put("leaders", buildJsonArray {
            s.leaders.take(if (compact) 3 else s.leaders.size).forEach { l ->
                add(buildJsonObject {
                    put("team", l.teamAbbrev)
                    put("category", l.category)
                    put("player", l.playerName)
                    put("value", l.displayValue)
                })
            }
        })
        if (!compact) {
            put("topPlayers", buildJsonArray {
                s.topPlayers.forEach { p ->
                    add(buildJsonObject {
                        put("team", p.teamAbbrev)
                        put("player", p.playerName)
                        put("line", p.summaryLine)
                    })
                }
            })
            put("recentPlays", buildJsonArray {
                s.recentPlays.forEach { play ->
                    add(buildJsonObject {
                        put("clock", play.clock)
                        put("period", play.period)
                        put("text", play.text)
                    })
                }
            })
        }
    }

    internal fun compactLocalToolOutput(raw: String, maxChars: Int = MAX_LOCAL_TOOL_OUTPUT_CHARS): String {
        if (raw.length <= maxChars) return raw
        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
        if (obj != null) {
            val mutable = obj.toMutableMap()
            val arrayKeys = listOf("hits", "visits", "events", "results", "games", "favorites", "picks", "rules", "teamStats", "leaders", "bullets", "appNames", "shortcutNames", "apps", "shortcuts")
            for (k in arrayKeys) {
                val arr = mutable[k] as? JsonArray ?: continue
                var items = arr.toList()
                while (items.isNotEmpty() && JsonObject(mutable).toString().length > maxChars) {
                    items = items.dropLast(1)
                    mutable[k] = JsonArray(items)
                    if (mutable.containsKey("count")) mutable["count"] = kotlinx.serialization.json.JsonPrimitive(items.size)
                }
                if (JsonObject(mutable).toString().length <= maxChars) {
                    mutable["truncated"] = kotlinx.serialization.json.JsonPrimitive(true)
                    val candidate = JsonObject(mutable).toString()
                    if (candidate.length <= maxChars) return candidate
                }
            }
            for (k in listOf("transcript", "summary", "response", "message", "description")) {
                val v = (mutable[k] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull ?: continue
                if (v.length > 220) {
                    mutable[k] = kotlinx.serialization.json.JsonPrimitive(v.take(219).trimEnd() + "…")
                    val candidate = JsonObject(mutable).toString()
                    if (candidate.length <= maxChars) return candidate
                }
            }
        }
        val previewLimit = (maxChars - 64).coerceAtLeast(40)
        return buildJsonObject {
            put("ok", true)
            put("truncated", true)
            put("preview", raw.take(previewLimit))
        }.toString()
    }

    internal fun estimateLocalPromptTokens(
        conversation: List<JsonObject>,
        tools: JsonArray,
        hasImage: Boolean
    ): Int {
        val toolsChars = tools.toString().length
        var proseChars = 0
        var toolOutChars = 0
        for (msg in conversation) {
            val role = msg["role"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val contentStr = msg["content"]?.toString().orEmpty()
            if (role == "tool") {
                toolOutChars += contentStr.length
            } else {
                proseChars += contentStr.length
            }
        }
        val imageTokens = if (hasImage) 260 else 0
        return (toolsChars / 3) + ((proseChars * 10) / 35) + (toolOutChars / 3) + imageTokens + 256
    }

    internal fun enforceLocalContextBudget(
        conversation: MutableList<JsonObject>,
        tools: JsonArray,
        hasImage: Boolean,
        maxContextTokens: Int = LocalLlmManager.CONTEXT_SIZE
    ): Int {
        val target = maxContextTokens - 256
        if (estimateLocalPromptTokens(conversation, tools, hasImage) <= target) {
            return estimateLocalPromptTokens(conversation, tools, hasImage)
        }
        // 1. Drop prior history turns strictly before the current user turn
        val firstCurrentUserIdx = conversation.indexOfLast { it["role"]?.jsonPrimitive?.contentOrNull == "user" }
        if (firstCurrentUserIdx > 1) {
            for (i in (firstCurrentUserIdx - 1) downTo 1) {
                conversation.removeAt(i)
            }
        }
        if (estimateLocalPromptTokens(conversation, tools, hasImage) <= target) {
            return estimateLocalPromptTokens(conversation, tools, hasImage)
        }
        // 2. Strip volatile caption tail & recent breadcrumb from system prompt
        if (conversation.isNotEmpty() && conversation[0]["role"]?.jsonPrimitive?.contentOrNull == "system") {
            val sys = conversation[0]["content"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val trimmed = sys
                .replace(Regex("""\nLive captions \(last 25s\): [^\n]*"""), "")
                .replace(Regex("""\nRecent: [^\n]*"""), "")
            conversation[0] = buildJsonObject {
                put("role", "system")
                put("content", trimmed)
            }
        }
        if (estimateLocalPromptTokens(conversation, tools, hasImage) <= target) {
            return estimateLocalPromptTokens(conversation, tools, hasImage)
        }
        // 3. Tighten any role="tool" payload > 550 chars
        for (i in conversation.indices) {
            val msg = conversation[i]
            if (msg["role"]?.jsonPrimitive?.contentOrNull == "tool") {
                val content = msg["content"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (content.length > 550) {
                    val map = msg.toMutableMap()
                    map["content"] = kotlinx.serialization.json.JsonPrimitive(compactLocalToolOutput(content, 550))
                    conversation[i] = JsonObject(map)
                }
            }
        }
        return estimateLocalPromptTokens(conversation, tools, hasImage)
    }

    private fun toolDef(
        name: String,
        description: String,
        properties: JsonObject,
        required: List<String>
    ): JsonObject = buildJsonObject {
        put("type", "function")
        put("function", buildJsonObject {
            put("name", name)
            put("description", description)
            put("parameters", buildJsonObject {
                put("type", "object")
                put("properties", properties)
                if (required.isNotEmpty()) {
                    put("required", buildJsonArray {
                        required.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    })
                }
            })
        })
    }

    private fun propString(desc: String): JsonObject = buildJsonObject {
        put("type", "string")
        put("description", desc)
    }

    private fun propInt(desc: String): JsonObject = buildJsonObject {
        put("type", "integer")
        put("description", desc)
    }

    private fun isLocalOrPrivateEndpoint(rawUrl: String): Boolean {
        val clean = rawUrl.trim()
        if (clean.isBlank()) return false
        val host = runCatching { java.net.URI(clean).host.orEmpty() }.getOrDefault("").lowercase()
        return host == "localhost" ||
            host.startsWith("127.") ||
            host.startsWith("192.168.") ||
            host.startsWith("10.") ||
            host.startsWith("100.") ||
            host.endsWith(".ts.net") ||
            host.endsWith(".local")
    }

    private fun JsonObject.str(key: String): String =
        runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull().orEmpty()

    private fun JsonObject.int(key: String): Int? =
        runCatching { this[key]?.jsonPrimitive?.intOrNull }.getOrNull()

    private fun JsonObject.long(key: String): Long? =
        runCatching { this[key]?.jsonPrimitive?.longOrNull }.getOrNull()

    private suspend fun runLocalVisionSubagent(
        subagent: suspend (JsonArray, Int) -> Result<ChatCompletionChoice>,
        frameDataUrl: String,
        userQuestion: String
    ): String? {
        val msgs = JsonArray(
            listOf(
                buildJsonObject {
                    put("role", "system")
                    put(
                        "content",
                        "You are a fast TV screen reader. In 1 short sentence (max 25 words), read any visible scorebug, clock, chyron, logo, or identify what is on screen. Be factual and concise."
                    )
                },
                OpenAiAssistantClient.buildUserMessage(
                    text = "Describe what is visible on this TV frame relevant to: $userQuestion",
                    imageDataUrl = frameDataUrl,
                    detail = "low"
                )
            )
        )
        val raw = subagent(msgs, 80).getOrNull()?.content.orEmpty()
        val cleaned = sanitizeSubagentText(raw)
        if (cleaned.isBlank()) return null
        return if (cleaned.length > 180) cleaned.take(179).trimEnd() + "…" else cleaned
    }

    private suspend fun runLocalSynthesizerSubagent(
        subagent: suspend (JsonArray, Int) -> Result<ChatCompletionChoice>,
        userQuestion: String,
        toolOutputs: List<Pair<String, String>>,
        vibe: String
    ): String? {
        val sysContent = buildString {
            append("You are a concise TV voice assistant. Answer the user in 1-2 short spoken sentences using ONLY the tool data provided. Never output JSON, markdown, or tool calls.")
            if (vibe.isNotBlank()) {
                append("\nTone: ")
                append(vibe.trim().take(80))
            }
        }
        val dataBlock = toolOutputs
            .joinToString("\n") { (name, jsonText) -> "$name: $jsonText" }
            .let { if (it.length > 1_200) it.take(1_199) + "…" else it }
        val msgs = JsonArray(
            listOf(
                buildJsonObject {
                    put("role", "system")
                    put("content", sysContent)
                },
                OpenAiAssistantClient.buildUserMessage("Question: $userQuestion\nTool data:\n$dataBlock")
            )
        )
        val raw = subagent(msgs, 128).getOrNull()?.content.orEmpty()
        return sanitizeSubagentText(raw).takeIf { it.isNotBlank() }
    }

    private fun sanitizeSubagentText(raw: String): String {
        return raw
            .replace(toolCallBlockRegex, "")
            .replace(xmlToolCallRegex, "")
            .replace(whitespaceCollapseRegex, " ")
            .trim()
    }

    companion object {
        private val toolCallBlockRegex = Regex("""<\|tool_call_start\|>[\s\S]*?<\|tool_call_end\|>""")
        private val xmlToolCallRegex = Regex("""<tool_call>[\s\S]*?</tool_call>""")
        private val whitespaceCollapseRegex = Regex("""\s+""")
        private const val LOCAL_BASE_SYSTEM_PROMPT =
            "You are a concise TV voice assistant inside an Android TV IPTV launcher. " +
                "Use the provided tools when needed. Reply in 1-2 short sentences for TV display and speech."
        private const val MAX_HISTORY_TURNS = 8
        private const val LOCAL_HISTORY_TURNS = 2
        private const val LOCAL_HISTORY_TURN_MAX_CHARS = 160
        private const val MAX_TOOL_ROUNDS = 4
        private const val MAX_LOCAL_TOOL_ROUNDS = 2
        internal const val MAX_LOCAL_TOOL_OUTPUT_CHARS = 1_100
        private val DIRECT_ACTION_TOOLS = setOf(
            "change_channel",
            "previous_channel",
            "toggle_ai_cc",
            "tv_power",
            "playback_control",
            "restart_show",
            "toggle_favorite",
            "launch_app",
            "open_deep_link",
            "run_shortcut",
            "cancel_reminder",
            "control_other_tv",
            "play_vod",
            "run_routine",
            "pin_game_score",
            "player_settings",
            "play_in_app",
            "call_webhook",
            "update_soul"
        )

        fun formatLocalTime(epochMs: Long): String {
            if (epochMs <= 0L) return "Unknown time"
            return SimpleDateFormat("EEE h:mm a", Locale.getDefault()).format(Date(epochMs))
        }
    }
}
