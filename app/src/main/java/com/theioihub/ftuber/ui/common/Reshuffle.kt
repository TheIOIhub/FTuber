package com.theioihub.ftuber.ui.common

/**
 * Deterministic first-page reshuffle for feed refreshes. Rotates the list by
 * `generation % size`, so every item appears exactly once and the same
 * generation always yields the same order. Empty and single-item feeds are
 * returned unchanged; no random source or placeholder is involved.
 */
fun <T> reshuffleForRefresh(
    items: List<T>,
    generation: Int,
): List<T> {
    if (items.size < 2) return items
    val shift = generation % items.size
    return items.drop(shift) + items.take(shift)
}
