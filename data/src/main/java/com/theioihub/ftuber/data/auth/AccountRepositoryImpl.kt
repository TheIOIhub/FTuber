package com.theioihub.ftuber.data.auth

import com.theioihub.ftuber.domain.model.Account
import com.theioihub.ftuber.domain.model.AccountState
import com.theioihub.ftuber.domain.model.DeviceLoginChallenge
import com.theioihub.ftuber.domain.repository.AccountRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

class AccountRepositoryImpl(
    private val api: YouTubeOAuthApi,
    private val store: TokenStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : AccountRepository {
    private val stateFlow = MutableStateFlow<AccountState>(AccountState.SignedOut)
    private val loadMutex = Mutex()
    private val refreshMutex = Mutex()
    private val mutationMutex = Mutex()

    /** Bumped by sign-out and login so an in-flight refresh cannot resurrect stale tokens. */
    @Volatile private var generation = 0L
    private var tokens: StoredTokens? = null
    private var loaded = false

    override val state: Flow<AccountState> =
        flow {
            ensureLoaded()
            emitAll(stateFlow)
        }

    override suspend fun startLogin(): Result<DeviceLoginChallenge> =
        api.deviceCode().map { result ->
            DeviceLoginChallenge(
                deviceCode = result.deviceCode,
                userCode = result.userCode,
                verificationUrl = result.verificationUrl,
                intervalSeconds = result.intervalSeconds,
                expiresInSeconds = result.expiresInSeconds,
            )
        }

    override suspend fun accessToken(): Result<String> {
        ensureLoaded()
        val current = tokens ?: return Result.failure(IOException("No active account"))
        if (!needsRefresh(current)) return Result.success(current.accessToken)
        return refreshMutex.withLock {
            val latest = tokens ?: return@withLock Result.failure(IOException("No active account"))
            if (!needsRefresh(latest)) {
                Result.success(latest.accessToken)
            } else {
                refresh(latest)
            }
        }
    }

    override suspend fun invalidateAccessToken(): Result<String> {
        ensureLoaded()
        return refreshMutex.withLock {
            val current = tokens ?: return@withLock Result.failure(IOException("No active account"))
            refresh(current)
        }
    }

    override suspend fun completeLogin(deviceCode: String): Result<Account> {
        ensureLoaded()
        val generationAtStart = generation
        while (true) {
            when (val poll = api.pollToken(deviceCode)) {
                is TokenPoll.Pending -> delay(poll.intervalSeconds.coerceAtLeast(0L) * 1_000L)
                is TokenPoll.Failure -> return Result.failure(poll.error)
                is TokenPoll.Success -> {
                    val account =
                        api.profile(poll.tokens.accessToken).getOrDefault(Account(null, null, null))
                    return mutationMutex.withLock {
                        if (generationAtStart != generation) {
                            Result.failure(IOException("Account changed during login"))
                        } else {
                            generation++
                            val stored =
                                StoredTokens(
                                    accessToken = poll.tokens.accessToken,
                                    refreshToken = poll.tokens.refreshToken,
                                    expiresAtMillis =
                                        clock() + poll.tokens.expiresInSeconds * 1_000L,
                                    account = account,
                                )
                            withContext(ioDispatcher) { store.save(stored, account) }
                            tokens = stored
                            stateFlow.value = AccountState.SignedIn(account)
                            Result.success(account)
                        }
                    }
                }
            }
        }
    }

    override suspend fun signOut() {
        ensureLoaded()
        mutationMutex.withLock {
            generation++
            val current = tokens
            tokens = null
            stateFlow.value = AccountState.SignedOut
            withContext(ioDispatcher) {
                current?.let { runCatching { api.revoke(it.accessToken) } }
                store.clear()
            }
        }
    }

    private suspend fun refresh(current: StoredTokens): Result<String> {
        val generationAtStart = generation
        return api.refresh(current.refreshToken).fold(
            onSuccess = { fresh ->
                mutationMutex.withLock {
                    if (generationAtStart != generation) {
                        Result.failure(IOException("Account changed during refresh"))
                    } else {
                        val account = current.account ?: Account(null, null, null)
                        val stored =
                            StoredTokens(
                                accessToken = fresh.accessToken,
                                refreshToken = fresh.refreshToken,
                                expiresAtMillis = clock() + fresh.expiresInSeconds * 1_000L,
                                account = account,
                            )
                        withContext(ioDispatcher) { store.save(stored, account) }
                        tokens = stored
                        stateFlow.value = AccountState.SignedIn(account)
                        Result.success(stored.accessToken)
                    }
                }
            },
            onFailure = { error ->
                mutationMutex.withLock {
                    if (generationAtStart != generation) {
                        Result.failure(IOException("Account changed during refresh"))
                    } else {
                        if (isInvalidGrant(error)) {
                            withContext(ioDispatcher) { store.clear() }
                            tokens = null
                            stateFlow.value = AccountState.SignedOut
                        } else {
                            current.account?.let { stateFlow.value = AccountState.Expired(it) }
                        }
                        Result.failure(error)
                    }
                }
            },
        )
    }

    private suspend fun ensureLoaded() {
        if (loaded) return
        loadMutex.withLock {
            if (loaded) return
            val stored = withContext(ioDispatcher) { store.load() }
            tokens = stored
            stateFlow.value =
                when {
                    stored == null -> AccountState.SignedOut
                    stored.expiresAtMillis <= clock() && stored.account != null ->
                        AccountState.Expired(stored.account)
                    else -> AccountState.SignedIn(stored.account ?: Account(null, null, null))
                }
            loaded = true
        }
    }

    private fun needsRefresh(current: StoredTokens): Boolean = current.expiresAtMillis - clock() <= REFRESH_WINDOW_MILLIS

    private fun isInvalidGrant(error: Throwable): Boolean = error.message?.contains("invalid_grant", ignoreCase = true) == true

    private companion object {
        const val REFRESH_WINDOW_MILLIS = 60_000L
    }
}
