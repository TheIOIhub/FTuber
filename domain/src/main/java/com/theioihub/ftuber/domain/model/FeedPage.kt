package com.theioihub.ftuber.domain.model

data class FeedPage(
    val items: List<Video>,
    val continuation: String?,
)
