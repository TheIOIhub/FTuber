package com.theioihub.ftuber.di

import com.theioihub.ftuber.data.datastore.HistorySourceStore
import com.theioihub.ftuber.data.datastore.SettingsDataStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Binds the persisted history-source choice used by the account screens. */
@Module
@InstallIn(SingletonComponent::class)
object AccountUiModule {
    @Provides
    @Singleton
    fun provideHistorySourceStore(settings: SettingsDataStore): HistorySourceStore = settings
}
