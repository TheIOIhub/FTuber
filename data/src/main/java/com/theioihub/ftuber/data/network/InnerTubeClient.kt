package com.theioihub.ftuber.data.network

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

open class InnerTubeClient(
    private val http: OkHttpClient = OkHttpClient(),
    private val config: ClientConfig = BundledConfig.default,
) {
    open suspend fun browse(
        browseId: String,
        continuation: String? = null,
    ): JSONObject {
        val body =
            JSONObject()
                .put("context", context(config.browseClient))
                .put("browseId", browseId)
        if (!continuation.isNullOrBlank()) body.put("continuation", continuation)
        return post(ENDPOINT_BROWSE, body, config.browseClient)
    }

    /**
     * Authenticated read of an account feed. The same direct OkHttp client is used,
     * with the Bearer token attached to this request only — never to Step 1 feeds
     * and never persisted in a log or in the request body.
     */
    open suspend fun browseAccount(
        browseId: String,
        accessToken: String,
        continuation: String? = null,
    ): JSONObject {
        val body =
            JSONObject()
                .put("context", accountContext())
                .put("browseId", browseId)
        if (!continuation.isNullOrBlank()) body.put("continuation", continuation)
        return post(ENDPOINT_BROWSE, body, UserAgent.TV_CLIENT, accessToken)
    }

    open suspend fun search(
        query: String,
        continuation: String? = null,
    ): JSONObject {
        val body =
            JSONObject()
                .put("context", context(config.browseClient))
                .put("query", query)
        if (!continuation.isNullOrBlank()) body.put("continuation", continuation)
        return post(ENDPOINT_SEARCH, body, config.browseClient)
    }

    open suspend fun player(videoId: String): JSONObject {
        val body =
            JSONObject()
                .put("context", context(config.playerClient))
                .put("videoId", videoId)
        return post(ENDPOINT_PLAYER, body, config.playerClient)
    }

    /** Watch-page read: the related list now arrives here, not in the player response. */
    open suspend fun next(videoId: String): JSONObject {
        val body =
            JSONObject()
                .put("context", context(config.browseClient))
                .put("videoId", videoId)
        return post(ENDPOINT_NEXT, body, config.browseClient)
    }

    private fun context(clientName: String): JSONObject =
        JSONObject().put(
            "client",
            JSONObject()
                .put("clientName", clientName)
                .put("clientVersion", UserAgent.versionForClient(clientName))
                .put("hl", config.hl)
                .put("gl", config.gl),
        )

    /** Account reads pin uk/UA instead of following a caller-supplied config. */
    private fun accountContext(): JSONObject =
        JSONObject().put(
            "client",
            JSONObject()
                .put("clientName", UserAgent.TV_CLIENT)
                .put("clientVersion", UserAgent.TV_CLIENT_VERSION)
                .put("hl", ACCOUNT_HL)
                .put("gl", ACCOUNT_GL),
        )

    private suspend fun post(
        endpoint: String,
        body: JSONObject,
        clientName: String,
        accessToken: String? = null,
    ): JSONObject {
        // Explicit read-only allow-list: no write/delete endpoint can be reached
        // through this transport, even if a future caller passes a new path.
        require(endpoint in READ_ENDPOINTS) { "Unsupported read endpoint: $endpoint" }
        val builder =
            Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/$endpoint")
                .header("User-Agent", UserAgent.forClient(clientName))
                .header("Content-Type", "application/json")
        if (!accessToken.isNullOrBlank()) builder.header("Authorization", "Bearer $accessToken")
        val request = builder.post(body.toString().toRequestBody(JSON_MEDIA_TYPE)).build()

        http.newCall(request).await().use { response ->
            if (!response.isSuccessful) {
                if (response.code == HTTP_UNAUTHORIZED && !accessToken.isNullOrBlank()) {
                    throw AccountUnauthorizedException(endpoint)
                }
                throw IOException("HTTP ${response.code} on youtubei/v1/$endpoint")
            }
            val text = response.body?.string().orEmpty()
            return runCatching { JSONObject(text) }
                .getOrElse { throw IOException("Invalid JSON from youtubei/v1/$endpoint") }
        }
    }

    private suspend fun Call.await(): Response =
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { cancel() }
            enqueue(
                object : Callback {
                    override fun onFailure(
                        call: Call,
                        e: IOException,
                    ) {
                        if (!continuation.isCancelled) continuation.resumeWithException(e)
                    }

                    override fun onResponse(
                        call: Call,
                        response: Response,
                    ) {
                        continuation.resume(response)
                    }
                },
            )
        }

    private companion object {
        const val ENDPOINT_BROWSE = "browse"
        const val ENDPOINT_SEARCH = "search"
        const val ENDPOINT_PLAYER = "player"
        const val ENDPOINT_NEXT = "next"
        const val HTTP_UNAUTHORIZED = 401
        val READ_ENDPOINTS = setOf("browse", "search", "player", "next")
        const val ACCOUNT_HL = "uk"
        const val ACCOUNT_GL = "UA"
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
    }
}
