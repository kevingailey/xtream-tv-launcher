package com.xtreamtv.launcher.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppTintColorTest {

    @Test
    fun `defaults to magenta and defines distinct non-zero accent colors`() {
        assertEquals(AppTintColor.MAGENTA, LauncherSettings().tintColor)
        val accents = AppTintColor.entries.map { it.accentArgb }
        assertTrue(accents.all { it != 0L })
        assertEquals(accents.size, accents.toSet().size)
    }
}
