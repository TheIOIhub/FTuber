package com.theioihub.ftuber.data.network

import com.theioihub.ftuber.data.datastore.SettingsDataStore
import kotlinx.coroutines.flow.first

/** Resolves the current public-request context from the settings DataStore. */
fun interface RequestContextProvider {
    suspend fun current(): RequestContext
}

class RequestContextProviderImpl(
    private val settingsDataStore: SettingsDataStore,
) : RequestContextProvider {
    override suspend fun current(): RequestContext =
        settingsDataStore.settings.first().let { settings ->
            RequestContext(
                hl = settings.contentLanguage.toHl(),
                gl = settings.contentCountry.toGl(),
                restricted = settings.safeMode,
            )
        }

    /** SYSTEM and UK stay on the shipped Ukrainian default; EN selects English. */
    private fun String.toHl(): String =
        when (trim().uppercase()) {
            "SYSTEM", "UK" -> "uk"
            "EN" -> "en"
            else -> trim().lowercase().ifBlank { "uk" }
        }

    /** gl is an uppercase country code; SYSTEM uses the shipped UA default. */
    private fun String.toGl(): String =
        when (val country = trim().uppercase()) {
            "SYSTEM" -> "UA"
            else -> country.ifBlank { "UA" }
        }
}
