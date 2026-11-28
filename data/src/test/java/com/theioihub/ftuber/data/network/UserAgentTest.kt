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
}
