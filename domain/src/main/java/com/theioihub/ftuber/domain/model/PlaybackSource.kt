package com.theioihub.ftuber.domain.model

sealed interface PlaybackSource {
    data class Progressive(
        val url: String,
        val mimeType: String,
        val height: Int,
    ) : PlaybackSource

    data class Merged(
        val videoUrl: String,
        val audioTracks: List<AudioTrack>,
        val height: Int,
    ) : PlaybackSource

    data class Hls(val url: String) : PlaybackSource
}
