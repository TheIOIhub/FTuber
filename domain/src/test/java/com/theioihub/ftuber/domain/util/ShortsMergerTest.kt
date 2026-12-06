package com.theioihub.ftuber.domain.util

import com.theioihub.ftuber.domain.model.Short
import com.theioihub.ftuber.domain.model.ShortsPage
import org.junit.Assert.assertEquals
import org.junit.Test

class ShortsMergerTest {
    @Test
    fun mergeShortsPages_dedupesById() {
        val current = listOf(short("a"), short("b"))
        val next = ShortsPage(listOf(short("b"), short("c"), short("d")), null)

        val merged = ShortsMerger.merge(current, next)

        assertEquals(listOf(short("a"), short("b"), short("c"), short("d")), merged)
    }

    @Test
    fun mergeShortsPages_keepsOrder() {
        val current = listOf(short("b"), short("a"))
        val next = ShortsPage(listOf(short("c"), short("b"), short("d")), "next")

        val merged = ShortsMerger.merge(current, next)

        assertEquals(listOf(short("b"), short("a"), short("c"), short("d")), merged)
    }

    @Test
    fun mergeShortsPages_handlesEmptyPage() {
        val current = listOf(short("a"))
        val next = ShortsPage(emptyList(), null)

        assertEquals(current, ShortsMerger.merge(current, next))
        assertEquals(emptyList<Short>(), ShortsMerger.merge(emptyList(), next))
    }

    @Test
    fun mergeShortsPages_spreadsSameChannelWhenPossible() {
        val current = listOf(short("a", "ch1"))
        val next =
            ShortsPage(
                listOf(short("b", "ch1"), short("c", "ch2"), short("d", "ch1")),
                null,
            )

        val merged = ShortsMerger.merge(current, next)

        assertEquals(listOf("a", "c", "b", "d"), merged.map { it.id })
    }

    private fun short(
        id: String,
        channelName: String = "Channel-$id",
    ) =
        Short(
            id = id,
            title = "Title-$id",
            channelName = channelName,
            thumbnailUrl = "https://example.test/$id.jpg",
            durationMillis = 15_000L,
        )
}
