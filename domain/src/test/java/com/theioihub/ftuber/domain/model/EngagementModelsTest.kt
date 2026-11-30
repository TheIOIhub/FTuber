package com.theioihub.ftuber.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class EngagementModelsTest {
    @Test
    fun newEngagementHasBlankAndFalseDefaults() {
        val engagement = ShortEngagement()

        assertEquals("", engagement.likeCountText)
        assertEquals("", engagement.commentCountText)
        assertFalse(engagement.liked)
        assertFalse(engagement.disliked)
        assertFalse(engagement.subscribed)
        assertEquals("", engagement.likeParams)
        assertEquals("", engagement.removeLikeParams)
        assertEquals("", engagement.dislikeParams)
        assertEquals("", engagement.commentParams)
        assertEquals("", engagement.subscribeParams)
        assertEquals("", engagement.unsubscribeParams)
        assertEquals("", engagement.channelId)
        assertEquals("", engagement.channelAvatarUrl)
    }

    @Test
    fun videoDetailsEngagementDefaultsToNull() {
        val details =
            VideoDetails(
                video =
                    Video(
                        id = "v1",
                        title = "Title",
                        channelId = "ch1",
                        channelName = "Channel",
                        channelAvatarUrl = "",
                        durationMillis = 15_000L,
                        viewCountText = "",
                        publishedText = "",
                        isLive = false,
                        thumbnailUrl = "",
                    ),
                description = "",
                streams = emptyList(),
                related = emptyList(),
            )

        assertNull(details.engagement)
    }
}
