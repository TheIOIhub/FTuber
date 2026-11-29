package com.theioihub.ftuber.domain.util

import com.theioihub.ftuber.domain.model.AudioTrack
import java.text.NumberFormat
import java.util.Locale

object Formatters {
    private val ukrainianLocale = Locale("uk")
    private const val UNKNOWN_TRACK_LABEL = "Невідома доріжка"
    private val ukrainianLanguageNames =
        mapOf(
            "uk" to "Українська",
            "en" to "Англійська",
            "ru" to "Російська",
            "de" to "Німецька",
            "fr" to "Французька",
            "es" to "Іспанська",
            "it" to "Італійська",
            "pl" to "Польська",
            "tr" to "Турецька",
        )

    fun views(count: Long): String {
        val safeCount = count.coerceAtLeast(0)
        if (safeCount < 1_000) return safeCount.toString()

        val decimal = NumberFormat.getNumberInstance(ukrainianLocale)
        decimal.maximumFractionDigits = 1
        decimal.minimumFractionDigits = 1
        decimal.isGroupingUsed = false

        return when {
            safeCount < 1_000_000 -> "${decimal.format(safeCount / 1_000.0)} тисячі"
            else -> "${decimal.format(safeCount / 1_000_000.0)} млн"
        }
    }

    fun duration(millis: Long): String {
        val totalSeconds = (millis / 1_000).coerceAtLeast(0)
        val hours = totalSeconds / 3_600
        val minutes = (totalSeconds % 3_600) / 60
        val seconds = (totalSeconds % 60).toString().padStart(2, '0')

        return if (hours > 0) {
            "$hours:${minutes.toString().padStart(2, '0')}:$seconds"
        } else {
            "$minutes:$seconds"
        }
    }

    /**
     * Prefers the renderer's own (already localized) track label. The pure-JVM
     * defaults stay Ukrainian for existing domain consumers; Android callers
     * pass a locale-loaded map and unknown label from `:player` resources so an
     * English build never shows hardcoded Ukrainian text.
     */
    fun audioTrackLabel(
        track: AudioTrack,
        languageNames: Map<String, String> = ukrainianLanguageNames,
        unknownLabel: String = UNKNOWN_TRACK_LABEL,
    ): String {
        val label = track.label?.takeIf { it.isNotBlank() }
        if (label != null) return label

        val languageCode =
            track.languageCode
                ?.trim()
                ?.lowercase(ukrainianLocale)
                ?.substringBefore('-')
        return languageNames[languageCode] ?: unknownLabel
    }
}
