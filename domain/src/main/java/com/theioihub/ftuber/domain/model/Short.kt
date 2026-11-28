package com.theioihub.ftuber.domain.model

data class Short(
    val id: String,
    val title: String,
    val channelName: String,
    val thumbnailUrl: String,
    val durationMillis: Long,
)
