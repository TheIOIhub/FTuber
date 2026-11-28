package com.theioihub.ftuber.domain.model

data class ShortsPage(
    val items: List<Short>,
    val continuation: String?,
)
