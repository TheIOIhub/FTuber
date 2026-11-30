package com.theioihub.ftuber.domain.model

data class VideoDetails(
    val video: Video,
    val description: String,
    val streams: List<PlaybackSource>,
    val related: List<Video>,
    val ageRestricted: Boolean = false,
    val engagement: ShortEngagement? = null,
)
