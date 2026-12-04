package com.conversor.clases

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AacFallbackTest {
    @Test fun clipsPcmWithoutWrappingAndSilencesNonFiniteInput() {
        assertEquals(Short.MIN_VALUE, AacFallback.pcm16(-2f))
        assertEquals(Short.MAX_VALUE, AacFallback.pcm16(2f))
        assertEquals(16384.toShort(), AacFallback.pcm16(.5f))
        assertEquals(0.toShort(), AacFallback.pcm16(Float.NaN))
    }

    @Test fun timestampUsesAbsoluteFramesWithoutAccumulatedRounding() {
        assertEquals(0L, AacFallback.sampleTimeUs(0))
        assertEquals(62L, AacFallback.sampleTimeUs(1))
        assertEquals(1_000_000L, AacFallback.sampleTimeUs(16_000))
        assertEquals(5_400_000_000L, AacFallback.sampleTimeUs(16_000L * 5400))
    }

    @Test fun onlyRealFramesAreWrittenNotDecoderPadding() {
        assertEquals(320, AacFallback.realFrameCount(32_320, 32_000, 16_000))
        assertEquals(16_000, AacFallback.realFrameCount(48_000, 32_000, 16_000))
        assertThrows(IllegalStateException::class.java) { AacFallback.realFrameCount(31_999, 32_000, 16_000) }
        assertThrows(IllegalStateException::class.java) { AacFallback.realFrameCount(48_001, 32_000, 16_000) }
    }
}
