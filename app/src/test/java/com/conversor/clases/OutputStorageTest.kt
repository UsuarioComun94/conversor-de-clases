package com.conversor.clases

import java.io.File
import java.io.IOException
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OutputStorageTest {
    @get:Rule val dir = TemporaryFolder()

    @Test fun initialSpaceBoundaryIncludesUtf8PreviousAndReserve() {
        val target = dir.newFile("output.txt").apply { writeText("previous") }
        val archive = File(dir.root, "previous.txt")
        val data = "aé"
        var usable = 20L
        val storage = OutputStorage({ usable }, 10L)
        assertThrows(StoragePressureException::class.java) { storage.writeText(target, data, archive) }
        assertEquals("previous", target.readText())
        assertFalse(archive.exists())
        usable = 21L
        storage.writeText(target, data, archive)
        assertEquals(data, target.readText())
        assertEquals("previous", archive.readText())
    }

    @Test fun insufficientSpaceDuringFinalCheckKeepsPreviousAndRemovesOnlyAttempt() {
        val target = dir.newFile("output.m4a").apply { writeText("old") }
        val unrelated = dir.newFile("other.tmp")
        var space = 100L
        val storage = OutputStorage({ space }, 8L)
        assertThrows(StoragePressureException::class.java) {
            storage.publish(target, 5L) { staged ->
                staged.writeText("new")
                space = 7L
            }
        }
        assertEquals("old", target.readText())
        assertTrue(unrelated.isFile)
        assertEquals(setOf("output.m4a", "other.tmp"), dir.root.list()!!.toSet())
    }

    @Test fun failureAndCancellationDoNotReplacePrevious() {
        val target = dir.newFile("output.m4a").apply { writeText("old") }
        val storage = OutputStorage({ 100L }, 0L)
        assertThrows(IOException::class.java) {
            storage.publish(target, 1L) { staged ->
                staged.writeText("incomplete")
                throw IOException("simulated write failure")
            }
        }
        assertThrows(CancellationException::class.java) {
            storage.publish(target, 1L, beforeReplace = { throw CancellationException() }) {
                it.writeText("new")
            }
        }
        assertEquals("old", target.readText())
        assertEquals(listOf("output.m4a"), dir.root.list()!!.toList())
        storage.publish(target, 1L) { it.writeText("new") }
        assertEquals("new", target.readText())
    }

    @Test fun emptyResultIsNeverPublished() {
        val target = dir.newFile("output.txt").apply { writeText("old") }
        assertThrows(IOException::class.java) { OutputStorage({ 100L }, 0).writeText(target, "") }
        assertEquals("old", target.readText())
    }

    @Test fun audioChecksPayloadAndContainerReserveAtTheExactBoundary() {
        val staged = dir.newFile()
        var usable = OutputStorage.AUDIO_BASE_OVERHEAD + 64L + 20L + 10L - 1L
        val budget = OutputStorage({ usable }, 10L).AudioBudget(staged)
        assertThrows(IOException::class.java) { budget.beforePacket(20) }
        usable++
        val successful = OutputStorage({ usable }, 10L).AudioBudget(staged)
        successful.beforePacket(20)
        staged.writeBytes(ByteArray(20))
        successful.beforeFinalize()
        usable = OutputStorage.AUDIO_BASE_OVERHEAD + 64L + 10L - 1L
        assertThrows(IOException::class.java) { successful.beforeFinalize() }
    }

    @Test fun audioRechecksActualSpaceAfterTheBoundedProbeInterval() {
        val staged = dir.newFile()
        val budgetSpace = OutputStorage.AUDIO_BASE_OVERHEAD + 1_000_000L
        var usable = budgetSpace
        val budget = OutputStorage({ usable }, 0L).AudioBudget(staged)
        repeat(64) { budget.beforePacket(10) }
        usable = 200L
        assertThrows(IOException::class.java) { budget.beforePacket(10) }
    }

    @Test fun addingTheReserveNeverOverflows() {
        assertThrows(IOException::class.java) { OutputStorage({ Long.MAX_VALUE }, 1L).checkSpace(dir.root, Long.MAX_VALUE) }
    }

    @Test fun sharedAudioPathCancelsBeforeStartingOrWritingTheNextPacket() {
        val target = dir.newFile("result.m4a").apply { writeText("prior") }
        val storage = OutputStorage({ Long.MAX_VALUE }, 0)
        var cancelled = true
        val checkCancellation: () -> Unit = { if (cancelled) throw CancellationException() }
        assertThrows(CancellationException::class.java) {
            storage.publishAudio(target, checkCancellation) { _, _ -> fail("Unexpected writer start") }
        }
        cancelled = false
        assertThrows(CancellationException::class.java) {
            storage.publishAudio(target, checkCancellation) { staged, budget ->
                budget.beforePacket(3)
                staged.writeText("new")
                cancelled = true
                budget.beforePacket(2)
                fail("Unexpected permission to write after cancellation")
            }
        }
        assertEquals("prior", target.readText())
        assertEquals(setOf("result.m4a"), dir.root.list()!!.toSet())
    }

    @Test fun sharedAudioPathPreservesPriorOnFinalizeBudgetOrLateCancelThenPublishesValidResult() {
        val target = dir.newFile("result.m4a").apply { writeText("prior") }
        var usable = 100_000_000L
        var cancelled = false
        val storage = OutputStorage({ usable }, 0)
        val checkCancellation: () -> Unit = { if (cancelled) throw CancellationException() }
        assertThrows(IOException::class.java) {
            storage.publishAudio(target, checkCancellation) { staged, budget ->
                budget.beforePacket(3)
                staged.writeText("new")
                usable = OutputStorage.AUDIO_BASE_OVERHEAD
                budget.beforeFinalize()
                fail("Unexpected permission to finalize without overhead")
            }
        }
        assertEquals("prior", target.readText())
        usable = 100_000_000L
        assertThrows(CancellationException::class.java) {
            storage.publishAudio(target, checkCancellation) { staged, budget ->
                budget.beforePacket(3)
                staged.writeText("new")
                budget.beforeFinalize()
                cancelled = true
            }
        }
        assertEquals("prior", target.readText())
        cancelled = false
        storage.publishAudio(target, checkCancellation) { staged, budget ->
            budget.beforePacket(3)
            staged.writeText("new")
            budget.beforeFinalize()
        }
        assertEquals("new", target.readText())
        assertEquals(setOf("result.m4a"), dir.root.list()!!.toSet())
    }
}
