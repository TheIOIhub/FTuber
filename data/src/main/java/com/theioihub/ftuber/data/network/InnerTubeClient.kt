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

    private fun context(clientName: String): JSONObject =
        JSONObject().put(
            "client",
            JSONObject()
                .put("clientName", clientName)
                .put("clientVersion", UserAgent.versionForClient(clientName))
                .put("hl", config.hl)
                .put("gl", config.gl),
        )

    private suspend fun post(
        endpoint: String,
        body: JSONObject,
        clientName: String,
    ): JSONObject {
        val request =
            Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/$endpoint")
                .header("User-Agent", UserAgent.forClient(clientName))
                .header("Content-Type", "application/json")
                .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

        http.newCall(request).await().use { response ->
            if (!response.isSuccessful) {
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
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
    }
}
