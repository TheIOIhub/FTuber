package com.theioihub.ftuber.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/** Pure pins for the locale mapping and the shell-layout decision. */
class AppLocaleHelperTest {
    private val device = Locale("pl", "PL")

    @Test
    fun systemKeepsDeviceLocale() {
        assertEquals(device, localeFor("SYSTEM", device))
    }

    @Test
    fun ukAndEnMapToExpectedLocales() {
        assertEquals(Locale("uk", "UA"), localeFor("uk", device))
        assertEquals(Locale("en"), localeFor("en", device))
    }

    @Test
    fun unknownFallsBackToSystem() {
        assertEquals(device, localeFor("fr", device))
        assertEquals(device, localeFor("", device))
    }

    @Test
    fun autoWideLayoutFollowsScreenWidth() {
        assertTrue(shouldUseWideLayout("AUTO", true))
        assertFalse(shouldUseWideLayout("AUTO", false))
    }

    @Test
    fun onWideLayoutIsAlwaysTrue() {
        assertTrue(shouldUseWideLayout("ON", false))
        assertTrue(shouldUseWideLayout("TABLET", false))
        assertTrue(shouldUseWideLayout("TABLET", true))
    }

    @Test
    fun offWideLayoutIsAlwaysFalse() {
        assertFalse(shouldUseWideLayout("OFF", true))
        assertFalse(shouldUseWideLayout("PHONE", true))
        assertFalse(shouldUseWideLayout("PHONE", false))
    }

    @Test
    fun localeAndShellAreWiredIntoActivityAndNavHost() {
        val activity = source("app/src/main/java/com/theioihub/ftuber/MainActivity.kt")
        val navHost = source("app/src/main/java/com/theioihub/ftuber/navigation/AppNavHost.kt")

        assertTrue("locale must be applied before resources load", activity.contains("attachBaseContext"))
        assertTrue(activity.contains("AppLocaleHelper("))
        assertTrue("a changed language must be explained", activity.contains("settings_language_changed"))
        assertTrue(activity.contains("recreate()"))
        assertTrue("ROUTE_SEARCH must survive the shell switch", navHost.contains("composable(ROUTE_SEARCH)"))
        assertTrue(navHost.contains("shouldUseWideLayout("))
        assertTrue("wide shell needs a navigation rail", navHost.contains("NavigationRailItem("))
        assertTrue("compact shell keeps the bottom bar", navHost.contains("NavigationBarItem("))
    }

    private fun source(path: String): String {
        val root = File(System.getProperty("ftuber.root") ?: ".")
        return File(root, path).readText()
    }
}
