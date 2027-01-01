package com.xtreamtv.launcher.data.web

import com.xtreamtv.launcher.data.captions.CaptionTranscriptBuffer
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.settings.InMemorySettingsStore
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LivingRoomFeaturesTest {

    @Test
    fun `CaptionTranscriptBuffer exposes currentPartial separately and clears cleanly`() {
        CaptionTranscriptBuffer.clear()
        CaptionTranscriptBuffer.setActiveSource("214", "ESPN", "SportsCenter")
        CaptionTranscriptBuffer.updatePartial("Touchdown on the final")
        assertEquals("Touchdown on the final", CaptionTranscriptBuffer.currentPartial())
        CaptionTranscriptBuffer.recordFinal("Touchdown on the final play")
        assertEquals("", CaptionTranscriptBuffer.currentPartial())
        CaptionTranscriptBuffer.clear()
    }

    @Test
    fun `LocalWebSettingsServer serves instant replay, live transcript, bounce, speed-dial, and tune-number behind PIN`() {
        var replayArgs = 0 to 0
        var bounceA = ""
        var bounceB = ""
        var bounceAuto = false
        var speedDialIds = listOf("101", "202")
        var tunedNumber = ""

        val store = InMemorySettingsStore(LauncherSettings(webSettingsPin = "2468"))
        val server = LocalWebSettingsServer(
            settingsStore = store,
            preferredPorts = 0..0,
            onInstantReplay = { sec, capSec ->
                replayArgs = sec to capSec
                true to "↺ -${sec}s · Subtitles on for ${capSec}s"
            },
            onLiveTranscript = { _, _ ->
                LiveTranscriptSnapshot(
                    aiCcListening = true,
                    partial = "and he shoots...",
                    activeStreamId = "101",
                    activeChannelName = "ESPN",
                    lines = listOf(
                        LiveTranscriptLine(
                            timestampMs = 1_700_000_000_000L,
                            text = "Three seconds remaining on the clock.",
                            streamId = "101",
                            channelName = "ESPN",
                            mediaPosMs = 42_000L
                        )
                    )
                )
            },
            onBounceStatus = {
                BounceStatusSnapshot(
                    channelAId = bounceA,
                    channelAName = if (bounceA == "101") "ESPN" else "",
                    channelBId = bounceB,
                    channelBName = if (bounceB == "202") "TNT" else "",
                    autoFlipEnabled = bounceAuto,
                    activeChannelId = bounceA,
                    inCommercial = true
                )
            },
            onBounceAction = { action, a, b, _, auto ->
                when (action) {
                    "set" -> {
                        if (a != null) bounceA = a
                        if (b != null) bounceB = b
                        if (auto != null) bounceAuto = auto
                        true to "Set"
                    }
                    "flip" -> true to "Flipped"
                    "clear" -> {
                        bounceA = ""; bounceB = ""; bounceAuto = false
                        true to "Cleared"
                    }
                    else -> false to "Unknown"
                }
            },
            onGetSpeedDial = {
                speedDialIds.map { id ->
                    WebChannelSummary(id, id, "CH $id", "1", "Sports", hasCatchUp = false, isFavorite = true, hasLogo = true)
                }
            },
            onSetSpeedDial = { ids ->
                speedDialIds = ids
                ids.map { id ->
                    WebChannelSummary(id, id, "CH $id", "1", "Sports", hasCatchUp = false, isFavorite = true, hasLogo = true)
                }
            },
            onTuneChannelNumber = { num ->
                tunedNumber = num
                true to "Tuned #$num"
            }
        )
        val port = server.start()
        val client = OkHttpClient()
        val jsonType = "application/json".toMediaType()
        try {
            val base = "http://127.0.0.1:$port"

            // PIN enforced on all new endpoints
            listOf(
                Request.Builder().url("$base/api/remote/instant-replay").post("{}".toRequestBody(jsonType)).build(),
                Request.Builder().url("$base/api/captions/live").get().build(),
                Request.Builder().url("$base/api/remote/bounce").get().build(),
                Request.Builder().url("$base/api/channels/speed-dial").get().build(),
                Request.Builder().url("$base/api/channels/tune-number").post("""{"number":"206"}""".toRequestBody(jsonType)).build()
            ).forEach { req ->
                client.newCall(req).execute().use { assertEquals(401, it.code) }
            }

            // Instant Replay
            client.newCall(
                Request.Builder().url("$base/api/remote/instant-replay")
                    .header("X-Xtream-Pin", "2468")
                    .post("""{"seconds":15,"captionSeconds":25}""".toRequestBody(jsonType)).build()
            ).execute().use { r ->
                assertEquals(200, r.code)
                assertEquals(15 to 25, replayArgs)
            }

            // Live Transcript
            client.newCall(
                Request.Builder().url("$base/api/captions/live?minutes=10&limit=50")
                    .header("X-Xtream-Pin", "2468").get().build()
            ).execute().use { r ->
                assertEquals(200, r.code)
                val body = r.body!!.string()
                assertTrue(body.contains("Three seconds remaining"))
                assertTrue(body.contains("and he shoots..."))
            }

            // Bounce set / get / flip / clear
            client.newCall(
                Request.Builder().url("$base/api/remote/bounce")
                    .header("X-Xtream-Pin", "2468")
                    .post("""{"action":"set","channelAId":"101","channelBId":"202","autoFlip":true}""".toRequestBody(jsonType)).build()
            ).execute().use { r ->
                assertEquals(200, r.code)
                val body = r.body!!.string()
                assertTrue(body.contains("\"channelAName\":\"ESPN\""))
                assertTrue(body.contains("\"channelBName\":\"TNT\""))
                assertTrue(body.contains("\"autoFlipEnabled\":true"))
            }

            // Speed-dial GET & POST
            client.newCall(
                Request.Builder().url("$base/api/channels/speed-dial")
                    .header("X-Xtream-Pin", "2468")
                    .post("""{"streamIds":["303","404"]}""".toRequestBody(jsonType)).build()
            ).execute().use { r ->
                assertEquals(200, r.code)
                assertTrue(r.body!!.string().contains("CH 303"))
            }

            // Tune by number
            client.newCall(
                Request.Builder().url("$base/api/channels/tune-number")
                    .header("X-Xtream-Pin", "2468")
                    .post("""{"number":"206"}""".toRequestBody(jsonType)).build()
            ).execute().use { r ->
                assertEquals(200, r.code)
                assertEquals("206", tunedNumber)
            }
        } finally {
            server.stop()
        }
    }
}
