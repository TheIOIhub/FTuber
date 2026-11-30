package com.theioihub.ftuber.data.network

data class ClientConfig(
    val browseClient: String,
    val playerClient: String,
    val hl: String = "uk",
    val gl: String = "UA",
)

object BundledConfig {
    // Public InnerTube key bundled with the client; never logged or persisted as a credential.
    const val INNERTUBE_API_KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"

    val default: ClientConfig =
        ClientConfig(
            browseClient = UserAgent.ANDROID_VR_CLIENT,
            playerClient = UserAgent.ANDROID_CLIENT,
        )
}
