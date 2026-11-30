package com.theioihub.ftuber.data.network

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.theioihub.ftuber.data.datastore.SettingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class InnerTubeClientRequestContextTest {
    @Test
    fun browse_usesDynamicContextAndRestrictedHeader() =
        runBlocking {
            val interceptor = RecordingInterceptor()
            val provider = RequestContextProvider { RequestContext("en", "US", true) }
            val client =
                InnerTubeClient(
                    OkHttpClient.Builder().addInterceptor(interceptor).build(),
                    BundledConfig.default,
                    provider,
                )

            client.browse("FEhome")

            val request = interceptor.request!!
            val body = request.jsonBody().getJSONObject("context").getJSONObject("client")
            assertEquals("en", body.getString("hl"))
            assertEquals("US", body.getString("gl"))
            assertEquals("f2=8000000", request.header("PREF"))
            assertTrue(request.url.toString().contains("&f2=8000000"))
        }

    @Test
    fun browse_withoutRestrictedMode_sendsNoPrefHeader() =
        runBlocking {
            val interceptor = RecordingInterceptor()
            val provider = RequestContextProvider { RequestContext("uk", "UA", false) }
            val client =
                InnerTubeClient(
                    OkHttpClient.Builder().addInterceptor(interceptor).build(),
                    BundledConfig.default,
                    provider,
                )

            client.browse("FEhome")

            val request = interceptor.request!!
            assertNull(request.header("PREF"))
            assertFalse(request.url.toString().contains("f2=8000000"))
        }

    @Test
    fun browseAccount_keepsPinnedContextWithoutRestrictedHeader() =
        runBlocking {
            val interceptor = RecordingInterceptor()
            val client =
                InnerTubeClient(OkHttpClient.Builder().addInterceptor(interceptor).build())
            val token = "fake-account-token"

            client.browseAccount("FEhistory", token)

            val request = interceptor.request!!
            val body = request.jsonBody().getJSONObject("context").getJSONObject("client")
            assertEquals("uk", body.getString("hl"))
            assertEquals("UA", body.getString("gl"))
            assertNull(request.header("PREF"))
            assertFalse(request.url.toString().contains("f2=8000000"))
            assertEquals("Bearer $token", request.header("Authorization"))
        }

    @Test
    fun provider_mapsSettingsToRequestContext() =
        runBlocking {
            val file = File.createTempFile("ftuber-request-context", ".preferences_pb")
            val job = SupervisorJob()
            val scope = CoroutineScope(job + Dispatchers.IO)
            try {
                val store: DataStore<Preferences> =
                    PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
                val settings = SettingsDataStore(store)
                val provider = RequestContextProviderImpl(settings)

                assertEquals(RequestContext("uk", "UA", false), provider.current())

                settings.update {
                    it.copy(contentLanguage = "SYSTEM", contentCountry = "SYSTEM", safeMode = true)
                }
                assertEquals(RequestContext("uk", "UA", true), provider.current())

                settings.update { it.copy(contentLanguage = "EN", contentCountry = "US") }
                assertEquals(RequestContext("en", "US", true), provider.current())

                settings.update { it.copy(contentLanguage = "UK", contentCountry = "UA", safeMode = false) }
                assertEquals(RequestContext("uk", "UA", false), provider.current())
            } finally {
                job.cancelAndJoin()
                file.delete()
            }
        }

    private fun Request.jsonBody(): JSONObject {
        val buffer = Buffer()
        body!!.writeTo(buffer)
        return JSONObject(buffer.readUtf8())
    }

    private class RecordingInterceptor : Interceptor {
        var request: Request? = null
            private set

        override fun intercept(chain: Interceptor.Chain): Response {
            val call = chain.request()
            request = call
            return Response
                .Builder()
                .request(call)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("{}".toResponseBody("application/json".toMediaType()))
                .build()
        }
    }
}
