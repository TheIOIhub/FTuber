package com.theioihub.ftuber

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** JVM-testable pins for the Compose wiring added by the account-screens wave. */
class Task5StructureTest {
    private val root = File(System.getProperty("ftuber.root") ?: ".")

    @Test
    fun readEndpointAllowList_guardsEveryPost() {
        val client = source("data/src/main/java/com/theioihub/ftuber/data/network/InnerTubeClient.kt")
        assertTrue(client.contains("setOf(\"browse\", \"search\", \"player\", \"next\")"))
        assertTrue(client.contains("require(endpoint in READ_ENDPOINTS)"))
        assertFalse(client.contains("ENDPOINT_WRITE"))
    }

    @Test
    fun remoteHistory_neverWritesLocalRoomRows() {
        val history = source("app/src/main/java/com/theioihub/ftuber/ui/history/HistoryViewModel.kt")
        assertFalse(history.contains("upsertAll"))
        assertFalse(history.contains("upsertEntities"))
        assertTrue(history.contains("repo.accountHistory(continuation)"))
    }

    @Test
    fun signedOutAndExpired_accountScreensMakeNoAccountRequest() {
        val history = source("app/src/main/java/com/theioihub/ftuber/ui/history/HistoryViewModel.kt")
        val subscriptions = source("app/src/main/java/com/theioihub/ftuber/ui/subscriptions/SubscriptionsViewModel.kt")
        val notifications = source("app/src/main/java/com/theioihub/ftuber/ui/notifications/NotificationsViewModel.kt")
        listOf(history, subscriptions, notifications).forEach { vm ->
            assertTrue("account request is not gated", vm.contains("accounts.state.first() !is AccountState.SignedIn"))
            assertTrue("no sign-in prompt state", vm.contains("val needsSignIn: StateFlow<Boolean>"))
        }
    }

    @Test
    fun historySourceSetting_defaultsToLocalAndPersists() {
        val settings = source("data/src/main/java/com/theioihub/ftuber/data/datastore/SettingsDataStore.kt")
        assertTrue(settings.contains("val useRemoteHistory: Flow<Boolean>"))
        assertTrue(settings.contains("setUseRemoteHistory(value: Boolean)"))
        assertTrue(settings.contains("?: false"))
        assertTrue(settings.contains("booleanPreferencesKey(\"use_remote_history\")"))
    }

    @Test
    fun accountScreens_areReachableFromBellAndProfile() {
        val nav = source("app/src/main/java/com/theioihub/ftuber/navigation/AppNavHost.kt")
        val home = source("app/src/main/java/com/theioihub/ftuber/ui/home/HomeScreen.kt")
        val profile = source("app/src/main/java/com/theioihub/ftuber/ui/account/ProfileScreen.kt")
        val historyScreen = source("app/src/main/java/com/theioihub/ftuber/ui/history/HistoryScreen.kt")

        assertTrue(nav.contains("ROUTE_HISTORY = \"history\""))
        assertTrue(nav.contains("ROUTE_NOTIFICATIONS = \"notifications\""))
        assertTrue(nav.contains("SubscriptionsScreen("))
        assertTrue(nav.contains("HistoryScreen("))
        assertTrue(nav.contains("NotificationsScreen("))
        assertTrue(nav.contains("onNotifications = { navController.navigate(ROUTE_NOTIFICATIONS) }"))
        assertTrue(home.contains("HomeTopBar(onNotifications = onNotifications)"))
        assertTrue(profile.contains("onHistory: () -> Unit"))
        assertTrue(profile.contains("R.string.account_history"))
        assertTrue(profile.contains("R.string.account_notifications"))
        assertTrue(historyScreen.contains("R.string.history_youtube_subtitle"))
        assertTrue(historyScreen.contains("viewModel.setUseRemoteHistory(!useRemote)"))
        assertTrue(historyScreen.contains("remoteFallback"))
    }

    @Test
    fun accountStrings_existInUkrainianAndEnglishFallback() {
        val uk = source("app/src/main/res/values/strings.xml")
        val en = source("app/src/main/res/values-en/strings.xml")
        val names =
            listOf(
                "history_title",
                "history_youtube_subtitle",
                "history_empty",
                "history_fallback",
                "subscriptions_empty",
                "notifications_empty",
                "account_history",
                "account_notifications",
                "sign_in_required_history",
                "sign_in_required_subscriptions",
                "sign_in_required_notifications",
            )
        names.forEach { name ->
            assertTrue("missing uk $name", uk.contains("name=\"$name\""))
            assertTrue("missing en $name", en.contains("name=\"$name\""))
        }
        assertTrue(historyTitleIsUkrainian(uk))
    }

    private fun historyTitleIsUkrainian(uk: String): Boolean =
        uk.contains("<string name=\"history_youtube_subtitle\">Історія YouTube</string>")

    private fun source(relativePath: String): String = File(root, relativePath).readText()
}
