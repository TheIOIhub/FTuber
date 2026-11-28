package com.theioihub.ftuber.data.di

import android.content.Context
import androidx.room.Room
import com.theioihub.ftuber.data.db.FTuberDatabase
import com.theioihub.ftuber.data.db.dao.FeedCacheDao
import com.theioihub.ftuber.data.db.dao.VideoDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
    ): FTuberDatabase =
        Room
            .databaseBuilder(context, FTuberDatabase::class.java, DATABASE_NAME)
            .build()

    @Provides
    fun provideVideoDao(database: FTuberDatabase): VideoDao = database.videoDao()

    @Provides
    fun provideFeedCacheDao(database: FTuberDatabase): FeedCacheDao = database.feedCacheDao()

    private const val DATABASE_NAME = "ftuber.db"
}
