package com.theioihub.ftuber.ui.account

import com.theioihub.ftuber.ui.settings.ProfileRows
import com.theioihub.ftuber.ui.settings.SettingRow
import com.theioihub.ftuber.ui.settings.isEnabled
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * State/source-level pins for the Profile utility rows (Compose UI tests are out of scope).
 * Visual availability is additionally checked on the device (see task-6-report.md).
 */
class ProfileRowsTest {
    private val root = File(System.getProperty("ftuber.root") ?: ".")

    @Test
    fun profileRows_shareAndSafetyRealOthersUnavailable() {
        val rows = ProfileRows.rows()

        assertEquals(
            listOf(
                "Поділитися",
                "Заява про безпеку даних",
                "Оцініть нас",
                "Підпишіться на нас",
                "Зв'язатися з розробником",
                "Перевірити оновлення",
            ),
            rows.map { it.title },
        )
        assertEquals(
            listOf(
                ProfileRows.SHARE,
                ProfileRows.DATA_SAFETY,
                ProfileRows.RATE_US,
                ProfileRows.SUBSCRIBE,
                ProfileRows.CONTACT,
                ProfileRows.CHECK_UPDATES,
            ),
            rows.map { it.key },
        )
        assertEquals(listOf(true, true, false, false, false, false), rows.map { it.isEnabled })
        assertEquals(SettingRow.Action::class, rows[0]::class)
        assertEquals(SettingRow.Action::class, rows[1]::class)
        (2..5).forEach { index -> assertEquals(SettingRow.Unavailable::class, rows[index]::class) }

        // The share sheet carries the app name and nothing else: no URL, email or account data.
        val shareText = ProfileRows.shareText("FTuber")
        assertEquals("FTuber", shareText)
        assertFalse("share sheet must not carry a URL", shareText.contains("http"))
        assertFalse("share sheet must not carry an email", shareText.contains("@"))
        assertFalse("share sheet must not carry a query", shareText.contains("?"))
    }

    @Test
    fun profileRows_navigationAndLocalizationAreWired() {
        val profile = source("app/src/main/java/com/theioihub/ftuber/ui/account/ProfileScreen.kt")
        val nav = source("app/src/main/java/com/theioihub/ftuber/navigation/AppNavHost.kt")
        val safety = source("app/src/main/java/com/theioihub/ftuber/ui/settings/DataSafetyScreen.kt")
        val uk = source("app/src/main/res/values/strings.xml")
        val en = source("app/src/main/res/values-en/strings.xml")

        assertTrue("share must use the Android share sheet", profile.contains("Intent.ACTION_SEND"))
        assertTrue("share payload must be the app name", profile.contains("Intent.EXTRA_TEXT"))
        assertTrue("chooser must be explicit", profile.contains("Intent.createChooser"))
        assertTrue("unavailable rows must be labelled", profile.contains("R.string.unavailable"))
        assertTrue("unavailable rows must not be clickable", profile.contains("clickable(enabled = false"))
        assertTrue("data safety row must call the callback", profile.contains("onDataSafety()"))

        assertTrue(nav.contains("ROUTE_DATA_SAFETY = \"data_safety\""))
        assertTrue(nav.contains("onDataSafety = { navController.navigate(ROUTE_DATA_SAFETY) }"))
        assertTrue(safety.contains("R.string.data_safety_token"))
        assertTrue(safety.contains("R.string.data_safety_read_only"))

        listOf(
            "profile_share",
            "profile_rate_us",
            "profile_subscribe",
            "profile_contact",
            "profile_check_updates",
            "data_safety_read_only",
            "settings_data_safety",
        ).forEach { name ->
            assertTrue("missing uk $name", uk.contains("name=\"$name\""))
            assertTrue("missing en $name", en.contains("name=\"$name\""))
        }
        assertTrue("Ukrainian share label", uk.contains("name=\"profile_share\">Поділитися<"))
        assertTrue("English share fallback", en.contains("name=\"profile_share\">Share<"))
        assertTrue("encrypted token copy", uk.contains("зашифрованому"))
    }

    private fun source(relativePath: String): String = File(root, relativePath).readText()
}
