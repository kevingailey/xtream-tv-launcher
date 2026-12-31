package com.xtreamtv.launcher.data.assistant

import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.web.RemoteNowPlaying
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class System1RouterTest {

    @After
    fun tearDown() {
        System1Router.clearLoadedModel()
    }

    @Test
    fun extractsNormalizedContextFeaturesAndHashesDeterministically() {
        assertEquals(5656, System1Router.fnv1a1Based("touchdown"))
        val simple = System1Router.extractFeatures(
            query = "what is the Broncos score",
            shortlistedToolCount = 8,
            isVisualQuery = false,
            isMultiFrameLookback = false,
            historyDepth = 0,
            hasLongTranscriptContext = false,
            isLocalServerWarm = true
        )
        assertEquals(5, simple.wordCount)
        assertEquals(0, simple.conjunctionCount)
        assertEquals(1f, simple.toFloatArray()[7], 1e-5f)

        val compound = System1Router.extractFeatures(
            query = "check when the Broncos play and then set a reminder and also trigger my webhook",
            shortlistedToolCount = 13,
            isVisualQuery = false,
            isMultiFrameLookback = false,
            historyDepth = 2,
            hasLongTranscriptContext = false,
            isLocalServerWarm = false
        )
        assertTrue(compound.conjunctionCount >= 2)
    }

    @Test
    fun heuristicPolicyRoutesSimpleLocalComplexCloudAndHandlesOfflineFallbacks() {
        System1Router.clearLoadedModel()
        val simpleFeat = System1Router.extractFeatures("Broncos score", 8, false, false, 0, false, true)
        val localDec = System1Router.decide("Broncos score", simpleFeat, localReady = true, cloudReady = true)
        assertEquals(RoutingTarget.LOCAL_LFM, localDec.target)

        val compoundQ = "check when the Broncos play and then set a reminder and also run my webhook"
        val compoundFeat = System1Router.extractFeatures(compoundQ, 13, false, false, 1, false, true)
        val cloudDec = System1Router.decide(compoundQ, compoundFeat, localReady = true, cloudReady = true)
        assertEquals(RoutingTarget.CLOUD_API, cloudDec.target)

        val triviaQ = "explain the difference between zone coverage and man defense"
        val triviaFeat = System1Router.extractFeatures(triviaQ, 10, false, false, 0, false, true)
        assertEquals(
            RoutingTarget.CLOUD_API,
            System1Router.decide(triviaQ, triviaFeat, localReady = true, cloudReady = true).target
        )

        // Single-backend overrides
        assertEquals(
            RoutingTarget.LOCAL_LFM,
            System1Router.decide(compoundQ, compoundFeat, localReady = true, cloudReady = false).target
        )
        assertEquals(
            RoutingTarget.CLOUD_API,
            System1Router.decide("Broncos score", simpleFeat, localReady = false, cloudReady = true).target
        )
    }

    @Test
    fun loadsSrt1BinaryWeightsAndRunsNeuralRouting() {
        // Minimal valid SRT1 binary biased to class 0 (LOCAL_LFM) via hd2Bias = [5.0f, -5.0f]
        fun buildSrt1(biasLocal: Float, biasCloud: Float): ByteArray {
            val buckets = 16; val embDim = 2; val featDim = 8; val featOut = 2; val hidden = 2; val classes = 2
            val buf = ByteBuffer.allocate(4 + 7 * 4 + 4 + featDim * 4 * 2 + (5 + buckets * embDim) + (5 + featDim * featOut) + (5 + (embDim + featOut) * hidden) + (5 + hidden * classes) + (featOut + hidden + classes) * 4)
                .order(ByteOrder.LITTLE_ENDIAN)
            buf.put("SRT1".toByteArray(Charsets.US_ASCII))
            buf.putInt(1); buf.putInt(buckets); buf.putInt(embDim); buf.putInt(featDim)
            buf.putInt(featOut); buf.putInt(hidden); buf.putInt(classes)
            buf.putFloat(0.72f)
            repeat(featDim) { buf.putFloat(1f) }
            repeat(featDim) { buf.putFloat(0f) }
            listOf(buckets * embDim, featDim * featOut, (embDim + featOut) * hidden, hidden * classes).forEach { n ->
                buf.putFloat(0.01f); buf.put(128.toByte()); buf.put(ByteArray(n) { 128.toByte() })
            }
            repeat(featOut) { buf.putFloat(0f) }
            repeat(hidden) { buf.putFloat(0f) }
            buf.putFloat(biasLocal); buf.putFloat(biasCloud)
            return buf.array()
        }

        val feat = System1Router.extractFeatures("test query", 8, false, false, 0, false, true)
        assertTrue(System1Router.loadFromBytes(buildSrt1(4f, -4f)))
        assertTrue(System1Router.isNeuralModelLoaded())
        val dLocal = System1Router.decide("test query", feat, localReady = true, cloudReady = true)
        assertTrue(dLocal.usedNeuralModel)
        assertEquals(RoutingTarget.LOCAL_LFM, dLocal.target)
        assertTrue(dLocal.pLocal > 0.99f)

        assertTrue(System1Router.loadFromBytes(buildSrt1(-4f, 4f)))
        val dCloud = System1Router.decide("test query", feat, localReady = true, cloudReady = true)
        assertTrue(dCloud.usedNeuralModel)
        assertEquals(RoutingTarget.CLOUD_API, dCloud.target)
        assertTrue(dCloud.pLocal < 0.01f)
    }

    @Test
    fun loads3ClassSrt1AndHandlesInstantLocalAndCloudTargets() {
        fun buildSrt13Class(b0: Float, b1: Float, b2: Float): ByteArray {
            val buckets = 16; val embDim = 2; val featDim = 8; val featOut = 2; val hidden = 2; val classes = 3
            val buf = ByteBuffer.allocate(
                4 + 7 * 4 + 4 + featDim * 4 * 2 +
                    (5 + buckets * embDim) + (5 + featDim * featOut) +
                    (5 + (embDim + featOut) * hidden) + (5 + hidden * classes) +
                    (featOut + hidden + classes) * 4
            ).order(ByteOrder.LITTLE_ENDIAN)
            buf.put("SRT1".toByteArray(Charsets.US_ASCII))
            buf.putInt(1); buf.putInt(buckets); buf.putInt(embDim); buf.putInt(featDim)
            buf.putInt(featOut); buf.putInt(hidden); buf.putInt(classes)
            buf.putFloat(0.72f)
            repeat(featDim) { buf.putFloat(1f) }
            repeat(featDim) { buf.putFloat(0f) }
            listOf(buckets * embDim, featDim * featOut, (embDim + featOut) * hidden, hidden * classes).forEach { n ->
                buf.putFloat(0.01f); buf.put(128.toByte()); buf.put(ByteArray(n) { 128.toByte() })
            }
            repeat(featOut) { buf.putFloat(0f) }
            repeat(hidden) { buf.putFloat(0f) }
            buf.putFloat(b0); buf.putFloat(b1); buf.putFloat(b2)
            return buf.array()
        }

        val feat = System1Router.extractFeatures("fuzzy channel query", 8, false, false, 0, false, true)
        assertTrue(System1Router.loadFromBytes(buildSrt13Class(5f, -3f, -3f)))
        // Deterministic match short-circuits directly to INSTANT_APP
        val dInstant = System1Router.decide("tune to ESPN", feat, localReady = true, cloudReady = true, hasInstantMatch = true)
        assertEquals(RoutingTarget.INSTANT_APP, dInstant.target)
        assertEquals(1.0f, dInstant.pInstant, 1e-5f)

        // Without deterministic match, 3-class INSTANT_APP falls into LOCAL_LFM for tool resolution
        val dFallbackLocal = System1Router.decide("fuzzy channel query", feat, localReady = true, cloudReady = true)
        assertEquals(RoutingTarget.LOCAL_LFM, dFallbackLocal.target)
        assertEquals("neural_instant_to_local", dFallbackLocal.reason)
        assertTrue(dFallbackLocal.pInstant > 0.99f)

        assertTrue(System1Router.loadFromBytes(buildSrt13Class(-3f, 5f, -3f)))
        assertEquals(RoutingTarget.LOCAL_LFM, System1Router.decide("fuzzy channel query", feat, true, true).target)

        assertTrue(System1Router.loadFromBytes(buildSrt13Class(-3f, -3f, 5f)))
        assertEquals(RoutingTarget.CLOUD_API, System1Router.decide("fuzzy channel query", feat, true, true).target)
    }

    @Test
    fun harnessFailsOverFromLocalLfmToCloudBackupOnLocalFailure() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/v1").toString().trimEnd('/')
            var localCalls = 0
            val feedbackSources = mutableListOf<String>()
            val harness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = ShowReminderStore(null),
                settingsProvider = {
                    LauncherSettings(
                        assistantBaseUrl = base,
                        assistantApiKey = "sk-test",
                        assistantChatModel = "deepseek-flash:coral",
                        assistantTtsModel = "",
                        assistantSmartRouting = true,
                        assistantFeedbackLogging = true
                    )
                },
                channelsProvider = { emptyList() },
                hydrateChannels = { it },
                nowPlayingProvider = { RemoteNowPlaying(isPlaying = true, title = "ESPN") },
                onTuneChannel = {},
                isLocalLlmReadyProvider = { true },
                isLocalLlmWarmProvider = { true },
                onLocalChatCompletion = { _, _ ->
                    localCalls++
                    Result.failure(RuntimeException("local timeout"))
                },
                onRecordFeedback = { _, _, _, src, _ -> feedbackSources.add(src) },
                enableLocalFastPath = false
            )

            server.enqueue(
                MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"choices":[{"message":{"role":"assistant","content":"Cloud backup answer."}}]}""")
            )
            val reply = harness.handleTextTurn("what is the Broncos score", synthesizeTts = false)
            assertEquals("Cloud backup answer.", reply.reply)
            assertEquals(1, localCalls)
            assertEquals(1, server.requestCount)
            assertEquals("system1_failover_cloud", feedbackSources.last())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun bundledColabSystem1RouterModelLoadsFastAndRoutesAccurately() {
        System1Router.setModelDir(null)
        System1Router.clearLoadedModel()
        assertTrue("Expected bundled /ml/system1_router_int8.bin", System1Router.isNeuralModelLoaded())

        val t0 = System.nanoTime()
        val fSimple1 = System1Router.extractFeatures("tune to ESPN", 7, false, false, 0, false, true)
        val fSimple2 = System1Router.extractFeatures("what is the Broncos score", 8, false, false, 0, false, true)
        val fComplex1 = System1Router.extractFeatures(
            "check when the Broncos play next and then set a reminder and also trigger my lights webhook",
            13, false, false, 2, false, true
        )
        val fComplex2 = System1Router.extractFeatures(
            "summarize the main arguments from the last 20 minutes of this broadcast",
            12, false, false, 1, true, true
        )

        val d1 = System1Router.decide("tune to ESPN", fSimple1, localReady = true, cloudReady = true)
        val d2 = System1Router.decide("what is the Broncos score", fSimple2, localReady = true, cloudReady = true)
        val d3 = System1Router.decide(
            "check when the Broncos play next and then set a reminder and also trigger my lights webhook",
            fComplex1, localReady = true, cloudReady = true
        )
        val d4 = System1Router.decide(
            "summarize the main arguments from the last 20 minutes of this broadcast",
            fComplex2, localReady = true, cloudReady = true
        )
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0

        assertTrue(d1.usedNeuralModel && d2.usedNeuralModel && d3.usedNeuralModel && d4.usedNeuralModel)
        assertEquals(RoutingTarget.LOCAL_LFM, d1.target)
        assertEquals(RoutingTarget.LOCAL_LFM, d2.target)
        assertEquals(RoutingTarget.CLOUD_API, d3.target)
        assertEquals(RoutingTarget.CLOUD_API, d4.target)
        assertTrue("Expected < 20ms for 4 neural routing decisions (got ${elapsedMs}ms)", elapsedMs < 20.0)
    }

    @Test
    fun harnessSmartRoutingDispatchesLocalCloudAndFailsOverOnCloudError() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/v1").toString().trimEnd('/')
            var localCalls = 0
            val feedbackSources = mutableListOf<String>()

            val harness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = ShowReminderStore(null),
                settingsProvider = {
                    LauncherSettings(
                        assistantBaseUrl = base,
                        assistantApiKey = "sk-test",
                        assistantChatModel = "gpt-4o-mini",
                        assistantTtsModel = "",
                        assistantSmartRouting = true,
                        assistantFeedbackLogging = true
                    )
                },
                channelsProvider = { emptyList() },
                hydrateChannels = { it },
                nowPlayingProvider = { RemoteNowPlaying(isPlaying = true, title = "ESPN") },
                onTuneChannel = {},
                isLocalLlmReadyProvider = { true },
                isLocalLlmWarmProvider = { true },
                onLocalChatCompletion = { _, _ ->
                    localCalls++
                    Result.success(
                        ChatCompletionChoice("Local answer.", emptyList(), buildJsonObject { put("role", "assistant") })
                    )
                },
                onRecordFeedback = { _, _, _, src, _ -> feedbackSources.add(src) },
                enableLocalFastPath = false
            )

            // 1. Simple query -> LOCAL_LFM (0 cloud HTTP requests)
            val r1 = harness.handleTextTurn("what is the Broncos score", synthesizeTts = false)
            assertEquals("Local answer.", r1.reply)
            assertEquals(1, localCalls)
            assertEquals(0, server.requestCount)
            assertTrue(feedbackSources.last().startsWith("system1_local"))

            // 2. Complex reasoning -> CLOUD_API
            server.enqueue(
                MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"choices":[{"message":{"role":"assistant","content":"Cloud deep answer."}}]}""")
            )
            val r2 = harness.handleTextTurn("explain the difference between zone coverage and man defense", synthesizeTts = false)
            assertEquals("Cloud deep answer.", r2.reply)
            assertEquals(1, localCalls)
            assertEquals(1, server.requestCount)
            assertTrue(feedbackSources.last().startsWith("system1_cloud"))

            // 3. Cloud HTTP 500 -> seamless failover to LOCAL_LFM
            server.enqueue(MockResponse().setResponseCode(500).setBody("server error"))
            val r3 = harness.handleTextTurn("compare the Broncos and Chiefs playoff histories", synthesizeTts = false)
            assertEquals("Local answer.", r3.reply)
            assertEquals(2, localCalls)
            assertEquals(2, server.requestCount)
            assertEquals("system1_failover_local", feedbackSources.last())
        } finally {
            server.shutdown()
        }
    }
}
