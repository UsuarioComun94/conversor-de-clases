package com.conversor.clases

import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class ModelStageRecoveryTest {
    @Test fun discardsOnlyAbandonedModelStages() {
        val dir = Files.createTempDirectory("model-recovery-check")
        try {
            val staged = Files.createTempFile(dir, "parakeet-", ".part")
            Files.write(staged, byteArrayOf(1))
            val model = Files.write(dir.resolve("encoder.int8.onnx"), byteArrayOf(2))
            val other = Files.write(dir.resolve("other.part"), byteArrayOf(3))
            val manual = Files.write(dir.resolve("parakeet-manual.part"), byteArrayOf(4))
            val folder = Files.createDirectory(dir.resolve("parakeet-123.part"))
            val link = Files.createSymbolicLink(dir.resolve("parakeet-456.part"), model)
            assertEquals(1, ModelStageRecovery.discardAbandoned(dir.toFile()))
            assertFalse(Files.exists(staged))
            assertArrayEquals(byteArrayOf(2), Files.readAllBytes(model))
            assertArrayEquals(byteArrayOf(3), Files.readAllBytes(other))
            assertArrayEquals(byteArrayOf(4), Files.readAllBytes(manual))
            assertTrue(Files.isDirectory(folder))
            assertTrue(Files.isSymbolicLink(link))
            assertEquals(0, ModelStageRecovery.discardAbandoned(dir.toFile()))
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
