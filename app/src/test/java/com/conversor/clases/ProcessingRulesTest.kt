package com.conversor.clases

import android.media.MediaCodec
import android.media.MediaExtractor
import org.junit.Assert.*
import org.junit.Test

class ProcessingRulesTest {
    @Test fun filenamePreservesSpanishAndRemovesExtension() {
        assertEquals("Introducción a economía 01", ProcessingRules.safeBaseName("Introducción a economía 01.mp4"))
    }
    @Test fun filenameReplacesUnsafeCharacters() {
        assertEquals("a_b_c_d", ProcessingRules.safeBaseName("a/b\\c:d.mp4"))
    }
    @Test fun filenameLengthIsBounded() {
        assertEquals("a".repeat(80), ProcessingRules.safeBaseName("a".repeat(120) + ".mp4"))
    }
    @Test fun progressWithUnknownDuration() {
        assertEquals(0, ProcessingRules.confirmedProgress(1000, 0))
        assertEquals(0, ProcessingRules.confirmedProgress(1000, -1))
    }
    @Test fun progressUsesConfirmedAudio() {
        assertEquals(33, ProcessingRules.confirmedProgress(1000, 3000))
        assertEquals(50, ProcessingRules.confirmedProgress(1500, 3000))
    }
    @Test fun progressNeverReportsPrematureCompletion() {
        assertEquals(99, ProcessingRules.confirmedProgress(3000, 3000))
        assertEquals(99, ProcessingRules.confirmedProgress(5000, 3000))
        assertEquals(0, ProcessingRules.confirmedProgress(-100, 3000))
    }
    @Test fun segmentsKeepAccentsAndOrder() {
        val text = StringBuilder()
        ProcessingRules.appendSegment(text, "¿Qué tal?")
        ProcessingRules.appendSegment(text, "Economía y acción.")
        assertEquals("¿Qué tal? Economía y acción.", text.toString())
        assertEquals(text.toString(), String(text.toString().toByteArray(Charsets.UTF_8), Charsets.UTF_8))
    }
    @Test fun segmentsIgnoreBlankOutput() {
        val text = StringBuilder()
        ProcessingRules.appendSegment(text, "")
        ProcessingRules.appendSegment(text, " \n\t")
        assertEquals("", text.toString())
        ProcessingRules.appendSegment(text, "Hola")
        ProcessingRules.appendSegment(text, "  ")
        assertEquals("Hola", text.toString())
    }
    @Test fun segmentsPreserveLegitimateRepetitions() {
        val text = StringBuilder()
        ProcessingRules.appendSegment(text, "Muy bien.")
        ProcessingRules.appendSegment(text, "Muy bien.")
        assertEquals("Muy bien. Muy bien.", text.toString())
    }
    @Test fun audioFlagsMapSyncAndOrdinarySamples() {
        assertEquals(0, ProcessingRules.muxerFlags(0))
        assertEquals(MediaCodec.BUFFER_FLAG_KEY_FRAME, ProcessingRules.muxerFlags(MediaExtractor.SAMPLE_FLAG_SYNC))
    }
    @Test(expected = IllegalStateException::class)
    fun audioFlagsRejectEncryptedSamples() {
        ProcessingRules.muxerFlags(MediaExtractor.SAMPLE_FLAG_SYNC or MediaExtractor.SAMPLE_FLAG_ENCRYPTED)
    }
    @Test(expected = IllegalStateException::class)
    fun audioFlagsRejectPartialSamples() {
        ProcessingRules.muxerFlags(MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME)
    }
}
