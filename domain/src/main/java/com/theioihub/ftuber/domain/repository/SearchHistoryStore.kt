package com.theioihub.ftuber.domain.repository

import kotlinx.coroutines.flow.Flow

interface SearchHistoryStore {
    val history: Flow<List<String>>

    suspend fun add(query: String)

    suspend fun clear()
}
