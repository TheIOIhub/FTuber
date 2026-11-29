package com.theioihub.ftuber.ui.channel

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * JVM-testable pin for the Watch -> Channel -> Watch navigation chain. Compose
 * rendering and real thumbnails are additionally verified on the device.
 */
class ChannelNavigationStructureTest {
    private val root = File(System.getProperty("ftuber.root") ?: ".")

    @Test
    fun watchChannelRow_navigatesToChannelRoute() {
        val watch = source("app/src/main/java/com/theioihub/ftuber/ui/watch/WatchScreen.kt")
        val nav = source("app/src/main/java/com/theioihub/ftuber/navigation/AppNavHost.kt")
        val channel = source("app/src/main/java/com/theioihub/ftuber/ui/channel/ChannelScreen.kt")

        assertTrue(
            "the Watch channel row must be clickable",
            Regex("""\.clickable \{ onChannelClick\(video\.channelId\) \}""").containsMatchIn(watch),
        )
        assertTrue(
            "WatchScreen must accept a channel callback",
            watch.contains("onChannelClick: (String) -> Unit"),
        )
        assertTrue(
            "the channel route must be registered",
            nav.contains("ROUTE_CHANNEL = \"channel/{channelId}\""),
        )
        assertTrue(
            "a channel row tap must navigate to that channel",
            nav.contains("onChannelClick = { channelId -> navController.navigate(\"channel/\$channelId\") }"),
        )
        assertTrue(
            "the channel composable must be wired",
            Regex("""composable\(\s*route = ROUTE_CHANNEL,""").containsMatchIn(nav) &&
                nav.contains("ChannelScreen("),
        )
        assertTrue(
            "an upload tap must open Watch with that video id",
            nav.contains("onVideoClick = { videoId -> navController.navigate(\"watch/\$videoId\") }"),
        )
        assertTrue(
            "ChannelScreen must expose the agreed callback signature",
            channel.contains("channelId: String") &&
                channel.contains("onBack: () -> Unit") &&
                channel.contains("onVideoClick: (String) -> Unit"),
        )
    }

    private fun source(relativePath: String): String = File(root, relativePath).readText()
}
