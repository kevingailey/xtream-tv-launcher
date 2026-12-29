package com.xtreamtv.launcher.data.assistant

import com.xtreamtv.launcher.data.model.EpgProgram
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.settings.InMemorySettingsStore
import com.xtreamtv.launcher.data.web.LocalWebSettingsServer
import com.xtreamtv.launcher.data.web.RemoteNowPlaying
import com.xtreamtv.launcher.data.web.WebSettingsSnapshot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

class VoiceAssistantTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `OpenAiAssistantClient handles models STT chat and TTS endpoints`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/v1").toString().trimEnd('/')
            val client = OpenAiAssistantClient()

            // /models
            server.enqueue(MockResponse().setBody("""{"data":[{"id":"gpt-4o-mini"},{"id":"whisper-1"},{"id":"tts-1"}]}"""))
            val models = client.listModels(base, "sk-test").getOrThrow()
            assertEquals(listOf("gpt-4o-mini", "tts-1", "whisper-1"), models)
            assertEquals("Bearer sk-test", server.takeRequest().getHeader("Authorization"))

            // /audio/transcriptions
            server.enqueue(MockResponse().setBody("""{"text":"Switch to CNN"}"""))
            val transcript = client.transcribeAudio(base, "", "whisper-1", byteArrayOf(1, 2, 3), "voice.wav", "audio/wav").getOrThrow()
            assertEquals("Switch to CNN", transcript)
            val sttReq = server.takeRequest()
            assertTrue(sttReq.path!!.endsWith("/audio/transcriptions"))

            // /chat/completions
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"role":"assistant","content":"Done."}}]}"""))
            val choice = client.chatCompletion(base, "sk-test", "gpt-4o-mini", buildJsonArray {}, buildJsonArray {}).getOrThrow()
            assertEquals("Done.", choice.content)
            server.takeRequest()

            // /audio/speech
            val mp3Bytes = byteArrayOf(0x49, 0x44, 0x33, 0x03)
            server.enqueue(MockResponse().setBody(Buffer().write(mp3Bytes)))
            val tts = client.synthesizeSpeech(base, "sk-test", "tts-1", "alloy", "Hello").getOrThrow()
            assertTrue(tts.contentEquals(mp3Bytes))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `AssistantHarness executes change_channel search_guide set_reminder list and cancel`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val nowMs = 1_700_000_000_000L
            val gameStartMs = nowMs + 30 * 60_000L
            val channels = listOf(
                LiveChannel(
                    streamId = "266",
                    number = "200",
                    name = "CNN",
                    guidePrograms = listOf(
                        EpgProgram("p1", "Evening News", "Headlines", gameStartMs, gameStartMs + 3_600_000L)
                    )
                ),
                LiveChannel(
                    streamId = "300",
                    number = "206",
                    name = "ESPN",
                    guidePrograms = listOf(
                        EpgProgram("p2", "Monday Night Game", "Football", gameStartMs, gameStartMs + 7_200_000L)
                    )
                )
            )
            var tuned: LiveChannel? = null
            val reminders = ShowReminderStore(storageFile = null, nowMsProvider = { nowMs })
            val base = server.url("/v1").toString().trimEnd('/')
            val harness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = reminders,
                settingsProvider = {
                    LauncherSettings(
                        assistantBaseUrl = base,
                        assistantApiKey = "sk-local",
                        assistantChatModel = "gpt-4o-mini",
                        assistantSttModel = "whisper-1",
                        assistantTtsModel = ""
                    )
                },
                channelsProvider = { channels },
                hydrateChannels = { it },
                nowPlayingProvider = { RemoteNowPlaying(screen = "Home") },
                onTuneChannel = { tuned = it },
                enableLocalFastPath = false,
                nowMsProvider = { nowMs }
            )

            // Turn 1: change_channel short-circuits Round 2 (1 HTTP request)
            server.enqueue(MockResponse().setBody("""
                {"choices":[{"message":{"role":"assistant","tool_calls":[{"id":"c1","type":"function","function":{"name":"change_channel","arguments":"{\"query\":\"CNN\"}"}}]}}]}
            """.trimIndent()))

            val r1 = harness.handleTextTurn("Put on CNN", synthesizeTts = false)
            assertEquals("Switched to CNN.", r1.reply)
            assertEquals(1, server.requestCount)
            assertNotNull(tuned)
            assertEquals("266", tuned!!.streamId)
            assertEquals(1, harness.currentHistory().last().actions.size)
            assertEquals("change_channel", harness.currentHistory().last().actions.first().tool)

            // Turn 2: search_guide + set_reminder (lookup tool still triggers Round 2)
            server.enqueue(MockResponse().setBody("""
                {"choices":[{"message":{"role":"assistant","tool_calls":[
                  {"id":"c2","type":"function","function":{"name":"search_guide","arguments":"{\"query\":\"Monday Night\",\"hours_ahead\":12}"}},
                  {"id":"c3","type":"function","function":{"name":"set_reminder","arguments":"{\"channel_query\":\"ESPN\",\"show_title\":\"Monday Night Game\",\"lead_minutes\":2}"}}
                ]}}]}
            """.trimIndent()))
            server.enqueue(MockResponse().setBody("""
                {"choices":[{"message":{"role":"assistant","content":"I set a reminder for Monday Night Game on ESPN."}}]}
            """.trimIndent()))

            val r2 = harness.handleTextTurn("Remind me about Monday Night Game on ESPN", synthesizeTts = false)
            assertEquals("I set a reminder for Monday Night Game on ESPN.", r2.reply)
            assertEquals(3, server.requestCount)
            assertEquals(1, reminders.listActive(nowMs).size)
            val saved = reminders.listActive(nowMs).first()
            assertEquals("ESPN", saved.channelName)
            assertEquals(gameStartMs, saved.startTimeMs)

            // Turn 3: cancel_reminder short-circuits Round 2 (1 HTTP request)
            server.enqueue(MockResponse().setBody("""
                {"choices":[{"message":{"role":"assistant","tool_calls":[{"id":"c4","type":"function","function":{"name":"cancel_reminder","arguments":"{\"show_title\":\"Monday Night\"}"}}]}}]}
            """.trimIndent()))

            val r3 = harness.handleTextTurn("Cancel my Monday Night reminder", synthesizeTts = false)
            assertEquals("Cancelled reminder for Monday Night Game.", r3.reply)
            assertEquals(4, server.requestCount)
            assertTrue(reminders.listActive(nowMs).isEmpty())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `AssistantHarness executes tv_power tool`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/v1").toString().trimEnd('/')
            var lastPowerAction = ""
            val harness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = ShowReminderStore(storageFile = null),
                settingsProvider = {
                    LauncherSettings(
                        assistantBaseUrl = base,
                        assistantChatModel = "gpt-4o-mini",
                        assistantTtsModel = ""
                    )
                },
                channelsProvider = { emptyList() },
                hydrateChannels = { it },
                nowPlayingProvider = { RemoteNowPlaying() },
                onTuneChannel = {},
                onTvPower = { act ->
                    lastPowerAction = act
                    Result.success("Sent CEC standby")
                },
                enableLocalFastPath = false
            )
            server.enqueue(MockResponse().setBody("""
                {"choices":[{"message":{"role":"assistant","tool_calls":[{"id":"p1","type":"function","function":{"name":"tv_power","arguments":"{\"action\":\"sleep\"}"}}]}}]}
            """.trimIndent()))

            val reply = harness.handleTextTurn("Turn off the TV", synthesizeTts = false)
            assertEquals("sleep", lastPowerAction)
            assertEquals("Put the TV to sleep.", reply.reply)
            assertEquals(1, server.requestCount)
            assertEquals("tv_power", reply.actions.first().tool)
            assertEquals("Put the TV to sleep", reply.actions.first().summary)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `failed direct action falls through to round 2 and system prompt keeps static prefix cacheable`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/v1").toString().trimEnd('/')
            val harness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = ShowReminderStore(storageFile = null),
                settingsProvider = {
                    LauncherSettings(
                        assistantBaseUrl = base,
                        assistantChatModel = "gpt-4o-mini",
                        assistantTtsModel = ""
                    )
                },
                channelsProvider = { emptyList() },
                hydrateChannels = { it },
                nowPlayingProvider = { RemoteNowPlaying(isPlaying = true, title = "ESPN", subtitle = "SportsCenter") },
                onTuneChannel = {}
            )
            server.enqueue(MockResponse().setBody("""
                {"choices":[{"message":{"role":"assistant","tool_calls":[{"id":"bad1","type":"function","function":{"name":"change_channel","arguments":"{\"query\":\"NONEXISTENT\"}"}}]}}]}
            """.trimIndent()))
            server.enqueue(MockResponse().setBody("""
                {"choices":[{"message":{"role":"assistant","content":"I couldn't find that channel."}}]}
            """.trimIndent()))

            val reply = harness.handleTextTurn("Switch to NONEXISTENT", synthesizeTts = false)
            assertEquals("I couldn't find that channel.", reply.reply)
            assertEquals(2, server.requestCount)

            val firstReqBody = server.takeRequest().body.readUtf8()
            assertTrue("Prompt must not bust KV cache with epochMs", !firstReqBody.contains("epochMs="))
            val staticIdx = firstReqBody.indexOf("concise living-room TV voice assistant")
            val dynamicIdx = firstReqBody.indexOf("Local time:")
            assertTrue("Static instructions must come before dynamic clock", staticIdx in 0 until dynamicIdx)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `web server exposes assistant and reminders endpoints`() {
        val reminderStore = ShowReminderStore(storageFile = null)
        val server = LocalWebSettingsServer(
            settingsStore = InMemorySettingsStore(),
            preferredPorts = 0..0,
            snapshotProvider = {
                WebSettingsSnapshot(
                    assistantState = AssistantUiState(
                        lastReply = "Hi there",
                        history = listOf(
                            AssistantTurn("user", "Switch to CNN"),
                            AssistantTurn("assistant", "Switched.", actions = listOf(AssistantActionResult("change_channel", "Switched to CNN")))
                        )
                    ),
                    reminders = reminderStore.listActive()
                )
            },
            onAssistantAsk = { text, audioBytes, _, _, _, returnAudio, _ ->
                val heard = text ?: "audio:${audioBytes?.size ?: 0}"
                AssistantReply(
                    transcript = heard,
                    reply = "Echo: $heard",
                    actions = listOf(AssistantActionResult("change_channel", "Switched to CNN")),
                    audioMp3 = if (returnAudio) byteArrayOf(1, 2, 3, 4) else null
                )
            },
            onAssistantListModels = { Result.success(listOf("gpt-4o-mini", "whisper-1")) },
            onReminderAdd = { sid, ch, title, startMs, lead ->
                reminderStore.addReminder(sid, ch, title, startMs, lead)
            },
            onReminderDelete = { id -> reminderStore.removeReminder(id) != null }
        )
        val port = server.start()
        try {
            val base = "http://127.0.0.1:$port"

            // Webpage contains Assistant tab & synced Remote Chat UI
            val html = httpGet("$base/")
            assertEquals(200, html.code)
            assertTrue(html.body.contains("id=\"tabBtnAssistant\""))
            assertTrue(html.body.contains("id=\"panel-assistant\""))
            assertTrue(html.body.contains("id=\"asstChatLog\""))
            assertTrue(html.body.contains("id=\"remoteChatLog\""))
            assertTrue(html.body.contains("id=\"remoteChatInput\""))
            assertTrue(html.body.contains("id=\"btnRemoteChatSend\""))

            // Status serializes turn actions for chat bubble badges
            val statusResp = httpGet("$base/api/assistant/status")
            assertEquals(200, statusResp.code)
            val hist = json.parseToJsonElement(statusResp.body).jsonObject
                .getValue("assistant").jsonObject
                .getValue("history").jsonArray
            assertEquals(2, hist.size)
            assertEquals("change_channel", hist[1].jsonObject.getValue("actions").jsonArray[0].jsonObject.getValue("tool").jsonPrimitive.content)

            // Text ask
            val askResp = httpPostJson("$base/api/assistant/ask", """{"text":"Switch to CNN","returnAudio":true}""")
            assertEquals(200, askResp.code)
            val askJson = json.parseToJsonElement(askResp.body).jsonObject
            assertTrue(askJson.getValue("ok").jsonPrimitive.boolean)
            assertEquals("Echo: Switch to CNN", askJson.getValue("reply").jsonPrimitive.content)
            assertTrue(askJson.getValue("audioBase64").jsonPrimitive.content.isNotBlank())

            // Audio base64 ask
            val b64 = Base64.getEncoder().encodeToString(byteArrayOf(9, 8, 7))
            val audioResp = httpPostJson("$base/api/assistant/ask", """{"audioBase64":"$b64","filename":"q.wav"}""")
            assertEquals(200, audioResp.code)
            assertEquals("Echo: audio:3", json.parseToJsonElement(audioResp.body).jsonObject.getValue("reply").jsonPrimitive.content)

            // Models
            val modResp = httpGet("$base/api/assistant/models")
            assertEquals(200, modResp.code)
            assertEquals(2, json.parseToJsonElement(modResp.body).jsonObject.getValue("models").jsonArray.size)

            // Reminders add / list / delete
            val futureMs = System.currentTimeMillis() + 600_000L
            val addBody = buildJsonObject {
                put("streamId", "266")
                put("channelName", "CNN")
                put("showTitle", "News Hour")
                put("startTimeMs", futureMs)
                put("leadMinutes", 2)
            }.toString()
            val addResp = httpPostJson("$base/api/reminders", addBody)
            assertEquals(200, addResp.code)
            val remId = json.parseToJsonElement(addResp.body).jsonObject.getValue("reminder").jsonObject.getValue("id").jsonPrimitive.content

            val listResp = httpGet("$base/api/reminders")
            assertEquals(200, listResp.code)
            assertEquals(1, json.parseToJsonElement(listResp.body).jsonObject.getValue("reminders").jsonArray.size)

            val delResp = httpPostJson("$base/api/reminders/delete", """{"id":"$remId"}""")
            assertEquals(200, delResp.code)
            assertEquals(0, json.parseToJsonElement(delResp.body).jsonObject.getValue("reminders").jsonArray.size)
        } finally {
            server.stop()
        }
    }

    @Test
    fun `VoiceRecorder encodeWav writes valid RIFF header`() {
        val pcm = ByteArray(320)
        val wav = VoiceRecorder.encodeWav(pcm, 16_000, 1, 16)
        assertEquals(44 + 320, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
    }

    @Test
    fun `LocalTtsManager floatSamplesToPcm16 converts and clamps samples`() {
        val pcm = LocalTtsManager.floatSamplesToPcm16(floatArrayOf(0f, 1.5f, -1.5f))
        assertEquals(6, pcm.size)
        // 0 -> 0x0000
        assertEquals(0, pcm[0].toInt())
        assertEquals(0, pcm[1].toInt())
        // +1.5 clamped -> +32767 (0xFF, 0x7F)
        assertEquals(0xFF.toByte(), pcm[2])
        assertEquals(0x7F.toByte(), pcm[3])
        // -1.5 clamped -> -32767 (0x01, 0x80)
        assertEquals(0x01.toByte(), pcm[4])
        assertEquals(0x80.toByte(), pcm[5])
    }

    @Test
    fun `AssistantHarness routes on-device STT and TTS callbacks when configured`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/v1").toString().trimEnd('/')
            var sttCalled = false
            var ttsCalledWith = ""
            val fakeWav = VoiceRecorder.encodeWav(ByteArray(32), 22_050, 1, 16)
            val harness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = ShowReminderStore(storageFile = null),
                settingsProvider = {
                    LauncherSettings(
                        assistantBaseUrl = base,
                        assistantChatModel = "gpt-4o-mini",
                        assistantSttModel = LocalTtsManager.LOCAL_MODEL_ID,
                        assistantTtsModel = LocalTtsManager.LOCAL_MODEL_ID
                    )
                },
                channelsProvider = { emptyList() },
                hydrateChannels = { it },
                nowPlayingProvider = { RemoteNowPlaying() },
                onTuneChannel = {},
                onLocalStt = { _, _ ->
                    sttCalled = true
                    Result.success("Hello TV")
                },
                onLocalTts = { text ->
                    ttsCalledWith = text
                    Result.success(fakeWav)
                }
            )
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"role":"assistant","content":"Hi from local Piper!"}}]}"""))
            val reply = harness.handleAudioTurn(byteArrayOf(1, 2, 3), synthesizeTts = true)
            assertTrue(sttCalled)
            assertEquals("Hello TV", reply.transcript)
            assertEquals("Hi from local Piper!", reply.reply)
            assertEquals("Hi from local Piper!", ttsCalledWith)
            assertEquals("audio/wav", reply.audioMimeType)
            assertNotNull(reply.audioMp3)
            assertTrue(reply.audioMp3!!.contentEquals(fakeWav))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `web server exposes local TTS download test and delete endpoints`() {
        var state: LocalTtsState = LocalTtsState.NotDownloaded
            var lastEngine = ""
            val server = LocalWebSettingsServer(
                settingsStore = InMemorySettingsStore(),
                preferredPorts = 0..0,
                snapshotProvider = {
                    WebSettingsSnapshot(assistantState = AssistantUiState(localTtsState = state))
                },
                onLocalTtsDownload = {
                    state = LocalTtsState.Ready(20_000_000L)
                    Result.success(Unit)
                },
                onLocalTtsTest = { engine ->
                    lastEngine = engine
                    Result.success(44_100 to 650L)
                },
                onLocalTtsDelete = {
                    state = LocalTtsState.NotDownloaded
                }
            )
            val port = server.start()
            try {
                val base = "http://127.0.0.1:$port"
                val dl = httpPostJson("$base/api/assistant/tts/download", "{}")
                assertEquals(200, dl.code)
                assertEquals("READY", json.parseToJsonElement(dl.body).jsonObject.getValue("localTts").jsonObject.getValue("status").jsonPrimitive.content)

                val tst = httpPostJson("$base/api/assistant/tts/test", """{"engine":"system"}""")
                assertEquals(200, tst.code)
                assertEquals("system", lastEngine)
                assertEquals("44100", json.parseToJsonElement(tst.body).jsonObject.getValue("bytes").jsonPrimitive.content)

                val del = httpPostJson("$base/api/assistant/tts/delete", "{}")
                assertEquals(200, del.code)
                assertEquals("NOT_DOWNLOADED", json.parseToJsonElement(del.body).jsonObject.getValue("localTts").jsonObject.getValue("status").jsonPrimitive.content)
            } finally {
                server.stop()
            }
        }

    @Test
    fun `AssistantHarness routes system TTS and rejects uploaded audio for system STT`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/v1").toString().trimEnd('/')
            var systemTtsCalled = false
            val fakeWav = VoiceRecorder.encodeWav(ByteArray(32), 22_050, 1, 16)
            val harness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = ShowReminderStore(storageFile = null),
                settingsProvider = {
                    LauncherSettings(
                        assistantBaseUrl = base,
                        assistantChatModel = "gpt-4o-mini",
                        assistantSttModel = SYSTEM_MODEL_ID,
                        assistantTtsModel = SYSTEM_MODEL_ID
                    )
                },
                channelsProvider = { emptyList() },
                hydrateChannels = { it },
                nowPlayingProvider = { RemoteNowPlaying() },
                onTuneChannel = {},
                onSystemTts = { _, _ ->
                    systemTtsCalled = true
                    Result.success(fakeWav)
                }
            )

            // Uploaded audio with system STT fails gracefully
            val badAudio = harness.handleAudioTurn(byteArrayOf(1, 2, 3), synthesizeTts = true)
            assertNotNull(badAudio.error)
            assertTrue(badAudio.reply.contains("TV mic"))

            // Text turn uses Android system TTS
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"role":"assistant","content":"Hi from Android TTS!"}}]}"""))
            val reply = harness.handleTextTurn("Hello", synthesizeTts = true)
            assertTrue(systemTtsCalled)
            assertEquals("audio/wav", reply.audioMimeType)
            assertNotNull(reply.audioMp3)
        } finally {
            server.shutdown()
        }
    }

    private data class HttpResp(val code: Int, val body: String)

    private fun httpGet(url: String): HttpResp {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5_000
            readTimeout = 5_000
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        return HttpResp(code, stream?.bufferedReader()?.use { it.readText() }.orEmpty())
    }

    private fun httpPostJson(url: String, jsonBody: String): HttpResp {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 5_000
            readTimeout = 5_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        return HttpResp(code, stream?.bufferedReader()?.use { it.readText() }.orEmpty())
    }
}
