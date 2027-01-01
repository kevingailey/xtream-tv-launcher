package com.xtreamtv.launcher.data.harness

import com.xtreamtv.launcher.data.assistant.OpenAiAssistantClient
import com.xtreamtv.launcher.data.captions.CaptionTimelineCache
import com.xtreamtv.launcher.data.captions.HighlightDetector
import com.xtreamtv.launcher.data.captions.HighlightKind
import com.xtreamtv.launcher.data.captions.HighlightTimelineCache
import com.xtreamtv.launcher.data.model.EpgProgram
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.VodMovie
import com.xtreamtv.launcher.data.model.VodSeries
import com.xtreamtv.launcher.data.settings.InMemorySettingsStore
import com.xtreamtv.launcher.data.web.LocalWebSettingsServer
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiTvFeaturesTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `CaptionTimelineCache searchCues ranks exact phrase and deduplicates nearby hits`() {
        val key = "test_search_stream"
        CaptionTimelineCache.clearStream(key)
        CaptionTimelineCache.recordSpeechCue(key, 10_000L, 13_000L, "They are discussing the big trade deadline today.")
        CaptionTimelineCache.recordSpeechCue(key, 11_500L, 14_000L, "Another mention of trade deadline right after.")
        CaptionTimelineCache.recordSpeechCue(key, 65_000L, 68_000L, "Switching now to weather across the northeast.")
        CaptionTimelineCache.recordSpeechCue(key, 120_000L, 124_000L, "Back to the trade rumor involving Boston.")

        val hits = CaptionTimelineCache.searchCues(key, "trade deadline")
        assertTrue(hits.isNotEmpty())
        assertEquals(11_500L, hits.first().startMs)
        assertTrue(hits.none { it.startMs == 10_000L })
        assertTrue(hits.any { it.startMs == 120_000L })
        assertEquals(4, CaptionTimelineCache.recentCues(key, 10).size)

        CaptionTimelineCache.clearStream(key)
    }

    @Test
    fun `HighlightTimelineCache and HighlightDetector capture sports plays, ad resumes, and score changes`() {
        val key = "test_hl_stream"
        HighlightTimelineCache.clearStream(key)

        val play = HighlightDetector.detectFromCaption(
            text = "What a touchdown by the home team!",
            wasInCommercial = false,
            nowInCommercial = false,
            silenceGapMs = 1_000L
        )
        assertNotNull(play)
        assertEquals(HighlightKind.SPORTS_PLAY, play!!.first)
        assertTrue(HighlightTimelineCache.record(key, 30_000L, play.second, play.first))
        // Dedupe within 20s window
        assertEquals(false, HighlightTimelineCache.record(key, 35_000L, "duplicate play", HighlightKind.SPORTS_PLAY))

        val resumed = HighlightDetector.detectFromCaption(
            text = "Welcome back to the broadcast.",
            wasInCommercial = true,
            nowInCommercial = false,
            silenceGapMs = 500L
        )
        assertNotNull(resumed)
        assertEquals(HighlightKind.TOPIC_SHIFT, resumed!!.first)
        assertTrue(HighlightTimelineCache.record(key, 90_000L, resumed.second, resumed.first))

        val game = LiveSportsGame(
            id = "g1",
            league = "NBA",
            name = "Boston Celtics at Los Angeles Lakers",
            shortName = "BOS @ LAL",
            awayTeam = "Celtics",
            homeTeam = "Lakers",
            awayAbbrev = "BOS",
            homeAbbrev = "LAL",
            awayScore = "102",
            homeScore = "100",
            state = "in",
            statusDetail = "Q4 1:12",
            broadcasts = listOf("ESPN")
        )
        val delta = HighlightDetector.detectScoreChange("99-100", game)
        assertEquals("BOS 102–100 LAL", delta)

        val next = HighlightTimelineCache.nextAfter(key, 40_000L)
        assertNotNull(next)
        assertEquals(90_000L, next!!.timestampMs)
        HighlightTimelineCache.clearStream(key)
    }

    @Test
    fun `AiTvIntelligenceService offline X-Ray and Curator return real playable items`() = runTest {
        val svc = AiTvIntelligenceService(OpenAiAssistantClient())
        val settings = LauncherSettings(assistantBaseUrl = "", assistantApiKey = "", assistantChatModel = "")

        val xray = svc.buildLiveXRay(
            title = "Evening News",
            subtitle = "Channel 4",
            description = "Top stories tonight.",
            recentCaptions = "Breaking report with Jane Doe in Washington about the new transit bill.",
            settings = settings
        )
        assertEquals("Evening News", xray.title)
        assertTrue(xray.summary.contains("Top stories"))
        assertTrue(xray.entities.any { it.name.contains("Jane Doe") })

        val now = System.currentTimeMillis()
        val channels = listOf(
            LiveChannel(
                streamId = "101",
                number = "1",
                name = "ESPN",
                currentProgram = EpgProgram("p1", "NBA Tonight", startTimeMs = now - 60_000L, endTimeMs = now + 3_000_000L)
            )
        )
        val movies = listOf(
            VodMovie(streamId = "m1", name = "Die Hard", rating = "8.2", genre = "Action")
        )
        val series = listOf(
            VodSeries(seriesId = "s1", name = "The Office", rating = "8.9", genre = "Comedy")
        )
        val curated = svc.curateTonight(
            channels = channels,
            favoriteIds = setOf("101"),
            sportsGames = emptyList(),
            sportsByChannelId = emptyMap(),
            watchHistory = emptyList(),
            movies = movies,
            series = series,
            moodPrompt = "Action",
            settings = settings
        )
        assertTrue(curated.picks.isNotEmpty())
        assertTrue(curated.picks.any { it.kind == "LIVE" && it.targetId == "101" })
        assertTrue(curated.picks.any { it.kind == "MOVIE" && it.targetId == "m1" })
    }

    @Test
    fun `web server exposes X-Ray, Curator, and Caption Search routes behind optional PIN`() {
        val store = InMemorySettingsStore(LauncherSettings(webSettingsPin = "1234"))
        var jumpedTo = -1L
        var seekDelta = 0L
        var allowSeek = true
        val server = LocalWebSettingsServer(
            settingsStore = store,
            snapshotProvider = {
                com.xtreamtv.launcher.data.web.WebSettingsSnapshot(
                    nowPlaying = com.xtreamtv.launcher.data.web.RemoteNowPlaying(
                        screen = "Live TV Player",
                        title = "ESPN",
                        isPlaying = true,
                        isLive = true,
                        streamId = "101",
                        hasLogo = true,
                        mediaKind = "live",
                        positionMs = 45_000L,
                        durationMs = 120_000L,
                        seekable = true,
                        isPaused = false,
                        programRemainingMinutes = 24
                    ),
                    liveChannels = listOf(
                        com.xtreamtv.launcher.data.web.WebChannelSummary(
                            streamId = "101",
                            number = "206",
                            name = "ESPN",
                            categoryId = "1",
                            categoryName = "Sports",
                            hasCatchUp = false,
                            isFavorite = true,
                            hasLogo = true
                        )
                    )
                )
            },
            preferredPorts = 0..0,
            onFetchChannelLogo = { id ->
                if (id == "101") byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) to "image/png"
                else null
            },
            onLoadLiveXRay = { _, _ ->
                XRayContextResult(title = "Test Show", subtitle = "CH1", summary = "All good", source = "Guide Info")
            },
            onCurateTonight = { mood, _ ->
                CuratorResult(
                    headline = "Picks · $mood",
                    mood = mood,
                    picks = listOf(CuratorPick("ESPN", "Live", "Close game", "LIVE", "101", "LIVE GAME")),
                    source = "Smart Local Picks"
                )
            },
            onPlayCuratorPick = { kind, id -> kind == "LIVE" && id == "101" },
            onSearchCaptions = { q ->
                Triple(
                    listOf(
                        com.xtreamtv.launcher.data.captions.CaptionSearchHit(
                            startMs = 12_000L,
                            endMs = 15_000L,
                            text = "Matched $q",
                            score = 10,
                            timestampMs = 1_700_000_000_000L,
                            channelName = "ESPN",
                            streamId = "101",
                            seekable = false
                        )
                    ),
                    listOf(com.xtreamtv.launcher.data.captions.TimelineHighlight(25_000L, "Goal!", HighlightKind.SPORTS_PLAY)),
                    1 to false
                )
            },
            onJumpToCaptionPosition = { pos, _ ->
                jumpedTo = pos
                true
            },
            onSeekPlayback = { pos, delta, _ ->
                if (!allowSeek) return@LocalWebSettingsServer false
                if (pos != null) jumpedTo = pos
                if (delta != null) seekDelta = delta
                true
            }
        )
        val port = server.start()
        val client = OkHttpClient()
        try {
            val base = "http://127.0.0.1:$port"
            val jsonType = "application/json".toMediaType()

            // Unauthenticated blocked by PIN
            client.newCall(Request.Builder().url("$base/api/ai/xray").post("{}".toRequestBody(jsonType)).build())
                .execute().use { assertEquals(401, it.code) }

            // X-Ray
            client.newCall(
                Request.Builder().url("$base/api/ai/xray")
                    .header("X-Xtream-Pin", "1234")
                    .post("{}".toRequestBody(jsonType)).build()
            ).execute().use { resp ->
                assertEquals(200, resp.code)
                val obj = json.parseToJsonElement(resp.body!!.string()).jsonObject
                assertEquals("Test Show", obj["title"]?.jsonPrimitive?.content)
            }

            // Curator
            client.newCall(
                Request.Builder().url("$base/api/ai/curate")
                    .header("X-Xtream-Pin", "1234")
                    .post("""{"mood":"Sports"}""".toRequestBody(jsonType)).build()
            ).execute().use { resp ->
                assertEquals(200, resp.code)
                val obj = json.parseToJsonElement(resp.body!!.string()).jsonObject
                assertEquals(1, obj["picks"]!!.jsonArray.size)
            }

            // Caption search
            client.newCall(
                Request.Builder().url("$base/api/captions/search?q=trade")
                    .header("X-Xtream-Pin", "1234").get().build()
            ).execute().use { resp ->
                assertEquals(200, resp.code)
                val obj = json.parseToJsonElement(resp.body!!.string()).jsonObject
                assertEquals("false", obj["seekable"]!!.jsonPrimitive.content)
                val hits = obj["hits"]!!.jsonArray
                assertEquals(1, hits.size)
                val hit = hits[0].jsonObject
                assertEquals("false", hit["seekable"]!!.jsonPrimitive.content)
                assertEquals("1700000000000", hit["timestampMs"]!!.jsonPrimitive.content)
                assertEquals("ESPN", hit["channelName"]!!.jsonPrimitive.content)
                assertEquals("101", hit["streamId"]!!.jsonPrimitive.content)
                assertEquals(1, obj["highlights"]!!.jsonArray.size)
            }

            // Jump
            client.newCall(
                Request.Builder().url("$base/api/captions/jump")
                    .header("X-Xtream-Pin", "1234")
                    .post("""{"positionMs":12000,"label":"trade"}""".toRequestBody(jsonType)).build()
            ).execute().use { resp ->
                assertEquals(200, resp.code)
                assertEquals(12_000L, jumpedTo)
            }

            // Channel logo URLs exposed in /api/channels and /api/remote/status
            client.newCall(
                Request.Builder().url("$base/api/channels?q=ESPN")
                    .header("X-Xtream-Pin", "1234").get().build()
            ).execute().use { resp ->
                assertEquals(200, resp.code)
                val obj = json.parseToJsonElement(resp.body!!.string()).jsonObject
                assertEquals(
                    "/api/channels/logo?streamId=101",
                    obj["channels"]!!.jsonArray[0].jsonObject["logoUrl"]!!.jsonPrimitive.content
                )
            }
            client.newCall(
                Request.Builder().url("$base/api/remote/status")
                    .header("X-Xtream-Pin", "1234").get().build()
            ).execute().use { resp ->
                assertEquals(200, resp.code)
                val np = json.parseToJsonElement(resp.body!!.string()).jsonObject["nowPlaying"]!!.jsonObject
                assertEquals("101", np["streamId"]!!.jsonPrimitive.content)
                assertEquals("/api/channels/logo?streamId=101", np["logoUrl"]!!.jsonPrimitive.content)
                assertEquals("live", np["mediaKind"]!!.jsonPrimitive.content)
                assertEquals("45000", np["positionMs"]!!.jsonPrimitive.content)
                assertEquals("120000", np["durationMs"]!!.jsonPrimitive.content)
                assertEquals("true", np["seekable"]!!.jsonPrimitive.content)
                assertEquals("false", np["isPaused"]!!.jsonPrimitive.content)
                assertEquals("24", np["programRemainingMinutes"]!!.jsonPrimitive.content)
            }

            // /manifest.webmanifest and icon assets accessible WITHOUT PIN for iOS SpringBoard
            client.newCall(Request.Builder().url("$base/manifest.webmanifest").get().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                assertTrue(resp.header("Content-Type")!!.contains("application/manifest+json"))
                assertEquals("public, max-age=3600", resp.header("Cache-Control"))
                val obj = json.parseToJsonElement(resp.body!!.string()).jsonObject
                assertEquals("standalone", obj["display"]!!.jsonPrimitive.content)
                assertEquals(2, obj["icons"]!!.jsonArray.size)
            }
            listOf("/apple-touch-icon.png", "/icon-192.png", "/icon-512.png", "/favicon.ico").forEach { iconPath ->
                client.newCall(Request.Builder().url("$base$iconPath").get().build()).execute().use { resp ->
                    assertEquals("Expected 200 for $iconPath", 200, resp.code)
                    assertEquals("image/png", resp.header("Content-Type"))
                    assertEquals("public, max-age=604800", resp.header("Cache-Control"))
                    assertTrue(resp.body!!.bytes().size > 1_000)
                }
            }

            // /api/remote/seek supports positionMs, deltaMs, 400 validation, and 409 non-seekable
            client.newCall(
                Request.Builder().url("$base/api/remote/seek")
                    .header("X-Xtream-Pin", "1234")
                    .post("""{"positionMs":90000}""".toRequestBody(jsonType)).build()
            ).execute().use { resp ->
                assertEquals(200, resp.code)
                assertEquals(90_000L, jumpedTo)
            }
            client.newCall(
                Request.Builder().url("$base/api/remote/seek")
                    .header("X-Xtream-Pin", "1234")
                    .post("""{"deltaMs":-15000}""".toRequestBody(jsonType)).build()
            ).execute().use { resp ->
                assertEquals(200, resp.code)
                assertEquals(-15_000L, seekDelta)
            }
            client.newCall(
                Request.Builder().url("$base/api/remote/seek")
                    .header("X-Xtream-Pin", "1234")
                    .post("""{}""".toRequestBody(jsonType)).build()
            ).execute().use { resp ->
                assertEquals(400, resp.code)
            }
            allowSeek = false
            client.newCall(
                Request.Builder().url("$base/api/remote/seek")
                    .header("X-Xtream-Pin", "1234")
                    .post("""{"deltaMs":30000}""".toRequestBody(jsonType)).build()
            ).execute().use { resp ->
                assertEquals(409, resp.code)
            }
            allowSeek = true

            // /api/channels/logo proxy returns image/png + cache header, 404 unknown, 400 missing
            client.newCall(
                Request.Builder().url("$base/api/channels/logo?streamId=101")
                    .header("X-Xtream-Pin", "1234").get().build()
            ).execute().use { resp ->
                assertEquals(200, resp.code)
                assertEquals("image/png", resp.header("Content-Type"))
                assertEquals("public, max-age=86400", resp.header("Cache-Control"))
                assertEquals(8, resp.body!!.bytes().size)
            }
            client.newCall(
                Request.Builder().url("$base/api/channels/logo?streamId=999")
                    .header("X-Xtream-Pin", "1234").get().build()
            ).execute().use { resp ->
                assertEquals(404, resp.code)
            }
            client.newCall(
                Request.Builder().url("$base/api/channels/logo")
                    .header("X-Xtream-Pin", "1234").get().build()
            ).execute().use { resp ->
                assertEquals(400, resp.code)
            }

            // Abrupt TCP RST / closed socket mid-header must not kill the server
            repeat(2) {
                java.net.Socket("127.0.0.1", port).use { sock ->
                    sock.setSoLinger(true, 0)
                    sock.getOutputStream().write("GET /api/captions/search?q=rst HTTP/1.1\r\n".toByteArray())
                    sock.getOutputStream().flush()
                }
            }
            client.newCall(
                Request.Builder().url("$base/api/captions/search?q=stillalive")
                    .header("X-Xtream-Pin", "1234").get().build()
            ).execute().use { resp ->
                assertEquals(200, resp.code)
            }
        } finally {
            server.stop()
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        }
    }

    @Test
    fun `VideoFrameGrabber detects visual intent and encodes JPEG data URL`() {
        assertTrue(com.xtreamtv.launcher.data.player.VideoFrameGrabber.isVisualIntentQuery("Who is that actor on screen?"))
        assertTrue(com.xtreamtv.launcher.data.player.VideoFrameGrabber.isVisualIntentQuery("read the ticker"))
        assertTrue(com.xtreamtv.launcher.data.player.VideoFrameGrabber.isVisualIntentQuery("what jersey is he wearing"))
        assertEquals(false, com.xtreamtv.launcher.data.player.VideoFrameGrabber.isVisualIntentQuery("switch to ESPN"))
        assertEquals(false, com.xtreamtv.launcher.data.player.VideoFrameGrabber.isVisualIntentQuery("volume up"))

        val url = com.xtreamtv.launcher.data.player.VideoFrameGrabber.encodeJpegDataUrl(byteArrayOf(1, 2, 3))
        assertTrue(url.startsWith("data:image/jpeg;base64,"))
    }

    @Test
    fun `OpenAiAssistantClient builds multimodal user messages and detects vision HTTP errors`() {
        val textMsg = OpenAiAssistantClient.buildUserMessage("hello")
        assertEquals("hello", textMsg["content"]?.jsonPrimitive?.content)

        val mmMsg = OpenAiAssistantClient.buildUserMessage("what is this?", "data:image/jpeg;base64,AAAA", detail = "low")
        val arr = mmMsg["content"]!!.jsonArray
        assertEquals(2, arr.size)
        assertEquals("text", arr[0].jsonObject["type"]?.jsonPrimitive?.content)
        assertEquals("image_url", arr[1].jsonObject["type"]?.jsonPrimitive?.content)
        assertEquals("low", arr[1].jsonObject["image_url"]!!.jsonObject["detail"]?.jsonPrimitive?.content)

        assertTrue(OpenAiAssistantClient.isUnsupportedVisionError(java.io.IOException("Chat HTTP 400: image_url not supported")))
        assertTrue(OpenAiAssistantClient.isUnsupportedVisionError(java.io.IOException("Chat HTTP 422: invalid content")))
        assertEquals(false, OpenAiAssistantClient.isUnsupportedVisionError(java.io.IOException("Chat HTTP 500: server error")))
    }

    @Test
    fun `AiTvIntelligenceService sends frame image and falls back cleanly on HTTP 400`() = runTest {
        val receivedBodies = mutableListOf<String>()
        var failMultimodalWith400 = false
        val mockServer = java.net.ServerSocket(0)
        val serverThread = Thread {
            repeat(3) {
                val sock = try { mockServer.accept() } catch (_: Exception) { return@Thread }
                sock.use { s ->
                    val reader = s.getInputStream().bufferedReader()
                    var contentLen = 0
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        if (line.startsWith("Content-Length:", ignoreCase = true)) {
                            contentLen = line.substringAfter(':').trim().toIntOrNull() ?: 0
                        }
                    }
                    val buf = CharArray(contentLen)
                    var read = 0
                    while (read < contentLen) {
                        val n = reader.read(buf, read, contentLen - read)
                        if (n <= 0) break
                        read += n
                    }
                    val body = String(buf, 0, read)
                    synchronized(receivedBodies) { receivedBodies.add(body) }
                    val isMultimodal = body.contains("\"image_url\"")
                    val (status, respBody) = if (isMultimodal && failMultimodalWith400) {
                        "400 Bad Request" to """{"error":"image_url unsupported"}"""
                    } else {
                        "200 OK" to """{"choices":[{"message":{"role":"assistant","content":"SUMMARY: Live desk analysis.\nENTITY: ESPN | Sports network"}}]}"""
                    }
                    val bytes = respBody.toByteArray(Charsets.UTF_8)
                    val out = s.getOutputStream()
                    out.write("HTTP/1.1 $status\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    out.write(bytes)
                    out.flush()
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val svc = AiTvIntelligenceService(OpenAiAssistantClient())
            val settings = LauncherSettings(
                assistantBaseUrl = "http://127.0.0.1:${mockServer.localPort}/v1",
                assistantApiKey = "sk-test",
                assistantChatModel = "text-only-model",
                assistantVisionModel = "vision-model"
            )
            // 1. Vision succeeds
            val ok = svc.buildLiveXRay(
                title = "SportsCenter",
                subtitle = "ESPN",
                description = "",
                frameDataUrl = "data:image/jpeg;base64,AAAA",
                settings = settings
            )
            assertTrue(ok.usedLlm)
            assertTrue(ok.hasFrame)
            assertEquals("Screen + AI", ok.source)
            assertTrue(receivedBodies[0].contains("\"image_url\""))
            assertTrue(receivedBodies[0].contains("\"vision-model\""))

            // 2. Vision rejected with 400 -> automatic text-only retry with chat model
            failMultimodalWith400 = true
            val fallback = svc.buildLiveXRay(
                title = "SportsCenter",
                subtitle = "ESPN",
                description = "",
                frameDataUrl = "data:image/jpeg;base64,BBBB",
                settings = settings
            )
            assertTrue(fallback.usedLlm)
            assertEquals(false, fallback.hasFrame)
            assertEquals("Guide + AI", fallback.source)
            assertTrue(receivedBodies[1].contains("\"image_url\""))
            assertEquals(false, receivedBodies[2].contains("\"image_url\""))
            assertTrue(receivedBodies[2].contains("\"text-only-model\""))
        } finally {
            runCatching { mockServer.close() }
            serverThread.join(1_000L)
        }
    }

    @Test
    fun `AssistantHarness captures screen only on visual intent and keeps history text-only`() = runTest {
        var captureCount = 0
        val mockServer = java.net.ServerSocket(0)
        val receivedBodies = mutableListOf<String>()
        val serverThread = Thread {
            repeat(2) {
                val sock = try { mockServer.accept() } catch (_: Exception) { return@Thread }
                sock.use { s ->
                    val reader = s.getInputStream().bufferedReader()
                    var contentLen = 0
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        if (line.startsWith("Content-Length:", ignoreCase = true)) {
                            contentLen = line.substringAfter(':').trim().toIntOrNull() ?: 0
                        }
                    }
                    val buf = CharArray(contentLen)
                    var read = 0
                    while (read < contentLen) {
                        val n = reader.read(buf, read, contentLen - read)
                        if (n <= 0) break
                        read += n
                    }
                    synchronized(receivedBodies) { receivedBodies.add(String(buf, 0, read)) }
                    val respBody = """{"choices":[{"message":{"role":"assistant","content":"Looks like a close NBA game."}}]}"""
                    val bytes = respBody.toByteArray(Charsets.UTF_8)
                    val out = s.getOutputStream()
                    out.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    out.write(bytes)
                    out.flush()
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val harness = com.xtreamtv.launcher.data.assistant.AssistantHarness(
                client = OpenAiAssistantClient(),
                settingsProvider = {
                    LauncherSettings(
                        assistantBaseUrl = "http://127.0.0.1:${mockServer.localPort}/v1",
                        assistantApiKey = "sk-test",
                        assistantChatModel = "gpt-4o-mini"
                    )
                },
                channelsProvider = { emptyList() },
                hydrateChannels = { _ -> emptyList() },
                nowPlayingProvider = { com.xtreamtv.launcher.data.web.RemoteNowPlaying(screen = "Player", title = "ESPN", isPlaying = true, isLive = true) },
                reminderStore = com.xtreamtv.launcher.data.assistant.ShowReminderStore(java.io.File.createTempFile("rem_vis", ".json").apply { deleteOnExit() }),
                onTuneChannel = { Result.success("Tuned") },
                onCaptureScreenFrame = {
                    captureCount++
                    "data:image/jpeg;base64,ZZZZ"
                }
            )
            // Non-visual query -> no frame grab
            harness.handleTextTurn("what is the weather tomorrow", synthesizeTts = false)
            assertEquals(0, captureCount)
            assertEquals(false, receivedBodies[0].contains("image_url"))

            // Visual query -> grabs frame, attaches to request, stores text-only in history
            harness.handleTextTurn("who is that on screen right now?", synthesizeTts = false)
            assertEquals(1, captureCount)
            assertTrue(receivedBodies[1].contains("image_url"))
            assertTrue(harness.currentHistory().none { it.text.contains("data:image") })
        } finally {
            runCatching { mockServer.close() }
            serverThread.join(1_000L)
        }
    }

    @Test
    fun `AiTvIntelligenceService supports preferLocalOnly and forceCloud X-Ray modes`() = runTest {
        val mockServer = java.net.ServerSocket(0)
        var cloudHits = 0
        val serverThread = Thread {
            val sock = try { mockServer.accept() } catch (_: Exception) { return@Thread }
            sock.use { s ->
                cloudHits++
                val bytes = """{"choices":[{"message":{"role":"assistant","content":"SUMMARY: Fresh cloud X-Ray context.\nENTITY: Host | Anchor"}}]}""".toByteArray(Charsets.UTF_8)
                val out = s.getOutputStream()
                out.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                out.write(bytes)
                out.flush()
            }
        }.apply { isDaemon = true; start() }

        try {
            val svc = AiTvIntelligenceService(OpenAiAssistantClient())
            val settings = LauncherSettings(
                assistantBaseUrl = "http://127.0.0.1:${mockServer.localPort}/v1",
                assistantApiKey = "sk-test",
                assistantChatModel = "deepseek-flash:coral"
            )
            var localCalls = 0
            val localRunner: suspend (kotlinx.serialization.json.JsonArray, kotlinx.serialization.json.JsonArray) -> Result<com.xtreamtv.launcher.data.assistant.ChatCompletionChoice> = { _, _ ->
                localCalls++
                Result.success(
                    com.xtreamtv.launcher.data.assistant.ChatCompletionChoice(
                        content = "SUMMARY: Pre-generated local X-Ray covering tonight's highlights and live scores.\nENTITY: ESPN | Live sports",
                        rawMessage = kotlinx.serialization.json.buildJsonObject {}
                    )
                )
            }

            val localRes = svc.buildLiveXRay(
                title = "SportsCenter",
                subtitle = "ESPN",
                description = "Highlights and scores.",
                settings = settings,
                preferLocalOnly = true,
                localLlmRunner = localRunner
            )
            assertEquals(1, localCalls)
            assertEquals(0, cloudHits)
            assertTrue(localRes.source.contains("On-Device AI"))
            assertTrue(localRes.summary.contains("Pre-generated local X-Ray"))

            val cloudRes = svc.buildLiveXRay(
                title = "SportsCenter",
                subtitle = "ESPN",
                description = "Highlights and scores.",
                settings = settings,
                forceCloud = true,
                localLlmRunner = localRunner
            )
            assertEquals(1, localCalls)
            assertEquals(1, cloudHits)
            assertTrue(cloudRes.summary.contains("Fresh cloud X-Ray context"))
        } finally {
            runCatching { mockServer.close() }
            serverThread.join(1_000L)
        }
    }

    @Test
    fun `CatchMeUpService buildSmartRecap unifies sports show and cloud frame paths`() = runTest {
        val svc = CatchMeUpService(OpenAiAssistantClient())
        val localSettings = LauncherSettings(assistantChatModel = "on-device")
        val game = GameStatsSummary(
            eventId = "g1",
            league = "NFL",
            statusDetail = "Q4 2:14",
            state = "in",
            awayTeam = "Kansas City Chiefs",
            awayAbbrev = "KC",
            awayScore = "17",
            homeTeam = "Denver Broncos",
            homeAbbrev = "DEN",
            homeScore = "21",
            situationText = "3rd & 5 at KC 42",
            leaders = listOf(SportsStatLeader(teamAbbrev = "DEN", category = "Passing", playerName = "Bo Nix", displayValue = "22/30, 275 YDS"))
        )

        // 1. Sports local quality gate rejects fragments and falls back cleanly with bullets + entities
        val sportsRes = svc.buildSmartRecap(
            title = "ESPN",
            subtitle = "ESPN",
            gameSummary = game,
            settings = localSettings,
            preferLocalOnly = true,
            localLlmRunner = {
                Result.success(
                    com.xtreamtv.launcher.data.assistant.ChatCompletionChoice(
                        content = "MISS 97%, MISS 8-24.",
                        rawMessage = kotlinx.serialization.json.buildJsonObject {}
                    )
                )
            }
        )
        assertEquals(false, sportsRes.usedLlm)
        assertTrue(sportsRes.headline.contains("DEN"))
        assertTrue(sportsRes.bullets.isNotEmpty())
        assertTrue(sportsRes.entities.any { it.name == "Bo Nix" })

        // 2. Non-sports show combines captions, cast, director, and parsed ENTITY lines
        val showRes = svc.buildSmartRecap(
            title = "Dune: Part Two",
            subtitle = "Movie",
            description = "Paul Atreides unites with the Fremen.",
            cast = "Timothee Chalamet, Zendaya",
            director = "Denis Villeneuve",
            transcript = "We must protect Arrakis before the Harkonnens strike tonight.",
            settings = localSettings,
            preferLocalOnly = true,
            localLlmRunner = {
                Result.success(
                    com.xtreamtv.launcher.data.assistant.ChatCompletionChoice(
                        content = "SUMMARY: Paul rallies the Fremen on Arrakis ahead of the battle.\nENTITY: Paul Atreides | Leading the Fremen defense",
                        rawMessage = kotlinx.serialization.json.buildJsonObject {}
                    )
                )
            }
        )
        assertTrue(showRes.usedLlm)
        assertTrue(showRes.summary.contains("Arrakis"))
        assertTrue(showRes.entities.any { it.name == "Paul Atreides" })
        assertTrue(showRes.entities.any { it.name == "Denis Villeneuve" })

        // 3. Cloud refresh with live screen frame sets hasFrame + thumbnailDataUrl
        val mockServer = java.net.ServerSocket(0)
        val serverThread = Thread {
            val sock = try { mockServer.accept() } catch (_: Exception) { return@Thread }
            sock.use { s ->
                val bytes = """{"choices":[{"message":{"role":"assistant","content":"SUMMARY: Anchors are breaking down tonight's bowl game highlights.\nENTITY: SportsCenter | ESPN studio show\n- Second-half comeback recap"}}]}""".toByteArray(Charsets.UTF_8)
                val out = s.getOutputStream()
                out.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                out.write(bytes)
                out.flush()
            }
        }.apply { isDaemon = true; start() }
        try {
            val cloudSettings = LauncherSettings(
                assistantBaseUrl = "http://127.0.0.1:${mockServer.localPort}/v1",
                assistantApiKey = "sk-test",
                assistantChatModel = "gpt-4o-mini"
            )
            val cloudRes = svc.buildSmartRecap(
                title = "SportsCenter",
                subtitle = "ESPN",
                description = "Highlights and analysis.",
                frameDataUrl = "data:image/jpeg;base64,TESTFRAME",
                settings = cloudSettings,
                forceCloud = true
            )
            assertTrue(cloudRes.usedLlm)
            assertTrue(cloudRes.hasFrame)
            assertEquals("data:image/jpeg;base64,TESTFRAME", cloudRes.thumbnailDataUrl)
            assertTrue(cloudRes.source.contains("Screen +"))
            assertTrue(cloudRes.entities.any { it.name == "SportsCenter" })
            assertTrue(cloudRes.bullets.any { it.contains("comeback") })
        } finally {
            runCatching { mockServer.close() }
            serverThread.join(1_000L)
        }
    }
}
