package com.theioihub.ftuber.data.parser

import com.theioihub.ftuber.domain.model.ShortEngagement
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EngagementParserTest {
    @Test
    fun parseEngagement_readsShortsReelLikeCountAndParams() {
        val engagement = RendererParser.parseEngagement(fixture("engagement_player.json"))

        assertEquals("53 тис.", engagement.likeCountText)
        assertEquals("LIKE_PARAMS", engagement.likeParams)
        assertEquals("REMOVE_LIKE_PARAMS", engagement.removeLikeParams)
        assertEquals("12", engagement.commentCountText)
        assertEquals("SUBSCRIBE_PARAMS", engagement.subscribeParams)
        assertEquals("UNSUBSCRIBE_PARAMS", engagement.unsubscribeParams)
        assertEquals("UC_REEL", engagement.channelId)
        assertEquals("https://i.ytimg.test/UC_REEL/avatar.jpg", engagement.channelAvatarUrl)
        assertFalse(engagement.subscribed)
    }

    @Test
    fun parseEngagement_readsNextLikeStateAndCommentParams() {
        val engagement = RendererParser.parseEngagement(JSONObject(), fixture("engagement_next.json"))

        assertTrue(engagement.liked)
        assertFalse(engagement.disliked)
        assertEquals("54 тис.", engagement.likeCountText)
        assertEquals("8", engagement.commentCountText)
        assertEquals("DISLIKE_PARAMS", engagement.dislikeParams)
        assertEquals("COMMENT_PARAMS", engagement.commentParams)
    }

    @Test
    fun parseEngagement_readsLegacySubscribeAndUnsubscribeEndpoints() {
        val player =
            JSONObject(
                """
                {
                  "subscribeButtonRenderer": {
                    "subscribeButtonRenderer": {
                      "onSubscribeEndpoints": [
                        { "subscribeEndpoint": { "params": "LEGACY_SUBSCRIBE_PARAMS" } }
                      ],
                      "onUnsubscribeEndpoints": [
                        {
                          "signalServiceEndpoint": {
                            "actions": [
                              {
                                "openPopupAction": {
                                  "popup": {
                                    "confirmDialogRenderer": {
                                      "confirmButton": {
                                        "serviceEndpoint": {
                                          "unsubscribeEndpoint": { "params": "LEGACY_UNSUBSCRIBE_PARAMS" }
                                        }
                                      }
                                    }
                                  }
                                }
                              }
                            ]
                          }
                        }
                      ]
                    }
                  }
                }
                """.trimIndent(),
            )

        val engagement = RendererParser.parseEngagement(player)

        assertEquals("LEGACY_SUBSCRIBE_PARAMS", engagement.subscribeParams)
        assertEquals("LEGACY_UNSUBSCRIBE_PARAMS", engagement.unsubscribeParams)
    }

    @Test
    fun parseEngagement_missingDataReturnsBlankDefaults() {
        assertEquals(ShortEngagement(), RendererParser.parseEngagement(JSONObject()))
        assertEquals(
            ShortEngagement(),
            RendererParser.parseEngagement(
                JSONObject("{\"playerOverlay\": 42, \"reelMetapanelViewModel\": \"broken\"}"),
                JSONObject("{\"contents\": \"broken\"}"),
            ),
        )
    }

    private fun fixture(name: String): JSONObject {
        val resource = requireNotNull(javaClass.getResource("/fixtures/$name")) { "Missing fixture $name" }
        return JSONObject(resource.readText())
    }
}
