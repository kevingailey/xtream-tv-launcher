package com.xtreamtv.launcher.data.player

import com.xtreamtv.launcher.data.assistant.AssistantHarness
import com.xtreamtv.launcher.data.assistant.ChatCompletionChoice
import com.xtreamtv.launcher.data.assistant.LocalLlmManager
import com.xtreamtv.launcher.data.assistant.OpenAiAssistantClient
import com.xtreamtv.launcher.data.assistant.ShowReminderStore
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.settings.InMemorySettingsStore
import com.xtreamtv.launcher.data.web.LocalWebSettingsServer
import com.xtreamtv.launcher.data.web.RemoteNowPlaying
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class VideoFrameRingBufferTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Before
    fun setUp() {
        VideoFrameRingBuffer.clear()
    }

    @After
    fun tearDown() {
        VideoFrameRingBuffer.clear()
    }

    private fun makeFrame(
        ts: Long,
        mediaKey: String = "live:1",
        label: String = "ESPN",
        bytesSize: Int = 10_000,
        tagByte: Byte = 1
    ): BufferedVideoFrame = BufferedVideoFrame(
        timestampMs = ts,
        mediaKey = mediaKey,
        channelOrTitle = label,
        mediaPosMs = ts % 1_000_000L,
        width = 512,
        height = 288,
        jpegBytes = ByteArray(bytesSize) { tagByte }
    )

    @Test
    fun `enforces MAX_FRAMES MAX_TOTAL_BYTES MAX_AGE_MS and rejects oversized frames`() {
        val base = 10_000_000L

        // Reject empty and oversized (> MAX_TOTAL_BYTES / 2)
        assertFalse(VideoFrameRingBuffer.record(makeFrame(base, bytesSize = 0), nowMs = base))
        assertFalse(
            VideoFrameRingBuffer.record(
                makeFrame(base, bytesSize = VideoFrameRingBuffer.MAX_TOTAL_BYTES / 2 + 1),
                nowMs = base
            )
        )
        assertEquals(0, VideoFrameRingBuffer.stats(base).frameCount)

        // MAX_FRAMES = 24 eviction
        for (i in 0 until 30) {
            assertTrue(
                VideoFrameRingBuffer.record(
                    makeFrame(base + i * 1_000L, bytesSize = 1_000, tagByte = i.toByte()),
                    nowMs = base + i * 1_000L
                )
            )
        }
        val afterCountCap = VideoFrameRingBuffer.stats(base + 30_000L)
        assertEquals(VideoFrameRingBuffer.MAX_FRAMES, afterCountCap.frameCount)
        assertEquals(6.toByte(), VideoFrameRingBuffer.snapshotFrames(base + 30_000L).first().jpegBytes[0])

        // MAX_TOTAL_BYTES = 960 KB eviction
        VideoFrameRingBuffer.clear()
        val bigChunk = 200 * 1024
        for (i in 0 until 7) {
            assertTrue(
                VideoFrameRingBuffer.record(
                    makeFrame(base + i * 1_000L, bytesSize = bigChunk, tagByte = i.toByte()),
                    nowMs = base + i * 1_000L
                )
            )
        }
        val afterByteCap = VideoFrameRingBuffer.stats(base + 7_000L)
        assertTrue(afterByteCap.totalBytes <= VideoFrameRingBuffer.MAX_TOTAL_BYTES)
        assertEquals(4, afterByteCap.frameCount)

        // MAX_AGE_MS = 15 min eviction
        val expiredNow = base + VideoFrameRingBuffer.MAX_AGE_MS + 60_000L
        assertTrue(
            VideoFrameRingBuffer.record(
                makeFrame(expiredNow - 1_000L, bytesSize = 2_000, tagByte = 99),
                nowMs = expiredNow
            )
        )
        val afterAgeCap = VideoFrameRingBuffer.stats(expiredNow)
        assertEquals(1, afterAgeCap.frameCount)
        assertEquals(99.toByte(), VideoFrameRingBuffer.snapshotFrames(expiredNow).first().jpegBytes[0])
    }

    @Test
    fun `latest recent spacing frameNear stats and clear behave accurately`() {
        val base = 20_000_000L
        for (i in 0 until 6) {
            VideoFrameRingBuffer.record(
                makeFrame(base + i * 25_000L, mediaKey = "live:1", bytesSize = 1_024, tagByte = i.toByte()),
                nowMs = base + i * 25_000L
            )
        }
        VideoFrameRingBuffer.record(
            makeFrame(base + 140_000L, mediaKey = "live:2", label = "CBS", bytesSize = 2_048, tagByte = 50),
            nowMs = base + 140_000L
        )

        val now = base + 145_000L
        assertEquals(5.toByte(), VideoFrameRingBuffer.latest(mediaKey = "live:1", maxAgeMs = 30_000L, nowMs = now)?.jpegBytes?.get(0))
        assertNull(VideoFrameRingBuffer.latest(mediaKey = "live:1", maxAgeMs = 10_000L, nowMs = now))

        // recent(3) picks oldest, middle, newest in chronological order
        val three = VideoFrameRingBuffer.recent(count = 3, mediaKey = "live:1", nowMs = now)
        assertEquals(3, three.size)
        assertTrue(three[0].timestampMs < three[1].timestampMs && three[1].timestampMs < three[2].timestampMs)
        assertEquals(0.toByte(), three.first().jpegBytes[0])
        assertEquals(5.toByte(), three.last().jpegBytes[0])

        val near = VideoFrameRingBuffer.frameNear("live:1", base + 52_000L, maxDeltaMs = 15_000L, nowMs = now)
        assertNotNull(near)
        assertEquals(2.toByte(), near!!.jpegBytes[0])

        val st = VideoFrameRingBuffer.stats(now)
        assertEquals(7, st.frameCount)
        assertEquals("live:2", st.activeMediaKey)
        assertEquals(5L, st.newestAgeSec)

        VideoFrameRingBuffer.clear()
        assertEquals(0, VideoFrameRingBuffer.stats(now).frameCount)
        assertEquals(0, VideoFrameRingBuffer.stats(now).totalBytes)
    }

    @Test
    fun `isRecentVisualLookbackQuery matches lookback phrases and ignores ordinary queries`() {
        assertTrue(VideoFrameGrabber.isRecentVisualLookbackQuery("what was just on screen?"))
        assertTrue(VideoFrameGrabber.isRecentVisualLookbackQuery("what did they just show before the commercial"))
        assertTrue(VideoFrameGrabber.isRecentVisualLookbackQuery("what was that graphic a minute ago"))
        assertTrue(VideoFrameGrabber.isRecentVisualLookbackQuery("what was that replay seconds ago"))
        assertFalse(VideoFrameGrabber.isRecentVisualLookbackQuery("turn on ESPN"))
        assertFalse(VideoFrameGrabber.isRecentVisualLookbackQuery("what time is the Nuggets game"))
    }

    @Test
    fun `OpenAiAssistantClient buildUserMessage supports multiple image URLs`() {
        val plain = OpenAiAssistantClient.buildUserMessage("hello", emptyList())
        assertEquals("hello", plain["content"]!!.jsonPrimitive.content)

        val multi = OpenAiAssistantClient.buildUserMessage(
            text = "compare these",
            imageDataUrls = listOf("data:image/jpeg;base64,AAA", "data:image/jpeg;base64,BBB"),
            detail = "low"
        )
        val parts = multi["content"]!!.jsonArray
        assertEquals(3, parts.size)
        assertEquals("text", parts[0].jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("image_url", parts[1].jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("data:image/jpeg;base64,AAA", parts[1].jsonObject["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content)
        assertEquals("data:image/jpeg;base64,BBB", parts[2].jsonObject["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content)
    }

    @Test
    fun `AssistantHarness attaches up to 3 lookback frames on cloud with fallback and 1 frame on local VL`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/v1").toString().trimEnd('/')
            var requestedCloudMax = 0
            val cloudHarness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = ShowReminderStore(null),
                settingsProvider = {
                    LauncherSettings(assistantBaseUrl = base, assistantChatModel = "gpt-4o-mini", assistantTtsModel = "")
                },
                channelsProvider = { emptyList() },
                hydrateChannels = { it },
                nowPlayingProvider = { RemoteNowPlaying(isPlaying = true, title = "ESPN") },
                onTuneChannel = {},
                onGetRecentVisionFrames = { maxFrames, _ ->
                    requestedCloudMax = maxFrames
                    listOf(
                        "50s ago on ESPN" to "data:image/jpeg;base64,F1",
                        "25s ago on ESPN" to "data:image/jpeg;base64,F2",
                        "5s ago on ESPN" to "data:image/jpeg;base64,F3"
                    ).take(maxFrames)
                },
                enableLocalFastPath = false
            )

            // First response rejects vision -> harness should fall back cleanly to plain text
            server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"message":"image input is not supported by this model"}}"""))
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"role":"assistant","content":"Sorry, no vision on this model."}}]}"""))

            val cloudReply = cloudHarness.handleTextTurn("what was just on screen a minute ago?", synthesizeTts = false)
            assertEquals("Sorry, no vision on this model.", cloudReply.reply)
            assertEquals(3, requestedCloudMax)

            val firstReq = json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
            val firstUserContent = firstReq["messages"]!!.jsonArray.last().jsonObject["content"]!!.jsonArray
            assertEquals(4, firstUserContent.size) // 1 text + 3 images
            assertTrue(firstUserContent[0].jsonObject["text"]!!.jsonPrimitive.content.contains("50s ago on ESPN"))

            val secondReq = json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
            val secondUserContent = secondReq["messages"]!!.jsonArray.last().jsonObject["content"]
            assertFalse(secondUserContent is JsonArray)

            // Local LFM2.5-VL attaches at most 1 lookback frame
            var requestedLocalMax = 0
            var sawLocalSingleFrame = false
            val localHarness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = ShowReminderStore(null),
                settingsProvider = {
                    LauncherSettings(assistantBaseUrl = base, assistantChatModel = LocalLlmManager.LOCAL_MODEL_ID, assistantTtsModel = "")
                },
                channelsProvider = { emptyList() },
                hydrateChannels = { it },
                nowPlayingProvider = { RemoteNowPlaying(isPlaying = true, title = "ESPN") },
                onTuneChannel = {},
                isLocalVisionReadyProvider = { true },
                onGetRecentVisionFrames = { maxFrames, _ ->
                    requestedLocalMax = maxFrames
                    listOf("10s ago on ESPN" to "data:image/jpeg;base64,LOCAL1").take(maxFrames)
                },
                onLocalChatCompletion = { messages, _ ->
                    val content = messages.last().jsonObject["content"]!!.jsonArray
                    sawLocalSingleFrame = content.size == 2 && content.toString().contains("LOCAL1")
                    Result.success(ChatCompletionChoice("That was a Toyota ad.", emptyList(), buildJsonObject { put("role", "assistant") }))
                },
                enableLocalFastPath = false
            )
            val localReply = localHarness.handleTextTurn("what was that graphic a moment ago?", synthesizeTts = false)
            assertEquals("That was a Toyota ad.", localReply.reply)
            assertEquals(1, requestedLocalMax)
            assertTrue(sawLocalSingleFrame)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `web server exposes GET api harness frames and optional includeLatest`() {
        val now = System.currentTimeMillis()
        VideoFrameRingBuffer.record(makeFrame(now - 5_000L, mediaKey = "live:9", label = "FOX", bytesSize = 4_096, tagByte = 7), nowMs = now)

        val server = LocalWebSettingsServer(
            settingsStore = InMemorySettingsStore(),
            preferredPorts = 0..0
        )
        val port = server.start()
        val http = OkHttpClient()
        try {
            val base = "http://127.0.0.1:$port"
            val body = http.newCall(Request.Builder().url("$base/api/harness/frames?includeLatest=1").build())
                .execute().use { assertEquals(200, it.code); json.parseToJsonElement(it.body!!.string()).jsonObject }
            assertEquals(1, body["frameCount"]!!.jsonPrimitive.int)
            assertEquals(4_096, body["totalBytes"]!!.jsonPrimitive.int)
            assertEquals("live:9", body["activeMediaKey"]!!.jsonPrimitive.content)
            assertTrue(body["latestDataUrl"]!!.jsonPrimitive.content.startsWith("data:image/jpeg;base64,"))
            assertEquals("FOX", body["frames"]!!.jsonArray.first().jsonObject["channelOrTitle"]!!.jsonPrimitive.content)
        } finally {
            server.stop()
        }
    }
}
