package com.theioihub.ftuber.ui.theme

import androidx.compose.ui.graphics.Color
import com.theioihub.ftuber.domain.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FTuberThemeTest {
    @Test
    fun darkSchemeUsesFtuberBrandColors() {
        assertEquals(Color(0xFF35D07F), FTuberGreen)
        assertEquals(Color(0xFF0F0F0F), FTuberBackground)
        assertEquals(FTuberGreen, FTuberDarkColorScheme.primary)
        assertEquals(FTuberBackground, FTuberDarkColorScheme.background)
        assertEquals(FTuberBackground, FTuberDarkColorScheme.surface)
        assertEquals(Color.White, FTuberDarkColorScheme.onSurface)
    }

    @Test
    fun darkThemeIsDefaultAndLightIsExplicit() {
        assertTrue(FTUBER_DARK_DEFAULT)
        assertEquals(FTuberDarkColorScheme, colorSchemeFor(FTUBER_DARK_DEFAULT))
        assertEquals(FTuberLightColorScheme, colorSchemeFor(false))
    }

    @Test
    fun themeMode_pinsSystemDarkAndLight() {
        assertTrue(darkThemeFor(ThemeMode.SYSTEM, true))
        assertFalse(darkThemeFor(ThemeMode.SYSTEM, false))
        assertTrue("dark must ignore the system value", darkThemeFor(ThemeMode.DARK, false))
        assertFalse("light must ignore the system value", darkThemeFor(ThemeMode.LIGHT, true))
        assertEquals(FTuberDarkColorScheme, colorSchemeFor(darkThemeFor(ThemeMode.DARK, false)))
        assertEquals(FTuberLightColorScheme, colorSchemeFor(darkThemeFor(ThemeMode.LIGHT, true)))
    }
}
