package com.theioihub.ftuber.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Ids and fetch metadata only — signed stream URLs are never stored here. */
@Entity(tableName = "feed_cache")
data class FeedCacheEntity(
    @PrimaryKey val key: String,
    val ids: List<String>,
    val fetchedAt: Long,
)

data class CachedFeed(
    val ids: List<String>,
    val fetchedAt: Long,
)
