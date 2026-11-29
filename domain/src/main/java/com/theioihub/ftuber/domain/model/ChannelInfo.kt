package com.theioihub.ftuber.domain.model

/** Public channel header. Nullable text means the payload did not provide it. */
data class ChannelInfo(
    val id: String,
    val name: String,
    val subscriberCountText: String?,
    val description: String?,
    val avatarUrl: String?,
)
