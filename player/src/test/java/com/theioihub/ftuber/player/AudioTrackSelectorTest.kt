package com.theioihub.ftuber.player

import com.theioihub.ftuber.domain.model.AudioTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioTrackSelectorTest {
    private val tracks =
        listOf(
            AudioTrack("https://example.test/uk.m4a", "uk", null, "audio/mp4", 128_000),
            AudioTrack("https://example.test/en.m4a", "en", null, "audio/mp4", 128_000),
        )

    @Test
    fun selectAudioTrack_returnsRequestedTrack() {
        assertEquals(tracks[0], selectAudioTrack(tracks, 0))
        assertEquals(tracks[1], selectAudioTrack(tracks, 1))
    }

    @Test
    fun selectAudioTrack_rejectsOutOfRangeIndex() {
        assertNull(selectAudioTrack(tracks, 2))
        assertNull(selectAudioTrack(tracks, -1))
        assertNull(selectAudioTrack(emptyList(), 0))
    }
}
