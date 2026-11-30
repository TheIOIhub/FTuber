package com.theioihub.ftuber.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSettingsDefaultsTest {
    @Test
    fun freshInstallDefaultsMatchShippedValues() {
        val settings = AppSettings()

        assertEquals("SYSTEM", settings.appLanguage)
        assertNull(settings.shortsMaxHeight)
        assertEquals("none", settings.mobileDataLimit)
        assertFalse(settings.showHigherResolutions)
        assertEquals("AUTO", settings.tabletMode)
        assertTrue(settings.searchSuggestions)

        assertEquals(ThemeMode.DARK, settings.themeMode)
        assertNull(settings.maxHeight)
        assertTrue(settings.recordWatchHistory)
    }

    @Test
    fun blackThemeModeIsAvailable() {
        assertEquals(ThemeMode.BLACK, ThemeMode.valueOf("BLACK"))
    }
}
