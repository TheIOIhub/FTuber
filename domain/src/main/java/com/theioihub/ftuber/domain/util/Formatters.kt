package com.theioihub.ftuber.domain.util

import com.theioihub.ftuber.domain.model.AudioTrack
import java.text.NumberFormat
import java.util.Locale

object Formatters {
    private val ukrainianLocale = Locale("uk")
    private const val UNKNOWN_TRACK_LABEL = "Невідома доріжка"
    private val languageNames =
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

    fun audioTrackLabel(track: AudioTrack): String {
        val label = track.label?.takeIf { it.isNotBlank() }
        if (label != null) return label

        val languageCode =
            track.languageCode
                ?.trim()
                ?.lowercase(ukrainianLocale)
                ?.substringBefore('-')
        return languageNames[languageCode] ?: UNKNOWN_TRACK_LABEL
    }
}
