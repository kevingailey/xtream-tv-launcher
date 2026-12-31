package com.xtreamtv.launcher.data.harness

import com.xtreamtv.launcher.data.model.EpgProgram
import com.xtreamtv.launcher.data.model.FullscreenPlaybackTarget
import com.xtreamtv.launcher.data.model.LiveChannel
import com.xtreamtv.launcher.data.model.VodMovie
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
                    {
                      "homeAway": "home",
                      "score": "89",
                      "team": {"shortDisplayName": "Nuggets", "abbreviation": "DEN"},
                      "linescores": [{"displayValue": "28"}, {"displayValue": "31"}, {"displayValue": "30"}],
                      "leaders": [
                        {"shortDisplayName": "Pts", "leaders": [{"displayValue": "24", "athlete": {"shortName": "N. Jokic"}}]}
                      ]
                    },
                    {
                      "homeAway": "away",
                      "score": "84",
                      "team": {"shortDisplayName": "Timberwolves", "abbreviation": "MIN"},
                      "linescores": [{"displayValue": "26"}, {"displayValue": "29"}, {"displayValue": "29"}],
                      "leaders": [
                        {"shortDisplayName": "Pts", "leaders": [{"displayValue": "21", "athlete": {"shortName": "A. Edwards"}}]}
                      ]
                    }
                  ],
                  "broadcasts": [{"names": ["ESPN", "NBC"]}]
                }
              ]
            }
          ]
        }
    """.trimIndent()

    private val nbaSummaryPayload = """
        {
          "header": {
            "competitions": [
              {
                "status": {"type": {"state": "in", "shortDetail": "4:02 - 3rd"}},
                "competitors": [
                  {
                    "homeAway": "home", "score": "92",
                    "team": {"shortDisplayName": "Nuggets", "abbreviation": "DEN"},
                    "linescores": [{"displayValue": "28"}, {"displayValue": "31"}, {"displayValue": "33"}]
                  },
                  {
                    "homeAway": "away", "score": "86",
                    "team": {"shortDisplayName": "Timberwolves", "abbreviation": "MIN"},
                    "linescores": [{"displayValue": "26"}, {"displayValue": "29"}, {"displayValue": "31"}]
                  }
                ]
              }
            ]
          },
          "boxscore": {
            "teams": [
              {
                "homeAway": "away",
                "team": {"abbreviation": "MIN"},
                "statistics": [
                  {"name": "fieldGoalsMade-fieldGoalsAttempted", "label": "FG", "displayValue": "32-70"},
                  {"name": "fieldGoalPct", "abbreviation": "FG%", "displayValue": "46"},
                  {"name": "totalRebounds", "abbreviation": "REB", "displayValue": "33"},
                  {"name": "assists", "abbreviation": "AST", "displayValue": "18"}
                ]
              },
              {
                "homeAway": "home",
                "team": {"abbreviation": "DEN"},
                "statistics": [
                  {"name": "fieldGoalsMade-fieldGoalsAttempted", "label": "FG", "displayValue": "35-69"},
                  {"name": "fieldGoalPct", "abbreviation": "FG%", "displayValue": "51"},
                  {"name": "totalRebounds", "abbreviation": "REB", "displayValue": "39"},
                  {"name": "assists", "abbreviation": "AST", "displayValue": "24"}
                ]
              }
            ],
            "players": [
              {
                "team": {"abbreviation": "DEN"},
                "statistics": [
                  {
                    "labels": ["MIN", "PTS", "REB", "AST"],
                    "athletes": [
                      {"athlete": {"shortName": "N. Jokic"}, "stats": ["28", "24", "11", "8"]}
                    ]
                  }
                ]
              }
            ]
          },
          "plays": [
            {"text": "A. Edwards makes jumper", "clock": {"displayValue": "4:20"}, "period": {"displayValue": "3rd Quarter"}},
            {"text": "N. Jokic makes 3-point jumper", "clock": {"displayValue": "4:02"}, "period": {"displayValue": "3rd Quarter"}}
          ],
          "winprobability": [
            {"homeWinPercentage": 0.72}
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
            val leagueCount = LiveSportsClient.DEFAULT_LEAGUES.size
            repeat(leagueCount) { server.enqueue(MockResponse().setBody(samplePayload)) }
            val now = 1_700_000_000_000L
            val client = LiveSportsClient(
                baseUrl = server.url("/sports").toString().trimEnd('/'),
                nowMsProvider = { now }
            )
            val repo1 = LiveSportsRepository(client = client, cacheFile = tempFile, nowMsProvider = { now })
            val snap = repo1.refreshDefaultLeagues(force = true)
            assertTrue(snap.games.isNotEmpty())
            val g = snap.games.first()
            assertEquals("DEN", g.homeAbbrev)
            assertEquals("MIN", g.awayAbbrev)
            assertEquals(listOf("28", "31", "30"), g.homeLinescores)
            assertEquals(2, g.leaders.size)
            val reqCountAfterRefresh = server.requestCount
            assertEquals(leagueCount, reqCountAfterRefresh)

            // Fresh call within TTL serves straight from memory
            val fast = repo1.getGamesFast(league = "nfl", teamQuery = "Nuggets", liveOnly = true)
            assertEquals(1, fast.size)
            assertEquals(reqCountAfterRefresh, server.requestCount)

            // Fresh repository instance loads asynchronously from disk with 0 HTTP calls
            val repo2 = LiveSportsRepository(client = client, cacheFile = tempFile, nowMsProvider = { now + 5_000L })
            repo2.loadPersistedAsync()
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
        assertEquals("Broadcast", map["1"]!!.matchSource)
        assertNull(map["2"])    // general broadcast running unrelated sitcom -> no false badge
        assertNotNull(map["3"]) // EPG team match
        assertEquals("EPG", map["3"]!!.matchSource)
        assertEquals("MIN 84-89 DEN", map["3"]!!.scoreText)
        assertEquals("NBA · MIN 84-89 DEN · 5:17 - 3rd", SportsEpgEnricher.formatTickerPill(game))
        assertFalse(map.isEmpty())
    }

    @Test
    fun `rejects ESPN+ and ABC32 linear false positives and guards wrong-sport Broadcast badges`() {
        val nhlGame = LiveSportsGame(
            league = "NHL",
            id = "nhl1",
            shortName = "STL @ VGK",
            name = "St. Louis Blues at Vegas Golden Knights",
            state = "in",
            statusDetail = "17:57 - 3rd",
            homeTeam = "Golden Knights",
            homeScore = "2",
            awayTeam = "Blues",
            awayScore = "3",
            broadcasts = listOf("ESPN+", "ABC32", "Scripps Sports")
        )
        val cfbGame = LiveSportsGame(
            league = "NCAAF",
            id = "cfb1",
            shortName = "UGA @ TEX",
            name = "Georgia Bulldogs at Texas Longhorns",
            state = "in",
            statusDetail = "0:58 - 4th",
            homeTeam = "Longhorns",
            homeScore = "24",
            awayTeam = "Bulldogs",
            awayScore = "21",
            broadcasts = listOf("ESPN")
        )
        val espn = LiveChannel("214", "214", "ESPN (1080p)")
        val espn2 = LiveChannel("215", "215", "ESPN2 HD")
        val espnNews = LiveChannel("265", "265", "ESPN News")
        val abc = LiveChannel("291", "291", "US: ABC")
        val channels = listOf(espn, espn2, espnNews, abc)

        // NHL on ESPN+ / ABC32 must NEVER match linear ESPN / ESPN News / ABC
        val nhlMap = SportsEpgEnricher.buildChannelSportsMap(listOf(nhlGame), channels)
        assertTrue(nhlMap.isEmpty())
        assertTrue(LiveSportsClient.matchGameToChannelsAndApps(nhlGame, channels).matchedChannels.isEmpty())
        assertTrue(LiveSportsClient.matchGameToChannelsAndApps(nhlGame, channels).suggestedApps.contains("ESPN"))

        // NCAAF bowl game on linear ESPN matches ESPN (1080p), NOT ESPN2 or ESPN News
        val cfbMap = SportsEpgEnricher.buildChannelSportsMap(listOf(cfbGame), channels)
        assertEquals("cfb1", cfbMap["214"]?.game?.id)
        assertNull(cfbMap["215"])
        assertNull(cfbMap["265"])
        assertNull(cfbMap["291"])

        // Even if a heuristic Broadcast badge exists for NHL, football captions reject it
        val badBadge = mapOf(
            "214" to ChannelSportsBadge(nhlGame, "STL 3-2 VGK", "STL 3-2 VGK · 3rd", isLive = true, matchSource = "Broadcast")
        )
        val resolved = SportsEpgEnricher.resolvePlayingGame(
            target = FullscreenPlaybackTarget.Live(
                channel = espn,
                channelList = listOf(espn),
                streamUrl = "http://example/live.m3u8",
                isHls = true
            ),
            games = listOf(nhlGame),
            sportsByChannelId = badBadge,
            recentCaptions = "Chambless zips it for the big completion and keeps the drive alive for a touchdown at the yard line."
        )
        assertNull(resolved)
        assertTrue(LiveSportsClient.DEFAULT_LEAGUES.contains("ncaaf"))
    }

    @Test
    fun `parses NFL and MLB scoreboard situation and NFL drives summary`() {
        val nflScoreboard = """
            {"events":[{"id":"nfl1","shortName":"KC @ BUF","name":"Kansas City Chiefs at Buffalo Bills","competitions":[{
              "status":{"type":{"state":"in","shortDetail":"6:10 - 3rd"}},
              "competitors":[
                {"homeAway":"home","score":"21","team":{"shortDisplayName":"Bills","abbreviation":"BUF"}},
                {"homeAway":"away","score":"17","team":{"shortDisplayName":"Chiefs","abbreviation":"KC"}}
              ],
              "situation":{"shortDownDistanceText":"3rd & 4 at BUF 15","isRedZone":true}
            }]}]}
        """.trimIndent()
        val nflGame = LiveSportsClient.parseScoreboardJson("nfl", nflScoreboard).first()
        assertEquals("3rd & 4 at BUF 15 · RED ZONE", nflGame.situationText)

        val mlbScoreboard = """
            {"events":[{"id":"mlb1","shortName":"NYY @ BOS","name":"New York Yankees at Boston Red Sox","competitions":[{
              "status":{"type":{"state":"in","shortDetail":"Top 7th"}},
              "competitors":[
                {"homeAway":"home","score":"2","team":{"shortDisplayName":"Red Sox","abbreviation":"BOS"}},
                {"homeAway":"away","score":"4","team":{"shortDisplayName":"Yankees","abbreviation":"NYY"}}
              ],
              "situation":{"balls":3,"strikes":2,"outs":1,"onFirst":true,"onThird":true,
                "batter":{"athlete":{"shortName":"A. Judge"}},"pitcher":{"athlete":{"shortName":"G. Cole"}}}
            }]}]}
        """.trimIndent()
        val mlbGame = LiveSportsClient.parseScoreboardJson("mlb", mlbScoreboard).first()
        assertEquals("3-2 · 1 Out · On 1st/3rd · A. Judge vs G. Cole", mlbGame.situationText)

        val nflSummaryJson = """
            {
              "drives":{"current":{"plays":[
                {"text":"Allen pass complete for 12 yards","clock":{"displayValue":"6:22"},"period":{"displayValue":"3rd Quarter"}}
              ]}},
              "leaders":[{"team":{"abbreviation":"KC"},"leaders":[
                {"shortDisplayName":"PASS","leaders":[{"displayValue":"190 YDS","athlete":{"shortName":"P. Mahomes"}}]}
              ]}]
            }
        """.trimIndent()
        val summary = LiveSportsClient.parseGameSummaryJson("nfl", "nfl1", nflSummaryJson, fallbackGame = nflGame)
        assertEquals(1, summary.recentPlays.size)
        assertEquals("Allen pass complete for 12 yards", summary.recentPlays.first().text)
        assertEquals(1, summary.leaders.size)
        assertEquals("P. Mahomes", summary.leaders.first().playerName)
    }

    @Test
    fun `getGameStatsSummary caches for 25s and refreshes on force`() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setBody(nbaSummaryPayload))
            server.enqueue(MockResponse().setBody(nbaSummaryPayload))
            var now = 1_700_000_000_000L
            val client = LiveSportsClient(
                baseUrl = server.url("/sports").toString().trimEnd('/'),
                nowMsProvider = { now }
            )
            val repo = LiveSportsRepository(client = client, nowMsProvider = { now })
            val game = LiveSportsClient.parseScoreboardJson("nba", samplePayload).first()

            val s1 = repo.getGameStatsSummary(game)
            assertNotNull(s1)
            assertEquals(92, s1!!.homeScore.toInt())
            assertEquals(72, s1.homeWinPct)
            assertEquals(28, s1.awayWinPct)
            assertEquals(4, s1.teamStats.size)
            assertEquals("N. Jokic", s1.topPlayers.first().playerName)
            assertEquals("24 PTS · 11 REB · 8 AST", s1.topPlayers.first().summaryLine)
            assertEquals("N. Jokic makes 3-point jumper", s1.recentPlays.first().text)
            assertEquals(1, server.requestCount)

            // Second call within 25s hits memory cache (0 network calls)
            now += 10_000L
            val s2 = repo.getGameStatsSummary(game)
            assertNotNull(s2)
            assertEquals(1, server.requestCount)

            // Force refresh hits network again
            val s3 = repo.getGameStatsSummary(game, force = true)
            assertNotNull(s3)
            assertEquals(2, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `resolvePlayingGame supports EPG, Catch-Up, and AI CC tiers without false positives`() {
        val game = LiveSportsGame(
            league = "NBA",
            id = "g1",
            shortName = "MIN @ DEN",
            name = "Minnesota Timberwolves at Denver Nuggets",
            state = "in",
            statusDetail = "5:17 - 3rd",
            homeTeam = "Nuggets",
            homeScore = "89",
            awayTeam = "Timberwolves",
            awayScore = "84",
            broadcasts = listOf("ESPN"),
            homeAbbrev = "DEN",
            awayAbbrev = "MIN"
        )
        val chGeneric = LiveChannel("99", "999", "Sports Feed 4")
        val chEspn = LiveChannel("1", "206", "ESPN HD")
        val badgeMap = SportsEpgEnricher.buildChannelSportsMap(listOf(game), listOf(chEspn))

        // Tier 1: Broadcast badge match
        val liveMatch = SportsEpgEnricher.resolvePlayingGame(
            FullscreenPlaybackTarget.Live(chEspn, listOf(chEspn), "http://x", isHls = true),
            listOf(game), badgeMap
        )
        assertEquals("Broadcast", liveMatch?.matchSource)

        // Tier 2: Catch-Up title match
        val catchUpMatch = SportsEpgEnricher.resolvePlayingGame(
            FullscreenPlaybackTarget.CatchUp(
                chGeneric,
                EpgProgram("c1", "Nuggets vs Timberwolves Replay", "", 0, 1),
                "http://x"
            ),
            listOf(game), emptyMap()
        )
        assertEquals("Catch-Up", catchUpMatch?.matchSource)

        // Tier 3a: AI CC both teams mentioned
        val ccBoth = SportsEpgEnricher.resolvePlayingGame(
            FullscreenPlaybackTarget.Live(chGeneric, listOf(chGeneric), "http://x", isHls = true),
            listOf(game), emptyMap(),
            recentCaptions = "Great pass by Denver and now the Timberwolves bring it up the court."
        )
        assertEquals("AI CC", ccBoth?.matchSource)

        // Tier 3b: AI CC repeated single mascot
        val ccRepeat = SportsEpgEnricher.resolvePlayingGame(
            FullscreenPlaybackTarget.Live(chGeneric, listOf(chGeneric), "http://x", isHls = true),
            listOf(game), emptyMap(),
            recentCaptions = "The Nuggets call timeout. Nuggets shooting 55 percent."
        )
        assertEquals("AI CC", ccRepeat?.matchSource)

        // Tier 3c: Unrelated dialogue -> NO false positive
        val ccNoise = SportsEpgEnricher.resolvePlayingGame(
            FullscreenPlaybackTarget.Live(chGeneric, listOf(chGeneric), "http://x", isHls = true),
            listOf(game), emptyMap(),
            recentCaptions = "Welcome back to the evening weather and local traffic report in the new city."
        )
        assertNull(ccNoise)

        // Movies never match
        val movieMatch = SportsEpgEnricher.resolvePlayingGame(
            FullscreenPlaybackTarget.Movie(VodMovie("m1", "Dune"), "http://x"),
            listOf(game), badgeMap,
            recentCaptions = "Nuggets vs Timberwolves"
        )
        assertNull(movieMatch)
    }

    @Test
    fun `detectCrunchTimeReason flags close late games across sports and excludes blowouts`() {
        val nbaCrunch = LiveSportsGame("NBA", "1", "MIN @ DEN", "Wolves at Nuggets", "in", "2:15 - 4th", "Nuggets", "102", "Timberwolves", "99", listOf("ESPN"))
        val nbaOt = nbaCrunch.copy(id = "2", statusDetail = "3:00 - OT", homeScore = "110", awayScore = "110")
        val nbaBlowout = nbaCrunch.copy(id = "3", statusDetail = "2:00 - 4th", homeScore = "115", awayScore = "92")
        val nbaEarly = nbaCrunch.copy(id = "4", statusDetail = "8:00 - 2nd", homeScore = "48", awayScore = "47")
        val nflCrunch = LiveSportsGame("NFL", "5", "KC @ BUF", "Chiefs at Bills", "in", "4:12 - 4th", "Bills", "24", "Chiefs", "20", listOf("CBS"))
        val nhlCrunch = LiveSportsGame("NHL", "6", "VGK @ MIN", "Knights at Wild", "in", "3:45 - 3rd", "Wild", "3", "Knights", "2", listOf("TNT"))
        val mlbCrunch = LiveSportsGame("MLB", "7", "NYY @ BOS", "Yankees at Red Sox", "in", "Bot 9th", "Red Sox", "4", "Yankees", "3", listOf("FOX"))
        val mlsCrunch = LiveSportsGame("MLS", "8", "LAFC @ SEA", "LAFC at Sounders", "in", "87'", "Sounders", "1", "LAFC", "1", listOf("ABC"))

        assertEquals("3-pt game · 2:15 - 4th", SportsEpgEnricher.detectCrunchTimeReason(nbaCrunch))
        assertEquals("Tied · 3:00 - OT", SportsEpgEnricher.detectCrunchTimeReason(nbaOt))
        assertNull(SportsEpgEnricher.detectCrunchTimeReason(nbaBlowout))
        assertNull(SportsEpgEnricher.detectCrunchTimeReason(nbaEarly))
        assertEquals("4-pt game · 4:12 - 4th", SportsEpgEnricher.detectCrunchTimeReason(nflCrunch))
        assertEquals("1-goal game · 3:45 - 3rd", SportsEpgEnricher.detectCrunchTimeReason(nhlCrunch))
        assertEquals("1-run game · Bot 9th", SportsEpgEnricher.detectCrunchTimeReason(mlbCrunch))
        assertEquals("Tied · 87'", SportsEpgEnricher.detectCrunchTimeReason(mlsCrunch))

        val chEspn = LiveChannel("1", "206", "ESPN HD")
        val chCbs = LiveChannel("2", "4", "CBS HD")
        val map = SportsEpgEnricher.buildChannelSportsMap(listOf(nbaCrunch, nflCrunch), listOf(chEspn, chCbs))

        // Excluding current game and dismissed IDs works
        val alerts = SportsEpgEnricher.findCrunchTimeAlerts(
            games = listOf(nbaCrunch, nflCrunch, nbaBlowout),
            channels = listOf(chEspn, chCbs),
            sportsByChannelId = map,
            excludeGameId = "1",
            dismissedEventIds = emptySet()
        )
        assertEquals(1, alerts.size)
        assertEquals("5", alerts.first().game.id)

        // Switcher puts crunch-time entries first
        val switcher = SportsEpgEnricher.buildLiveSportsSwitcherEntries(
            games = listOf(nbaEarly.copy(broadcasts = listOf("ESPN")), nflCrunch),
            channels = listOf(chEspn, chCbs),
            sportsByChannelId = emptyMap()
        )
        assertEquals(2, switcher.size)
        assertTrue(switcher.first().isCrunchTime)
        assertEquals("5", switcher.first().game.id)
    }
}
