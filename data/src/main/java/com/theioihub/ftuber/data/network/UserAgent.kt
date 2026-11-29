package com.theioihub.ftuber.data.network

import java.util.Locale

object UserAgent {
    const val ANDROID_CLIENT = "ANDROID"
    const val ANDROID_VR_CLIENT = "ANDROID_VR"
    const val IOS_CLIENT = "IOS"
    const val TV_CLIENT = "TVHTML5"

    const val ANDROID_CLIENT_VERSION = "20.10.38"
    const val ANDROID_VR_CLIENT_VERSION = "1.60.19"
    const val IOS_CLIENT_VERSION = "20.10.4"

    // Public TV HTML5 client version (YouTube.js constants), paired with the TV UA below.
    const val TV_CLIENT_VERSION = "7.20260311.12.00"

    private const val ANDROID_USER_AGENT =
        "com.google.android.youtube/$ANDROID_CLIENT_VERSION (Linux; U; Android 12; uk-UA; Mobile) gzip"
    private const val ANDROID_VR_USER_AGENT =
        "com.google.android.apps.youtube.vr.oculus/$ANDROID_VR_CLIENT_VERSION (Linux; U; Android 12; uk-UA; Mobile) gzip"
    private const val IOS_USER_AGENT =
        "com.google.ios.youtube/$IOS_CLIENT_VERSION (iPhone16,2; U; CPU iOS 18_3 like Mac OS X; uk_UA)"
    private const val TV_USER_AGENT = "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version"

    fun versionForClient(clientName: String): String =
        when (normalize(clientName)) {
            ANDROID_VR_CLIENT -> ANDROID_VR_CLIENT_VERSION
            IOS_CLIENT -> IOS_CLIENT_VERSION
            TV_CLIENT -> TV_CLIENT_VERSION
            else -> ANDROID_CLIENT_VERSION
        }

    fun forClient(clientName: String): String =
        when (normalize(clientName)) {
            ANDROID_VR_CLIENT -> ANDROID_VR_USER_AGENT
            IOS_CLIENT -> IOS_USER_AGENT
            TV_CLIENT -> TV_USER_AGENT
            else -> ANDROID_USER_AGENT
        }

    private fun normalize(clientName: String): String = clientName.trim().uppercase(Locale.ROOT)
}
