package com.xtreamtv.launcher.data.harness

import com.xtreamtv.launcher.data.assistant.AssistantHarness
import com.xtreamtv.launcher.data.assistant.OpenAiAssistantClient
import com.xtreamtv.launcher.data.assistant.ShowReminderStore
import com.xtreamtv.launcher.data.model.LauncherSettings
import com.xtreamtv.launcher.data.model.TvAppInfo
import com.xtreamtv.launcher.data.root.AmazonBloatApp
import com.xtreamtv.launcher.data.settings.InMemorySettingsStore
import com.xtreamtv.launcher.data.web.LocalWebSettingsServer
import com.xtreamtv.launcher.data.web.RemoteNowPlaying
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

class HarnessToolsTest {

    private val json = Json { ignoreUnknownKeys = true }

    private val sampleApps = listOf(
        TvAppInfo("com.wbd.stream", "Max", true),
        TvAppInfo("com.amazon.firebat", "Prime Video", true),
        TvAppInfo("com.cbs.ott", "Paramount+", true),
        TvAppInfo("com.bamnetworks.mobile.android.gameday.atbat", "MLB", true),
        TvAppInfo("com.disney.disneyplus", "Disney+", true),
        TvAppInfo("com.netflix.ninja", "Netflix", true),
        TvAppInfo("com.getchannels.dvr.app.beta", "Channels DVR", true),
        TvAppInfo("com.plexapp.android", "Plex", true)
    )

    @Test
    fun `BuiltInAppDirectory matches all requested streaming apps`() {
        assertEquals("com.wbd.stream", BuiltInAppDirectory.matchInstalledApp("HBO Max", sampleApps)?.packageName)
        assertEquals("com.amazon.firebat", BuiltInAppDirectory.matchInstalledApp("Prime", sampleApps)?.packageName)
        assertEquals("com.cbs.ott", BuiltInAppDirectory.matchInstalledApp("Paramount+", sampleApps)?.packageName)
        assertEquals("com.bamnetworks.mobile.android.gameday.atbat", BuiltInAppDirectory.matchInstalledApp("MLB.tv", sampleApps)?.packageName)
        assertEquals("com.disney.disneyplus", BuiltInAppDirectory.matchInstalledApp("disney", sampleApps)?.packageName)
        assertEquals("com.netflix.ninja", BuiltInAppDirectory.matchInstalledApp("netflix", sampleApps)?.packageName)
        assertEquals("com.getchannels.dvr.app.beta", BuiltInAppDirectory.matchInstalledApp("Channels DVR", sampleApps)?.packageName)
    }

    @Test
    fun `validateDeepLinkUri and renderUriTemplate enforce safe URIs and required params`() {
        assertEquals("channels://watch/channel/200", BuiltInAppDirectory.validateDeepLinkUri("channels://watch/channel/200"))
        assertNull(BuiltInAppDirectory.validateDeepLinkUri("channels://watch;rm -rf /"))
        assertNull(BuiltInAppDirectory.validateDeepLinkUri("not-a-uri"))
        assertNull(BuiltInAppDirectory.validateDeepLinkUri("https://example.com/$(whoami)"))

        val encoded = BuiltInAppDirectory.renderUriTemplate(
            "https://www.netflix.com/search?q={query}",
            mapOf("param" to "Stranger Things")
        ).getOrThrow()
        assertEquals("https://www.netflix.com/search?q=Stranger+Things", encoded)

        val rawPath = BuiltInAppDirectory.renderUriTemplate(
            "https://www.mlb.com/tv/g{id}",
            mapOf("id" to "745123")
        ).getOrThrow()
        assertEquals("https://www.mlb.com/tv/g745123", rawPath)

        val missing = BuiltInAppDirectory.renderUriTemplate(
            "channels://watch/channel/{channel}",
            emptyMap()
        )
        assertTrue(missing.isFailure)
    }

    @Test
    fun `HarnessShortcutStore includes requested built-in shortcuts and supports custom CRUD`() {
        val store = HarnessShortcutStore(storageFile = null)
        val builtInNames = store.listAll().map { it.name }
        assertTrue(builtInNames.any { it.contains("HBO Max") })
        assertTrue(builtInNames.any { it.contains("Prime Video") })
        assertTrue(builtInNames.any { it.contains("Paramount+") })
        assertTrue(builtInNames.any { it.contains("MLB.tv") })
        assertTrue(builtInNames.any { it.contains("Disney+") })
        assertTrue(builtInNames.any { it.contains("Netflix") })
        assertTrue(builtInNames.any { it.contains("Channels DVR") })

        val saved = store.upsertCustom(
            name = "Yankees Feed",
            uriTemplate = "https://www.mlb.com/tv/g{id}",
            packageName = "com.bamnetworks.mobile.android.gameday.atbat"
        ).getOrThrow()
        assertEquals("custom_yankees_feed", saved.id)
        assertNotNull(store.findMatching("yankees"))

        assertTrue(store.deleteCustom(saved.id))
        assertFalse(store.deleteCustom("does_not_exist"))
    }

    @Test
    fun `AssistantHarness executes list_apps launch_app open_deep_link run_shortcut and injects custom prompt`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/v1").toString().trimEnd('/')
            val launched = mutableListOf<String>()
            val deepLinks = mutableListOf<Pair<String, String>>()
            val shortcutsRun = mutableListOf<Pair<String, String>>()
            val store = HarnessShortcutStore(null)

            val harness = AssistantHarness(
                client = OpenAiAssistantClient(),
                reminderStore = ShowReminderStore(null),
                settingsProvider = {
                    LauncherSettings(
                        assistantBaseUrl = base,
                        assistantChatModel = "gpt-4o-mini",
                        assistantTtsModel = "",
                        assistantCustomPrompt = "Always prefer MLB.tv for baseball."
                    )
                },
                channelsProvider = { emptyList() },
                hydrateChannels = { it },
                nowPlayingProvider = { RemoteNowPlaying() },
                onTuneChannel = {},
                onListApps = { sampleApps },
                onLaunchApp = { q ->
                    launched.add(q)
                    DeepLinkLaunchResult(ok = true, packageName = "com.netflix.ninja", message = "Launched $q")
                },
                onOpenDeepLink = { uri, pkg ->
                    deepLinks.add(uri to pkg)
                    DeepLinkLaunchResult(ok = true, resolvedUri = uri, packageName = pkg, message = "Opened $uri")
                },
                onListShortcuts = { store.listAll() },
                onRunShortcut = { sc, param ->
                    shortcutsRun.add(sc to param)
                    DeepLinkLaunchResult(ok = true, resolvedUri = "channels://watch/channel/$param", message = "Ran $sc")
                }
            )

            server.enqueue(MockResponse().setBody("""
                {"choices":[{"message":{"role":"assistant","tool_calls":[
                  {"id":"t1","type":"function","function":{"name":"list_apps","arguments":"{}"}},
                  {"id":"t2","type":"function","function":{"name":"launch_app","arguments":"{\"app\":\"Netflix\"}"}},
                  {"id":"t3","type":"function","function":{"name":"open_deep_link","arguments":"{\"uri\":\"https://www.mlb.com/tv/g123\",\"app_package\":\"MLB\"}"}},
                  {"id":"t4","type":"function","function":{"name":"run_shortcut","arguments":"{\"shortcut\":\"Channels DVR Channel\",\"param\":\"200\"}"}}
                ]}}]}
            """.trimIndent()))
            server.enqueue(MockResponse().setBody("""
                {"choices":[{"message":{"role":"assistant","content":"All set."}}]}
            """.trimIndent()))

            val reply = harness.handleTextTurn("Test harness tools", synthesizeTts = false)
            assertEquals("All set.", reply.reply)
            assertEquals(listOf("Netflix"), launched)
            assertEquals(listOf("https://www.mlb.com/tv/g123" to "MLB"), deepLinks)
            assertEquals(listOf("Channels DVR Channel" to "200"), shortcutsRun)

            val firstRequestBody = server.takeRequest().body.readUtf8()
            assertTrue(firstRequestBody.contains("Always prefer MLB.tv for baseball."))
            assertTrue(firstRequestBody.contains("Channels DVR Channel"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `web server exposes apps deeplink shortcuts manifest and amazon-bloat endpoints`() {
        val store = HarnessShortcutStore(null)
        val bloatCalls = mutableListOf<String>()
        val server = LocalWebSettingsServer(
            settingsStore = InMemorySettingsStore(),
            preferredPorts = 0..0,
            onListApps = { sampleApps },
            onLaunchApp = { q -> DeepLinkLaunchResult(ok = true, packageName = "com.netflix.ninja", message = "Launched $q") },
            onOpenDeepLink = { uri, pkg, _ -> DeepLinkLaunchResult(ok = true, resolvedUri = uri, packageName = pkg, message = "Opened $uri") },
            onListShortcuts = { store.listAll() },
            onUpsertShortcut = { name, uri, pkg, desc, id -> store.upsertCustom(name, uri, pkg, desc, id) },
            onDeleteShortcut = { id -> store.deleteCustom(id) },
            onRunShortcut = { id, params ->
                val sc = store.findMatching(id) ?: return@LocalWebSettingsServer DeepLinkLaunchResult(ok = false, message = "Not found")
                val rendered = BuiltInAppDirectory.renderUriTemplate(sc.uriTemplate, params).getOrElse {
                    return@LocalWebSettingsServer DeepLinkLaunchResult(ok = false, message = it.message.orEmpty())
                }
                DeepLinkLaunchResult(ok = true, resolvedUri = rendered, packageName = sc.packageName, message = "Ran ${sc.name}")
            },
            onInspectAmazonBloat = {
                Result.success(
                    listOf(AmazonBloatApp("com.amazon.bueller.photos", "Photos", true, installed = true, enabled = true, running = true))
                )
            },
            onAmazonBloatAction = { act ->
                bloatCalls.add(act)
                Result.success("Done $act")
            }
        )

        val port = server.start()
        try {
            val base = "http://127.0.0.1:$port"

            val apps = httpGet("$base/api/apps")
            assertEquals(200, apps.code)
            assertEquals(sampleApps.size, json.parseToJsonElement(apps.body).jsonObject.getValue("count").jsonPrimitive.int)

            assertEquals(200, httpPostJson("$base/api/apps/launch", """{"app":"Netflix"}""").code)
            assertEquals(400, httpPostJson("$base/api/apps/launch", """{"app":""}""").code)

            assertEquals(200, httpPostJson("$base/api/deeplink", """{"uri":"channels://watch/channel/200"}""").code)
            assertEquals(400, httpPostJson("$base/api/deeplink", """{"uri":"bad;uri"}""").code)

            val addSc = httpPostJson("$base/api/harness/shortcuts", """{"name":"Test MLB","uriTemplate":"https://www.mlb.com/tv/g{id}"}""")
            assertEquals(200, addSc.code)
            val scId = json.parseToJsonElement(addSc.body).jsonObject.getValue("shortcut").jsonObject.getValue("id").jsonPrimitive.content

            val runSc = httpPostJson("$base/api/harness/shortcuts/run", """{"id":"$scId","param":"999"}""")
            assertEquals(200, runSc.code)
            assertEquals("https://www.mlb.com/tv/g999", json.parseToJsonElement(runSc.body).jsonObject.getValue("resolvedUri").jsonPrimitive.content)

            val delSc = httpPostJson("$base/api/harness/shortcuts/delete", """{"id":"$scId"}""")
            assertEquals(200, delSc.code)

            val manifest = httpGet("$base/api/harness/manifest")
            assertEquals(200, manifest.code)
            val mObj = json.parseToJsonElement(manifest.body).jsonObject
            assertEquals(2, mObj.getValue("version").jsonPrimitive.int)
            assertTrue(mObj.getValue("tools").jsonArray.any { it.jsonPrimitive.content == "run_shortcut" })

            val bloatGet = httpGet("$base/api/root/amazon-bloat")
            assertEquals(200, bloatGet.code)
            assertTrue(json.parseToJsonElement(bloatGet.body).jsonObject.getValue("ok").jsonPrimitive.boolean)

            assertEquals(200, httpPostJson("$base/api/root/amazon-bloat", """{"action":"disable_bloat"}""").code)
            assertEquals(400, httpPostJson("$base/api/root/amazon-bloat", """{"action":"delete_system"}""").code)
            assertEquals(listOf("disable_bloat"), bloatCalls)
        } finally {
            server.stop()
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
