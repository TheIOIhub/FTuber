package com.theioihub.ftuber.data.repository

import com.theioihub.ftuber.data.network.AccountUnauthorizedException
import com.theioihub.ftuber.data.network.InnerTubeClient
import com.theioihub.ftuber.data.network.UserAgent
import com.theioihub.ftuber.data.parser.RendererParser
import com.theioihub.ftuber.domain.model.Account
import com.theioihub.ftuber.domain.model.AccountState
import com.theioihub.ftuber.domain.model.DeviceLoginChallenge
import com.theioihub.ftuber.domain.repository.AccountRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class AccountFeedsTest {
    /** Review Focus #4: ads/unknown renderers and missing ids never reach the feed. */
    @Test
    fun parseAccountFeed_skipsUnknownRenderers() {
        val page = RendererParser.parseAccountFeed(fixture("account_feed.json"))

        assertEquals(listOf("hist_one", "hist_two"), page.items.map { it.id })
        assertEquals("Переглянуте відео", page.items.first().title)
        assertEquals("Канал А", page.items.first().channelName)
        assertEquals("ACCOUNT_NEXT", page.continuation)
    }

    @Test
    fun parseNotifications_skipsUnknownRenderers() {
        val videos = RendererParser.parseNotifications(fixture("account_notifications.json"))

        assertEquals(listOf("note_one"), videos.map { it.id })
        assertEquals("Нове відео", videos.first().title)
        assertEquals("Канал А", videos.first().channelName)
    }

    @Test
    fun parseNotifications_readsInbox() {
        val videos = RendererParser.parseNotifications(fixture("account_notifications_inbox.json"))

        assertEquals(listOf("inbox_one", "inbox_two"), videos.map { it.id })
        assertEquals("Нове відео", videos[0].title)
        assertEquals("Канал А", videos[0].channelName)
        assertEquals("Інше відео", videos[1].title)
    }

    @Test
    fun accountRequestsCarryBearerAndTvClient() =
        runBlocking {
            val interceptor =
                RecordingInterceptor(
                    """
                    {"contents": {}, "continuation": "ignored"}
                    """.trimIndent(),
                )
            val client = InnerTubeClient(OkHttpClient.Builder().addInterceptor(interceptor).build())

            client.browseAccount("FEhistory", "fake-token", "HISTORY_NEXT")

            val request = interceptor.lastRequest!!
            val body = JSONObject(interceptor.lastBody!!)
            val contextClient = body.getJSONObject("context").getJSONObject("client")
            assertEquals("/youtubei/v1/browse", request.url.encodedPath)
            assertEquals("Bearer fake-token", request.header("Authorization"))
            assertEquals(UserAgent.TV_CLIENT, contextClient.getString("clientName"))
            assertEquals(UserAgent.TV_CLIENT_VERSION, contextClient.getString("clientVersion"))
            assertEquals("uk", contextClient.getString("hl"))
            assertEquals("UA", contextClient.getString("gl"))
            assertEquals("FEhistory", body.getString("browseId"))
            assertEquals("HISTORY_NEXT", body.getString("continuation"))
            assertEquals("Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version", request.header("User-Agent"))
            assertFalse("token must stay in the header, not the body", interceptor.lastBody!!.contains("fake-token"))
        }

    @Test
    fun accountHistory_usesHistoryBrowseIdAndToken() =
        runBlocking {
            val client = FakeAccountClient(accountJson = fixture("account_feed.json"))
            val repository = VideoRepositoryImpl(client, FakeAccountRepository())

            val page = repository.accountHistory().getOrThrow()

            assertEquals(listOf(AccountCall("FEhistory", "fake-token", null)), client.accountCalls)
            assertEquals(listOf("hist_one", "hist_two"), page.items.map { it.id })
            assertEquals("ACCOUNT_NEXT", page.continuation)
        }

    @Test
    fun subscriptionsContinuation_isForwarded() =
        runBlocking {
            val client = FakeAccountClient(accountJson = fixture("account_feed.json"))
            val repository = VideoRepositoryImpl(client, FakeAccountRepository())

            val page = repository.subscriptions("SUBS_NEXT").getOrThrow()

            assertEquals(listOf(AccountCall("FEsubscriptions", "fake-token", "SUBS_NEXT")), client.accountCalls)
            assertEquals(listOf("hist_one", "hist_two"), page.items.map { it.id })
        }

    @Test
    fun notifications_mapsNotificationRenderers() =
        runBlocking {
            val client = FakeAccountClient(accountJson = fixture("account_notifications.json"))
            val repository = VideoRepositoryImpl(client, FakeAccountRepository())

            val videos = repository.notifications().getOrThrow()

            assertEquals(listOf(AccountCall("FEnotifications_inbox", "fake-token", null)), client.accountCalls)
            assertEquals(listOf("note_one"), videos.map { it.id })
            assertEquals("Нове відео", videos.first().title)
        }

    /** A missing token must fail locally: no anonymous or write request is ever made. */
    @Test
    fun accountCallWithFailedToken_returnsFailureWithoutNetwork() =
        runBlocking {
            val accounts = FakeAccountRepository(tokenResult = Result.failure(IOException("noop token")))
            val client = FakeAccountClient(failOnAccountCall = true)
            val repository = VideoRepositoryImpl(client, accounts)

            val result = repository.accountHistory()

            assertTrue(result.isFailure)
            assertEquals("noop token", result.exceptionOrNull()?.message)
            assertTrue(client.accountCalls.isEmpty())
            assertTrue(client.otherCalls.isEmpty())
        }

    /** A server-revoked token can be rejected long before its local expiry. */
    @Test
    fun accountFeed_retriesOnceAfterEarly401() =
        runBlocking {
            val client =
                FakeAccountClient(
                    accountJson = fixture("account_feed.json"),
                    unauthorizedForToken = "fake-token",
                )
            val accounts = FakeAccountRepository()
            val repository = VideoRepositoryImpl(client, accounts)

            val page = repository.accountHistory().getOrThrow()

            assertEquals(
                listOf(
                    AccountCall("FEhistory", "fake-token", null),
                    AccountCall("FEhistory", "fake-fresh-token", null),
                ),
                client.accountCalls,
            )
            assertEquals(1, accounts.invalidateCalls)
            assertEquals(listOf("hist_one", "hist_two"), page.items.map { it.id })
        }

    /** A failed forced refresh must not cause a second read with the rejected token. */
    @Test
    fun accountFeed_401WithFailedRefreshStopsAfterOneRead() =
        runBlocking {
            val failure = IOException("invalid_grant")
            val client =
                FakeAccountClient(
                    accountJson = fixture("account_feed.json"),
                    unauthorizedForToken = "fake-token",
                )
            val accounts = FakeAccountRepository(refreshedToken = Result.failure(failure))
            val repository = VideoRepositoryImpl(client, accounts)

            val result = repository.accountHistory()

            assertTrue(result.isFailure)
            assertSame(failure, result.exceptionOrNull())
            assertEquals(listOf(AccountCall("FEhistory", "fake-token", null)), client.accountCalls)
            assertEquals(1, accounts.invalidateCalls)
        }

    private fun fixture(name: String): JSONObject {
        val resource =
            requireNotNull(javaClass.getResource("/fixtures/$name")) { "Missing fixture $name" }
        return JSONObject(resource.readText())
    }

    private data class AccountCall(
        val browseId: String,
        val accessToken: String,
        val continuation: String?,
    )

    private class FakeAccountClient(
        private val accountJson: JSONObject = JSONObject(),
        private val failOnAccountCall: Boolean = false,
        private val unauthorizedForToken: String? = null,
    ) : InnerTubeClient() {
        val accountCalls = mutableListOf<AccountCall>()
        val otherCalls = mutableListOf<String>()

        override suspend fun browse(
            browseId: String,
            continuation: String?,
        ): JSONObject {
            otherCalls += "browse:$browseId"
            return JSONObject()
        }

        override suspend fun search(
            query: String,
            continuation: String?,
        ): JSONObject {
            otherCalls += "search:$query"
            return JSONObject()
        }

        override suspend fun player(videoId: String): JSONObject {
            otherCalls += "player:$videoId"
            return JSONObject()
        }

        override suspend fun browseAccount(
            browseId: String,
            accessToken: String,
            continuation: String?,
        ): JSONObject {
            accountCalls += AccountCall(browseId, accessToken, continuation)
            if (failOnAccountCall) throw AssertionError("account call must not reach the network")
            if (accountCalls.size > 2) throw AssertionError("account read must be retried at most once")
            if (accessToken == unauthorizedForToken) throw AccountUnauthorizedException("browse")
            return accountJson
        }
    }

    private class RecordingInterceptor(
        private val body: String,
    ) : Interceptor {
        var lastRequest: Request? = null
            private set
        var lastBody: String? = null
            private set

        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            lastRequest = request
            lastBody =
                request.body?.let { body ->
                    val buffer = Buffer()
                    body.writeTo(buffer)
                    buffer.readUtf8()
                }
            return Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }
    }
}

internal class FakeAccountRepository(
    private val tokenResult: Result<String> = Result.success("fake-token"),
    private val refreshedToken: Result<String> = Result.success("fake-fresh-token"),
) : AccountRepository {
    override val state: Flow<AccountState> = flowOf(AccountState.SignedOut)
    var invalidateCalls = 0
        private set

    override suspend fun startLogin(): Result<DeviceLoginChallenge> = error("not used in feed tests")

    override suspend fun accessToken(): Result<String> = tokenResult

    override suspend fun invalidateAccessToken(): Result<String> {
        invalidateCalls++
        return refreshedToken
    }

    override suspend fun completeLogin(deviceCode: String): Result<Account> = error("not used in feed tests")

    override suspend fun signOut() = Unit
}
