package com.theioihub.ftuber.domain.model

data class CommentsPage(
    val items: List<Comment> = emptyList(),
    val continuation: String? = null,
)
