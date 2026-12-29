package com.xtreamtv.launcher.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OtaUpdateManagerTest {

    @Test
    fun `OtaVersionComparator compares semantic tags properly`() {
        assertTrue(OtaVersionComparator.isNewer("v1.0.5", "1.0.2"))
        assertTrue(OtaVersionComparator.isNewer("v1.1.0", "1.0.9"))
        assertFalse(OtaVersionComparator.isNewer("v1.0.2", "1.0.2"))
        assertFalse(OtaVersionComparator.isNewer("v1.0.1", "1.0.2"))
    }

    @Test
    fun `OtaReleaseParser selects matching ABI asset and parses SHA256SUMS`() {
        val json = """
        {
          "tag_name": "v1.0.9",
          "name": "Xtream TV Launcher v1.0.9",
          "body": "Performance & Smart Audio update",
          "published_at": "2026-12-29T12:00:00Z",
          "assets": [
            {
              "name": "xtream-tv-launcher-v1.0.9-armeabi-v7a.apk",
              "browser_download_url": "https://example.com/v7a.apk",
              "url": "https://api.github.com/repos/a/b/releases/assets/1",
              "size": 25000000
            },
            {
              "name": "xtream-tv-launcher-v1.0.9-arm64-v8a.apk",
              "browser_download_url": "https://example.com/v8a.apk",
              "url": "https://api.github.com/repos/a/b/releases/assets/2",
              "size": 26000000
            },
            {
              "name": "SHA256SUMS.txt",
              "browser_download_url": "https://example.com/SHA256SUMS.txt",
              "url": "https://api.github.com/repos/a/b/releases/assets/3",
              "size": 280
            }
          ]
        }
        """.trimIndent()

        val v7 = OtaReleaseParser.parseReleaseJson(json, "1.0.2", listOf("armeabi-v7a")).getOrThrow()
        assertTrue(v7.isNewer)
        assertEquals("xtream-tv-launcher-v1.0.9-armeabi-v7a.apk", v7.apkName)
        assertEquals("https://api.github.com/repos/a/b/releases/assets/1", v7.apkApiAssetUrl)
        assertEquals("https://api.github.com/repos/a/b/releases/assets/3", v7.sha256ApiAssetUrl)

        val v8 = OtaReleaseParser.parseReleaseJson(json, "1.0.2", listOf("arm64-v8a")).getOrThrow()
        assertEquals("xtream-tv-launcher-v1.0.9-arm64-v8a.apk", v8.apkName)

        val sums = OtaReleaseParser.parseSha256Sums(
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef  xtream-tv-launcher-v1.0.9-armeabi-v7a.apk\n"
        )
        assertEquals(
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            sums["xtream-tv-launcher-v1.0.9-armeabi-v7a.apk"]
        )
    }

    @Test
    fun `OtaReleaseParser rejects mismatched ABI instead of picking wrong APK`() {
        val onlyArm64 = listOf(
            OtaAsset("xtream-tv-launcher-v1.0.9-arm64-v8a.apk", "https://example.com/v8a.apk", "", 25_000_000L)
        )
        assertEquals(null, OtaReleaseParser.selectAssetForAbi(onlyArm64, listOf("armeabi-v7a")))
    }
}
