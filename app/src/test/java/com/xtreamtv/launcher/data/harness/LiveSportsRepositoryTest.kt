package com.xtreamtv.launcher.data.harness

import com.xtreamtv.launcher.data.model.EpgProgram
import com.xtreamtv.launcher.data.model.LiveChannel
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LiveSportsRepositoryTest {

    private val samplePayload = """
        {
          "events": [
            {
              "id": "g1",
              "shortName": "MIN @ DEN",
              "name": "Minnesota Timberwolves at Denver Nuggets",
              "date": "2026-12-28T23:00Z",
              "competitions": [
                {
                  "status": {"type": {"state": "in", "shortDetail": "5:17 - 3rd"}},
                  "competitors": [
                    {"homeAway": "home", "score": "89", "team": {"shortDisplayName": "Nuggets"}},
                    {"homeAway": "away", "score": "84", "team": {"shortDisplayName": "Timberwolves"}}
                  ],
                  "broadcasts": [{"names": ["ESPN", "NBC"]}]
                }
              ]
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `persists cache to disk and serves getGamesFast without re-hitting network`() = runTest {
        val server = MockWebServer()
        server.start()
        val tempFile = File.createTempFile("sports_cache_test", ".json")
        tempFile.deleteOnExit()
        try {
            repeat(4) { server.enqueue(MockResponse().setBody(samplePayload)) }
            val now = 1_700_000_000_000L
            val client = LiveSportsClient(
                baseUrl = server.url("/sports").toString().trimEnd('/'),
                nowMsProvider = { now }
            )
            val repo1 = LiveSportsRepository(client = client, cacheFile = tempFile, nowMsProvider = { now })
            val snap = repo1.refreshDefaultLeagues(force = true)
            assertTrue(snap.games.isNotEmpty())
            val reqCountAfterRefresh = server.requestCount
            assertEquals(4, reqCountAfterRefresh)

            // Fresh call within TTL serves straight from memory
            val fast = repo1.getGamesFast(league = "nfl", teamQuery = "Nuggets", liveOnly = true)
            assertEquals(1, fast.size)
            assertEquals(reqCountAfterRefresh, server.requestCount)

            // Fresh repository instance loads directly from disk with 0 HTTP calls
            val repo2 = LiveSportsRepository(client = client, cacheFile = tempFile, nowMsProvider = { now + 5_000L })
            assertTrue(repo2.hasLiveGames())
            assertEquals(reqCountAfterRefresh, server.requestCount)
        } finally {
            tempFile.delete()
            server.shutdown()
        }
    }

    @Test
    fun `SportsEpgEnricher matches EPG teams and dedicated sports networks without false positives`() {
        val game = LiveSportsGame(
            league = "NBA",
            id = "g1",
            shortName = "MIN @ DEN",
            name = "Timberwolves at Nuggets",
            state = "in",
            statusDetail = "5:17 - 3rd",
            homeTeam = "Nuggets",
            homeScore = "89",
            awayTeam = "Timberwolves",
            awayScore = "84",
            broadcasts = listOf("ESPN", "NBC")
        )
        val channels = listOf(
            LiveChannel("1", "206", "ESPN HD", currentProgram = EpgProgram("p1", "NBA Basketball", "", 0, 1)),
            LiveChannel("2", "4", "NBC Local", currentProgram = EpgProgram("p2", "Local Sitcom", "", 0, 1)),
            LiveChannel("3", "10", "Altitude", currentProgram = EpgProgram("p3", "Live: Nuggets vs Timberwolves", "", 0, 1))
        )

        val map = SportsEpgEnricher.buildChannelSportsMap(listOf(game), channels)
        assertNotNull(map["1"]) // dedicated sports network + live
        assertNull(map["2"])    // general broadcast running unrelated sitcom -> no false badge
        assertNotNull(map["3"]) // EPG team match
        assertEquals("MIN 84-89 DEN", map["3"]!!.scoreText)
        assertEquals("NBA · MIN 84-89 DEN · 5:17 - 3rd", SportsEpgEnricher.formatTickerPill(game))
        assertFalse(map.isEmpty())
    }
}
