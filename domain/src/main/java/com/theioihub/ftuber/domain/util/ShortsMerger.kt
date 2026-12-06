package com.theioihub.ftuber.domain.util

import com.theioihub.ftuber.domain.model.Short
import com.theioihub.ftuber.domain.model.ShortsPage

/**
 * Appends a continuation page to the clips already shown, dropping ids that are
 * already present. Preserves relative order while applying a soft same-channel
 * spread so the feed feels less repetitive.
 */
object ShortsMerger {
    fun merge(
        current: List<Short>,
        next: ShortsPage,
    ): List<Short> {
        val seen = current.mapTo(mutableSetOf()) { it.id }
        val fresh = next.items.filter { seen.add(it.id) }
        return current + spreadChannels(fresh, lastChannel = current.lastOrNull()?.channelName)
    }

    private fun spreadChannels(
        items: List<Short>,
        lastChannel: String?,
    ): List<Short> {
        if (items.size < 2) return items
        val pending = items.toMutableList()
        val result = ArrayList<Short>(items.size)
        var previousChannel = lastChannel
        while (pending.isNotEmpty()) {
            val idx =
                pending.indexOfFirst { it.channelName != previousChannel }
                    .takeIf { it >= 0 }
                    ?: 0
            val item = pending.removeAt(idx)
            result += item
            previousChannel = item.channelName
        }
        return result
    }
}
