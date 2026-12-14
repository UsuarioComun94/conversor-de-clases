package com.conversor.clases

import java.io.ByteArrayInputStream
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ExportIntegrityTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun checksReadbackAndDetectsWrongBytesOrLength() {
        val source = folder.newFile("source").apply { writeText("texto original") }
        val target = folder.newFile("target")
        fun copy(read: () -> java.io.InputStream) = ExportIntegrity.copy(source, { target.outputStream() }, read)
        assertEquals(ExportIntegrity.Result.VERIFIED, copy { target.inputStream() })
        assertEquals(ExportIntegrity.Result.WRITTEN_UNVERIFIED, copy { throw IOException("offline") })
        assertThrows(IOException::class.java) { copy { ByteArrayInputStream(ByteArray(source.length().toInt())) } }
        assertThrows(IOException::class.java) { copy { ByteArrayInputStream(byteArrayOf(1)) } }
        assertEquals("texto original", source.readText())
    }

    @Test fun refusesChangedSourceBeforeOpeningDestination() {
        val source = folder.newFile("source").apply { writeText("a") }
        var opened = false
        assertThrows(IllegalStateException::class.java) {
            ExportIntegrity.copy(source, { opened = true; java.io.ByteArrayOutputStream() },
                { ByteArrayInputStream(byteArrayOf()) }) { error("changed") }
        }
        assertFalse(opened)
    }

    @Test fun generationRequiresSameCanonicalIdentifier() {
        val id = java.util.UUID.randomUUID().toString()
        assertTrue(ResultGeneration.matches(id, id))
        assertFalse(ResultGeneration.matches(id, java.util.UUID.randomUUID().toString()))
        assertFalse(ResultGeneration.matches(null, null))
        assertFalse(ResultGeneration.matches("txt", "txt"))
    }
}
