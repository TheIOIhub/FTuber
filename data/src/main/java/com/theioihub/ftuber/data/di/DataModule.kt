package com.theioihub.ftuber.data.di

import android.content.Context
import com.theioihub.ftuber.data.auth.AccountRepositoryImpl
import com.theioihub.ftuber.data.auth.EncryptedTokenStore
import com.theioihub.ftuber.data.auth.YouTubeOAuthApi
import com.theioihub.ftuber.data.datastore.PlaybackPositionRepositoryImpl
import com.theioihub.ftuber.data.datastore.SearchHistoryStoreImpl
import com.theioihub.ftuber.data.datastore.SettingsDataStore
import com.theioihub.ftuber.data.datastore.SettingsRepositoryImpl
import com.theioihub.ftuber.data.db.dao.FeedCacheDao
import com.theioihub.ftuber.data.db.dao.VideoDao
import com.theioihub.ftuber.data.network.InnerTubeClient
import com.theioihub.ftuber.data.repository.VideoRepositoryImpl
import com.theioihub.ftuber.domain.repository.AccountRepository
import com.theioihub.ftuber.domain.repository.PlaybackPositionRepository
import com.theioihub.ftuber.domain.repository.SearchHistoryStore
import com.theioihub.ftuber.domain.repository.SettingsRepository
import com.theioihub.ftuber.domain.repository.VideoRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    // VideoRepositoryImpl has no @Inject constructor, so bind it explicitly.
    @Provides
    @Singleton
    fun provideVideoRepository(
        client: InnerTubeClient,
        accounts: AccountRepository,
    ): VideoRepository =
        VideoRepositoryImpl(
            client = client,
            accounts = accounts,
            shortsQueries = VideoRepositoryImpl.DEFAULT_SHORTS_SEARCH_QUERIES.shuffled(),
        )

    @Provides
    @Singleton
    fun providePlaybackPositionRepository(
        @ApplicationContext context: Context,
    ): PlaybackPositionRepository = PlaybackPositionRepositoryImpl(context)

    @Provides
    @Singleton
    fun provideSettingsRepository(
        settings: SettingsDataStore,
        videoDao: VideoDao,
        feedCacheDao: FeedCacheDao,
        positions: PlaybackPositionRepository,
    ): SettingsRepository = SettingsRepositoryImpl(settings, videoDao, feedCacheDao, positions)

    @Provides
    @Singleton
    fun provideSearchHistoryStore(settings: SettingsDataStore): SearchHistoryStore = SearchHistoryStoreImpl(settings.store)

    @Provides
    @Singleton
    fun provideYouTubeOAuthApi(http: OkHttpClient): YouTubeOAuthApi = YouTubeOAuthApi(http)

    @Provides
    @Singleton
    fun provideAccountRepository(
        api: YouTubeOAuthApi,
        @ApplicationContext context: Context,
    ): AccountRepository = AccountRepositoryImpl(api, EncryptedTokenStore(context))
}
