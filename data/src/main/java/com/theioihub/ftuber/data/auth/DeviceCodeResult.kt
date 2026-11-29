package com.theioihub.ftuber.data.auth

data class DeviceCodeResult(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val intervalSeconds: Long,
    val expiresInSeconds: Long,
)

data class OAuthTokens(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Long,
    val scope: String? = null,
)

sealed interface TokenPoll {
    data class Pending(
        val intervalSeconds: Long,
    ) : TokenPoll

    data class Success(
        val tokens: OAuthTokens,
    ) : TokenPoll

    data class Failure(
        val error: Throwable,
    ) : TokenPoll
}
