package com.theioihub.ftuber.data.auth

import com.theioihub.ftuber.domain.model.Account
import com.theioihub.ftuber.domain.model.AccountState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class AccountRepositoryImplTest {
    private val now = 1_700_000_000_000L

    /** Review Focus #3: one shared refresh, then SignedOut — never an infinite retry loop. */
    @Test
    fun accessToken_refreshesOnceAndSignsOutOnInvalidGrant() =
        runTest {
            val api = FakeOAuthApi(refreshResult = Result.failure(IOException("invalid_grant")))
            val account = Account("Олена", "olena@example.com", null)
            val store =
                InMemoryTokenStore(
                    StoredTokens("fake-expiring", "fake-refresh", now + 30_000L),
                    account,
                )
            val repository = AccountRepositoryImpl(api, store, clock = { now })

            val results =
                listOf(
                    async { repository.accessToken() },
                    async { repository.accessToken() },
                ).awaitAll()

            assertTrue(results.all { it.isFailure })
            assertEquals(1, api.refreshCalls)
            assertEquals(AccountState.SignedOut, repository.state.first())
            assertNull(store.load())
            assertEquals(1, store.clearCalls)
        }

    @Test
    fun accessToken_returnsCachedTokenWhenFresh() =
        runTest {
            val api = FakeOAuthApi()
            val store =
                InMemoryTokenStore(StoredTokens("fake-fresh", "fake-refresh", now + 3_600_000L))
            val repository = AccountRepositoryImpl(api, store, clock = { now })

            val result = repository.accessToken()

            assertEquals("fake-fresh", result.getOrThrow())
            assertEquals(0, api.refreshCalls)
            assertEquals("fake-fresh", store.load()!!.accessToken)
        }

    /** A server-side revocation must force a refresh even though the clock says fresh. */
    @Test
    fun invalidateAccessToken_forcesRefreshWhenCachedTokenIsFresh() =
        runTest {
            val api =
                FakeOAuthApi(
                    refreshResult =
                        Result.success(OAuthTokens("fake-fresh-access", "fake-fresh-refresh", 3_600L)),
                )
            val store =
                InMemoryTokenStore(StoredTokens("fake-fresh", "fake-refresh", now + 3_600_000L))
            val repository = AccountRepositoryImpl(api, store, clock = { now })

            val token = repository.invalidateAccessToken().getOrThrow()

            assertEquals("fake-fresh-access", token)
            assertEquals(1, api.refreshCalls)
            assertEquals("fake-fresh-access", store.load()!!.accessToken)
        }

    /** Forced refresh keeps the existing invalid_grant -> SignedOut contract. */
    @Test
    fun invalidateAccessToken_signsOutOnInvalidGrant() =
        runTest {
            val account = Account("Олена", null, null)
            val api = FakeOAuthApi(refreshResult = Result.failure(IOException("invalid_grant")))
            val store =
                InMemoryTokenStore(
                    StoredTokens("fake-fresh", "fake-refresh", now + 3_600_000L),
                    account,
                )
            val repository = AccountRepositoryImpl(api, store, clock = { now })

            assertTrue(repository.invalidateAccessToken().isFailure)

            assertEquals(1, api.refreshCalls)
            assertEquals(AccountState.SignedOut, repository.state.first())
            assertNull(store.load())
        }

    @Test
    fun completeLogin_readsProfileFromAuthUserInfo() =
        runTest {
            val account = Account("Олена", "olena@example.com", "https://image.test/olena.png")
            val api =
                FakeOAuthApi(
                    polls =
                        listOf(
                            TokenPoll.Pending(1L),
                            TokenPoll.Success(OAuthTokens("fake-access", "fake-refresh", 3_600L)),
                        ),
                    profileResult = Result.success(account),
                )
            val store = InMemoryTokenStore()
            val repository = AccountRepositoryImpl(api, store, clock = { now })

            val result = repository.completeLogin("fake-device-code")

            assertEquals(account, result.getOrThrow())
            assertEquals(listOf("fake-access"), api.profileCalls)
            assertEquals(2, api.pollCalls)
            assertEquals("fake-access", store.load()!!.accessToken)
            assertEquals(now + 3_600_000L, store.load()!!.expiresAtMillis)
            assertEquals(account, store.account)
            assertEquals(AccountState.SignedIn(account), repository.state.first())
        }

    @Test
    fun completeLogin_profileFailureKeepsSignIn() =
        runTest {
            val api =
                FakeOAuthApi(
                    polls =
                        listOf(
                            TokenPoll.Success(OAuthTokens("fake-access", "fake-refresh", 3_600L)),
                        ),
                    profileResult = Result.failure(IOException("HTTP 500 on userinfo")),
                )
            val store = InMemoryTokenStore()
            val repository = AccountRepositoryImpl(api, store, clock = { now })

            val account = repository.completeLogin("fake-device-code").getOrThrow()

            assertEquals(Account(null, null, null), account)
            assertEquals(AccountState.SignedIn(account), repository.state.first())
            assertNotNull(store.load())
        }

    @Test
    fun signOut_revokesAndClearsStore() =
        runTest {
            val api = FakeOAuthApi()
            val account = Account("Олена", null, null)
            val store =
                InMemoryTokenStore(
                    StoredTokens("fake-access", "fake-refresh", now + 3_600_000L),
                    account,
                )
            val repository = AccountRepositoryImpl(api, store, clock = { now })
            assertEquals(AccountState.SignedIn(account), repository.state.first())

            repository.signOut()

            assertEquals(listOf("fake-access"), api.revokeCalls)
            assertNull(store.load())
            assertEquals(1, store.clearCalls)
            assertEquals(AccountState.SignedOut, repository.state.first())
        }

    /** Round 1/5 Important: a refresh resumed after sign-out must not resurrect the account. */
    @Test
    fun signOut_dropsInFlightRefresh() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val api =
                FakeOAuthApi(
                    refreshResult =
                        Result.success(OAuthTokens("fake-new-access", "fake-new-refresh", 3_600L)),
                    refreshGate = gate,
                )
            val store =
                InMemoryTokenStore(
                    StoredTokens("fake-expiring", "fake-refresh", now + 30_000L),
                    Account("Олена", null, null),
                )
            val repository = AccountRepositoryImpl(api, store, clock = { now })

            val refresh = async { repository.accessToken() }
            api.refreshStarted.await()

            repository.signOut()

            assertNull(store.load())
            assertEquals(AccountState.SignedOut, repository.state.first())

            gate.complete(Unit)

            assertTrue(refresh.await().isFailure)
            assertNull(store.load())
            assertEquals(AccountState.SignedOut, repository.state.first())
            assertEquals(0, store.saveCalls)
            assertEquals(1, store.clearCalls)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun completeLogin_honorsAuthoritativePendingInterval() =
        runTest {
            val pollTimes = mutableListOf<Long>()
            val api =
                FakeOAuthApi(
                    polls =
                        listOf(
                            TokenPoll.Pending(5L),
                            TokenPoll.Pending(0L),
                            TokenPoll.Success(OAuthTokens("fake-access", "fake-refresh", 3_600L)),
                        ),
                    onPoll = { pollTimes += testScheduler.currentTime },
                )
            val repository = AccountRepositoryImpl(api, InMemoryTokenStore(), clock = { now })

            repository.completeLogin("fake-device-code").getOrThrow()

            assertEquals(listOf(0L, 5_000L, 5_000L), pollTimes)
        }

    @Test
    fun coldStart_emitsStoredAccountOrSignedOut() =
        runTest {
            val account = Account("Олена", "olena@example.com", null)
            val signedIn =
                AccountRepositoryImpl(
                    FakeOAuthApi(),
                    InMemoryTokenStore(
                        StoredTokens("fake-access", "fake-refresh", now + 3_600_000L),
                        account,
                    ),
                    clock = { now },
                )
            val signedOut =
                AccountRepositoryImpl(FakeOAuthApi(), InMemoryTokenStore(), clock = { now })

            assertEquals(AccountState.SignedIn(account), signedIn.state.first())
            assertEquals(AccountState.SignedOut, signedOut.state.first())
        }

    @Test
    fun profile_readsAuthUserInfoEndpointWithBearer() =
        runBlocking {
            val interceptor =
                RecordingInterceptor(
                    """
                    {"name":"Олена","email":"olena@example.com","picture":"https://image.test/avatar.png"}
                    """.trimIndent(),
                )
            val api = YouTubeOAuthApi(OkHttpClient.Builder().addInterceptor(interceptor).build())

            val account = api.profile("fake-access").getOrThrow()

            assertEquals("Олена", account.name)
            assertEquals("olena@example.com", account.email)
            assertEquals("https://image.test/avatar.png", account.avatarUrl)
            val request = interceptor.request!!
            assertEquals("www.googleapis.com", request.url.host)
            assertEquals("/oauth2/v3/userinfo", request.url.encodedPath)
            assertEquals("Bearer fake-access", request.header("Authorization"))
        }

    private class FakeOAuthApi(
        polls: List<TokenPoll> = emptyList(),
        private val refreshResult: Result<OAuthTokens> =
            Result.failure(IOException("refresh not configured")),
        private val profileResult: Result<Account> = Result.success(Account(null, null, null)),
        private val refreshGate: CompletableDeferred<Unit>? = null,
        private val onPoll: (() -> Unit)? = null,
    ) : YouTubeOAuthApi() {
        private val polls = polls.toMutableList()
        var pollCalls = 0
            private set
        var refreshCalls = 0
            private set
        val revokeCalls = mutableListOf<String>()
        val profileCalls = mutableListOf<String>()
        val refreshStarted = CompletableDeferred<Unit>()

        override suspend fun pollToken(deviceCode: String): TokenPoll {
            onPoll?.invoke()
            pollCalls++
            return polls.removeAt(0)
        }

        override suspend fun refresh(refreshToken: String): Result<OAuthTokens> {
            refreshCalls++
            refreshStarted.complete(Unit)
            refreshGate?.await()
            return refreshResult
        }

        override suspend fun revoke(accessToken: String): Result<Unit> {
            revokeCalls += accessToken
            return Result.success(Unit)
        }

        override suspend fun profile(accessToken: String): Result<Account> {
            profileCalls += accessToken
            return profileResult
        }
    }

    private class InMemoryTokenStore(
        private var tokens: StoredTokens? = null,
        account: Account? = null,
    ) : TokenStore {
        var account: Account? = account
            private set
        var saveCalls = 0
            private set
        var clearCalls = 0
            private set

        override suspend fun load(): StoredTokens? = tokens?.copy(account = account)

        override suspend fun save(
            tokens: StoredTokens,
            account: Account?,
        ) {
            this.tokens = tokens.copy(account = account ?: tokens.account)
            this.account = account ?: tokens.account
            saveCalls++
        }

        override suspend fun clear() {
            tokens = null
            account = null
            clearCalls++
        }
    }

    private class RecordingInterceptor(
        private val body: String,
    ) : Interceptor {
        var request: Request? = null
            private set

        override fun intercept(chain: Interceptor.Chain): Response {
            val call = chain.request()
            request = call
            return Response.Builder()
                .request(call)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }
    }
}
