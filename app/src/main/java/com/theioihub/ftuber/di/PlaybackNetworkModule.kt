package com.theioihub.ftuber.di

import android.content.Context
import android.net.ConnectivityManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton

/** Distinguishes the metered-network predicate from any other `() -> Boolean`. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class NetworkMetered

/**
 * Playback reads the live network state through a provider so ViewModels stay
 * JVM-testable: tests inject `{ true }` / `{ false }`, production asks
 * [ConnectivityManager.isActiveNetworkMetered] on every cap computation.
 */
@Module
@InstallIn(SingletonComponent::class)
object PlaybackNetworkModule {
    @Provides
    @Singleton
    @NetworkMetered
    fun provideNetworkMetered(
        @ApplicationContext context: Context,
    ): () -> Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        return {
            manager != null &&
                runCatching { manager.isActiveNetworkMetered }.getOrDefault(false)
        }
    }
}
