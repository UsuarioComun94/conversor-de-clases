package com.conversor.clases

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException

class ModelCacheStorageTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun budgetsMissingOnlyAndUsesRangedUpperBound() {
        val a = ModelCacheStorage.Asset("encoder.bin", 6)
        val b = ModelCacheStorage.Asset("tokens.txt", 3, 5)
        assertEquals(0L, ModelCacheStorage.requiredBytes(emptyList(), 400))
        assertEquals(411L, ModelCacheStorage.requiredBytes(listOf(a, b), 400))
        assertTrue(b.accepts(3))
        assertTrue(b.accepts(5))
        assertFalse(b.accepts(2))
        assertFalse(b.accepts(6))
    }

    @Test fun budgetNeverWrapsOnOverflow() {
        assertThrows(ArithmeticException::class.java) {
            ModelCacheStorage.requiredBytes(listOf(ModelCacheStorage.Asset("big", Long.MAX_VALUE)), 1)
        }
    }

    @Test fun existingValidFilesAreNotCopiedOrPreflighted() {
        val dir = temp.newFolder()
        val asset = ModelCacheStorage.Asset("valid", 3)
        File(dir, asset.name).writeText("old")
        ModelCacheStorage.initialize(dir, listOf(asset), { error("already cached") }) { error("must not open") }
        assertEquals("old", File(dir, asset.name).readText())
    }

    @Test fun oneByteBelowBudgetFailsBeforeOpeningOrOverwritingAnything() {
        val dir = temp.newFolder()
        val a = ModelCacheStorage.Asset("existing", 3)
        val b = ModelCacheStorage.Asset("new.onnx", 5)
        File(dir, a.name).writeText("old")
        File(dir, b.name).writeText("bad")
        File(dir, "unrelated.part").writeText("retain")
        val required = ModelCacheStorage.requiredBytes(listOf(b))
        val failure = assertThrows(IOException::class.java) {
            ModelCacheStorage.initialize(dir, listOf(a,b), { required-1 }) { error("must not open") }
        }
        assertTrue(failure.message.orEmpty().contains("Espacio insuficiente"))
        assertEquals("old", File(dir, a.name).readText())
        assertEquals("bad", File(dir, b.name).readText())
        assertEquals("retain", File(dir, "unrelated.part").readText())
        assertEquals(setOf(a.name,b.name,"unrelated.part"), dir.list()!!.toSet())
    }

    @Test fun exactBudgetAllowsAtomicReplacementOfAnExistingBadCache() {
        val dir = temp.newFolder()
        val a = ModelCacheStorage.Asset("existing", 3)
        val b = ModelCacheStorage.Asset("tokens.txt", 3, 5)
        File(dir, a.name).writeText("old")
        File(dir, b.name).writeText("X")
        ModelCacheStorage.initialize(dir, listOf(a,b), { ModelCacheStorage.requiredBytes(listOf(b)) }) {
            assertEquals(b.name,it); ByteArrayInputStream("abc".toByteArray())
        }
        assertEquals("old",File(dir,a.name).readText())
        assertEquals("abc",File(dir,b.name).readText())
        assertEquals(setOf(a.name,b.name),dir.list()!!.toSet())
    }

    @Test fun truncatedOrOversizedAssetNeverReplacesOldFile() {
        val dir = temp.newFolder()
        val a = ModelCacheStorage.Asset("encoder", 3)
        val original = File(dir, a.name)
        original.writeText("old-cache")
        for (data in listOf("ab","abcd")) {
            assertThrows(IOException::class.java) {
                ModelCacheStorage.initialize(dir, listOf(a), { Long.MAX_VALUE }) { ByteArrayInputStream(data.toByteArray()) }
            }
            assertEquals("old-cache", original.readText())
            assertEquals(setOf(a.name), dir.list()!!.toSet())
        }
    }

    @Test fun interruptedCopyRemovesOnlyItsOwnStagingFile() {
        val dir = temp.newFolder()
        val a = ModelCacheStorage.Asset("weights", 3)
        File(dir, a.name).writeText("old-cache")
        File(dir, "backup.txt").writeText("result")
        assertThrows(IOException::class.java) {
            ModelCacheStorage.initialize(dir, listOf(a), { Long.MAX_VALUE }) { throw IOException("asset unreadable") }
        }
        assertEquals("old-cache", File(dir, a.name).readText())
        assertEquals("result", File(dir, "backup.txt").readText())
        assertEquals(setOf(a.name,"backup.txt"), dir.list()!!.toSet())
    }
}
