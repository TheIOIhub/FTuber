package com.theioihub.ftuber.data.auth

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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class YouTubeOAuthApiTest {
    @Test
    fun deviceCode_usesTvEndpointAndScope() =
        runBlocking {
            val interceptor =
                FakeInterceptor(
                    FakeResponse(
                        body =
                            """
                            {"device_code":"fake-device-code","user_code":"ABCD-EFGH",
                             "verification_url":"https://www.google.com/device","interval":5,"expires_in":1800}
                            """.trimIndent(),
                    ),
                )
            val api = YouTubeOAuthApi(OkHttpClient.Builder().addInterceptor(interceptor).build())

            val result = api.deviceCode().getOrThrow()

            assertEquals("fake-device-code", result.deviceCode)
            assertEquals("ABCD-EFGH", result.userCode)
            assertEquals("https://www.google.com/device", result.verificationUrl)
            assertEquals(5L, result.intervalSeconds)
            assertEquals(1800L, result.expiresInSeconds)

            val request = interceptor.lastRequest!!
            assertEquals("/o/oauth2/device/code", request.url.encodedPath)
            assertEquals("www.youtube.com", request.url.host)
            assertEquals(TvClientCredentials.USER_AGENT, request.header("User-Agent"))
            assertEquals("https://www.youtube.com/tv", request.header("Referer"))
            assertTrue(request.header("Content-Type")!!.startsWith("application/json"))

            val body = JSONObject(interceptor.lastBody!!)
            assertEquals(TvClientCredentials.clientId, body.getString("client_id"))
            assertEquals(TvClientCredentials.SCOPE, body.getString("scope"))
            assertEquals("ytlr::", body.getString("device_model"))
            val deviceId = UUID.fromString(body.getString("device_id"))
            assertEquals(4, deviceId.version())
        }

    @Test
    fun pollToken_handlesPendingSlowDownAndExpired() =
        runBlocking {
            val interceptor =
                FakeInterceptor(
                    FakeResponse(body = """{"error":"authorization_pending"}"""),
                    FakeResponse(body = """{"error":"slow_down","interval":10}"""),
                    FakeResponse(body = """{"error":"expired_token"}"""),
                )
            val api = YouTubeOAuthApi(OkHttpClient.Builder().addInterceptor(interceptor).build())

            val pending = api.pollToken("fake-device-code")
            assertTrue(pending is TokenPoll.Pending)
            assertEquals(5L, (pending as TokenPoll.Pending).intervalSeconds)

            val slowDown = api.pollToken("fake-device-code")
            assertTrue(slowDown is TokenPoll.Pending)
            assertEquals(15L, (slowDown as TokenPoll.Pending).intervalSeconds)

            val expired = api.pollToken("fake-device-code")
            assertTrue(expired is TokenPoll.Failure)

            val request = interceptor.lastRequest!!
            assertEquals("/o/oauth2/token", request.url.encodedPath)
            assertEquals(TvClientCredentials.USER_AGENT, request.header("User-Agent"))
            val body = JSONObject(interceptor.lastBody!!)
            assertEquals("urn:ietf:params:oauth:grant-type:device_code", body.getString("grant_type"))
            assertEquals("fake-device-code", body.getString("device_code"))
            assertEquals(TvClientCredentials.clientId, body.getString("client_id"))
            assertEquals(TvClientCredentials.clientSecret, body.getString("client_secret"))
        }

    @Test
    fun pollToken_mapsAccessDeniedToFailure() =
        runBlocking {
            val interceptor = FakeInterceptor(FakeResponse(body = """{"error":"access_denied"}"""))
            val api = YouTubeOAuthApi(OkHttpClient.Builder().addInterceptor(interceptor).build())

            val result = api.pollToken("fake-device-code")

            assertTrue(result is TokenPoll.Failure)
            assertTrue((result as TokenPoll.Failure).error.message!!.contains("access_denied"))
        }

    /** Review Focus #1: the denial path is the HTTP 400 body, not the 2xx body. */
    @Test
    fun pollLogin_mapsAccessDeniedToFailure() =
        runBlocking {
            val interceptor =
                FakeInterceptor(FakeResponse(code = 400, body = """{"error":"access_denied"}"""))
            val api = YouTubeOAuthApi(OkHttpClient.Builder().addInterceptor(interceptor).build())

            val result = api.pollToken("fake-device-code")

            assertTrue(result is TokenPoll.Failure)
            assertTrue((result as TokenPoll.Failure).error.message!!.contains("access_denied"))
        }

    @Test
    fun pollToken_pendingOn400OAuthBody() =
        runBlocking {
            val interceptor =
                FakeInterceptor(FakeResponse(code = 400, body = """{"error":"authorization_pending"}"""))
            val api = YouTubeOAuthApi(OkHttpClient.Builder().addInterceptor(interceptor).build())

            val result = api.pollToken("fake-device-code")

            assertTrue(result is TokenPoll.Pending)
            assertEquals(5L, (result as TokenPoll.Pending).intervalSeconds)
        }

    @Test
    fun pollToken_slowDownOn400AddsFiveSeconds() =
        runBlocking {
            val interceptor =
                FakeInterceptor(
                    FakeResponse(code = 400, body = """{"error":"slow_down","interval":10}"""),
                )
            val api = YouTubeOAuthApi(OkHttpClient.Builder().addInterceptor(interceptor).build())

            val result = api.pollToken("fake-device-code")

            assertTrue(result is TokenPoll.Pending)
            assertEquals(15L, (result as TokenPoll.Pending).intervalSeconds)
        }

    @Test
    fun pollToken_slowDownWithoutIntervalUsesDefaultPlusFive() =
        runBlocking {
            val interceptor = FakeInterceptor(FakeResponse(body = """{"error":"slow_down"}"""))
            val api = YouTubeOAuthApi(OkHttpClient.Builder().addInterceptor(interceptor).build())

            val result = api.pollToken("fake-device-code")

            assertTrue(result is TokenPoll.Pending)
            assertEquals(10L, (result as TokenPoll.Pending).intervalSeconds)
        }

    @Test
    fun pollToken_expiredOn400OAuthBody() =
        runBlocking {
            val interceptor =
                FakeInterceptor(FakeResponse(code = 400, body = """{"error":"expired_token"}"""))
            val api = YouTubeOAuthApi(OkHttpClient.Builder().addInterceptor(interceptor).build())

            val result = api.pollToken("fake-device-code")

            assertTrue(result is TokenPoll.Failure)
            assertTrue((result as TokenPoll.Failure).error.message!!.contains("expired_token"))
        }

    @Test
    fun pollToken_mapsTokensToSuccess() =
        runBlocking {
            val interceptor =
                FakeInterceptor(
                    FakeResponse(
                        body =
                            """
                            {"access_token":"fake-access","refresh_token":"fake-refresh",
                             "expires_in":3600,"scope":"http://gdata.youtube.com"}
                            """.trimIndent(),
                    ),
                )
            val api = YouTubeOAuthApi(OkHttpClient.Builder().addInterceptor(interceptor).build())

            val result = api.pollToken("fake-device-code")

            assertTrue(result is TokenPoll.Success)
            val tokens = (result as TokenPoll.Success).tokens
            assertEquals("fake-access", tokens.accessToken)
            assertEquals("fake-refresh", tokens.refreshToken)
            assertEquals(3600L, tokens.expiresInSeconds)
            assertEquals("http://gdata.youtube.com", tokens.scope)
        }

    @Test
    fun pollToken_mapsUnexpectedJsonToFailure() =
        runBlocking {
            val interceptor = FakeInterceptor(FakeResponse(body = """{"unexpected":"shape"}"""))
            val api = YouTubeOAuthApi(OkHttpClient.Builder().addInterceptor(interceptor).build())

            val result = api.pollToken("fake-device-code")

            assertTrue(result is TokenPoll.Failure)
        }

    @Test
    fun refresh_sendsRefreshTokenGrant() =
        runBlocking {
            val interceptor =
                FakeInterceptor(
                    FakeResponse(
                        body =
                            """
                            {"access_token":"fake-access-2","refresh_token":"fake-refresh-2",
                             "expires_in":3600}
                            """.trimIndent(),
                    ),
                )
            val api = YouTubeOAuthApi(OkHttpClient.Builder().addInterceptor(interceptor).build())

            val tokens = api.refresh("fake-refresh").getOrThrow()

            assertEquals("fake-access-2", tokens.accessToken)
            assertEquals("fake-refresh-2", tokens.refreshToken)
            assertEquals(3600L, tokens.expiresInSeconds)
            assertEquals(null, tokens.scope)

            val request = interceptor.lastRequest!!
            assertEquals("/o/oauth2/token", request.url.encodedPath)
            assertEquals(TvClientCredentials.USER_AGENT, request.header("User-Agent"))
            val body = JSONObject(interceptor.lastBody!!)
            assertEquals("refresh_token", body.getString("grant_type"))
            assertEquals("fake-refresh", body.getString("refresh_token"))
            assertEquals(TvClientCredentials.clientId, body.getString("client_id"))
            assertEquals(TvClientCredentials.clientSecret, body.getString("client_secret"))
        }

    @Test
    fun refresh_mapsInvalidGrantToFailure() =
        runBlocking {
            val interceptor = FakeInterceptor(FakeResponse(body = """{"error":"invalid_grant"}"""))
            val api = YouTubeOAuthApi(OkHttpClient.Builder().addInterceptor(interceptor).build())

            val result = api.refresh("fake-refresh")

            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull()!!.message!!.contains("invalid_grant"))
        }

    @Test
    fun revoke_usesTvRevokeEndpoint() =
        runBlocking {
            val interceptor = FakeInterceptor(FakeResponse(body = ""))
            val api = YouTubeOAuthApi(OkHttpClient.Builder().addInterceptor(interceptor).build())

            val result = api.revoke("fake-access")

            assertTrue(result.isSuccess)
            val request = interceptor.lastRequest!!
            assertEquals("GET", request.method)
            assertEquals("/o/oauth2/revoke", request.url.encodedPath)
            assertEquals("fake-access", request.url.queryParameter("token"))
            assertEquals(TvClientCredentials.USER_AGENT, request.header("User-Agent"))
        }

    private data class FakeResponse(
        val code: Int = 200,
        val body: String,
    )

    private class FakeInterceptor(
        private vararg val responses: FakeResponse,
    ) : Interceptor {
        var lastRequest: Request? = null
            private set
        var lastBody: String? = null
            private set
        private var callCount = 0

        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            lastRequest = request
            lastBody =
                request.body?.let { body ->
                    val buffer = Buffer()
                    body.writeTo(buffer)
                    buffer.readUtf8()
                }
            val response = responses[callCount.coerceAtMost(responses.lastIndex)]
            callCount++
            return Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(response.code)
                .message(if (response.code in 200..299) "OK" else "Error")
                .body(response.body.toResponseBody("application/json".toMediaType()))
                .build()
        }
    }
}
