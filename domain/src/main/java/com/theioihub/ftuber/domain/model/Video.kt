package com.theioihub.ftuber.domain.model

data class Video(
    val id: String,
    val title: String,
    val channelId: String,
    val channelName: String,
    val channelAvatarUrl: String,
    val durationMillis: Long,
    val viewCountText: String,
    val publishedText: String,
    val isLive: Boolean,
    val thumbnailUrl: String,
)
