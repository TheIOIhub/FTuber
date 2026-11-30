package com.theioihub.ftuber.domain.model

/** Signed-out baseline plus the action params needed for signed-in reactions. */
data class ShortEngagement(
    val likeCountText: String = "",
    val commentCountText: String = "",
    val liked: Boolean = false,
    val disliked: Boolean = false,
    val subscribed: Boolean = false,
    val likeParams: String = "",
    val removeLikeParams: String = "",
    val dislikeParams: String = "",
    val commentParams: String = "",
    val subscribeParams: String = "",
    val unsubscribeParams: String = "",
    val channelId: String = "",
    val channelAvatarUrl: String = "",
)
