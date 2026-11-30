package com.theioihub.ftuber.domain.model

data class Comment(
    val id: String = "",
    val author: String = "",
    val authorAvatarUrl: String = "",
    val text: String = "",
    val publishedText: String = "",
    val likeCountText: String = "",
    val replyCount: Int = 0,
    /** Read token for fetching the reply thread; never used as a write param. */
    val replyContinuation: String? = null,
    /** Action token for the create-comment-reply endpoint. */
    val createReplyParams: String? = null,
)
