package com.theioihub.ftuber.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.theioihub.ftuber.data.db.entity.FeedCacheEntity
import com.theioihub.ftuber.data.db.entity.VideoEntity
import com.theioihub.ftuber.domain.model.Video
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

@Dao
interface VideoDao {
    @Upsert
    suspend fun upsertEntities(entities: List<VideoEntity>)

    @Query("SELECT * FROM videos")
    fun observeAll(): Flow<List<VideoEntity>>

    @Query("SELECT * FROM feed_cache WHERE `key` = :key")
    fun observeFeedCache(key: String): Flow<FeedCacheEntity?>

    @Query("DELETE FROM videos")
    suspend fun clearAll()

    suspend fun upsertAll(videos: List<Video>) {
        upsertEntities(videos.map(VideoEntity::from))
    }

    /** Emits the cached feed immediately and re-emits whenever either table changes. */
    fun observeByKey(key: String): Flow<List<Video>> =
        combine(observeFeedCache(key), observeAll()) { entry, videos ->
            val byId = videos.associateBy { it.id }
            entry?.ids.orEmpty().mapNotNull { byId[it] }.map { it.toDomain() }
        }
}
