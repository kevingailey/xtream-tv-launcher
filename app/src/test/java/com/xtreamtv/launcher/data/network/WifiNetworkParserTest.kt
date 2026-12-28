package com.xtreamtv.launcher.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiNetworkParserTest {

    @Test
    fun `parseCmdWifiStatus parses connected disconnected and disabled states`() {
        val connectedOut = """
            Wifi is enabled
            Wifi scanning is only available when wifi is enabled
            Wifi is connected to "peacelovebeagles"
            WifiInfo: SSID: XXX, RSSI: -34, Link speed: 573Mbps, Frequency: 5765MHz, Net ID: 0
        """.trimIndent()
        val connected = WifiNetworkParser.parseCmdWifiStatus(connectedOut, fallbackIp = "192.168.0.64")
        assertTrue(connected.isWifiEnabled)
        assertTrue(connected.isConnected)
        assertEquals("peacelovebeagles", connected.connectedSsid)
        assertEquals("192.168.0.64", connected.ipAddress)
        assertEquals(-34, connected.rssi)
        assertEquals(573, connected.linkSpeedMbps)
        assertEquals(5765, connected.frequencyMhz)

        val disconnectedOut = """
            Wifi is enabled
            Wifi is not connected
        """.trimIndent()
        val disconnected = WifiNetworkParser.parseCmdWifiStatus(disconnectedOut, fallbackIp = "192.168.0.64")
        assertTrue(disconnected.isWifiEnabled)
        assertFalse(disconnected.isConnected)
        assertEquals("", disconnected.connectedSsid)

        val disabledOut = "Wifi is disabled"
        val disabled = WifiNetworkParser.parseCmdWifiStatus(disabledOut)
        assertFalse(disabled.isWifiEnabled)
        assertFalse(disabled.isConnected)
    }

    @Test
    fun `parseCmdWifiNetworks handles single-word and multi-word SSIDs`() {
        val output = """
            Network Id      SSID                         Security type
            0            peacelovebeagles                 wpa2
            1            Hotel Guest WiFi 5G              open
            2            Office Mesh                      wpa3
        """.trimIndent()

        val nets = WifiNetworkParser.parseCmdWifiNetworks(output)
        assertEquals(3, nets.size)
        assertEquals(SavedWifiNetwork(0, "peacelovebeagles", WifiSecurityType.WPA2), nets[0])
        assertEquals(SavedWifiNetwork(1, "Hotel Guest WiFi 5G", WifiSecurityType.OPEN), nets[1])
        assertEquals(SavedWifiNetwork(2, "Office Mesh", WifiSecurityType.WPA3), nets[2])
    }

    @Test
    fun `securityFromCapabilities maps WPA3 WPA2 and OPEN accurately`() {
        assertEquals(WifiSecurityType.WPA3, WifiNetworkParser.securityFromCapabilities("[WPA2-PSK-CCMP][RSN-PSK+SAE-CCMP][ESS]"))
        assertEquals(WifiSecurityType.WPA2, WifiNetworkParser.securityFromCapabilities("[WPA2-PSK-CCMP][ESS]"))
        assertEquals(WifiSecurityType.OPEN, WifiNetworkParser.securityFromCapabilities("[ESS]"))
    }

    @Test
    fun `dedupeAndSortScanResults drops blanks keeps strongest RSSI and sorts connected saved RSSI`() {
        val raw = listOf(
            ScannedWifiNetwork("", -20, 2412, WifiSecurityType.OPEN),
            ScannedWifiNetwork("Neighbor", -45, 5180, WifiSecurityType.WPA2),
            ScannedWifiNetwork("Neighbor", -70, 2412, WifiSecurityType.WPA2),
            ScannedWifiNetwork("SavedHome", -65, 2437, WifiSecurityType.WPA2),
            ScannedWifiNetwork("CurrentNet", -58, 5765, WifiSecurityType.WPA2),
            ScannedWifiNetwork("WeakCafe", -82, 2462, WifiSecurityType.OPEN)
        )

        val sorted = WifiNetworkParser.dedupeAndSortScanResults(
            raw = raw,
            connectedSsid = "CurrentNet",
            savedSsids = setOf("CurrentNet", "SavedHome")
        )

        assertEquals(listOf("CurrentNet", "SavedHome", "Neighbor", "WeakCafe"), sorted.map { it.ssid })
        assertTrue(sorted[0].isConnected)
        assertTrue(sorted[1].isSaved)
        assertEquals(-45, sorted[2].rssi)
    }

    @Test
    fun `shellQuote and buildConnectCommand safely escape quotes spaces and metacharacters`() {
        assertEquals("'Bob'\\''s \$WiFi; `id`'", WifiNetworkParser.shellQuote("Bob's \$WiFi; `id`"))
        assertEquals(
            "cmd wifi connect-network 'Hotel Lobby' open",
            WifiNetworkParser.buildConnectCommand("Hotel Lobby", WifiSecurityType.OPEN, null)
        )
        assertEquals(
            "cmd wifi connect-network 'My Net' wpa2 'p@ss'\\''word;1'",
            WifiNetworkParser.buildConnectCommand("My Net", WifiSecurityType.WPA2, "p@ss'word;1")
        )
    }

    @Test
    fun `signalBars maps RSSI thresholds cleanly`() {
        assertEquals(4, WifiNetworkParser.signalBars(-40))
        assertEquals(3, WifiNetworkParser.signalBars(-62))
        assertEquals(2, WifiNetworkParser.signalBars(-72))
        assertEquals(1, WifiNetworkParser.signalBars(-84))
        assertEquals(0, WifiNetworkParser.signalBars(-95))
    }

    @Test
    fun `interpretCaptivePortalResponse classifies 204 redirect and 200 correctly`() {
        val ok = WifiNetworkParser.interpretCaptivePortalResponse(204, null, latencyMs = 28L)
        assertFalse(ok.isCaptivePortal)
        assertTrue(ok.internetReachable)
        assertEquals(28L, ok.latencyMs)

        val redirect = WifiNetworkParser.interpretCaptivePortalResponse(302, "http://hotel.wifi/login", latencyMs = 42L)
        assertTrue(redirect.isCaptivePortal)
        assertFalse(redirect.internetReachable)
        assertEquals("http://hotel.wifi/login", redirect.portalUrl)

        val intercepted = WifiNetworkParser.interpretCaptivePortalResponse(200, null, latencyMs = 55L)
        assertTrue(intercepted.isCaptivePortal)
        assertFalse(intercepted.internetReachable)
        assertEquals(WifiNetworkParser.DEFAULT_PORTAL_PROBE_URL, intercepted.portalUrl)
    }
}
