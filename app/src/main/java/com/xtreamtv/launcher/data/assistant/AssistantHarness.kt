package com.xtreamtv.launcher.data.assistant

import com.xtreamtv.launcher.data.harness.CatchMeUpResult
import com.xtreamtv.launcher.data.harness.DeepLinkLaunchResult
import com.xtreamtv.launcher.data.harness.DeepLinkShortcut
import com.xtreamtv.launcher.data.harness.GameStatsSummary
import com.xtreamtv.launcher.data.harness.SportsMatchSuggestion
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
    private val onLocalTts: (suspend (text: String) -> Result<ByteArray>)? = null,
    private val onSystemTts: (suspend (text: String, voice: String) -> Result<ByteArray>)? = null,
    private val onLocalStt: (suspend (audioBytes: ByteArray, mimeType: String) -> Result<String>)? = null,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val historyLock = Any()
    private val history = ArrayDeque<AssistantTurn>()

    fun currentHistory(): List<AssistantTurn> = synchronized(historyLock) { history.toList() }

    fun clearHistory() = synchronized(historyLock) { history.clear() }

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
        synthesizeTts: Boolean = true
    ): AssistantReply {
        val cleanInput = userText.trim()
        if (cleanInput.isBlank()) {
            return AssistantReply(transcript = "", reply = "Please ask a question or give a command.", error = "Blank input")
        }

        val settings = settingsProvider()
        val baseUrl = settings.assistantBaseUrl
        val apiKey = settings.assistantApiKey
        val chatModel = settings.assistantChatModel
        val nowMs = nowMsProvider()
        val nowPlaying = nowPlayingProvider()

        val conversation = mutableListOf<JsonObject>()
        conversation.add(
            buildJsonObject {
                put("role", "system")
                put("content", buildSystemPrompt(nowMs, nowPlaying))
            }
        )
        synchronized(historyLock) {
            history.takeLast(MAX_HISTORY_TURNS).forEach { turn ->
                conversation.add(
                    buildJsonObject {
                        put("role", turn.role)
                        put("content", turn.text)
                    }
                )
            }
        }
        conversation.add(
            buildJsonObject {
                put("role", "user")
                put("content", cleanInput)
            }
        )

        val tools = buildToolsSchema()
        val actions = mutableListOf<AssistantActionResult>()
        var finalReply: String? = null

        for (round in 0 until MAX_TOOL_ROUNDS) {
            val result = client.chatCompletion(
                baseUrl = baseUrl,
                apiKey = apiKey,
                model = chatModel,
                messages = JsonArray(conversation),
                tools = tools
            )
            val choice = result.getOrElse { err ->
                return AssistantReply(
                    transcript = cleanInput,
                    reply = "Sorry, I couldn't reach the assistant API: ${err.message}",
                    actions = actions,
                    error = err.message
                )
            }

            if (choice.toolCalls.isEmpty()) {
                finalReply = choice.content?.trim().orEmpty().ifBlank { "Done." }
                break
            }

            conversation.add(choice.rawMessage)
            for (tc in choice.toolCalls) {
                val (toolOutput, actionSummary) = executeTool(tc)
                if (actionSummary != null) {
                    actions.add(AssistantActionResult(tool = tc.name, summary = actionSummary))
                }
                conversation.add(
                    buildJsonObject {
                        put("role", "tool")
                        put("tool_call_id", tc.id)
                        put("content", toolOutput)
                    }
                )
            }
        }

        val replyText = finalReply ?: actions.lastOrNull()?.summary ?: "Done."

        synchronized(historyLock) {
            history.addLast(AssistantTurn("user", cleanInput, nowMs))
            history.addLast(AssistantTurn("assistant", replyText, nowMsProvider(), actions = actions.toList()))
            while (history.size > MAX_HISTORY_TURNS) {
                history.removeFirst()
            }
        }

        val useLocalTts = synthesizeTts &&
            settings.assistantTtsModel.equals(LocalTtsManager.LOCAL_MODEL_ID, ignoreCase = true) &&
            onLocalTts != null
        val useSystemTts = synthesizeTts &&
            settings.assistantTtsModel.equals(SYSTEM_MODEL_ID, ignoreCase = true) &&
            onSystemTts != null
        val audioResult: Pair<ByteArray?, String> = when {
            useLocalTts -> onLocalTts!!.invoke(replyText).getOrNull() to "audio/wav"
            useSystemTts -> onSystemTts!!.invoke(replyText, settings.assistantTtsVoice).getOrNull() to "audio/wav"
            synthesizeTts && settings.assistantTtsModel.isNotBlank() -> client.synthesizeSpeech(
                baseUrl = baseUrl,
                apiKey = apiKey,
                model = settings.assistantTtsModel,
                voice = settings.assistantTtsVoice,
                text = replyText
            ).getOrNull() to "audio/mpeg"
            else -> null to "audio/mpeg"
        }

        return AssistantReply(
            transcript = cleanInput,
            reply = replyText,
            actions = actions,
            audioMp3 = audioResult.first,
            audioMimeType = audioResult.second
        )
    }

    private suspend fun executeTool(call: ChatToolCall): Pair<String, String?> {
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
                val needHydration = candidates.filter { it.guidePrograms.isEmpty() }.take(12)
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
                                    put("streamId", ch.streamId)
                                    put("channelName", ch.name)
                                    put("channelNumber", ch.number)
                                    put("title", prog.title)
                                    put("description", prog.description.take(120))
                                    put("startTimeMs", prog.startTimeMs)
                                    put("startTimeLocal", formatLocalTime(prog.startTimeMs))
                                    put("isLiveNow", prog.isLiveAt(nowMs))
                                    put("minutesUntilStart", minsUntil)
                                }
                            )
                        }
                    }
                }
                val sorted = hits
                    .sortedBy { it["startTimeMs"]?.jsonPrimitive?.longOrNull ?: Long.MAX_VALUE }
                    .take(15)
                buildJsonObject {
                    put("ok", true)
                    put("query", query)
                    put("count", sorted.size)
                    put("results", JsonArray(sorted))
                }.toString() to if (sorted.isNotEmpty()) "Found ${sorted.size} guide results for '$query'" else null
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
                }.toString() to null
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
                val summary = if (enabled) "Turned AI captions on" else "Turned AI captions off"
                buildJsonObject {
                    put("ok", onToggleAiCc != null)
                    put("aiCcEnabled", enabled)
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
                            buildJsonObject { put("ok", true); put("message", msg) }.toString() to if (action == "status") null else msg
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
                    val items = favChannels.take(15).map { ch ->
                        val resolved = hydratedMap[ch.streamId] ?: ch
                        buildJsonObject {
                            put("streamId", resolved.streamId)
                            put("number", resolved.number)
                            put("name", resolved.name)
                            put("currentProgram", resolved.currentProgram?.title ?: "")
                            put("remainingMinutes", resolved.currentProgram?.remainingMinutes(nowMs) ?: -1)
                            put("nextProgram", resolved.nextProgram?.title ?: "")
                        }
                    }
                    buildJsonObject {
                        put("ok", true)
                        put("count", items.size)
                        put("favorites", JsonArray(items))
                    }.toString() to null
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
                val capped = results.take(12)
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

            "find_live_sports" -> {
                val league = args.str("league").ifBlank { "all" }
                val team = args.str("team")
                val liveOnly = args["live_only"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false
                val handler = onFindLiveSports
                if (handler == null) {
                    buildJsonObject { put("ok", false); put("error", "Live sports lookup unavailable") }.toString() to null
                } else {
                    val games = handler.invoke(league, team, liveOnly).take(12)
                    buildJsonObject {
                        put("ok", true)
                        put("count", games.size)
                        put("games", buildJsonArray {
                            games.forEach { s ->
                                val g = s.game
                                add(buildJsonObject {
                                    put("league", g.league)
                                    put("shortName", g.shortName)
                                    put("name", g.name)
                                    put("state", g.state)
                                    put("status", g.statusDetail)
                                    put("score", if (g.awayTeam.isNotBlank() && g.homeTeam.isNotBlank()) "${g.awayTeam} ${g.awayScore} - ${g.homeTeam} ${g.homeScore}" else "")
                                    put("broadcasts", buildJsonArray { g.broadcasts.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
                                    put("matchedChannels", buildJsonArray {
                                        s.matchedChannels.forEach { (sid, cname) ->
                                            add(buildJsonObject {
                                                put("streamId", sid)
                                                put("name", cname)
                                            })
                                        }
                                    })
                                    put("suggestedApps", buildJsonArray { s.suggestedApps.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
                                })
                            }
                        })
                    }.toString() to null
                }
            }

            "what_did_they_say" -> {
                val seconds = (args.int("seconds") ?: 60).coerceIn(10, 90)
                val (enabled, transcript) = onGetRecentCaptions?.invoke(seconds) ?: (false to "")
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
                }.toString() to null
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
                        buildJsonObject {
                            put("ok", false)
                            put("error", "No active or matching sports game found.")
                        }.toString() to null
                    } else {
                        gameStatsSummaryToJsonObject(summary).toString() to null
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
                    buildJsonObject {
                        put("ok", true)
                        put("headline", recap.headline)
                        put("summary", recap.summary)
                        put("source", recap.source)
                        put("usedLlm", recap.usedLlm)
                        put("bullets", buildJsonArray { recap.bullets.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
                    }.toString() to null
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

    private fun buildSystemPrompt(nowMs: Long, nowPlaying: RemoteNowPlaying): String {
        val nowStr = SimpleDateFormat("EEE, MMM d, yyyy h:mm a", Locale.getDefault()).format(Date(nowMs))
        val playingLine = if (nowPlaying.isPlaying) {
            "Currently playing: ${nowPlaying.title} (${nowPlaying.subtitle})."
        } else {
            "Current screen: ${nowPlaying.screen}."
        }
        val appNames = onListApps?.invoke().orEmpty().take(20).map { it.label }
        val shortcutNames = onListShortcuts?.invoke().orEmpty().take(25).map { it.name }
        val tvPeerNames = onListTvPeers?.invoke().orEmpty().filter { it.online }.take(10).map { it.hostName }
        val appsLine = if (appNames.isNotEmpty()) "Installed apps: ${appNames.joinToString(", ")}." else ""
        val shortcutsLine = if (shortcutNames.isNotEmpty()) "Saved deep-link shortcuts: ${shortcutNames.joinToString(", ")}." else ""
        val peersLine = if (tvPeerNames.isNotEmpty()) "Other online TVs on tailnet: ${tvPeerNames.joinToString(", ")}." else ""
        val customNote = settingsProvider().assistantCustomPrompt.trim()
        val customLine = if (customNote.isNotBlank()) "\nUser preferences: $customNote" else ""
        return """
            You are a concise, helpful living-room TV voice assistant inside an Android TV IPTV launcher.
            Current local date/time: $nowStr (epochMs=$nowMs).
            $playingLine
            $appsLine
            $shortcutsLine
            $peersLine
            Use the provided tools to change channels, jump back to the previous channel, check/toggle favorites, search the live TV guide or live sports scoreboards (pull detailed box score stats or quick 'catch me up' recaps for games and shows), search/resume movies and series, control playback/volume, restart live shows via Catch-Up, set a sleep timer, set/list/cancel show reminders, toggle or recall recent AI closed captions, turn the TV on/off via HDMI-CEC, launch installed apps, run saved deep-link shortcuts, open specific app deep links, or control other TVs on the tailnet.
            Keep replies short (1-2 sentences) so they read and speak naturally on a TV.$customLine
        """.trimIndent()
    }

    private fun buildToolsSchema(): JsonArray = buildJsonArray {
        add(toolDef(
            name = "change_channel",
            description = "Tune live TV to a channel by name or channel number.",
            properties = buildJsonObject {
                put("query", propString("Channel name or number, e.g. 'CNN', 'ESPN', or '200'"))
            },
            required = listOf("query")
        ))
        add(toolDef(
            name = "search_guide",
            description = "Search the TV guide for current and upcoming show times by show or channel name.",
            properties = buildJsonObject {
                put("query", propString("Show title, keyword, or channel name"))
                put("hours_ahead", propInt("How many hours ahead to search (default 24, max 168)"))
            },
            required = listOf("query")
        ))
        add(toolDef(
            name = "set_reminder",
            description = "Schedule a TV reminder before an upcoming show starts. If start_time_ms is omitted or 0, look up the next matching airing from the guide.",
            properties = buildJsonObject {
                put("channel_query", propString("Channel name or number"))
                put("show_title", propString("Show title to remind about"))
                put("start_time_ms", propInt("Optional start timestamp in epoch milliseconds"))
                put("lead_minutes", propInt("Minutes before start time to alert (default 2)"))
            },
            required = listOf("show_title")
        ))
        add(toolDef(
            name = "list_reminders",
            description = "List all scheduled upcoming TV show reminders.",
            properties = buildJsonObject {},
            required = emptyList()
        ))
        add(toolDef(
            name = "cancel_reminder",
            description = "Cancel a scheduled TV show reminder by ID or show title.",
            properties = buildJsonObject {
                put("reminder_id", propString("Reminder ID"))
                put("show_title", propString("Show title keyword"))
            },
            required = emptyList()
        ))
        add(toolDef(
            name = "toggle_ai_cc",
            description = "Turn on-device AI closed captions on or off.",
            properties = buildJsonObject {
                put("enabled", buildJsonObject {
                    put("type", "boolean")
                    put("description", "true to enable AI captions, false to disable")
                })
            },
            required = listOf("enabled")
        ))
        add(toolDef(
            name = "tv_power",
            description = "Wake up, put to sleep, or toggle TV power over HDMI-CEC.",
            properties = buildJsonObject {
                put("action", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        add(kotlinx.serialization.json.JsonPrimitive("wake"))
                        add(kotlinx.serialization.json.JsonPrimitive("sleep"))
                        add(kotlinx.serialization.json.JsonPrimitive("toggle"))
                    })
                    put("description", "wake to turn TV on, sleep to put TV in standby, or toggle")
                })
            },
            required = listOf("action")
        ))
        add(toolDef(
            name = "list_apps",
            description = "List installed TV apps and saved deep-link shortcuts.",
            properties = buildJsonObject {},
            required = emptyList()
        ))
        add(toolDef(
            name = "launch_app",
            description = "Launch an installed TV app by name or package ID (e.g. 'Netflix', 'Disney+', 'HBO Max', 'Prime Video', 'Paramount+', 'MLB', 'Channels DVR', 'Hulu', 'ESPN', 'Plex').",
            properties = buildJsonObject {
                put("app", propString("App name or Android package ID"))
            },
            required = listOf("app")
        ))
        add(toolDef(
            name = "open_deep_link",
            description = "Open a specific deep-link URI directly (e.g. netflix://..., channels://watch/channel/200, https://www.mlb.com/tv/g..., https://play.max.com/video/watch/...).",
            properties = buildJsonObject {
                put("uri", propString("Deep-link URI with scheme (https://, channels://, mlb://, plex://, etc.)"))
                put("app_package", propString("Optional target app name or package ID"))
            },
            required = listOf("uri")
        ))
        add(toolDef(
            name = "run_shortcut",
            description = "Run a built-in or user-saved deep-link shortcut by name or ID, passing an optional parameter (channel number, content ID, or search query).",
            properties = buildJsonObject {
                put("shortcut", propString("Shortcut name or ID (e.g. 'Channels DVR Channel', 'Netflix Search', 'MLB.tv Game', 'Paramount+ Live TV')"))
                put("param", propString("Optional single parameter for {id}, {channel}, or {query} placeholders"))
            },
            required = listOf("shortcut")
        ))
        add(toolDef(
            name = "control_other_tv",
            description = "Send a command to another Xtream TV stick on the Tailscale tailnet.",
            properties = buildJsonObject {
                put("tv", propString("Target TV hostname or DNS name (e.g. 'xtream-bedroom')"))
                put("action", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("pause", "stop", "sleep", "wake", "tune_channel", "ask").forEach {
                            add(kotlinx.serialization.json.JsonPrimitive(it))
                        }
                    })
                    put("description", "Action to perform on the target TV")
                })
                put("arg", propString("Optional argument (channel ID for tune_channel, or prompt text for ask)"))
            },
            required = listOf("tv", "action")
        ))
        add(toolDef(
            name = "playback_control",
            description = "Control current playback and TV volume (play/pause, rewind, fast forward, stop, mute, volume up/down).",
            properties = buildJsonObject {
                put("action", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("play_pause", "rewind", "fast_forward", "stop", "mute", "volume_up", "volume_down").forEach {
                            add(kotlinx.serialization.json.JsonPrimitive(it))
                        }
                    })
                    put("description", "Playback or volume action")
                })
                put("steps", propInt("Optional repeat count (1-5) for volume or seek"))
            },
            required = listOf("action")
        ))
        add(toolDef(
            name = "restart_show",
            description = "Restart the currently airing live show from the beginning using Catch-Up.",
            properties = buildJsonObject {
                put("channel", propString("Optional channel name/number; omit to restart the currently playing channel"))
            },
            required = emptyList()
        ))
        add(toolDef(
            name = "sleep_timer",
            description = "Set, check, or cancel a TV sleep timer (turns off TV via HDMI-CEC when done).",
            properties = buildJsonObject {
                put("action", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("set", "status", "cancel").forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    })
                    put("description", "set, status, or cancel")
                })
                put("minutes", propInt("Minutes from now when action is 'set' (default 30)"))
                put("when_show_ends", buildJsonObject {
                    put("type", "boolean")
                    put("description", "If true, sleep when the currently airing live show ends")
                })
            },
            required = listOf("action")
        ))
        add(toolDef(
            name = "whats_on_favorites",
            description = "List what is currently airing and up next on the user's pinned favorite channels.",
            properties = buildJsonObject {},
            required = emptyList()
        ))
        add(toolDef(
            name = "previous_channel",
            description = "Switch back to the previously watched live TV channel.",
            properties = buildJsonObject {},
            required = emptyList()
        ))
        add(toolDef(
            name = "toggle_favorite",
            description = "Add or remove a live channel from favorites (defaults to currently playing channel).",
            properties = buildJsonObject {
                put("channel", propString("Optional channel name or number"))
            },
            required = emptyList()
        ))
        add(toolDef(
            name = "search_vod",
            description = "Search movies, TV series, and Continue Watching items.",
            properties = buildJsonObject {
                put("query", propString("Title or genre keyword"))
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
            description = "Resume Continue Watching or play/open a movie or TV series by title or ID.",
            properties = buildJsonObject {
                put("query", propString("Movie/series title or ID"))
                put("kind", buildJsonObject {
                    put("type", "string")
                    put("enum", buildJsonArray {
                        listOf("auto", "continue", "movie", "series").forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    })
                })
                put("resume_latest", buildJsonObject {
                    put("type", "boolean")
                    put("description", "Set true to immediately resume the most recent Continue Watching item")
                })
            },
            required = emptyList()
        ))
        add(toolDef(
            name = "find_live_sports",
            description = "Search live and upcoming NFL/NBA/MLB/NHL/college/soccer games, scores, broadcasts, and matching Xtream channels or streaming apps.",
            properties = buildJsonObject {
                put("league", propString("League: all, nfl, nba, mlb, nhl, ncaaf, ncaab, mls, or epl"))
                put("team", propString("Optional team name keyword"))
                put("live_only", buildJsonObject {
                    put("type", "boolean")
                    put("description", "If true, only return games currently in progress")
                })
            },
            required = emptyList()
        ))
        add(toolDef(
            name = "what_did_they_say",
            description = "Read the last 10-90 seconds of on-device AI closed caption transcript to answer what was just said on TV.",
            properties = buildJsonObject {
                put("seconds", propInt("How many seconds back to look (default 60, max 90)"))
            },
            required = emptyList()
        ))
        add(toolDef(
            name = "get_game_stats",
            description = "Get live box score, period linescores, team stats, top player leaders, win probability, and recent plays for the currently playing sports game (omit arguments for the current TV stream) or a specified team/game.",
            properties = buildJsonObject {
                put("query", propString("Optional team or matchup keyword; omit for the currently playing game"))
                put("league", propString("Optional league (nfl, nba, mlb, nhl, ncaaf, ncaab, mls, epl)"))
                put("event_id", propString("Optional ESPN event ID"))
            },
            required = emptyList()
        ))
        add(toolDef(
            name = "catch_me_up",
            description = "Summarize what happened recently in the currently playing sports game or TV show/movie using live box score stats and recent AI CC captions.",
            properties = buildJsonObject {
                put("query", propString("Optional team name to recap a specific game; omit for what is currently playing"))
                put("minutes", propInt("Lookback minutes for caption recap (default 5, max 10)"))
            },
            required = emptyList()
        ))
    }

    private fun gameStatsSummaryToJsonObject(s: GameStatsSummary): JsonObject = buildJsonObject {
        put("ok", true)
        put("eventId", s.eventId)
        put("league", s.league)
        put("state", s.state)
        put("status", s.statusDetail)
        put("awayTeam", s.awayTeam)
        put("awayAbbrev", s.awayAbbrev)
        put("awayScore", s.awayScore)
        put("homeTeam", s.homeTeam)
        put("homeAbbrev", s.homeAbbrev)
        put("homeScore", s.homeScore)
        put("score", "${s.awayAbbrev.ifBlank { s.awayTeam }} ${s.awayScore} - ${s.homeScore} ${s.homeAbbrev.ifBlank { s.homeTeam }}")
        put("situation", s.situationText)
        put("awayLinescores", buildJsonArray { s.awayLinescores.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        put("homeLinescores", buildJsonArray { s.homeLinescores.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        if (s.awayWinPct != null && s.homeWinPct != null) {
            put("winProbability", buildJsonObject {
                put("awayPct", s.awayWinPct)
                put("homePct", s.homeWinPct)
            })
        }
        put("teamStats", buildJsonArray {
            s.teamStats.forEach { ts ->
                add(buildJsonObject {
                    put("label", ts.label)
                    put("away", ts.awayValue)
                    put("home", ts.homeValue)
                })
            }
        })
        put("leaders", buildJsonArray {
            s.leaders.forEach { l ->
                add(buildJsonObject {
                    put("team", l.teamAbbrev)
                    put("category", l.category)
                    put("player", l.playerName)
                    put("value", l.displayValue)
                })
            }
        })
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

    private fun JsonObject.str(key: String): String =
        runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull().orEmpty()

    private fun JsonObject.int(key: String): Int? =
        runCatching { this[key]?.jsonPrimitive?.intOrNull }.getOrNull()

    private fun JsonObject.long(key: String): Long? =
        runCatching { this[key]?.jsonPrimitive?.longOrNull }.getOrNull()

    companion object {
        private const val MAX_HISTORY_TURNS = 8
        private const val MAX_TOOL_ROUNDS = 4

        fun formatLocalTime(epochMs: Long): String {
            if (epochMs <= 0L) return "Unknown time"
            return SimpleDateFormat("EEE h:mm a", Locale.getDefault()).format(Date(epochMs))
        }
    }
}
