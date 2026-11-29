package com.theioihub.ftuber.domain.repository

import com.theioihub.ftuber.domain.model.Account
import com.theioihub.ftuber.domain.model.AccountState
import kotlinx.coroutines.flow.Flow

interface AccountRepository {
    val state: Flow<AccountState>

    suspend fun accessToken(): Result<String>

    suspend fun completeLogin(deviceCode: String): Result<Account>

    suspend fun signOut()
}
