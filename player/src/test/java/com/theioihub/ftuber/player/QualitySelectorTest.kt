package com.theioihub.ftuber.player

import org.junit.Assert.assertEquals
import org.junit.Test

class QualitySelectorTest {
    @Test
    fun qualityLabels_areExactNineValues() {
        assertEquals(
            listOf("Авто", "144p", "240p", "360p", "480p", "720p", "1080p", "1440p", "2160p"),
            qualityOptions.map { it.label },
        )
    }

    @Test
    fun qualityOptions_autoIsUncapped_andLadderMapsToHeight() {
        assertEquals(null, qualityOptions.first().maxHeight)
        assertEquals(
            listOf(144, 240, 360, 480, 720, 1080, 1440, 2160),
            qualityOptions.drop(1).map { it.maxHeight },
        )
    }
}
