package com.xtreamtv.launcher.data.vpn

import com.xtreamtv.launcher.data.model.EmbeddedTailscaleStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbeddedTailscaleManagerTest {

    private class FakeEngine : TailscaleEngine {
        var saved = false
        override fun hasSavedState() = saved
        override fun start() = Unit
        override fun setAuthKeyAndStart(authKey: String) { saved = true }
        override fun startLoginInteractive() = Unit
        override fun logout() { saved = false }
        override fun stop() = Unit
        override fun setUpstream(targetBaseUrl: String) = "http://127.0.0.1:49200"
        override fun discoverChannelsPeers(timeoutMs: Long) = "[]"
    }

    @Test
    fun `transitions from NeedsLogin to Running and sanitizes xtream hostname`() = runTest {
        val fake = FakeEngine()
        val mgr = EmbeddedTailscaleManager { fake }

        mgr.handleEngineStateChanged("NeedsLogin", "https://login.tailscale.com/a/xyz", "", "", "")
        assertEquals(EmbeddedTailscaleStatus.NEEDS_LOGIN, mgr.state.value.status)

        fake.saved = true
        mgr.handleEngineStateChanged("Running", "", "100.70.1.5", "my.ts.net", "")
        assertEquals(EmbeddedTailscaleStatus.RUNNING, mgr.state.value.status)
        assertEquals("", mgr.state.value.authUrl)
        assertTrue(mgr.state.value.hasSavedState)
        assertEquals("http://127.0.0.1:49200", mgr.setProxyUpstream("100.70.0.9:8080"))
        assertEquals("xtream-aftma08c15", EmbeddedTailscaleManager.buildDeviceHostname("AFTMA08C15"))
    }
}
