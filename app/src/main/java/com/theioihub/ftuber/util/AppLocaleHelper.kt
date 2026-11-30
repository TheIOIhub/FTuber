package com.theioihub.ftuber.util

import android.annotation.SuppressLint
import android.app.LocaleManager
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

private const val LANGUAGE_PREFERENCES = "app_locale"
private const val LANGUAGE_KEY = "language"

/** Pure mapping: unsupported values keep the device locale, so null is never returned. */
internal fun localeFor(
    language: String,
    deviceLocale: Locale = Locale.getDefault(),
): Locale =
    when (language) {
        "uk" -> Locale("uk", "UA")
        "en" -> Locale("en")
        else -> deviceLocale
    }

/**
 * Pure shell decision. The persisted tablet modes are AUTO / PHONE / TABLET;
 * ON and OFF are accepted as their plain boolean aliases.
 */
internal fun shouldUseWideLayout(
    tabletMode: String,
    isWideScreen: Boolean,
): Boolean =
    when (tabletMode.uppercase(Locale.ROOT)) {
        "TABLET", "ON" -> true
        "PHONE", "OFF" -> false
        else -> isWideScreen
    }

/**
 * Applies the persisted app language to a context before resources are inflated.
 *
 * A small SharedPreferences mirror holds the last applied setting because
 * attachBaseContext runs before Hilt injects SettingsRepository; DataStore stays
 * the single source of truth and MainActivity updates this mirror on change.
 */
class AppLocaleHelper(private val context: Context) {
    fun apply(language: String): Context {
        val explicit = language in EXPLICIT_LANGUAGES
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            applyAppLocales(explicit, language)
        }
        val configuration = Configuration(context.resources.configuration)
        val locales = if (explicit) LocaleList(localeFor(language)) else LocaleList.getDefault()
        configuration.setLocales(locales)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            @Suppress("DEPRECATION")
            configuration.locale = locales[0]
            @Suppress("DEPRECATION")
            context.resources.updateConfiguration(configuration, context.resources.displayMetrics)
        }
        return context.createConfigurationContext(configuration)
    }

    @SuppressLint("NewApi")
    private fun applyAppLocales(
        explicit: Boolean,
        language: String,
    ) {
        val locales = if (explicit) LocaleList(localeFor(language)) else LocaleList.getEmptyLocaleList()
        context.getSystemService(LocaleManager::class.java)?.setApplicationLocales(locales)
    }

    companion object {
        const val SYSTEM = "SYSTEM"
        private val EXPLICIT_LANGUAGES = setOf("uk", "en")

        fun storedLanguage(context: Context): String = preferences(context).getString(LANGUAGE_KEY, SYSTEM) ?: SYSTEM

        fun storeLanguage(
            context: Context,
            language: String,
        ) {
            preferences(context).edit().putString(LANGUAGE_KEY, language).apply()
        }

        private fun preferences(context: Context): SharedPreferences =
            context.applicationContext.getSharedPreferences(LANGUAGE_PREFERENCES, Context.MODE_PRIVATE)
    }
}
