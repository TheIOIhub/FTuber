package com.theioihub.ftuber.data.di

import com.theioihub.ftuber.data.network.BundledConfig
import com.theioihub.ftuber.data.network.InnerTubeClient
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient()

    @Provides
    @Singleton
    fun provideInnerTubeClient(http: OkHttpClient): InnerTubeClient = InnerTubeClient(http, BundledConfig.default)
}
