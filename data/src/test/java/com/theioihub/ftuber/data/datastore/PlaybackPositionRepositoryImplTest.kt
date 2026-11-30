package com.theioihub.ftuber.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class PlaybackPositionRepositoryImplTest {
    @Test
    fun playbackPosition_survivesRecreation() =
        runBlocking {
            val file = File.createTempFile("ftuber-positions", ".preferences_pb")
            val (firstScope, firstJob) = newScope()
            val (secondScope, secondJob) = newScope()
            try {
                val first = repositoryFor(file, firstScope)
                first.save("id", 42_000L)

                // DataStore 1.1.x forbids two live instances on one file. Waiting for
                // the first scope's completion models a process restart: its in-memory
                // state is gone, so the second instance must read the value from disk.
                firstJob.cancelAndJoin()
                val recreated = repositoryFor(file, secondScope)
                assertEquals(42_000L, recreated.get("id"))
            } finally {
                firstJob.cancelAndJoin()
                secondJob.cancelAndJoin()
                file.delete()
            }
        }

    @Test
    fun get_returnsZeroForUnknownVideo() =
        runBlocking {
            val file = File.createTempFile("ftuber-positions", ".preferences_pb")
            val (scope, job) = newScope()
            try {
                assertEquals(0L, repositoryFor(file, scope).get("never-played"))
            } finally {
                job.cancelAndJoin()
                file.delete()
            }
        }

    @Test
    fun save_overwritesPreviousPosition() =
        runBlocking {
            val file = File.createTempFile("ftuber-positions", ".preferences_pb")
            val (scope, job) = newScope()
            try {
                val repository = repositoryFor(file, scope)
                repository.save("id", 1_000L)
                repository.save("id", 9_000L)
                assertEquals(9_000L, repository.get("id"))
            } finally {
                job.cancelAndJoin()
                file.delete()
            }
        }

    @Test
    fun all_returnsEverySavedPosition() =
        runBlocking {
            val file = File.createTempFile("ftuber-positions", ".preferences_pb")
            val (scope, job) = newScope()
            try {
                val repository = repositoryFor(file, scope)
                repository.save("first", 1_000L)
                repository.save("second", 2_000L)

                assertEquals(
                    mapOf("first" to 1_000L, "second" to 2_000L),
                    repository.all().first(),
                )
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
    ): PlaybackPositionRepositoryImpl {
        val store: DataStore<Preferences> =
            PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        return PlaybackPositionRepositoryImpl(store)
    }
}
