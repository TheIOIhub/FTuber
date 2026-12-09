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
    private val contextProvider: RequestContextProvider =
        RequestContextProvider { RequestContext(config.hl, config.gl, false) },
) {
    open suspend fun browse(
        browseId: String,
        continuation: String? = null,
    ): JSONObject {
        val current = context(config.browseClient)
        val body =
            JSONObject()
                .put("context", current.json)
                .put("browseId", browseId)
        if (!continuation.isNullOrBlank()) body.put("continuation", continuation)
        return postPublic(ENDPOINT_BROWSE, body, config.browseClient, current.restricted)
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
        val current = context(config.browseClient)
        val body =
            JSONObject()
                .put("context", current.json)
                .put("query", query)
        if (!continuation.isNullOrBlank()) body.put("continuation", continuation)
        return postPublic(ENDPOINT_SEARCH, body, config.browseClient, current.restricted)
    }

    open suspend fun player(videoId: String): JSONObject {
        val current = context(config.playerClient)
        val body =
            JSONObject()
                .put("context", current.json)
                .put("videoId", videoId)
        return postPublic(ENDPOINT_PLAYER, body, config.playerClient, current.restricted)
    }

    /** Watch-page read: the related list and comment pages arrive here, not in the player response. */
    open suspend fun next(
        videoId: String,
        continuation: String? = null,
    ): JSONObject {
        val current = context(config.browseClient)
        val body =
            JSONObject()
                .put("context", current.json)
                .put("videoId", videoId)
        if (!continuation.isNullOrBlank()) body.put("continuation", continuation)
        return postPublic(ENDPOINT_NEXT, body, config.browseClient, current.restricted)
    }

    /** Signed-in watch-page read; the token is attached to this request only. */
    open suspend fun nextAuthenticated(
        videoId: String,
        accessToken: String,
    ): JSONObject {
        val body =
            JSONObject()
                .put("context", accountContext())
                .put("videoId", videoId)
        return post(ENDPOINT_NEXT, body, UserAgent.TV_CLIENT, accessToken)
    }

    /** Signed-in player read; keeps the same pinned account context as other reads. */
    open suspend fun playerAuthenticated(
        videoId: String,
        accessToken: String,
    ): JSONObject {
        val body =
            JSONObject()
                .put("context", accountContext())
                .put("videoId", videoId)
        return post(ENDPOINT_PLAYER, body, UserAgent.TV_CLIENT, accessToken)
    }

    /**
     * Social writes only. The user's Bearer token is attached to this request;
     * an app InnerTube API key is added only when configured (not required).
     * Neither the token nor the key is logged or persisted in the request body.
     */
    open suspend fun action(
        endpoint: String,
        body: JSONObject,
        accessToken: String,
    ): JSONObject {
        require(endpoint in ACTION_ENDPOINTS) { "Unsupported action endpoint: $endpoint" }
        require(accessToken.isNotBlank()) { "An access token is required for actions" }
        val apiKey = BundledConfig.innertubeApiKey.takeIf { it.isNotBlank() }
        val builder =
            requestBuilder(
                endpoint,
                body,
                UserAgent.TV_CLIENT,
                apiKey = apiKey,
            ).header("Authorization", "Bearer $accessToken")
        return execute(endpoint, builder, accessToken)
    }

    /** Reads the provider once per public call so hl/gl and restricted stay consistent. */
    private suspend fun context(clientName: String): ClientContext {
        val requestContext = contextProvider.current()
        return ClientContext(
            json =
                JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", clientName)
                        .put("clientVersion", UserAgent.versionForClient(clientName))
                        .put("hl", requestContext.hl)
                        .put("gl", requestContext.gl),
                ),
            restricted = requestContext.restricted,
        )
    }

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

    /** Public reads: restricted mode adds the PREF header and the matching query flag. */
    private suspend fun postPublic(
        endpoint: String,
        body: JSONObject,
        clientName: String,
        restricted: Boolean,
    ): JSONObject {
        require(endpoint in READ_ENDPOINTS) { "Unsupported read endpoint: $endpoint" }
        val builder = requestBuilder(endpoint, body, clientName, restricted = restricted)
        if (restricted) builder.header("PREF", RESTRICTED_PREF)
        return execute(endpoint, builder, accessToken = null)
    }

    /** Account reads keep their pinned context and never carry the restricted header. */
    private suspend fun post(
        endpoint: String,
        body: JSONObject,
        clientName: String,
        accessToken: String? = null,
    ): JSONObject {
        require(endpoint in READ_ENDPOINTS) { "Unsupported read endpoint: $endpoint" }
        val builder = requestBuilder(endpoint, body, clientName)
        if (!accessToken.isNullOrBlank()) builder.header("Authorization", "Bearer $accessToken")
        return execute(endpoint, builder, accessToken)
    }

    private fun requestBuilder(
        endpoint: String,
        body: JSONObject,
        clientName: String,
        restricted: Boolean = false,
        apiKey: String? = null,
    ): Request.Builder {
        val query =
            when {
                restricted -> RESTRICTED_QUERY
                !apiKey.isNullOrBlank() -> "key=$apiKey"
                else -> null
            }
        val base = "https://www.youtube.com/youtubei/v1/$endpoint"
        val url = if (query == null) base else "$base?$query"
        return Request.Builder()
            .url(url)
            .header("User-Agent", UserAgent.forClient(clientName))
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
    }

    private suspend fun execute(
        endpoint: String,
        builder: Request.Builder,
        accessToken: String?,
    ): JSONObject {
        http.newCall(builder.build()).await().use { response ->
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

    private data class ClientContext(
        val json: JSONObject,
        val restricted: Boolean,
    )

    private companion object {
        const val ENDPOINT_BROWSE = "browse"
        const val ENDPOINT_SEARCH = "search"
        const val ENDPOINT_PLAYER = "player"
        const val ENDPOINT_NEXT = "next"
        const val HTTP_UNAUTHORIZED = 401
        val READ_ENDPOINTS = setOf("browse", "search", "player", "next")
        val ACTION_ENDPOINTS =
            setOf(
                "like/like",
                "like/removelike",
                "like/dislike",
                "subscription/subscribe",
                "subscription/unsubscribe",
                "comment/create_comment",
                "comment/create_comment_reply",
            )
        const val ACCOUNT_HL = "uk"
        const val ACCOUNT_GL = "UA"
        const val RESTRICTED_PREF = "f2=8000000"
        const val RESTRICTED_QUERY = "prettyPrint=false&f2=8000000"
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
    }
}
