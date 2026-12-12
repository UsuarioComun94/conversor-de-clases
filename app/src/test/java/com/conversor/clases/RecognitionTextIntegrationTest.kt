package com.conversor.clases

import org.junit.Assert.*
import org.junit.Test

class RecognitionTextIntegrationTest {
    @Test fun markersOnlyRemainPartial() {
        val result = RecognitionText.render("<unk> [unknown] \uFFFD")
        assertEquals(3, result.uncertaintyCount)
        assertFalse(RecognitionText.hasRecognizedContent(result.text))
        assertFalse(RecognitionText.hasRecognizedContent("[incierto] [incierto]"))
    }
    @Test fun recognizedContentSurvivesJournalReplay() {
        val result = RecognitionText.render("La acción <unk> continúa")
        assertEquals("La acción [incierto] continúa", result.text)
        assertTrue(RecognitionText.hasRecognizedContent(result.text))
    }
}
