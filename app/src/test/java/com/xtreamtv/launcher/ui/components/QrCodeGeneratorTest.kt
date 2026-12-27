package com.xtreamtv.launcher.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QrCodeGeneratorTest {

    @Test
    fun `generates square QR matrix with black and white modules`() {
        val matrix = QrCodeGenerator.generateMatrix("https://login.tailscale.com/a/xtream123", sizePx = 220)
        assertEquals(220, matrix.width)
        assertEquals(220, matrix.height)
        assertTrue(matrix.pixels.toSet().size == 2)
    }
}
