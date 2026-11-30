package com.theioihub.ftuber.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The mobile-data limit may only lower a cap; it never becomes a floor. */
class EffectiveQualityCapTest {
    @Test
    fun noCapOnUnmeteredNetwork() {
        assertEquals(720, effectiveQualityCap(720, "480", false))
        assertNull(effectiveQualityCap(null, "480", false))
    }

    @Test
    fun clampsToMobileLimit() {
        assertEquals(480, effectiveQualityCap(1080, "480", true))
        // «Авто» still obeys the metered limit instead of fetching the top rung.
        assertEquals(480, effectiveQualityCap(null, "480", true))
    }

    @Test
    fun neverRaisesUserCap() {
        assertEquals(360, effectiveQualityCap(360, "1080", true))
        assertEquals(240, effectiveQualityCap(240, "none", true))
    }

    @Test
    fun noneMeansNoLimit() {
        assertEquals(1080, effectiveQualityCap(1080, "none", true))
        assertNull(effectiveQualityCap(null, "none", true))
        // Unknown values are not a limit either; never discard every rung.
        assertEquals(720, effectiveQualityCap(720, "", true))
    }
}
