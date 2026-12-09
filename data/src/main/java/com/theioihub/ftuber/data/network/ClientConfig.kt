package com.theioihub.ftuber.data.network

import com.theioihub.ftuber.data.BuildConfig

data class ClientConfig(
    val browseClient: String,
    val playerClient: String,
    val hl: String = "uk",
    val gl: String = "UA",
)

object BundledConfig {
    // Public InnerTube key supplied via local.properties / env / Gradle property.
    // It is never logged or persisted as a credential.
    val innertubeApiKey: String = BuildConfig.INNERTUBE_API_KEY

    val default: ClientConfig =
        ClientConfig(
            browseClient = UserAgent.ANDROID_VR_CLIENT,
            playerClient = UserAgent.ANDROID_CLIENT,
        )
}
