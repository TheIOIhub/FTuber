package com.theioihub.ftuber.domain.model

/**
 * Device-code challenge from the sign-in flow. The [deviceCode] is a secret used
 * only for polling and must never be displayed, logged or persisted by the UI;
 * [userCode] is the short code the owner enters at [verificationUrl].
 */
data class DeviceLoginChallenge(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val intervalSeconds: Long,
    val expiresInSeconds: Long,
)
