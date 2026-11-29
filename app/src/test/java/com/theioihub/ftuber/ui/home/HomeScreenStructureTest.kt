package com.theioihub.ftuber.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** JVM-testable structure pin: Compose UI tests are unavailable in this project. */
class HomeScreenStructureTest {
    private val root = File(System.getProperty("ftuber.root") ?: ".")

    @Test
    fun homeTopBar_hasRefreshControlWiredToRefresh() {
        val home = source("app/src/main/java/com/theioihub/ftuber/ui/home/HomeScreen.kt")
        val uk = source("app/src/main/res/values/strings.xml")
        val en = source("app/src/main/res/values-en/strings.xml")
        val viewModel = source("app/src/main/java/com/theioihub/ftuber/ui/home/HomeViewModel.kt")

        assertTrue("top bar must receive the refresh callback", "onRefresh = viewModel::refresh" in home)
        assertEquals(
            "exactly one visible refresh IconButton",
            1,
            Regex("""IconButton\(onClick = onRefresh\)""").findAll(home).count(),
        )
        assertTrue("refresh icon must be visible", "Icons.Filled.Refresh" in home)
        assertTrue("content description must use a string resource", "R.string.home_refresh" in home)
        assertTrue(
            "Ukrainian default content description",
            Regex("""<string name="home_refresh">Оновити</string>""").containsMatchIn(uk),
        )
        assertTrue(
            "English fallback content description",
            Regex("""<string name="home_refresh">Refresh</string>""").containsMatchIn(en),
        )

        // The visible control must keep the already-verified reshuffle behavior.
        assertTrue("refresh reshuffle must stay intact", "reshuffleForRefresh" in viewModel)
        assertTrue("refresh generation must stay intact", "refreshGeneration += 1" in viewModel)
    }

    private fun source(relativePath: String): String = File(root, relativePath).readText()
}
