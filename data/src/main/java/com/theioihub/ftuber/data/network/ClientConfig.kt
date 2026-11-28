package com.theioihub.ftuber.data.network

data class ClientConfig(
    val browseClient: String,
    val playerClient: String,
    val hl: String = "uk",
    val gl: String = "UA",
)

object BundledConfig {
    val default: ClientConfig =
        ClientConfig(
            browseClient = UserAgent.ANDROID_VR_CLIENT,
            playerClient = UserAgent.ANDROID_VR_CLIENT,
        )
}
