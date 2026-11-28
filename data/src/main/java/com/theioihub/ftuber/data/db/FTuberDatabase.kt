package com.theioihub.ftuber.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.theioihub.ftuber.data.db.dao.FeedCacheDao
import com.theioihub.ftuber.data.db.dao.VideoDao
import com.theioihub.ftuber.data.db.entity.FeedCacheEntity
import com.theioihub.ftuber.data.db.entity.VideoEntity
import org.json.JSONArray

@Database(
    entities = [VideoEntity::class, FeedCacheEntity::class],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class FTuberDatabase : RoomDatabase() {
    abstract fun videoDao(): VideoDao

    abstract fun feedCacheDao(): FeedCacheDao
}

class Converters {
    @TypeConverter
    fun idsToJson(ids: List<String>): String = JSONArray(ids).toString()

    @TypeConverter
    fun jsonToIds(json: String): List<String> {
        if (json.isBlank()) return emptyList()
        val array = JSONArray(json)
        return List(array.length()) { array.getString(it) }
    }
}
