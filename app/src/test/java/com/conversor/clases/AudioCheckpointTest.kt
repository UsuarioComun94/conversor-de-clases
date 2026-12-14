package com.conversor.clases

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CancellationException

class AudioCheckpointTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun verifiesSourceAndOutputBeforeReuse() {
        val source = "a".repeat(64)
        val audio = folder.newFile("audio.m4a").apply { writeText("original") }
        val marker = folder.newFile("audio.checkpoint")
        assertFalse(AudioCheckpoint.matches(marker, source, audio) {})
        marker.writeText(AudioCheckpoint.record(source, audio) {})
        assertTrue(AudioCheckpoint.matches(marker, source, audio) {})
        assertFalse(AudioCheckpoint.matches(marker, "b".repeat(64), audio) {})
        assertThrows(CancellationException::class.java) {
            AudioCheckpoint.matches(marker, source, audio) { throw CancellationException() }
        }
        audio.writeText("modified")
        assertFalse(AudioCheckpoint.matches(marker, source, audio) {})
    }
}
