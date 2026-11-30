package com.theioihub.ftuber.domain.model

data class Comment(
    val id: String = "",
    val author: String = "",
    val authorAvatarUrl: String = "",
    val text: String = "",
    val publishedText: String = "",
    val likeCountText: String = "",
    val replyCount: Int = 0,
    val replyContinuation: String? = null,
)
