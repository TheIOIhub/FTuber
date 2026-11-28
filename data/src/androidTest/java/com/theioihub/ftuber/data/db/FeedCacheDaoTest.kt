package com.theioihub.ftuber.data.db

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.theioihub.ftuber.domain.model.Video
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FeedCacheDaoTest {
    private lateinit var database: FTuberDatabase

    @Before
    fun createDatabase() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database =
            Room
                .inMemoryDatabaseBuilder(context, FTuberDatabase::class.java)
                .allowMainThreadQueries()
                .build()
    }

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun feedCache_returnsStoredIds() =
        runBlocking {
            val key = "home:FOR_YOU"
            val dao = database.feedCacheDao()

            dao.put(key, listOf("a", "b"), 0L)

            val cached = dao.get(key)
            assertNotNull(cached)
            assertEquals(listOf("a", "b"), cached!!.ids)
            assertEquals(0L, cached.fetchedAt)
        }

    @Test
    fun videoDao_observeByKey_emitsCachedVideosImmediately() =
        runBlocking {
            val key = "home:FOR_YOU"
            val video =
                Video(
                    id = "a",
                    title = "Відео",
                    channelId = "channel",
                    channelName = "Канал",
                    channelAvatarUrl = "https://example.invalid/avatar.jpg",
                    durationMillis = 61_000L,
                    viewCountText = "1",
                    publishedText = "сьогодні",
                    isLive = false,
                    thumbnailUrl = "https://example.invalid/thumb.jpg",
                )
            database.videoDao().upsertAll(listOf(video))
            database.feedCacheDao().put(key, listOf(video.id), 0L)

            assertEquals(listOf(video), database.videoDao().observeByKey(key).first())
        }
}
