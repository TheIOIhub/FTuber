package com.theioihub.ftuber.data.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pin the TV OAuth scope string; userinfo needs openid/email/profile on top of the legacy scopes. */
class TvClientCredentialsTest {
    @Test
    fun scope_keepsLegacyScopesAndAddsIdentityScopes() {
        val expected =
            "http://gdata.youtube.com https://www.googleapis.com/auth/youtube-paid-content openid email profile"
        assertEquals(expected, TvClientCredentials.SCOPE)

        val scopes = TvClientCredentials.SCOPE.split(' ').toSet()
        assertTrue("http://gdata.youtube.com" in scopes)
        assertTrue("https://www.googleapis.com/auth/youtube-paid-content" in scopes)
        assertTrue("openid" in scopes)
        assertTrue("email" in scopes)
        assertTrue("profile" in scopes)
    }
}
