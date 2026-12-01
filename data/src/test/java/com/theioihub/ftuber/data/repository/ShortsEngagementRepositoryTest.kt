package com.theioihub.ftuber.data.repository

import com.theioihub.ftuber.data.network.AccountUnauthorizedException
import com.theioihub.ftuber.data.network.InnerTubeClient
import com.theioihub.ftuber.domain.model.ReactionKind
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortsEngagementRepositoryTest {
    @Test
    fun videoDetails_populatesEngagementFromPlayerAndNext() =
        runBlocking {
            val client =
                FakeClient(
                    playerJson = fixture("engagement_player.json"),
                    nextJson = fixture("engagement_next.json"),
                )
            val repository = VideoRepositoryImpl(client, FakeAccountRepository())

            val details = repository.videoDetails("reel_engagement", null).getOrThrow()

            assertEquals("53 тис.", details.engagement?.likeCountText)
            assertEquals("LIKE_PARAMS", details.engagement?.likeParams)
            assertEquals("PLAYER_COMMENT_PARAMS", details.engagement?.commentParams)
            assertEquals("UC_REEL", details.engagement?.channelId)
            assertEquals(listOf("reel_engagement"), client.playerIds)
            assertEquals(listOf("reel_engagement" to null), client.nextCalls)
        }

    @Test
    fun engagement_withTokenUsesAuthenticatedReads() =
        runBlocking {
            val client =
                FakeClient(
                    playerJson = fixture("engagement_player.json"),
                    nextJson = fixture("engagement_next.json"),
                )
            val repository = VideoRepositoryImpl(client, FakeAccountRepository())

            val engagement = repository.engagement("reel_engagement", "fake-token").getOrThrow()

            assertEquals("53 тис.", engagement.likeCountText)
            assertEquals("LIKE_PARAMS", engagement.likeParams)
            assertEquals(listOf("reel_engagement" to "fake-token"), client.authenticatedPlayerCalls)
            assertEquals(listOf("reel_engagement" to "fake-token"), client.authenticatedNextCalls)
            assertTrue("public player must not be used", client.playerIds.isEmpty())
            assertTrue("public next must not be used", client.nextCalls.isEmpty())

            val blank = repository.engagement("reel_engagement", "")
            assertTrue(blank.isFailure)
            assertTrue(client.authenticatedPlayerCalls.size == 1)
            assertTrue(client.authenticatedNextCalls.size == 1)
        }

    @Test
    fun react_retriesOnceAfter401() =
        runBlocking {
            val client = FakeClient(unauthorizedActionCalls = 1)
            val accounts = FakeAccountRepository()
            val repository = VideoRepositoryImpl(client, accounts)

            val result = repository.react("vid_like", ReactionKind.LIKE, "LIKE_PARAMS")

            assertTrue(result.isSuccess)
            assertEquals(1, accounts.invalidateCalls)
            assertEquals(
                listOf("like/like" to "fake-token", "like/like" to "fake-fresh-token"),
                client.actionCalls.map { it.endpoint to it.accessToken },
            )
            client.actionCalls.forEach { call ->
                assertEquals(setOf("target", "params"), call.body.keys().asSequence().toSet())
                assertEquals("vid_like", call.body.getJSONObject("target").getString("videoId"))
                assertEquals("LIKE_PARAMS", call.body.getString("params"))
            }
        }

    @Test
    fun react_signedOutMakesNoNetworkCall() =
        runBlocking {
            val accounts = FakeAccountRepository(tokenResult = Result.success(""))
            val client = FakeClient(failOnNetwork = true)
            val repository = VideoRepositoryImpl(client, accounts)

            val result = repository.react("vid_like", ReactionKind.LIKE, "LIKE_PARAMS")

            assertTrue(result.isFailure)
            assertTrue(
                "a missing token must produce a sign-in failure",
                result.exceptionOrNull()?.message?.contains("Sign-in is required") == true,
            )
            assertEquals(0, accounts.invalidateCalls)
            assertTrue(client.actionCalls.isEmpty())
            assertTrue(client.authenticatedPlayerCalls.isEmpty())
            assertTrue(client.authenticatedNextCalls.isEmpty())
            assertTrue(client.playerIds.isEmpty())
            assertTrue(client.nextCalls.isEmpty())
            assertTrue(client.searchCalls.isEmpty())
            assertTrue(client.browseCalls.isEmpty())
        }

    @Test
    fun comments_forwardsContinuationAndToken() =
        runBlocking {
            val client = FakeClient(nextJson = fixture("comments.json"))
            val repository = VideoRepositoryImpl(client, FakeAccountRepository())

            val page = repository.comments("vid_comments", "NEXT_COMMENTS", "COMMENT_PARAMS").getOrThrow()

            assertEquals(listOf("c1", "c2"), page.items.map { it.id })
            assertEquals("NEXT_COMMENTS", page.continuation)
            assertEquals(listOf("vid_comments" to "NEXT_COMMENTS"), client.nextCalls)
            assertTrue("comments use next, not search", client.searchCalls.isEmpty())
            assertTrue("the create params must not leak into a public read", client.actionCalls.isEmpty())
        }

    @Test
    fun comments_usesClipParamsAsInitialContinuation() =
        runBlocking {
            val client = FakeClient(nextJson = fixture("comments.json"))
            val repository = VideoRepositoryImpl(client, FakeAccountRepository())

            repository.comments("vid_comments", null, "COMMENT_PARAMS").getOrThrow()

            assertEquals(listOf("vid_comments" to "COMMENT_PARAMS"), client.nextCalls)
        }

    @Test
    fun comments_discoversContinuationFromEngagementPanel() =
        runBlocking {
            val panel =
                JSONObject()
                    .put(
                        "engagementPanels",
                        org.json.JSONArray().put(
                            JSONObject().put(
                                "engagementPanelSectionListRenderer",
                                JSONObject()
                                    .put("panelIdentifier", "comment-item-section")
                                    .put(
                                        "content",
                                        JSONObject().put(
                                            "continuation",
                                            "COMMENT_DISCOVERED",
                                        ),
                                    ),
                            ),
                        ),
                    )
            val client =
                FakeClient(
                    nextJson = panel,
                    nextJsonByContinuation = mapOf("COMMENT_DISCOVERED" to fixture("comments.json")),
                )
            val repository = VideoRepositoryImpl(client, FakeAccountRepository())

            val page = repository.comments("vid_comments", null, "").getOrThrow()

            assertEquals(listOf("c1", "c2"), page.items.map { it.id })
            assertEquals(
                listOf("vid_comments" to null, "vid_comments" to "COMMENT_DISCOVERED"),
                client.nextCalls,
            )
        }

    private fun fixture(name: String): JSONObject {
        val resource = requireNotNull(javaClass.getResource("/fixtures/$name")) { "Missing fixture $name" }
        return JSONObject(resource.readText())
    }

    private data class ActionCall(
        val endpoint: String,
        val accessToken: String,
        val body: JSONObject,
    )

    private class FakeClient(
        private val playerJson: JSONObject = JSONObject(),
        private val nextJson: JSONObject = JSONObject(),
        private val nextJsonByContinuation: Map<String?, JSONObject> = emptyMap(),
        private val unauthorizedActionCalls: Int = 0,
        private val failOnNetwork: Boolean = false,
    ) : InnerTubeClient() {
        val playerIds = mutableListOf<String>()
        val nextCalls = mutableListOf<Pair<String, String?>>()
        val searchCalls = mutableListOf<Pair<String, String?>>()
        val browseCalls = mutableListOf<Pair<String, String?>>()
        val authenticatedPlayerCalls = mutableListOf<Pair<String, String>>()
        val authenticatedNextCalls = mutableListOf<Pair<String, String>>()
        val actionCalls = mutableListOf<ActionCall>()

        private fun guard() {
            if (failOnNetwork) throw AssertionError("No transport call is allowed")
        }

        override suspend fun browse(
            browseId: String,
            continuation: String?,
        ): JSONObject {
            guard()
            browseCalls += browseId to continuation
            return JSONObject()
        }

        override suspend fun search(
            query: String,
            continuation: String?,
        ): JSONObject {
            guard()
            searchCalls += query to continuation
            return JSONObject()
        }

        override suspend fun player(videoId: String): JSONObject {
            guard()
            playerIds += videoId
            return playerJson
        }

        override suspend fun next(
            videoId: String,
            continuation: String?,
        ): JSONObject {
            guard()
            nextCalls += videoId to continuation
            return nextJsonByContinuation[continuation] ?: nextJson
        }

        override suspend fun playerAuthenticated(
            videoId: String,
            accessToken: String,
        ): JSONObject {
            guard()
            authenticatedPlayerCalls += videoId to accessToken
            return playerJson
        }

        override suspend fun nextAuthenticated(
            videoId: String,
            accessToken: String,
        ): JSONObject {
            guard()
            authenticatedNextCalls += videoId to accessToken
            return nextJson
        }

        override suspend fun action(
            endpoint: String,
            body: JSONObject,
            accessToken: String,
        ): JSONObject {
            guard()
            actionCalls += ActionCall(endpoint, accessToken, body)
            if (actionCalls.size <= unauthorizedActionCalls) throw AccountUnauthorizedException(endpoint)
            return JSONObject()
        }
    }
}
