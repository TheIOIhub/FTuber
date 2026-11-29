package com.theioihub.ftuber.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.theioihub.ftuber.data.db.entity.CachedFeed
import com.theioihub.ftuber.data.db.entity.FeedCacheEntity

@Dao
interface FeedCacheDao {
    @Query("SELECT * FROM feed_cache WHERE `key` = :key")
    suspend fun getEntity(key: String): FeedCacheEntity?

    @Upsert
    suspend fun upsert(entry: FeedCacheEntity)

    @Query("DELETE FROM feed_cache")
    suspend fun clearAll()

    suspend fun get(key: String): CachedFeed? = getEntity(key)?.let { CachedFeed(it.ids, it.fetchedAt) }

    suspend fun put(
        key: String,
        ids: List<String>,
        fetchedAt: Long,
    ) {
        upsert(FeedCacheEntity(key, ids, fetchedAt))
    }
}
