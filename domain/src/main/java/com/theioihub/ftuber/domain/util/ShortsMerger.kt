package com.theioihub.ftuber.domain.util

import com.theioihub.ftuber.domain.model.Short
import com.theioihub.ftuber.domain.model.ShortsPage

/**
 * Appends a continuation page to the clips already shown, dropping ids that are
 * already present. The order of both lists is preserved so the pager never
 * reshuffles clips a user has already seen.
 */
object ShortsMerger {
    fun merge(
        current: List<Short>,
        next: ShortsPage,
    ): List<Short> {
        val seen = current.mapTo(mutableSetOf()) { it.id }
        return current + next.items.filter { seen.add(it.id) }
    }
}
