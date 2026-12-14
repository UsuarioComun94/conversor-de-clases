package com.conversor.clases

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

internal object ModelStageRecovery {
    private val stagedName = Regex("parakeet-[0-9]+\\.part")

    /** Caller must exclude all active model copies. Never follow symlinks. */
    fun discardAbandoned(directory: File): Int {
        var removed = 0
        Files.newDirectoryStream(directory.toPath()).use { entries ->
            for (path in entries) {
                if (stagedName.matches(path.fileName.toString()) &&
                    Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) &&
                    runCatching { Files.deleteIfExists(path) }.getOrDefault(false)) {
                    removed++
                }
            }
        }
        return removed
    }
}
