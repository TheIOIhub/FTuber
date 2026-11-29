package com.theioihub.ftuber.data.auth

/**
 * Public YouTube TV client values bundled at build time. These are NOT user secrets —
 * keep them in this single replaceable file because YouTube rotates the TV `base-js`.
 * User access/refresh tokens must never be stored here or logged.
 */
object TvClientCredentials {
    val clientId = "861556708454-d6dlm3lh05idd8npek18k6be8ba3oc68.apps.googleusercontent.com"
    val clientSecret = "SboVhoG9s0rNafixCSGGKXAT"
    const val SCOPE = "http://gdata.youtube.com https://www.googleapis.com/auth/youtube-paid-content openid email profile"
    const val DEVICE_MODEL = "ytlr::"
    const val USER_AGENT = "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version"
}
