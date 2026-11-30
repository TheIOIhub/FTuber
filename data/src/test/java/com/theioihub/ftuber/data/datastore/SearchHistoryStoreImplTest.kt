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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SearchHistoryStoreImplTest {
    @Test
    fun keepsTwentyNewestUniqueQueries() =
        runBlocking {
            val file = File.createTempFile("ftuber-search-history", ".preferences_pb")
            val (scope, job) = newScope()
            try {
                val store: DataStore<Preferences> =
                    PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
                val history = SearchHistoryStoreImpl(store)

                repeat(25) { index -> history.add("query-$index") }

                val actual = history.history.first()
                assertEquals(20, actual.size)
                assertEquals("query-24", actual[0])
                assertEquals("query-5", actual[19])
            } finally {
                job.cancelAndJoin()
                file.delete()
            }
        }

    @Test
    fun clearEmptiesHistory() =
        runBlocking {
            val file = File.createTempFile("ftuber-search-history", ".preferences_pb")
            val (scope, job) = newScope()
            try {
                val store: DataStore<Preferences> =
                    PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
                val history = SearchHistoryStoreImpl(store)

                history.add("first")
                history.add("second")
                assertEquals(2, history.history.first().size)

                history.clear()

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
}
