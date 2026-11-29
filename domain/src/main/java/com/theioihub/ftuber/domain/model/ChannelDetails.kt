package com.theioihub.ftuber.domain.model

/** A channel header plus its first (or appended) page of uploads. */
data class ChannelDetails(
    val info: ChannelInfo,
    val videos: List<Video>,
    val continuation: String?,
)
