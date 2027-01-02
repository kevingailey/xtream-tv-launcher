package com.xtreamtv.launcher.data.root

import com.xtreamtv.launcher.data.settings.InMemorySettingsStore
import com.xtreamtv.launcher.data.web.LocalWebSettingsServer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL
import java.util.Random

class RootToolsTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `parseThermalOutput converts millidegrees and prefers soc_thermal`() {
        val sample = """
            thermal_zone0: top_thermal=33670
            thermal_zone1: soc_thermal=45078
            thermal_zone2: bottom_thermal=32903
            thermal_zone4: socv_thermal=47956
            thermal_zone5: battery=2500
        """.trimIndent()
        val (socTemp, zones) = RootToolsParsers.parseThermalOutput(sample)
        assertEquals(5, zones.size)
        assertNotNull(socTemp)
        assertEquals(45.078f, socTemp!!, 0.01f)
    }

    @Test
    fun `parseMemInfo and parseZramStats return MB values`() {
        val memSample = """
            MemTotal:        1710032 kB
            MemFree:           62524 kB
            MemAvailable:     641104 kB
            Buffers:           25868 kB
            Cached:           610864 kB
        """.trimIndent()
        val (total, avail, used) = RootToolsParsers.parseMemInfo(memSample)
        assertEquals(1669, total)
        assertEquals(626, avail)
        assertEquals(1043, used)

        val swaps = """
            Filename				Type		Size		Used		Priority
            /dev/block/zram0                        partition	819196		446592		-2
        """.trimIndent()
        val mmStat = "456785920 124257915 130744320 0 231149568 6799 66651 5351"
        val comp = "lzo lzo-rle [lz4] lz4hc zstd"
        val zram = RootToolsParsers.parseZramStats(swaps, mmStat, comp)
        assertEquals(799, zram.totalMb)
        assertEquals(436, zram.usedMb)
        assertEquals(118, zram.compressedMb)
        assertEquals("lz4", zram.algorithm)
    }

    @Test
    fun `parseWifiConfigStoreXml unescapes entities and classifies security`() {
        val xml = """
            <WifiConfigStoreData>
              <NetworkList>
                <Network>
                  <string name="ConfigKey">&quot;Home &amp; TV&quot;WPA_PSK</string>
                  <string name="SSID">&quot;Home &amp; TV&quot;</string>
                  <string name="PreSharedKey">&quot;super&lt;secret&gt;&quot;</string>
                  <string name="RandomizedMacAddress">be:05:41:49:24:9a</string>
                </Network>
                <Network>
                  <string name="ConfigKey">&quot;HotelLobby&quot;NONE</string>
                  <string name="SSID">&quot;HotelLobby&quot;</string>
                </Network>
                <Network>
                  <string name="ConfigKey">&quot;Office&quot;SAE</string>
                  <string name="SSID">&quot;Office&quot;</string>
                  <string name="PreSharedKey">&quot;wpa3pass123&quot;</string>
                </Network>
              </NetworkList>
            </WifiConfigStoreData>
        """.trimIndent()

        val creds = RootToolsParsers.parseWifiConfigStoreXml(xml)
        assertEquals(3, creds.size)
        assertEquals("Home & TV", creds[0].ssid)
        assertEquals("WPA2", creds[0].security)
        assertEquals("super<secret>", creds[0].passphrase)
        assertEquals("be:05:41:49:24:9a", creds[0].randomizedMac)

        assertEquals("HotelLobby", creds[1].ssid)
        assertEquals("OPEN", creds[1].security)
        assertEquals("", creds[1].passphrase)

        assertEquals("Office", creds[2].ssid)
        assertEquals("WPA3", creds[2].security)
        assertEquals("wpa3pass123", creds[2].passphrase)
    }

    @Test
    fun `normalizeMacAddress and generateRandomMac enforce unicast locally administered`() {
        assertEquals("02:aa:bb:cc:dd:ee", RootToolsParsers.normalizeMacAddress("02-AA-BB-CC-DD-EE"))
        assertNull(RootToolsParsers.normalizeMacAddress("00:00:00:00:00:00"))
        assertNull(RootToolsParsers.normalizeMacAddress("ff:ff:ff:ff:ff:ff"))
        assertNull(RootToolsParsers.normalizeMacAddress("01:aa:bb:cc:dd:ee"))
        assertNull(RootToolsParsers.normalizeMacAddress("not-a-mac"))

        val rand = RootToolsParsers.generateRandomMac(Random(42L))
        val normalized = RootToolsParsers.normalizeMacAddress(rand)
        assertEquals(rand, normalized)
        val firstByte = rand.substring(0, 2).toInt(16)
        assertEquals(0x02, firstByte and 0x03)
    }

    @Test
    fun `validatePrivateDnsHost handles blank auto valid hostnames and rejects unsafe strings`() {
        assertEquals("", RootToolsParsers.validatePrivateDnsHost("   "))
        assertEquals("auto", RootToolsParsers.validatePrivateDnsHost("AUTO"))
        assertEquals("auto", RootToolsParsers.validatePrivateDnsHost("opportunistic"))
        assertEquals("dns.adguard-dns.com", RootToolsParsers.validatePrivateDnsHost("DNS.AdGuard-DNS.com"))
        assertNull(RootToolsParsers.validatePrivateDnsHost("bad host; rm -rf /"))
        assertNull(RootToolsParsers.validatePrivateDnsHost("localhost"))
        assertNull(RootToolsParsers.validatePrivateDnsHost("https://dns.example.com"))
    }

    @Test
    fun `parseGetEventKeyDown maps Fire TV Palermo keys and ignores UP events`() {
        val searchDown = RootToolsParsers.parseGetEventKeyDown("[  123.456] EV_KEY       KEY_SEARCH           DOWN", 100L)
        assertEquals(FireTvRemoteButton.ALEXA, searchDown?.button)
        assertEquals(217, searchDown?.evdevCode)

        val liveTvDown = RootToolsParsers.parseGetEventKeyDown("[  124.000] EV_KEY       KEY_PROGRAM          DOWN", 100L)
        assertEquals(FireTvRemoteButton.LIVE_TV, liveTvDown?.button)
        assertEquals(362, liveTvDown?.evdevCode)

        val app1Hex = RootToolsParsers.parseGetEventKeyDown("[  125.000] EV_KEY       02e8                 DOWN", 100L)
        assertEquals(FireTvRemoteButton.APP_1, app1Hex?.button)
        assertEquals(744, app1Hex?.evdevCode)

        val app4Raw = RootToolsParsers.parseGetEventKeyDown("0001 00fd 00000001", 100L)
        assertEquals(FireTvRemoteButton.APP_4, app4Raw?.button)
        assertEquals(253, app4Raw?.evdevCode)

        val upEvent = RootToolsParsers.parseGetEventKeyDown("[  126.000] EV_KEY       KEY_SEARCH           UP", 100L)
        assertNull(upEvent)
    }

    @Test
    fun `findRemoteEventPath selects Amazon Fire TV Remote event node`() {
        val devices = """
            I: Bus=0000 Vendor=0000 Product=0000 Version=0000
            N: Name="hdmipower"
            H: Handlers=event0

            I: Bus=0005 Vendor=0000 Product=0000 Version=0008
            N: Name="kcmouse"
            H: Handlers=event4

            I: Bus=0005 Vendor=0171 Product=0431 Version=007a
            N: Name="Amazon Fire TV Remote"
            H: Handlers=event5
        """.trimIndent()
        assertEquals("/dev/input/event5", RootToolsParsers.findRemoteEventPath(devices))
    }

    @Test
    fun `detectPlatform classifies Fire TV, LineageOS, and stock Android TV`() {
        assertEquals(
            DevicePlatform.FIRE_OS,
            RootToolsParsers.detectPlatform(
                manufacturer = "Amazon",
                brand = "Amazon",
                model = "AFTKM",
                display = "PS7669.4018N",
                fingerprint = "Amazon/kara/kara:9/PS7669/4018N:user/release-keys"
            )
        )
        assertEquals(
            DevicePlatform.LINEAGE_OS,
            RootToolsParsers.detectPlatform(
                manufacturer = "Amazon",
                brand = "Amazon",
                model = "AFTMM",
                display = "lineage_mantis-userdebug 11 RQ3A",
                fingerprint = "Amazon/mantis/mantis:11/RQ3A:userdebug/test-keys",
                lineageVersionProp = "18.1-20250101-UNOFFICIAL-mantis",
                hasAmazonLauncherPkg = true
            )
        )
        assertEquals(
            DevicePlatform.ANDROID_TV,
            RootToolsParsers.detectPlatform(
                manufacturer = "NVIDIA",
                brand = "NVIDIA",
                model = "SHIELD Android TV",
                display = "RQ1A.210105.003",
                fingerprint = "NVIDIA/darcy/darcy:11/RQ1A.210105.003/7825199_2952.4040:user/release-keys"
            )
        )
        assertEquals(
            DevicePlatform.ANDROID_TV,
            RootToolsParsers.detectPlatform(
                manufacturer = "Google",
                brand = "google",
                model = "Chromecast",
                display = "STTE.231215.005",
                fingerprint = "google/sabrina_prod_stable/sabrina:12/STTE.231215.005:user/release-keys"
            )
        )
        assertEquals(
            DevicePlatform.ANDROID_TV,
            RootToolsParsers.detectPlatform(
                manufacturer = "onn.",
                brand = "onn",
                model = "onn. 4K Streaming Box",
                display = "SGZ1.220513.001",
                fingerprint = "onn/sti6140d360/sti6140d360:12/SGZ1:user/release-keys"
            )
        )
    }

    @Test
    fun `findRemoteEventPath matches Shield and Google TV remotes`() {
        val shieldDevices = """
            I: Bus=0005 Vendor=0955 Product=7213 Version=0100
            N: Name="NVIDIA Shield Remote"
            H: Handlers=event3
        """.trimIndent()
        assertEquals("/dev/input/event3", RootToolsParsers.findRemoteEventPath(shieldDevices))

        val g10Devices = """
            I: Bus=0005 Vendor=0957 Product=0001 Version=0100
            N: Name="G10 Remote"
            H: Handlers=event6
        """.trimIndent()
        assertEquals("/dev/input/event6", RootToolsParsers.findRemoteEventPath(g10Devices))
    }

    @Test
    fun `web server returns 501 requiresRoot and graceful unrooted health and bloat`() {
        val noRoot = { feature: String ->
            Result.failure<Nothing>(RootUnavailableException(feature, DevicePlatform.ANDROID_TV.displayName))
        }
        val unrootedHealth = SystemHealthSnapshot(
            hasRoot = false,
            platform = DevicePlatform.ANDROID_TV.name,
            platformLabel = DevicePlatform.ANDROID_TV.displayName,
            isFireOs = false,
            memTotalMb = 2048,
            memAvailableMb = 1024,
            memUsedMb = 1024
        )
        val server = LocalWebSettingsServer(
            settingsStore = InMemorySettingsStore(),
            preferredPorts = 0..0,
            snapshotProvider = {
                com.xtreamtv.launcher.data.web.WebSettingsSnapshot(systemHealth = unrootedHealth)
            },
            onRootHealth = { unrootedHealth },
            onRootCec = { noRoot("HDMI-CEC power control") },
            onRootMaintenance = { _, _ -> noRoot("Maintenance") },
            onRootDns = { noRoot("Private DNS override") },
            onRootWifiCredentials = { noRoot("Saved Wi-Fi credentials") },
            onRootMac = { _, _ -> noRoot("Wi-Fi MAC spoofing") },
            onInspectAmazonBloat = { noRoot("Amazon bloat management") },
            onAmazonBloatAction = { noRoot("Amazon bloat management") }
        )

        val port = server.start()
        try {
            val base = "http://127.0.0.1:$port"

            val settingsResp = httpGet("$base/api/settings")
            assertEquals(200, settingsResp.code)
            val caps = json.parseToJsonElement(settingsResp.body).jsonObject.getValue("capabilities").jsonObject
            assertEquals(false, caps.getValue("hasRoot").jsonPrimitive.boolean)
            assertEquals("ANDROID_TV", caps.getValue("platform").jsonPrimitive.content)
            assertEquals("Android TV", caps.getValue("platformLabel").jsonPrimitive.content)
            assertEquals(false, caps.getValue("isFireOs").jsonPrimitive.boolean)

            val health = httpGet("$base/api/root/health")
            assertEquals(200, health.code)
            val hObj = json.parseToJsonElement(health.body).jsonObject
            assertEquals(false, hObj.getValue("hasRoot").jsonPrimitive.boolean)
            assertEquals("ANDROID_TV", hObj.getValue("platform").jsonPrimitive.content)
            assertEquals("Android TV", hObj.getValue("platformLabel").jsonPrimitive.content)
            assertEquals(false, hObj.getValue("isFireOs").jsonPrimitive.boolean)

            val bloatGet = httpGet("$base/api/root/amazon-bloat")
            assertEquals(200, bloatGet.code)
            val bObj = json.parseToJsonElement(bloatGet.body).jsonObject
            assertTrue(bObj.getValue("ok").jsonPrimitive.boolean)
            assertEquals(false, bObj.getValue("hasRoot").jsonPrimitive.boolean)
            assertEquals(0, bObj.getValue("apps").jsonArray.size)

            val fiveOhOnes = listOf(
                httpPostJson("$base/api/root/cec", """{"action":"sleep"}"""),
                httpPostJson("$base/api/root/maintenance", """{"action":"kill_background"}"""),
                httpPostJson("$base/api/root/dns", """{"hostname":"dns.adguard-dns.com"}"""),
                httpGet("$base/api/root/wifi-credentials"),
                httpPostJson("$base/api/root/mac", """{"action":"spoof","mac":"02:11:22:33:44:55"}"""),
                httpPostJson("$base/api/root/amazon-bloat", """{"action":"disable_bloat"}""")
            )
            fiveOhOnes.forEach { resp ->
                assertEquals("Expected 501 for body=${resp.body}", 501, resp.code)
                val obj = json.parseToJsonElement(resp.body).jsonObject
                assertTrue(obj.getValue("requiresRoot").jsonPrimitive.boolean)
            }
        } finally {
            server.stop()
        }
    }

    @Test
    fun `web server root endpoints return expected payloads and enforce validation`() {
        val fakePng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x01, 0x02)
        val cecActions = mutableListOf<String>()
        val maintCalls = mutableListOf<Pair<String, Int?>>()
        val dnsCalls = mutableListOf<String>()
        val macCalls = mutableListOf<Pair<String, String?>>()

        val server = LocalWebSettingsServer(
            settingsStore = InMemorySettingsStore(),
            preferredPorts = 0..0,
            onRootHealth = {
                SystemHealthSnapshot(
                    hasRoot = true,
                    socTempC = 44.5f,
                    memTotalMb = 1670,
                    memAvailableMb = 640,
                    memUsedMb = 1030,
                    zramTotalMb = 800,
                    zramUsedMb = 400,
                    swappiness = 60,
                    wifiMacCurrent = "30:4d:1f:bf:2d:ba",
                    wifiMacFactory = "30:4d:1f:bf:2d:ba",
                    remapperRunning = true,
                    remapperDevice = "/dev/input/event5"
                )
            },
            onRootScreenshot = { Result.success(fakePng) },
            onRootCec = { act -> cecActions.add(act); Result.success("CEC $act ok") },
            onRootMaintenance = { act, valInt -> maintCalls.add(act to valInt); Result.success("Maint $act ok") },
            onRootDns = { host -> dnsCalls.add(host); Result.success("DNS $host ok") },
            onRootWifiCredentials = {
                Result.success(listOf(SavedWifiCredential("TestNet", "WPA2", "secret123")))
            },
            onRootMac = { act, mac -> macCalls.add(act to mac); Result.success("MAC $act ok") }
        )

        val port = server.start()
        try {
            val base = "http://127.0.0.1:$port"

            val health = httpGet("$base/api/root/health")
            assertEquals(200, health.code)
            val healthObj = json.parseToJsonElement(health.body).jsonObject
            assertTrue(healthObj.getValue("hasRoot").jsonPrimitive.boolean)
            assertEquals(60, healthObj.getValue("swappiness").jsonPrimitive.int)
            assertEquals("/dev/input/event5", healthObj.getValue("remapperDevice").jsonPrimitive.content)

            val shotConn = (URL("$base/api/root/screenshot").openConnection() as HttpURLConnection)
            assertEquals(200, shotConn.responseCode)
            assertEquals("image/png", shotConn.contentType)
            assertArrayEquals(fakePng, shotConn.inputStream.use { it.readBytes() })

            assertEquals(200, httpPostJson("$base/api/root/cec", """{"action":"sleep"}""").code)
            assertEquals(400, httpPostJson("$base/api/root/cec", """{"action":"invalid"}""").code)
            assertEquals(listOf("sleep"), cecActions)

            assertEquals(200, httpPostJson("$base/api/root/maintenance", """{"action":"apply_swappiness","value":30}""").code)
            assertEquals(200, httpPostJson("$base/api/root/maintenance", """{"action":"aot_compile"}""").code)
            assertEquals(200, httpPostJson("$base/api/root/maintenance", """{"action":"animation_scale","value":25}""").code)
            assertEquals(200, httpPostJson("$base/api/root/maintenance", """{"action":"kernel_vm_tune"}""").code)
            assertEquals(200, httpPostJson("$base/api/root/maintenance", """{"action":"turbo_optimize","value":25}""").code)
            assertEquals(400, httpPostJson("$base/api/root/maintenance", """{"action":"wipe_all"}""").code)
            assertEquals(
                listOf(
                    "apply_swappiness" to 30,
                    "aot_compile" to null,
                    "animation_scale" to 25,
                    "kernel_vm_tune" to null,
                    "turbo_optimize" to 25
                ),
                maintCalls
            )
            val bloatIds = RootToolsManager.PERMANENT_DISABLE_SAFE_BLOAT.map { it.first }.toSet()
            assertTrue(bloatIds.contains("com.amazon.diode"))
            assertTrue(bloatIds.contains("com.amazon.wirelessmetrics.service"))
            assertTrue(bloatIds.contains("com.amazon.device.sale.service"))
            assertTrue(bloatIds.contains("com.amazon.smarthomemapviewapp"))
            assertTrue(bloatIds.contains("com.amazon.whad"))
            assertTrue(!bloatIds.contains("com.amazon.firebat"))
            assertTrue(!bloatIds.contains("com.amazon.tv.ime"))

            assertEquals(200, httpPostJson("$base/api/root/dns", """{"hostname":"dns.adguard-dns.com"}""").code)
            assertEquals(400, httpPostJson("$base/api/root/dns", """{"hostname":"bad;cmd"}""").code)
            assertEquals(listOf("dns.adguard-dns.com"), dnsCalls)

            val creds = httpGet("$base/api/root/wifi-credentials")
            assertEquals(200, creds.code)
            val credsArr = json.parseToJsonElement(creds.body).jsonObject.getValue("credentials").jsonArray
            assertEquals(1, credsArr.size)
            assertEquals("TestNet", credsArr[0].jsonObject.getValue("ssid").jsonPrimitive.content)

            assertEquals(200, httpPostJson("$base/api/root/mac", """{"action":"spoof","mac":"02:11:22:33:44:55"}""").code)
            assertEquals(400, httpPostJson("$base/api/root/mac", """{"action":"spoof","mac":"ff:ff:ff:ff:ff:ff"}""").code)
            assertEquals(200, httpPostJson("$base/api/root/mac", """{"action":"restore"}""").code)
            assertEquals(listOf("spoof" to "02:11:22:33:44:55", "restore" to null), macCalls)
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
