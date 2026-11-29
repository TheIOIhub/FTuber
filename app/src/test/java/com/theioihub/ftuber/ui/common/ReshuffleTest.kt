package com.theioihub.ftuber.ui.common

import org.junit.Assert.assertEquals
import org.junit.Test

class ReshuffleTest {
    @Test
    fun reshuffleForRefresh_rotatesAndKeepsEveryId() {
        val items = listOf("a", "b", "c", "d")

        val rotated = reshuffleForRefresh(items, 1)

        assertEquals(listOf("b", "c", "d", "a"), rotated)
        assertEquals(items.toSet(), rotated.toSet())
        assertEquals(items.size, rotated.count())

        // Hand-derived generations: zero is identity, two rotates by two.
        assertEquals(items, reshuffleForRefresh(items, 0))
        assertEquals(listOf("c", "d", "a", "b"), reshuffleForRefresh(items, 2))

        // Empty and single-item feeds stay honest — no invented placeholders.
        assertEquals(emptyList<String>(), reshuffleForRefresh(emptyList<String>(), 3))
        assertEquals(listOf("only"), reshuffleForRefresh(listOf("only"), 7))
    }
}
