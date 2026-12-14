package com.conversor.clases

import org.junit.Assert.*
import org.junit.Test

class AudioTrackChoiceTest {
    private fun select(vararg mime: String?) = AudioTrackChoice.firstAudioIndex(mime.size) { mime[it] }

    @Test fun firstAudioWinsEvenIfLaterTrackIsAac() {
        assertEquals(1, select("video/avc", "audio/opus", "audio/mp4a-latm"))
        assertFalse(AudioTrackChoice.canRemux("audio/opus"))
    }

    @Test fun firstAacCanBeRemuxed() {
        assertEquals(2, select(null, "video/avc", "audio/mp4a-latm"))
        assertEquals(0, select("audio/mp4a-latm", "audio/opus"))
        assertTrue(AudioTrackChoice.canRemux("audio/mp4a-latm"))
    }

    @Test fun noAudioDoesNotSelectOtherTracks() {
        assertNull(select("video/avc", null))
        assertNull(select())
        assertFalse(AudioTrackChoice.canRemux(null))
    }
}
