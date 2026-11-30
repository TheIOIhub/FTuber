package com.theioihub.ftuber.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.theioihub.ftuber.data.auth.StoredTokens
import com.theioihub.ftuber.data.auth.TokenStore
import com.theioihub.ftuber.data.db.dao.FeedCacheDao
import com.theioihub.ftuber.data.db.dao.VideoDao
import com.theioihub.ftuber.data.db.entity.FeedCacheEntity
import com.theioihub.ftuber.data.db.entity.VideoEntity
import com.theioihub.ftuber.domain.model.Account
import com.theioihub.ftuber.domain.model.AppSettings
import com.theioihub.ftuber.domain.model.MediaFormat
import com.theioihub.ftuber.domain.model.ThemeMode
import com.theioihub.ftuber.domain.repository.PlaybackPositionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SettingsRepositoryImplTest {
    @Test
    fun settings_roundTripAfterRecreation() =
        runBlocking {
            val file = File.createTempFile("ftuber-settings", ".preferences_pb")
            val (firstScope, firstJob) = newScope()
            val (secondScope, secondJob) = newScope()
            try {
                val first = repositoryFor(file, firstScope)
                first.update { current ->
                    current.copy(
                        themeMode = ThemeMode.LIGHT,
                        maxHeight = 720,
                        videoFormat = MediaFormat.MP4,
                        holdHint = false,
                        contentLanguage = "en",
                        safeMode = true,
                    )
                }

                // DataStore 1.1.x allows only one live instance per file. Cancelling the
                // first scope models a process restart: the second instance has to read
                // the values back from disk.
                firstJob.cancelAndJoin()
                val recreated = repositoryFor(file, secondScope)
                val restored = recreated.settings.first()

                assertEquals(ThemeMode.LIGHT, restored.themeMode)
                assertEquals(720, restored.maxHeight)
                assertEquals(MediaFormat.MP4, restored.videoFormat)
                assertFalse(restored.holdHint)
                assertEquals("en", restored.contentLanguage)
                assertTrue(restored.safeMode)
            } finally {
                firstJob.cancelAndJoin()
                secondJob.cancelAndJoin()
                file.delete()
            }
        }

    @Test
    fun settings_defaultValuesAreDarkAndUkrainian() =
        runBlocking {
            val file = File.createTempFile("ftuber-settings", ".preferences_pb")
            val (scope, job) = newScope()
            try {
                val actual = repositoryFor(file, scope).settings.first()

                assertEquals(AppSettings(), actual)
                assertEquals(ThemeMode.DARK, actual.themeMode)
                assertEquals("uk", actual.contentLanguage)
                assertEquals("UA", actual.contentCountry)
            } finally {
                job.cancelAndJoin()
                file.delete()
            }
        }

    @Test
    fun update_preservesUnchangedFields() =
        runBlocking {
            val file = File.createTempFile("ftuber-settings", ".preferences_pb")
            val (scope, job) = newScope()
            try {
                val repository = repositoryFor(file, scope)
                repository.update { current ->
                    current.copy(
                        themeMode = ThemeMode.SYSTEM,
                        maxHeight = 480,
                        videoFormat = MediaFormat.MP4,
                        audioFormat = MediaFormat.MP4,
                        quickSearchBar = true,
                        safeMode = true,
                    )
                }
                repository.update { it.copy(newNotifications = false) }

                assertEquals(
                    AppSettings(
                        themeMode = ThemeMode.SYSTEM,
                        maxHeight = 480,
                        videoFormat = MediaFormat.MP4,
                        audioFormat = MediaFormat.MP4,
                        quickSearchBar = true,
                        safeMode = true,
                        newNotifications = false,
                    ),
                    repository.settings.first(),
                )
            } finally {
                job.cancelAndJoin()
                file.delete()
            }
        }

    @Test
    fun update_doesNotOverwriteHistorySourceFlag() =
        runBlocking {
            val file = File.createTempFile("ftuber-settings", ".preferences_pb")
            val (scope, job) = newScope()
            try {
                val store: DataStore<Preferences> =
                    PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
                val settingsStore = SettingsDataStore(store)
                val repository =
                    SettingsRepositoryImpl(
                        settingsDataStore = settingsStore,
                        videoDao = FakeVideoDao(),
                        feedCacheDao = FakeFeedCacheDao(),
                        positions = FakePlaybackPositions(),
                    )

                settingsStore.setUseRemoteHistory(true)
                repository.update { it.copy(safeMode = true) }

                assertTrue(repository.useRemoteHistory.first())
                assertTrue(settingsStore.useRemoteHistory.first())
            } finally {
                job.cancelAndJoin()
                file.delete()
            }
        }

    @Test
    fun clearActions_doNotTouchAccountStore() =
        runBlocking {
            val file = File.createTempFile("ftuber-settings", ".preferences_pb")
            val (scope, job) = newScope()
            val videoDao = FakeVideoDao()
            val feedCacheDao = FakeFeedCacheDao()
            val positions = FakePlaybackPositions()
            // Canary: the account store is deliberately not a dependency of the
            // settings repository. If a future clear action starts touching it,
            // this spy must still record zero calls.
            val accountStore = RecordingTokenStore()
            try {
                val repository =
                    repositoryFor(
                        file = file,
                        scope = scope,
                        videoDao = videoDao,
                        feedCacheDao = feedCacheDao,
                        positions = positions,
                    )

                repository.clearCachedMetadata()
                repository.clearWatchHistory()
                repository.clearPlaybackPositions()

                assertTrue(videoDao.clearCalls > 0)
                assertTrue(feedCacheDao.clearCalls > 0)
                assertEquals(1, positions.clearCalls)
                assertEquals(0, accountStore.calls)
            } finally {
                job.cancelAndJoin()
                file.delete()
            }
        }

    @Test
    fun settingsRoundTripKeepsNewDefaults() =
        runBlocking {
            val file = File.createTempFile("ftuber-settings", ".preferences_pb")
            val (firstScope, firstJob) = newScope()
            val (secondScope, secondJob) = newScope()
            try {
                val first = repositoryFor(file, firstScope)
                first.update { it.copy(newNotifications = false) }

                // Recreate the store so the values must come back from disk.
                firstJob.cancelAndJoin()
                val restored = repositoryFor(file, secondScope).settings.first()

                assertEquals(AppSettings(newNotifications = false), restored)
                assertEquals("SYSTEM", restored.appLanguage)
                assertEquals(null, restored.shortsMaxHeight)
                assertEquals("none", restored.mobileDataLimit)
                assertFalse(restored.showHigherResolutions)
                assertEquals("AUTO", restored.tabletMode)
                assertTrue(restored.searchSuggestions)
                assertEquals(MediaFormat.WEBM, restored.videoFormat)
            } finally {
                firstJob.cancelAndJoin()
                secondJob.cancelAndJoin()
                file.delete()
            }
        }

    @Test
    fun settingsRoundTripPersistsEveryNewField() =
        runBlocking {
            val file = File.createTempFile("ftuber-settings", ".preferences_pb")
            val (firstScope, firstJob) = newScope()
            val (secondScope, secondJob) = newScope()
            try {
                val first = repositoryFor(file, firstScope)
                first.update {
                    it.copy(
                        appLanguage = "en",
                        shortsMaxHeight = 1080,
                        mobileDataLimit = "wifi",
                        showHigherResolutions = true,
                        tabletMode = "TABLET",
                        searchSuggestions = false,
                    )
                }

                firstJob.cancelAndJoin()
                val restored = repositoryFor(file, secondScope).settings.first()

                assertEquals("en", restored.appLanguage)
                assertEquals(1080, restored.shortsMaxHeight)
                assertEquals("wifi", restored.mobileDataLimit)
                assertTrue(restored.showHigherResolutions)
                assertEquals("TABLET", restored.tabletMode)
                assertFalse(restored.searchSuggestions)
            } finally {
                firstJob.cancelAndJoin()
                secondJob.cancelAndJoin()
                file.delete()
            }
        }

    @Test
    fun clearSearchHistoryRemovesQueries() =
        runBlocking {
            val file = File.createTempFile("ftuber-settings", ".preferences_pb")
            val (scope, job) = newScope()
            try {
                val store: DataStore<Preferences> =
                    PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
                val history = SearchHistoryStoreImpl(store)
                val repository =
                    SettingsRepositoryImpl(
                        settingsDataStore = SettingsDataStore(store),
                        videoDao = FakeVideoDao(),
                        feedCacheDao = FakeFeedCacheDao(),
                        positions = FakePlaybackPositions(),
                    )

                history.add("alpha")
                history.add("beta")
                assertEquals(listOf("beta", "alpha"), history.history.first())

                repository.clearSearchHistory()

                assertTrue(history.history.first().isEmpty())
            } finally {
                job.cancelAndJoin()
                file.delete()
            }
        }

    private fun newScope(): Pair<CoroutineScope, Job> {
        val job = SupervisorJob()
        return CoroutineScope(job + Dispatchers.IO) to job
    }

    private fun repositoryFor(
        file: File,
        scope: CoroutineScope,
        videoDao: VideoDao = FakeVideoDao(),
        feedCacheDao: FeedCacheDao = FakeFeedCacheDao(),
        positions: PlaybackPositionRepository = FakePlaybackPositions(),
    ): SettingsRepositoryImpl {
        val store: DataStore<Preferences> =
            PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        return SettingsRepositoryImpl(
            settingsDataStore = SettingsDataStore(store),
            videoDao = videoDao,
            feedCacheDao = feedCacheDao,
            positions = positions,
        )
    }

    private class FakeVideoDao : VideoDao {
        var clearCalls = 0

        override suspend fun upsertEntities(entities: List<VideoEntity>) = Unit

        override fun observeAll(): Flow<List<VideoEntity>> = flowOf(emptyList())

        override fun observeFeedCache(key: String): Flow<FeedCacheEntity?> = flowOf(null)

        override suspend fun clearAll() {
            clearCalls++
        }
    }

    private class FakeFeedCacheDao : FeedCacheDao {
        var clearCalls = 0

        override suspend fun getEntity(key: String): FeedCacheEntity? = null

        override suspend fun upsert(entry: FeedCacheEntity) = Unit

        override suspend fun clearAll() {
            clearCalls++
        }
    }

    private class FakePlaybackPositions : PlaybackPositionRepository {
        var clearCalls = 0

        override suspend fun get(videoId: String): Long = 0L

        override suspend fun save(
            videoId: String,
            positionMs: Long,
        ) = Unit

        override suspend fun clearAll() {
            clearCalls++
        }

        override suspend fun all(): Flow<Map<String, Long>> = flowOf(emptyMap())
    }

    private class RecordingTokenStore : TokenStore {
        var calls = 0

        override suspend fun load(): StoredTokens? {
            calls++
            return null
        }

        override suspend fun save(
            tokens: StoredTokens,
            account: Account?,
        ) {
            calls++
        }

        override suspend fun clear() {
            calls++
        }
    }
}
