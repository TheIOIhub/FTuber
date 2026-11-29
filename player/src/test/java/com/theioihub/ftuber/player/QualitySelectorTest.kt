package com.theioihub.ftuber.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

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

    @Test
    fun qualitySheet_scrollsWhenItDoesNotFit() {
        val root = System.getProperty("ftuber.root") ?: "."
        val controls = File(root, "player/src/main/java/com/theioihub/ftuber/player/PlayerControls.kt").readText()
        val selector = controls.substringAfter("fun QualitySelector(").substringBefore("/**\n * Custom Step 1 controls")

        assertTrue("quality list must be vertically scrollable", ".verticalScroll(rememberScrollState())" in selector)
        assertTrue("quality list must be height-bounded so scrolling can engage", ".heightIn(max =" in selector)
        assertTrue("every option must still be clickable", ".clickable { onSelect(option.maxHeight) }" in selector)
    }
}
