package com.theioihub.ftuber.domain.util

import com.theioihub.ftuber.domain.model.AudioTrack
import org.junit.Assert.assertEquals
import org.junit.Test

class FormattersTest {
    @Test
    fun views_formatsThousandsWithUkrainianDecimalSeparator() {
        assertEquals("3,4 тисячі", Formatters.views(3_400))
    }

    @Test
    fun views_formatsMillions() {
        assertEquals("1,2 млн", Formatters.views(1_200_000))
    }

    @Test
    fun views_leavesSmallCountsUntouched() {
        assertEquals("999", Formatters.views(999))
    }

    @Test
    fun duration_formatsOverAnHour() {
        assertEquals("1:02:01", Formatters.duration(3_721_000))
    }

    @Test
    fun duration_formatsZero() {
        assertEquals("0:00", Formatters.duration(0))
    }

    @Test
    fun duration_clampsNegativeInput() {
        assertEquals("0:00", Formatters.duration(-1))
    }

    @Test
    fun audioTrackLabel_prefersTrackLabel() {
        assertEquals("Коментар", Formatters.audioTrackLabel(track(label = "Коментар")))
    }

    @Test
    fun audioTrackLabel_usesUkrainianLanguageNameForKnownCode() {
        assertEquals("Англійська", Formatters.audioTrackLabel(track(languageCode = "en")))
    }

    @Test
    fun audioTrackLabel_ignoresRegionInLanguageCode() {
        assertEquals("Українська", Formatters.audioTrackLabel(track(languageCode = "uk-UA")))
    }

    @Test
    fun audioTrackLabel_fallsBackForUnknownLanguageCode() {
        assertEquals("Невідома доріжка", Formatters.audioTrackLabel(track(languageCode = "xx")))
    }

    @Test
    fun audioTrackLabel_fallsBackWithoutLanguageOrLabel() {
        assertEquals("Невідома доріжка", Formatters.audioTrackLabel(track()))
    }

    @Test
    fun audioTrackLabel_usesCallerSuppliedLocaleNamesWhenProvided() {
        val englishNames = mapOf("en" to "English", "uk" to "Ukrainian")

        assertEquals(
            "English",
            Formatters.audioTrackLabel(track(languageCode = "en"), englishNames, "Unknown track"),
        )
        assertEquals(
            "Unknown track",
            Formatters.audioTrackLabel(track(languageCode = "de"), englishNames, "Unknown track"),
        )
        // The pure-JVM default stays Ukrainian so existing domain consumers are unchanged.
        assertEquals("Німецька", Formatters.audioTrackLabel(track(languageCode = "de")))
    }

    @Test
    fun preferredAudioTrackIndex_selectsMatchingLanguage() {
        val tracks = listOf(track(languageCode = "en"), track(languageCode = "uk"), track(languageCode = "de"))
        assertEquals(1, Formatters.preferredAudioTrackIndex(tracks, "uk"))
    }

    @Test
    fun preferredAudioTrackIndex_ignoresRegionAndCase() {
        val tracks = listOf(track(languageCode = "en-US"), track(languageCode = "uk"))
        assertEquals(1, Formatters.preferredAudioTrackIndex(tracks, "UK-ua"))
    }

    @Test
    fun preferredAudioTrackIndex_fallsBackToFirstWhenMissing() {
        val tracks = listOf(track(languageCode = "en"), track(languageCode = "de"))
        assertEquals(0, Formatters.preferredAudioTrackIndex(tracks, "uk"))
    }

    @Test
    fun preferredAudioTrackIndex_returnsZeroForBlankPreferenceOrNoTracks() {
        val tracks = listOf(track(languageCode = "en"))
        assertEquals(0, Formatters.preferredAudioTrackIndex(tracks, null))
        assertEquals(0, Formatters.preferredAudioTrackIndex(tracks, ""))
        assertEquals(0, Formatters.preferredAudioTrackIndex(emptyList(), "uk"))
    }

    private fun track(
        languageCode: String? = null,
        label: String? = null,
    ): AudioTrack =
        AudioTrack(
            url = "https://example.test/audio.m4a",
            languageCode = languageCode,
            label = label,
            mimeType = "audio/mp4",
            bitrate = 128_000,
        )
}
