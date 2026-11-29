package com.theioihub.ftuber.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UserAgentTest {
    @Test
    fun androidClientVersion_isLiveAccepted() {
        assertEquals("20.10.38", UserAgent.ANDROID_CLIENT_VERSION)
        assertEquals("20.10.38", UserAgent.versionForClient("ANDROID"))
        assertTrue(UserAgent.forClient("ANDROID").contains("20.10.38"))
    }

    @Test
    fun otherClientVersions_areUnchanged() {
        assertEquals("1.60.19", UserAgent.ANDROID_VR_CLIENT_VERSION)
        assertEquals("20.10.4", UserAgent.IOS_CLIENT_VERSION)
    }

    @Test
    fun tvClient_hasItsOwnIdentityAndUserAgent() {
        assertEquals("TVHTML5", UserAgent.TV_CLIENT)
        assertEquals("7.20260311.12.00", UserAgent.TV_CLIENT_VERSION)
        assertEquals("7.20260311.12.00", UserAgent.versionForClient("TVHTML5"))
        assertEquals(
            "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version",
            UserAgent.forClient("TVHTML5"),
        )
        // Step 1 clients must not inherit the TV identity.
        assertEquals(
            "com.google.android.youtube/20.10.38 (Linux; U; Android 12; uk-UA; Mobile) gzip",
            UserAgent.forClient("ANDROID"),
        )
    }
}
