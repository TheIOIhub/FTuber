package com.theioihub.ftuber.data.auth

import com.theioihub.ftuber.domain.model.Account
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
        return runCatching { postPayload(TOKEN_ENDPOINT, body) }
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

    /** Identity-only read for the profile header. Never used for content or logging. */
    open suspend fun profile(accessToken: String): Result<Account> =
        runCatching {
            val request =
                Request.Builder()
                    .url(USERINFO_ENDPOINT)
                    .header("Authorization", "Bearer $accessToken")
                    .header("User-Agent", TvClientCredentials.USER_AGENT)
                    .get()
                    .build()
            val json =
                withContext(Dispatchers.IO) {
                    http.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            throw IOException("HTTP ${response.code} on userinfo")
                        }
                        JSONObject(response.body?.string().orEmpty())
                    }
                }
            Account(
                name = json.optString("name").ifEmpty { null },
                email = json.optString("email").ifEmpty { null },
                avatarUrl = json.optString("picture").ifEmpty { null },
            )
        }

    /**
     * Device-flow errors arrive as OAuth JSON bodies on BOTH 2xx and non-2xx responses
     * (the TV token endpoint uses HTTP 400 for pending/denial/expiry), so classify the
     * body before considering the status code. Only a human-readable error code is
     * ever placed in exception messages — never the token-bearing response body.
     */
    private fun parsePollResponse(payload: HttpPayload): TokenPoll {
        val json =
            runCatching { JSONObject(payload.text) }.getOrNull()
                ?: return TokenPoll.Failure(IOException("Invalid JSON from $TOKEN_ENDPOINT"))
        val error = json.optString("error")
        if (error.isNotEmpty()) {
            return when (error) {
                "authorization_pending" -> TokenPoll.Pending(intervalFrom(json))
                "slow_down" -> TokenPoll.Pending(intervalFrom(json) + SLOW_DOWN_EXTRA_SECONDS)
                "access_denied", "expired_token", "invalid_grant" ->
                    TokenPoll.Failure(IOException(error))
                else -> TokenPoll.Failure(IOException("oauth error: $error"))
            }
        }
        if (!payload.isSuccessful) {
            return TokenPoll.Failure(IOException("HTTP ${payload.code} on $TOKEN_ENDPOINT"))
        }
        val accessToken = json.optString("access_token")
        if (accessToken.isEmpty()) {
            return TokenPoll.Failure(IOException("Unexpected token response"))
        }
        return TokenPoll.Success(tokensFrom(json, ""))
    }

    private fun intervalFrom(json: JSONObject): Long = json.optLong("interval", DEFAULT_INTERVAL_SECONDS)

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

    /** Strict variant for device-code/refresh: non-2xx is an error, error code only. */
    private suspend fun post(
        path: String,
        body: JSONObject,
    ): JSONObject {
        val payload = postPayload(path, body)
        if (!payload.isSuccessful) {
            throw IOException("HTTP ${payload.code} on $path (${errorCode(payload.text)})")
        }
        return runCatching { JSONObject(payload.text) }
            .getOrElse { throw IOException("Invalid JSON from $path") }
    }

    /** Raw variant: preserves the response body so OAuth error bodies can be classified. */
    private suspend fun postPayload(
        path: String,
        body: JSONObject,
    ): HttpPayload =
        withContext(Dispatchers.IO) {
            val request =
                tvRequest("https://www.youtube.com/$path")
                    .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            http.newCall(request).execute().use { response ->
                HttpPayload(response.code, response.body?.string().orEmpty())
            }
        }

    /** Extract only the OAuth error code — never echo a response body that may carry tokens. */
    private fun errorCode(text: String): String {
        return runCatching { JSONObject(text).optString("error") }.getOrDefault("")
    }

    private data class HttpPayload(
        val code: Int,
        val text: String,
    ) {
        val isSuccessful: Boolean
            get() = code in 200..299
    }

    private companion object {
        const val DEVICE_CODE_ENDPOINT = "o/oauth2/device/code"
        const val TOKEN_ENDPOINT = "o/oauth2/token"
        const val REVOKE_ENDPOINT = "o/oauth2/revoke"
        const val USERINFO_ENDPOINT = "https://www.googleapis.com/oauth2/v3/userinfo"
        const val TV_REFERER = "https://www.youtube.com/tv"
        const val GRANT_DEVICE_CODE = "urn:ietf:params:oauth:grant-type:device_code"
        const val GRANT_REFRESH_TOKEN = "refresh_token"
        const val DEFAULT_INTERVAL_SECONDS = 5L
        const val SLOW_DOWN_EXTRA_SECONDS = 5L
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
    }
}
