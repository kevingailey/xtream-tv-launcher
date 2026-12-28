package com.xtreamtv.launcher.data.xtream

import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.MediaCategory
import com.xtreamtv.launcher.data.model.MediaCategoryKind
import com.xtreamtv.launcher.data.model.VodMovie
import com.xtreamtv.launcher.data.model.VodSeries
import com.xtreamtv.launcher.data.model.XtreamAccountInfo
import com.xtreamtv.launcher.data.model.XtreamCatalogPayload
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CatalogCacheRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `save and load round-trips catalog payload`() = runTest {
        val file = File(tempFolder.root, "catalog.json")
        val repo = CatalogCacheRepository(file)
        val payload = XtreamCatalogPayload(
            accountInfo = XtreamAccountInfo(username = "alice", status = "Active", serverTimezone = "America/Denver"),
            liveCategories = listOf(MediaCategory("1", "Sports", MediaCategoryKind.LIVE)),
            liveChannels = listOf(
                LiveChannel("101", "101", "ESPN HD", logoUrl = "http://img/espn.png", categoryId = "1", hasCatchUp = true, catchUpDays = 3)
            ),
            vodCategories = listOf(MediaCategory("10", "Action", MediaCategoryKind.VOD)),
            vodMovies = listOf(VodMovie("m1", "Heat", categoryId = "10", rating = "8.3", containerExtension = "mkv")),
            seriesCategories = listOf(MediaCategory("20", "Drama", MediaCategoryKind.SERIES)),
            vodSeries = listOf(VodSeries("s1", "Arctic Watch", categoryId = "20", rating = "8.8"))
        )

        repo.save("http://example.com:8080/", "alice", payload)
        val loaded = repo.load("http://example.com:8080", "alice")

        assertNotNull(loaded)
        assertEquals("America/Denver", loaded?.accountInfo?.serverTimezone)
        assertEquals(1, loaded?.liveChannels?.size)
        assertEquals("ESPN HD", loaded?.liveChannels?.first()?.name)
        assertEquals(1, loaded?.vodMovies?.size)
        assertEquals("mkv", loaded?.vodMovies?.first()?.containerExtension)
        assertEquals(1, loaded?.vodSeries?.size)
        assertEquals("Arctic Watch", loaded?.vodSeries?.first()?.name)
    }

    @Test
    fun `load returns null on credential mismatch or corrupt JSON`() = runTest {
        val file = File(tempFolder.root, "catalog.json")
        val repo = CatalogCacheRepository(file)
        val payload = XtreamCatalogPayload(
            accountInfo = XtreamAccountInfo(username = "alice", status = "Active"),
            liveCategories = emptyList(),
            liveChannels = listOf(LiveChannel("1", "1", "Ch 1")),
            vodCategories = emptyList(),
            vodMovies = emptyList(),
            seriesCategories = emptyList(),
            vodSeries = emptyList()
        )

        repo.save("http://server-a:8080", "alice", payload)
        assertNull(repo.load("http://server-b:8080", "alice"))
        assertNull(repo.load("http://server-a:8080", "bob"))

        file.writeText("{not valid json")
        assertNull(repo.load("http://server-a:8080", "alice"))
    }

    @Test
    fun `strips ephemeral localhost proxy stream URLs on save and load`() = runTest {
        val file = File(tempFolder.root, "catalog_proxy.json")
        val repo = CatalogCacheRepository(file)
        val payload = XtreamCatalogPayload(
            accountInfo = XtreamAccountInfo(username = "alice", status = "Active"),
            liveCategories = listOf(MediaCategory("1", "Sports", MediaCategoryKind.LIVE)),
            liveChannels = listOf(
                LiveChannel(
                    streamId = "101",
                    number = "101",
                    name = "Tailscale Channel",
                    streamUrlHls = "http://127.0.0.1:34827/live/alice/pw/101.m3u8",
                    streamUrlTs = "http://localhost:41234/live/alice/pw/101.ts"
                ),
                LiveChannel(
                    streamId = "102",
                    number = "102",
                    name = "LAN Channel",
                    streamUrlHls = "http://192.168.1.10:8080/live/alice/pw/102.m3u8",
                    streamUrlTs = "http://192.168.1.10:8080/live/alice/pw/102.ts"
                )
            ),
            vodCategories = emptyList(),
            vodMovies = emptyList(),
            seriesCategories = emptyList(),
            vodSeries = emptyList()
        )

        repo.save("http://100.122.49.85:9191", "alice", payload)
        val loaded = repo.load("http://100.122.49.85:9191", "alice")!!
        val tsCh = loaded.liveChannels.first { it.streamId == "101" }
        val lanCh = loaded.liveChannels.first { it.streamId == "102" }

        assertEquals("", tsCh.streamUrlHls)
        assertEquals("", tsCh.streamUrlTs)
        assertEquals("http://192.168.1.10:8080/live/alice/pw/102.m3u8", lanCh.streamUrlHls)
        assertEquals("http://192.168.1.10:8080/live/alice/pw/102.ts", lanCh.streamUrlTs)
    }
}
