package com.theioihub.ftuber.data.network

import org.junit.Assert.assertEquals
import org.junit.Test

class ClientConfigTest {
    @Test
    fun bundledConfig_usesCompactBrowseAndAcceptedPlayerClients() {
        val config = BundledConfig.default

        assertEquals(UserAgent.ANDROID_VR_CLIENT, config.browseClient)
        assertEquals("1.60.19", UserAgent.versionForClient(config.browseClient))
        assertEquals(UserAgent.ANDROID_CLIENT, config.playerClient)
        assertEquals("20.10.38", UserAgent.versionForClient(config.playerClient))
        assertEquals("uk", config.hl)
        assertEquals("UA", config.gl)
    }
}
