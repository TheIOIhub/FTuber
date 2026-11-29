package com.theioihub.ftuber.domain.repository

import com.theioihub.ftuber.domain.model.Account
import com.theioihub.ftuber.domain.model.AccountState
import com.theioihub.ftuber.domain.model.DeviceLoginChallenge
import kotlinx.coroutines.flow.Flow

interface AccountRepository {
    val state: Flow<AccountState>

    /** Requests a fresh device-code challenge. Never logs or persists the device code. */
    suspend fun startLogin(): Result<DeviceLoginChallenge>

    suspend fun accessToken(): Result<String>

    /** Force a refresh even when the cached token is still time-fresh (early 401). */
    suspend fun invalidateAccessToken(): Result<String>

    suspend fun completeLogin(deviceCode: String): Result<Account>

    suspend fun signOut()
}
