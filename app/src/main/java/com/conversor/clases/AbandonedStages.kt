package com.conversor.clases

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.concurrent.atomic.AtomicBoolean

internal object AbandonedStages {
    private val driveStage = Regex("download--?[0-9]+\\.part")
    private val outputStage = Regex("\\.conversor-output-[0-9]+\\.tmp")
    private val importing = AtomicBoolean(false)

    fun <T> withDriveImport(directory: File, action: () -> T): T {
        check(importing.compareAndSet(false, true)) { "Ya hay una importación de Drive activa" }
        try {
            if (!directory.exists()) check(directory.mkdirs()) { "No se pudo crear el directorio de descargas" }
            discard(directory, driveStage)
            return action()
        } finally {
            importing.set(false)
        }
    }

    /** Caller owns the processing lease and the job-specific result directory. */
    fun discardJobOutput(directory: File): Int = discard(directory, outputStage)

    private fun discard(directory: File, pattern: Regex): Int {
        val root = directory.toPath()
        check(Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) { "Directorio de trabajo inválido" }
        var removed = 0
        Files.newDirectoryStream(root).use { entries ->
            for (path in entries) {
                if (pattern.matches(path.fileName.toString()) &&
                    Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) &&
                    runCatching { Files.deleteIfExists(path) }.getOrDefault(false)) removed++
            }
        }
        return removed
    }
}
