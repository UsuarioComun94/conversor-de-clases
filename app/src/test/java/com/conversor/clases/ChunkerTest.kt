package com.conversor.clases

import org.junit.Assert.*
import org.junit.Test

class ChunkerTest {
    private data class Chunk(val samples: FloatArray, val index: Int, val frames: Long)

    private fun chunker(chunks: MutableList<Chunk>, rate: Int = 16000, seconds: Int = 1, overlap: Int = 0) =
        StreamingPcmDecoder.Chunker(rate, seconds * 16000, overlap, null) { samples, index, _, frames ->
            chunks.add(Chunk(samples, index, frames))
        }

    @Test fun emptyInputEmitsNothing() {
        val chunks = mutableListOf<Chunk>()
        chunker(chunks).finish()
        assertTrue(chunks.isEmpty())
    }
    @Test fun exactBlockDoesNotDuplicateOnFinish() {
        val chunks = mutableListOf<Chunk>()
        val c = chunker(chunks)
        repeat(16000) { c.push(0.25f) }
        c.finish()
        assertEquals(1, c.emittedChunks)
        assertEquals(16000L, chunks.single().frames)
        assertEquals(16000, chunks.single().samples.size)
    }
    @Test fun shortTailIsPaddedButNotCountedAsRealAudio() {
        val chunks = mutableListOf<Chunk>()
        val c = chunker(chunks)
        repeat(16003) { c.push(0.25f) }
        c.finish()
        assertEquals(listOf(1, 2), chunks.map { it.index })
        assertEquals(listOf(16000L, 16003L), chunks.map { it.frames })
        val tail = chunks.last().samples
        assertEquals(16000, tail.size)
        assertEquals(0.25f, tail[2], 0f)
        assertEquals(0f, tail[3], 0f)
    }
    @Test fun downsamplingPreservesConstantSignalAndFrameCount() {
        val chunks = mutableListOf<Chunk>()
        val c = chunker(chunks, rate = 48000)
        repeat(48000) { c.push(0.5f) }
        c.finish()
        assertEquals(16000L, chunks.single().frames)
        assertTrue(chunks.single().samples.all { it == 0.5f })
    }
    @Test fun silenceBoundaryRetainsEveryOriginalFrameWithoutOverlap() {
        val chunks = mutableListOf<Chunk>()
        val c = chunker(chunks, seconds = 28)
        val source = FloatArray(30 * 16000) { i ->
            if (i in 25 * 16000 until 26 * 16000) 0f else 0.3f
        }
        source.forEach { c.push(it) }
        c.finish()
        assertEquals(2, chunks.size)
        assertTrue(chunks.first().frames in (23L * 16000)..(28L * 16000 - 1))
        assertEquals(source.size.toLong(), chunks.last().frames)
        assertArrayEquals(source, chunks[0].samples + chunks[1].samples, 0f)
    }
}
