package com.theioihub.ftuber.data.network

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.InvocationTargetException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext

class InnerTubeAccountAuthTest {
    /** A 401 is a typed signal for the repository; the Bearer token is never echoed. */
    @Test
    fun browseAccount_401ThrowsTypedSignalWithoutLeakingToken() =
        runBlocking {
            val interceptor = StatusInterceptor(401)
            val client = InnerTubeClient(OkHttpClient.Builder().addInterceptor(interceptor).build())
            val secret = "fake-secret-token"

            val failure = runCatching { client.browseAccount("FEhistory", secret) }.exceptionOrNull()

            assertTrue(failure is AccountUnauthorizedException)
            assertFalse(failure!!.message!!.contains(secret))
            assertEquals("Bearer $secret", interceptor.request!!.header("Authorization"))
        }

    /** Behavior pin beside the structural one: a write endpoint never reaches OkHttp. */
    @Test
    fun readEndpointAllowList_rejectsForbiddenEndpointBeforeNetwork() {
        val requests = AtomicInteger(0)
        val client =
            InnerTubeClient(
                OkHttpClient
                    .Builder()
                    .addInterceptor { chain ->
                        requests.incrementAndGet()
                        Response
                            .Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body("{}".toResponseBody("application/json".toMediaType()))
                            .build()
                    }.build(),
            )
        // A suspend function has an extra Continuation parameter on the JVM.
        val post =
            InnerTubeClient::class.java.declaredMethods.first {
                it.name == "post" && it.parameterCount == 5
            }
        post.isAccessible = true
        val continuation =
            object : Continuation<Any?> {
                override val context = EmptyCoroutineContext

                override fun resumeWith(result: Result<Any?>) = Unit
            }

        val cause =
            try {
                post.invoke(client, "like", JSONObject(), UserAgent.TV_CLIENT, null, continuation)
                null
            } catch (failure: InvocationTargetException) {
                failure.targetException
            }

        assertTrue("a forbidden endpoint must throw", cause is IllegalArgumentException)
        assertTrue(cause!!.message!!.contains("like"))
        assertEquals(0, requests.get())
    }

    private class StatusInterceptor(
        private val code: Int,
    ) : Interceptor {
        var request: Request? = null
            private set

        override fun intercept(chain: Interceptor.Chain): Response {
            val call = chain.request()
            request = call
            return Response
                .Builder()
                .request(call)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("Status $code")
                .body("{}".toResponseBody("application/json".toMediaType()))
                .build()
        }
    }
}
