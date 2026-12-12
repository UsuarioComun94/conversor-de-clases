package com.conversor.clases

import java.io.IOException
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TranscriptionJournalTest {
    @get:Rule val folder = TemporaryFolder()
    private val digest = "ab".repeat(32)

    private fun initial(journal: TranscriptionJournal, title: String = "Clase 🎙") =
        journal.create("content://example/video", title, "BOTH", digest, "pipeline-v1")

    @Test fun reopensAfterProcessRestart() {
        val journal = TranscriptionJournal(folder.root)
        val job = initial(journal).job
        val block = TranscriptionJournal.Block(1, 416000, "¿Cómo? — Sí 🎙")
        journal.append(job.id, block)
        val restored = TranscriptionJournal(folder.root).read(job.id)
        assertEquals(job, restored.job)
        assertEquals(listOf(block), restored.blocks)
        assertFalse(restored.complete)
    }

    @Test fun rejectsGapsOverwritesAndBackwardsFrames() {
        val journal = TranscriptionJournal(folder.root)
        val id = initial(journal).job.id
        val block = TranscriptionJournal.Block(1, 300, "Primero")
        journal.append(id, block)
        assertEquals(1, journal.append(id, block).blocks.size)
        assertThrows(IllegalStateException::class.java) { journal.append(id, block.copy(text = "Distinto")) }
        assertThrows(IllegalStateException::class.java) { journal.append(id, TranscriptionJournal.Block(3, 301, "")) }
        assertThrows(IllegalStateException::class.java) { journal.append(id, TranscriptionJournal.Block(2, 300, "")) }
        assertEquals(listOf(block), journal.read(id).blocks)
    }

    @Test fun simulatedKillBeforeRenameLeavesPriorCommitUntouched() {
        var cut = false
        val journal = TranscriptionJournal(folder.root) { if (cut) throw IOException("simulated process cut") }
        val id = initial(journal).job.id
        val b1 = TranscriptionJournal.Block(1, 100, "uno")
        val b2 = TranscriptionJournal.Block(2, 200, "dos")
        journal.append(id, b1)
        cut = true
        assertThrows(IOException::class.java) { journal.append(id, b2) }
        assertEquals(listOf(b1), TranscriptionJournal(folder.root).read(id).blocks)
        File(folder.root, id.toString() + "-opaque.part").writeText("incomplete private staging file")
        cut = false
        assertEquals(listOf(b1, b2), journal.append(id, b2).blocks)
    }

    @Test fun detectsBitCorruptionAndWrongJob() {
        val journal = TranscriptionJournal(folder.root)
        val a = initial(journal, "Uno")
        val b = initial(journal, "Dos")
        val src = File(folder.root, a.job.id.toString() + ".job")
        val dst = File(folder.root, b.job.id.toString() + ".job")
        src.copyTo(dst, overwrite = true)
        assertThrows(IllegalStateException::class.java) { journal.read(b.job.id) }
        val corrupt = src.readBytes().apply { this[0] = (this[0].toInt() xor 1).toByte() }
        src.writeBytes(corrupt)
        assertThrows(IllegalStateException::class.java) { journal.read(a.job.id) }
    }

    @Test fun completionFreezesExistingJobButAllowsIdempotentReadback() {
        val journal = TranscriptionJournal(folder.root)
        val id = initial(journal).job.id
        val block = TranscriptionJournal.Block(1, 100, "uno")
        journal.append(id, block)
        assertEquals(journal.complete(id), journal.complete(id))
        assertTrue(journal.append(id, block).complete)
        assertThrows(IllegalStateException::class.java) { journal.append(id, TranscriptionJournal.Block(2, 200, "dos")) }
    }

    @Test fun replayOnlySkipsExactConfirmedBoundaries() {
        val journal = TranscriptionJournal(folder.root)
        val id = initial(journal).job.id
        journal.append(id, TranscriptionJournal.Block(1, 200, "sí"))
        val checkpoint = journal.append(id, TranscriptionJournal.Block(2, 400, "sí"))
        assertTrue(journal.verifyReplay(checkpoint, 1, 200))
        assertTrue(journal.verifyReplay(checkpoint, 2, 400))
        assertFalse(journal.verifyReplay(checkpoint, 3, 600))
        assertThrows(IllegalStateException::class.java) { journal.verifyReplay(checkpoint, 2, 401) }
        assertEquals(listOf("sí", "sí"), checkpoint.blocks.map { it.text })
    }

    @Test fun twoJobsAreIndependentAndNonContentSourcesAreRejected() {
        val journal = TranscriptionJournal(folder.root)
        val a = initial(journal, "Uno")
        val b = initial(journal, "Dos")
        journal.append(a.job.id, TranscriptionJournal.Block(1, 100, "uno"))
        assertTrue(journal.read(b.job.id).blocks.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { journal.create("file:///a", "No", "TEXT", digest, "pipeline-v1") }
        assertThrows(IllegalStateException::class.java) { journal.read(UUID.randomUUID()) }
    }
}
