package com.theioihub.ftuber.data.parser

import com.theioihub.ftuber.domain.model.CommentsPage
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CommentsParserTest {
    @Test
    fun parseComments_mapsTwoCommentsAndContinuation() {
        val page = RendererParser.parseComments(fixture("comments.json"))

        assertEquals(listOf("c1", "c2"), page.items.map { it.id })
        assertEquals("Alice", page.items.first().author)
        assertEquals("Great video!", page.items.first().text)
        assertEquals("NEXT_COMMENTS", page.continuation)

        // Both renderer shapes fill the remaining fields; missing fields stay blank.
        assertEquals("https://i.ytimg.test/alice.jpg", page.items.first().authorAvatarUrl)
        assertEquals("2 days ago", page.items.first().publishedText)
        assertEquals("5", page.items.first().likeCountText)
        assertEquals(3, page.items.first().replyCount)
        assertEquals("REPLY_C1", page.items.first().replyContinuation)
        assertEquals("Bob", page.items[1].author)
        assertEquals("Nice shorts", page.items[1].text)
        assertEquals("https://i.ytimg.test/bob.jpg", page.items[1].authorAvatarUrl)
        assertEquals(1, page.items[1].replyCount)
        assertEquals(null, page.items[1].replyContinuation)
    }

    @Test
    fun parseComments_replyActionParamsAreDistinctFromReplyContinuation() {
        val first = RendererParser.parseComments(fixture("comments.json")).items.first()

        // The reply button carries a read token (thread continuation) and an
        // action token (create-reply endpoint); they must never be conflated.
        assertEquals("REPLY_C1", first.replyContinuation)
        assertEquals("ACTION_C1", first.createReplyParams)
        assertNotEquals(first.replyContinuation, first.createReplyParams)
    }

    @Test
    fun parseComments_emptyAndDisabled() {
        assertEquals(CommentsPage(emptyList(), null), RendererParser.parseComments(JSONObject()))
        assertEquals(
            CommentsPage(emptyList(), null),
            RendererParser.parseComments(JSONObject("{\"commentsDisabled\": true}")),
        )
    }

    private fun fixture(name: String): JSONObject {
        val resource = requireNotNull(javaClass.getResource("/fixtures/$name")) { "Missing fixture $name" }
        return JSONObject(resource.readText())
    }
}
