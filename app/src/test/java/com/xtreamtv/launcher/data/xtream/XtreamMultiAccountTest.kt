package com.xtreamtv.launcher.data.xtream

import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.MediaCategory
import com.xtreamtv.launcher.data.model.MediaCategoryKind
import com.xtreamtv.launcher.data.model.ResolvedXtreamAccount
import com.xtreamtv.launcher.data.model.VodMovie
import com.xtreamtv.launcher.data.model.VodSeries
import com.xtreamtv.launcher.data.model.XtreamAccount
import com.xtreamtv.launcher.data.model.XtreamAccountInfo
import com.xtreamtv.launcher.data.model.XtreamCatalogPayload
import com.xtreamtv.launcher.data.settings.InMemorySettingsStore
import com.xtreamtv.launcher.data.web.LocalWebSettingsServer
import com.xtreamtv.launcher.data.web.WebChannelSummary
import com.xtreamtv.launcher.data.web.WebSettingsSnapshot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class XtreamMultiAccountTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `XtreamAccountStore supports multiple servers, same server different login, duplicate rejection, and safe primary deletion`() {
        val file = File(tempFolder.root, "accounts.json")
        val store = XtreamAccountStore(file)

        val synced = store.syncPrimaryFromSettings("http://server-a.local:8080/", "alice", "pw1")
        assertEquals(1, synced.size)
        assertEquals(XtreamAccountStore.PRIMARY_ACCOUNT_ID, synced[0].id)
        assertTrue(synced[0].isPrimary)

        // Add second account on a DIFFERENT server
        val second = store.upsert(
            id = null,
            label = "Backup Server",
            serverUrl = "http://server-b.local:8080",
            username = "bob",
            password = "pw2"
        ).getOrThrow()
        assertFalse(second.isPrimary)
        assertEquals("Backup Server", second.displayLabel)

        // Add third account on the SAME server as primary, DIFFERENT login
        val third = store.upsert(
            id = null,
            label = "Server A Login 2",
            serverUrl = "http://server-a.local:8080",
            username = "charlie",
            password = "pw3"
        ).getOrThrow()
        assertEquals("charlie", third.username)
        assertEquals("http://server-a.local:8080", third.serverUrl)

        // Exact duplicate (same server + same username) is rejected
        val dup = store.upsert(
            id = null,
            label = "Dup",
            serverUrl = "http://server-a.local:8080/",
            username = "alice",
            password = "other"
        )
        assertTrue(dup.isFailure)

        // Toggle enabled
        val toggled = store.setEnabled(second.id, false).getOrThrow()
        assertFalse(toggled.enabled)

        // Reload from disk verifies persistence
        val reloaded = XtreamAccountStore(file).listAll()
        assertEquals(3, reloaded.size)
        assertFalse(reloaded.first { it.id == second.id }.enabled)

        // Deleting primary promotes next account WITHOUT renaming its ID
        assertTrue(store.delete(XtreamAccountStore.PRIMARY_ACCOUNT_ID))
        val afterDelete = store.listAll()
        assertEquals(2, afterDelete.size)
        assertEquals(second.id, afterDelete[0].id)
        assertTrue(afterDelete[0].isPrimary)
    }

    @Test
    fun `XtreamCatalogMerger merges categories by name, namespaces secondary IDs, and keeps favorites account-agnostic`() {
        val primary = XtreamAccount(
            id = XtreamAccountStore.PRIMARY_ACCOUNT_ID,
            label = "Main",
            serverUrl = "http://server-a:8080",
            username = "alice",
            password = "pw1",
            isPrimary = true
        )
        val secondary = XtreamAccount(
            id = "acct_2",
            label = "Backup",
            serverUrl = "http://server-a:8080",
            username = "bob",
            password = "pw2",
            isPrimary = false
        )

        val pPayload = XtreamCatalogPayload(
            accountInfo = XtreamAccountInfo(username = "alice", status = "Active", serverTimezone = "America/Denver"),
            liveCategories = listOf(
                MediaCategory("1", "Sports", MediaCategoryKind.LIVE),
                MediaCategory("2", "News", MediaCategoryKind.LIVE)
            ),
            liveChannels = listOf(
                LiveChannel("101", "101", "ESPN", categoryId = "1"),
                LiveChannel("102", "102", "CNN", categoryId = "2")
            ),
            vodCategories = listOf(MediaCategory("10", "Action", MediaCategoryKind.VOD)),
            vodMovies = listOf(VodMovie("501", "Heat", categoryId = "10")),
            seriesCategories = listOf(MediaCategory("20", "Drama", MediaCategoryKind.SERIES)),
            vodSeries = listOf(VodSeries("601", "The Wire", categoryId = "20"))
        )
        val sPayload = XtreamCatalogPayload(
            accountInfo = XtreamAccountInfo(username = "bob", status = "Active", serverTimezone = "UTC"),
            liveCategories = listOf(
                MediaCategory("9", " sports ", MediaCategoryKind.LIVE),
                MediaCategory("10", "Movies 24/7", MediaCategoryKind.LIVE)
            ),
            liveChannels = listOf(
                LiveChannel("101", "101", "ESPN Backup", categoryId = "9"),
                LiveChannel("202", "202", "HBO 24/7", categoryId = "10")
            ),
            vodCategories = listOf(MediaCategory("99", "Action", MediaCategoryKind.VOD)),
            vodMovies = listOf(VodMovie("501", "Die Hard", categoryId = "99")),
            seriesCategories = listOf(MediaCategory("88", "Sci-Fi", MediaCategoryKind.SERIES)),
            vodSeries = listOf(VodSeries("601", "Expanse", categoryId = "88"))
        )

        val merged = XtreamCatalogMerger.merge(
            listOf(
                XtreamCatalogMerger.AccountCatalogSlice(primary, pPayload),
                XtreamCatalogMerger.AccountCatalogSlice(secondary, sPayload)
            )
        )

        // Primary keeps raw IDs; secondary is namespaced with no duplicate keys
        assertEquals(4, merged.liveChannels.size)
        assertEquals(4, merged.liveChannels.map { it.streamId }.toSet().size)
        assertEquals("101", merged.liveChannels[0].streamId)
        assertEquals("101", merged.liveChannels[0].providerStreamId)
        assertEquals("Main", merged.liveChannels[0].accountLabel)

        val secEspn = merged.liveChannels.first { it.name == "ESPN Backup" }
        assertEquals("acct_2::101", secEspn.streamId)
        assertEquals("101", secEspn.providerStreamId)
        assertEquals("acct_2", secEspn.accountId)
        assertEquals("Backup", secEspn.accountLabel)

        // Matching category name "Sports" merges into ONE category ID ("1")
        assertEquals(3, merged.liveCategories.size)
        assertEquals("1", merged.liveChannels[0].categoryId)
        assertEquals("1", secEspn.categoryId)
        assertEquals("acct_2::10", merged.liveChannels.first { it.name == "HBO 24/7" }.categoryId)

        // Account-agnostic favorites match channels from BOTH accounts in one combined list
        val favorites = setOf("101", "acct_2::101")
        val favChannels = merged.liveChannels.filter { it.streamId in favorites }
        assertEquals(listOf("ESPN", "ESPN Backup"), favChannels.map { it.name })

        // VOD & Series also merge cleanly without ID collisions
        assertEquals(2, merged.vodMovies.size)
        assertEquals(1, merged.vodCategories.size)
        val secMovie = merged.vodMovies.first { it.name == "Die Hard" }
        assertEquals("acct_2::501", secMovie.streamId)
        assertEquals("501", secMovie.providerStreamId)

        assertEquals(2, merged.vodSeries.size)
        assertEquals(2, merged.seriesCategories.size)
        val secSeries = merged.vodSeries.first { it.name == "Expanse" }
        assertEquals("acct_2::601", secSeries.seriesId)
        assertEquals("601", secSeries.providerSeriesId)
    }

    @Test
    fun `CatalogCacheRepository isolates per-account caches on same server with different logins`() = runTest {
        val repo = CatalogCacheRepository(File(tempFolder.root, "catalog.json"))
        val p1 = XtreamCatalogPayload(
            accountInfo = XtreamAccountInfo(username = "alice"),
            liveCategories = emptyList(),
            liveChannels = listOf(LiveChannel("1", "1", "Alice Ch")),
            vodCategories = emptyList(),
            vodMovies = emptyList(),
            seriesCategories = emptyList(),
            vodSeries = emptyList()
        )
        val p2 = XtreamCatalogPayload(
            accountInfo = XtreamAccountInfo(username = "bob"),
            liveCategories = emptyList(),
            liveChannels = listOf(LiveChannel("1", "1", "Bob Ch")),
            vodCategories = emptyList(),
            vodMovies = emptyList(),
            seriesCategories = emptyList(),
            vodSeries = emptyList()
        )

        repo.saveForAccount(XtreamAccountStore.PRIMARY_ACCOUNT_ID, "http://same.local:8080", "alice", p1)
        repo.saveForAccount("acct_2", "http://same.local:8080", "bob", p2)

        assertEquals("Alice Ch", repo.loadForAccount(XtreamAccountStore.PRIMARY_ACCOUNT_ID, "http://same.local:8080", "alice")?.liveChannels?.first()?.name)
        assertEquals("Bob Ch", repo.loadForAccount("acct_2", "http://same.local:8080", "bob")?.liveChannels?.first()?.name)

        repo.deleteForAccount("acct_2")
        assertNull(repo.loadForAccount("acct_2", "http://same.local:8080", "bob"))
        assertNotNull(repo.loadForAccount(XtreamAccountStore.PRIMARY_ACCOUNT_ID, "http://same.local:8080", "alice"))
    }

    @Test
    fun `web server accounts API, channels accountLabel, and backup restore work end-to-end`() = runTest {
        val store = XtreamAccountStore(File(tempFolder.root, "web_accounts.json"))
        store.syncPrimaryFromSettings("http://a.local:8080", "alice", "pw1")
        val settingsStore = InMemorySettingsStore()

        val server = LocalWebSettingsServer(
            settingsStore = settingsStore,
            preferredPorts = 0..0,
            snapshotProvider = {
                WebSettingsSnapshot(
                    accounts = store.listAll().map {
                        ResolvedXtreamAccount(account = it, baseUrl = it.serverUrl, status = "Connected", liveCount = 10)
                    },
                    liveChannels = listOf(
                        WebChannelSummary("101", "101", "ESPN", "1", "Sports", true, true, accountId = "primary", accountLabel = "Main"),
                        WebChannelSummary("acct_2::101", "101", "ESPN", "1", "Sports", true, false, accountId = "acct_2", accountLabel = "Backup")
                    )
                )
            },
            onListAccounts = {
                store.listAll().map {
                    ResolvedXtreamAccount(account = it, baseUrl = it.serverUrl, status = "Connected", liveCount = 10)
                }
            },
            onUpsertAccount = { id, label, url, user, pass, enabled ->
                store.upsert(id, label, url, user, pass, enabled)
            },
            onToggleAccount = { id, enabled -> store.setEnabled(id, enabled) },
            onDeleteAccount = { id -> store.delete(id) },
            onRestoreAccounts = { accts -> store.replaceAll(accts) }
        )

        val port = server.start()
        try {
            val base = "http://127.0.0.1:$port"

            // Initial GET /api/accounts and GET /api/settings include accounts
            val getResp = httpGet("$base/api/accounts")
            assertEquals(200, getResp.code)
            assertEquals(1, json.parseToJsonElement(getResp.body).jsonObject.getValue("accounts").jsonArray.size)

            val settingsResp = httpGet("$base/api/settings")
            assertEquals(200, settingsResp.code)
            assertEquals(1, json.parseToJsonElement(settingsResp.body).jsonObject.getValue("accounts").jsonArray.size)

            // Channels endpoint exposes accountId & accountLabel
            val chResp = httpGet("$base/api/channels")
            assertEquals(200, chResp.code)
            val chArr = json.parseToJsonElement(chResp.body).jsonObject.getValue("channels").jsonArray
            assertEquals(2, chArr.size)
            assertEquals("Backup", chArr[1].jsonObject.getValue("accountLabel").jsonPrimitive.content)

            // Add second account on same server, different login
            val addResp = httpPostJson(
                "$base/api/accounts",
                """{"label":"Login 2","serverUrl":"http://a.local:8080","username":"bob","password":"pw2"}"""
            )
            assertEquals(200, addResp.code)
            val addObj = json.parseToJsonElement(addResp.body).jsonObject
            val newId = addObj.getValue("account").jsonObject.getValue("id").jsonPrimitive.content
            assertEquals(2, addObj.getValue("accounts").jsonArray.size)

            // Reject duplicate (same server + same username)
            val dupResp = httpPostJson(
                "$base/api/accounts",
                """{"label":"Dup","serverUrl":"http://a.local:8080","username":"bob","password":"pw3"}"""
            )
            assertEquals(400, dupResp.code)

            // Toggle disabled
            val togResp = httpPostJson("$base/api/accounts/toggle", """{"id":"$newId","enabled":false}""")
            assertEquals(200, togResp.code)
            val togAccts = json.parseToJsonElement(togResp.body).jsonObject.getValue("accounts").jsonArray
            assertFalse(togAccts.first { it.jsonObject.getValue("id").jsonPrimitive.content == newId }.jsonObject.getValue("enabled").jsonPrimitive.boolean)

            // Backup includes formatVersion=1 & accounts
            val backupResp = httpGet("$base/api/backup")
            assertEquals(200, backupResp.code)
            val backupObj = json.parseToJsonElement(backupResp.body).jsonObject
            assertEquals(1, backupObj.getValue("formatVersion").jsonPrimitive.int)
            assertEquals(2, backupObj.getValue("accounts").jsonArray.size)

            // Delete second account
            val delResp = httpPostJson("$base/api/accounts/delete", """{"id":"$newId"}""")
            assertEquals(200, delResp.code)
            assertEquals(1, json.parseToJsonElement(delResp.body).jsonObject.getValue("accounts").jsonArray.size)

            // Restore backup brings back both accounts
            val restoreResp = httpPostJson("$base/api/restore", backupResp.body)
            assertEquals(200, restoreResp.code)
            assertEquals(2, store.listAll().size)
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
