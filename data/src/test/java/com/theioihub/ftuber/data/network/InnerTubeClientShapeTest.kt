package com.theioihub.ftuber.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Source-text pins: unit tests have no live InnerTube transport to observe. */
class InnerTubeClientShapeTest {
    @Test
    fun actionWhitelist_acceptsOnlySocialWrites() {
        val whitelist =
            Regex("ACTION_ENDPOINTS\\s*=\\s*setOf\\(([^)]*)\\)")
                .find(clientSource)
                ?.groupValues
                ?.get(1)
        assertTrue("ACTION_ENDPOINTS must be declared", whitelist != null)
        val listed =
            Regex("\"([^\"]+)\"")
                .findAll(whitelist!!)
                .map { it.groupValues[1] }
                .toSet()
        assertEquals(SOCIAL_WRITES, listed)
        for (readEndpoint in READ_ENDPOINTS) {
            assertFalse("$readEndpoint is a read and must not be an action", listed.contains(readEndpoint))
        }
        val action = methodSource("open suspend fun action(")
        assertTrue("action must enforce its whitelist", "require(endpoint in ACTION_ENDPOINTS)" in action)
        assertTrue("action must send the Bearer token", "Bearer \$accessToken" in action)
    }

    @Test
    fun next_forwardsContinuationInBody() {
        val next = methodSource("open suspend fun next(")
        assertTrue("next must accept a continuation", "continuation: String? = null" in next)
        assertTrue(
            "next must put a continuation into the body when present",
            Regex(
                "if\\s*\\(!continuation\\.isNullOrBlank\\(\\)\\)\\s*" +
                    "body\\.put\\(\"continuation\",\\s*continuation\\)",
            ).containsMatchIn(next),
        )
    }

    private fun methodSource(signature: String): String {
        val begin = clientSource.indexOf(signature)
        assertTrue("$signature must be declared", begin >= 0)
        val end = clientSource.indexOf("\n    }", begin)
        assertTrue("$signature body must be readable", end > begin)
        return clientSource.substring(begin, end)
    }

    private val clientSource: String by lazy {
        val relative = "src/main/java/com/theioihub/ftuber/data/network/InnerTubeClient.kt"
        val candidates =
            listOf(
                File(relative),
                File("../$relative"),
                File("../../$relative"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error("Cannot locate $relative from ${File(".").absolutePath}")
        file.readText()
    }

    private companion object {
        val SOCIAL_WRITES =
            setOf(
                "like/like",
                "like/removelike",
                "like/dislike",
                "subscription/subscribe",
                "subscription/unsubscribe",
                "comment/create_comment",
                "comment/create_comment_reply",
            )
        val READ_ENDPOINTS = setOf("browse", "search", "player", "next")
    }
}
