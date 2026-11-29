package com.theioihub.ftuber.data.auth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

/**
 * YouTube TV device-code OAuth flow. All calls use the public TV client, the TV
 * User-Agent and the `www.youtube.com/o/oauth2/` endpoints; no user token is ever
 * logged. Account reads remain a separate, read-only concern (browse/next/player).
 */
open class YouTubeOAuthApi(
    private val http: OkHttpClient = OkHttpClient(),
) {
    open suspend fun deviceCode(): Result<DeviceCodeResult> =
        runCatching {
            val body =
                JSONObject()
                    .put("client_id", TvClientCredentials.clientId)
                    .put("scope", TvClientCredentials.SCOPE)
                    .put("device_id", UUID.randomUUID().toString())
                    .put("device_model", TvClientCredentials.DEVICE_MODEL)
            val json = post(DEVICE_CODE_ENDPOINT, body)
            DeviceCodeResult(
                deviceCode = json.getString("device_code"),
                userCode = json.getString("user_code"),
                verificationUrl = json.getString("verification_url"),
                intervalSeconds = json.optLong("interval", DEFAULT_INTERVAL_SECONDS),
                expiresInSeconds = json.optLong("expires_in", 0L),
            )
        }

    open suspend fun pollToken(deviceCode: String): TokenPoll {
        val body =
            JSONObject()
                .put("client_id", TvClientCredentials.clientId)
                .put("client_secret", TvClientCredentials.clientSecret)
                .put("device_code", deviceCode)
                .put("grant_type", GRANT_DEVICE_CODE)
        return runCatching { post(TOKEN_ENDPOINT, body) }
            .fold(
                onSuccess = { parsePollResponse(it) },
                onFailure = { TokenPoll.Failure(it) },
            )
    }

    open suspend fun refresh(refreshToken: String): Result<OAuthTokens> =
        runCatching {
            val body =
                JSONObject()
                    .put("client_id", TvClientCredentials.clientId)
                    .put("client_secret", TvClientCredentials.clientSecret)
                    .put("refresh_token", refreshToken)
                    .put("grant_type", GRANT_REFRESH_TOKEN)
            val json = post(TOKEN_ENDPOINT, body)
            val error = json.optString("error")
            if (error.isNotEmpty()) throw IOException(error)
            tokensFrom(json, refreshToken)
        }

    open suspend fun revoke(accessToken: String): Result<Unit> =
        runCatching {
            val url =
                "https://www.youtube.com/$REVOKE_ENDPOINT".toHttpUrl().newBuilder()
                    .addQueryParameter("token", accessToken)
                    .build()
            val request = tvRequest(url.toString()).get().build()
            withContext(Dispatchers.IO) {
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("HTTP ${response.code} on $REVOKE_ENDPOINT")
                    }
                }
            }
        }

    private fun parsePollResponse(json: JSONObject): TokenPoll {
        val error = json.optString("error")
        if (error.isNotEmpty()) {
            return when (error) {
                "authorization_pending", "slow_down" ->
                    TokenPoll.Pending(json.optLong("interval", DEFAULT_INTERVAL_SECONDS))
                "access_denied", "expired_token", "invalid_grant" ->
                    TokenPoll.Failure(IOException(error))
                else -> TokenPoll.Failure(IOException("oauth error: $error"))
            }
        }
        val accessToken = json.optString("access_token")
        if (accessToken.isEmpty()) {
            return TokenPoll.Failure(IOException("Unexpected token response"))
        }
        return TokenPoll.Success(tokensFrom(json, ""))
    }

    private fun tokensFrom(
        json: JSONObject,
        fallbackRefreshToken: String,
    ): OAuthTokens {
        val accessToken = json.getString("access_token")
        val refreshToken = json.optString("refresh_token").ifEmpty { fallbackRefreshToken }
        return OAuthTokens(
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresInSeconds = json.optLong("expires_in", 0L),
            scope = json.optString("scope").ifEmpty { null },
        )
    }

    private fun tvRequest(url: String): Request.Builder =
        Request.Builder()
            .url(url)
            .header("User-Agent", TvClientCredentials.USER_AGENT)
            .header("Referer", TV_REFERER)
            .header("Content-Type", "application/json")

    private suspend fun post(
        path: String,
        body: JSONObject,
    ): JSONObject =
        withContext(Dispatchers.IO) {
            val request =
                tvRequest("https://www.youtube.com/$path")
                    .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code} on $path (${errorCode(text)})")
                }
                runCatching { JSONObject(text) }
                    .getOrElse { throw IOException("Invalid JSON from $path") }
            }
        }

    /** Extract only the OAuth error code — never echo a response body that may carry tokens. */
    private fun errorCode(text: String): String {
        return runCatching { JSONObject(text).optString("error") }.getOrDefault("")
    }

    private companion object {
        const val DEVICE_CODE_ENDPOINT = "o/oauth2/device/code"
        const val TOKEN_ENDPOINT = "o/oauth2/token"
        const val REVOKE_ENDPOINT = "o/oauth2/revoke"
        const val TV_REFERER = "https://www.youtube.com/tv"
        const val GRANT_DEVICE_CODE = "urn:ietf:params:oauth:grant-type:device_code"
        const val GRANT_REFRESH_TOKEN = "refresh_token"
        const val DEFAULT_INTERVAL_SECONDS = 5L
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
    }
}
