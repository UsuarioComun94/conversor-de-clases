package com.conversor.clases

import android.media.MediaCodec
import android.media.MediaExtractor

internal object ProcessingRules {
    fun safeBaseName(name: String): String = name.substringBeforeLast('.', name)
        .replace(Regex("[^\\p{L}\\p{N}_. -]"), "_").take(80)

    fun confirmedProgress(audioMs: Long, durationMs: Long): Int =
        if (durationMs > 0) ((audioMs * 100.0) / durationMs).toInt().coerceIn(0, 99) else 0

    fun appendSegment(text: StringBuilder, part: String) {
        if (part.isNotBlank()) {
            if (text.isNotEmpty()) text.append(' ')
            text.append(part)
        }
    }

    fun muxerFlags(sampleFlags: Int): Int {
        check(sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED == 0) {
            "La pista AAC está cifrada"
        }
        check(sampleFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME == 0) {
            "La pista AAC contiene muestras parciales no compatibles con la extracción directa"
        }
        return if (sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0)
            MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
    }
}
