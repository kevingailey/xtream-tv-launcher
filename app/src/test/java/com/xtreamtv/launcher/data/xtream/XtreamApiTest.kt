package com.xtreamtv.launcher.data.xtream

import com.xtreamtv.launcher.data.model.VodSeries
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64

class XtreamApiTest {

    private lateinit var server: MockWebServer
    private lateinit var api: XtreamApi

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
        api = XtreamApi()
    }

    @After
    fun teardown() {
        server.shutdown()
    }

    @Test
    fun `fetches catalog with polymorphic numeric and string fields`() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("action=get_live_categories") -> MockResponse().setBody(
                        """[{"category_id":1,"category_name":"Sports"}]"""
                    )
                    path.contains("action=get_live_streams") -> MockResponse().setBody(
                        """[{"num":"101","name":"ESPN","stream_id":101,"stream_icon":"http://img/espn.png","category_id":"1","tv_archive":"1","tv_archive_duration":"3"}]"""
                    )
                    path.contains("action=get_vod_categories") -> MockResponse().setBody(
                        """[{"category_id":"10","category_name":"Action"}]"""
                    )
                    path.contains("action=get_vod_streams") -> MockResponse().setBody(
                        """[{"name":"Older","stream_id":"1","added":"100","category_id":10,"rating":"7.2","container_extension":"mp4"},{"name":"Newer","stream_id":2,"added":200,"category_id":"10","rating":8.5,"container_extension":"mkv"}]"""
                    )
                    path.contains("action=get_series_categories") -> MockResponse().setBody(
                        """[{"category_id":"20","category_name":"Drama"}]"""
                    )
                    path.contains("action=get_series") -> MockResponse().setBody(
                        """[{"series_id":30,"name":"Arctic Watch","category_id":"20","cover":"http://img/s.png","last_modified":"500","backdrop_path":["http://img/bg.png"],"rating":"8.8"}]"""
                    )
                    else -> MockResponse().setBody(
                        """{"user_info":{"username":"u","status":"Active","auth":"1","max_connections":"2"},"server_info":{"timezone":"America/Denver","timestamp_now":1766844000}}"""
                    )
                }
            }
        }

        val payload = api.fetchCatalog(server.url("/").toString(), "u", "p")
        assertEquals("America/Denver", payload.accountInfo.serverTimezone)
        assertEquals(1, payload.liveChannels.size)
        assertTrue(payload.liveChannels.first().hasCatchUp)
        assertEquals(3, payload.liveChannels.first().catchUpDays)
        assertEquals("Newer", payload.vodMovies.first().name)
        assertEquals("mkv", payload.vodMovies.first().containerExtension)
        assertEquals("Arctic Watch", payload.vodSeries.first().name)
        assertEquals("http://img/bg.png", payload.vodSeries.first().backdropUrl)
    }

    @Test
    fun `parses Base64 EPG listings into live program and catch-up programs`() = runTest {
        val nowSec = 1_766_845_800L // 14:30
        val titleLive = Base64.getEncoder().encodeToString("Live Match".toByteArray())
        val descLive = Base64.getEncoder().encodeToString("In progress now".toByteArray())
        val titlePast = Base64.getEncoder().encodeToString("Pregame Show".toByteArray())
        val titleNext = Base64.getEncoder().encodeToString("Postgame Wrap".toByteArray())

        server.enqueue(
            MockResponse().setBody(
                """{"epg_listings":[
                    {"id":"p1","title":"$titlePast","start":"2025-12-27 13:00:00","end":"2025-12-27 14:00:00","start_timestamp":"${nowSec - 5400}","stop_timestamp":"${nowSec - 1800}","has_archive":1},
                    {"id":"p2","title":"$titleLive","description":"$descLive","start":"2025-12-27 14:00:00","end":"2025-12-27 15:00:00","start_timestamp":"${nowSec - 1800}","stop_timestamp":"${nowSec + 1800}","has_archive":"1"},
                    {"id":"p3","title":"$titleNext","start":"2025-12-27 15:00:00","end":"2025-12-27 16:00:00","start_timestamp":"${nowSec + 1800}","stop_timestamp":"${nowSec + 5400}","has_archive":0}
                ]}"""
            )
        )

        val epg = api.fetchChannelEpg(
            rawServerUrl = server.url("/").toString(),
            username = "u",
            password = "p",
            streamId = "101",
            serverTimezone = "UTC",
            catchUpDays = 3,
            nowMs = nowSec * 1000L
        )
        assertNotNull(epg.currentProgram)
        assertEquals("Live Match", epg.currentProgram?.title)
        assertEquals("In progress now", epg.currentProgram?.description)
        assertEquals("Postgame Wrap", epg.nextProgram?.title)
        assertEquals(2, epg.catchUpPrograms.size)
        assertEquals("Live Match", epg.catchUpPrograms.first().title)
        assertEquals(listOf("Pregame Show", "Live Match", "Postgame Wrap"), epg.allPrograms.map { it.title })
    }

    @Test
    fun `handles series info episodes as object map and empty array`() = runTest {
        val baseSeries = VodSeries(seriesId = "30", name = "Arctic Watch")

        server.enqueue(
            MockResponse().setBody(
                """{"info":{"plot":"Mystery show"},"episodes":{"1":[{"id":"901","episode_num":"1","title":"Pilot","season":1,"container_extension":"mp4","info":{"plot":"Opening","duration_secs":"2700"}}]}}"""
            )
        )
        val populated = api.fetchSeriesInfo(server.url("/").toString(), "u", "p", baseSeries)
        assertEquals("Mystery show", populated.series.plot)
        assertEquals(1, populated.seasons[1]?.size)
        assertEquals("Pilot", populated.seasons[1]?.first()?.title)

        server.enqueue(MockResponse().setBody("""{"info":{},"episodes":[]}"""))
        val empty = api.fetchSeriesInfo(server.url("/").toString(), "u", "p", baseSeries)
        assertTrue(empty.seasons.isEmpty())
    }
}
