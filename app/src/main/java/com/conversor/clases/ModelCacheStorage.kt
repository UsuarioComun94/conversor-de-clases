package com.conversor.clases

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption

/** Local storage only; previous cache files are not removed in order to make room. */
internal object ModelCacheStorage {
    const val COPY_RESERVE_BYTES = 32L * 1024L * 1024L

    data class Asset(val name: String, val minBytes: Long, val maxBytes: Long = minBytes) {
        init {
            require(name.matches(Regex("[A-Za-z0-9][A-Za-z0-9_.-]*")))
            require(minBytes > 0L && maxBytes >= minBytes)
        }
        fun accepts(size: Long): Boolean = size in minBytes..maxBytes
    }

    fun requiredBytes(missing: List<Asset>, reserveBytes: Long = COPY_RESERVE_BYTES): Long {
        require(reserveBytes >= 0)
        if (missing.isEmpty()) return 0L
        var needed = reserveBytes
        for (asset in missing) needed = Math.addExact(needed, asset.maxBytes)
        return needed
    }

    @Synchronized
    fun initialize(
        directory: File,
        assets: List<Asset>,
        usableBytes: () -> Long = { directory.usableSpace },
        openAsset: (String) -> InputStream
    ) {
        require(assets.map { it.name }.toSet().size == assets.size)
        check(directory.isDirectory || directory.mkdirs()) { "No se pudo preparar la carpeta del modelo." }
        ModelStageRecovery.discardAbandoned(directory)
        val missing = assets.filter { asset ->
            val old = File(directory, asset.name)
            !Files.isRegularFile(old.toPath(), LinkOption.NOFOLLOW_LINKS) || !asset.accepts(old.length())
        }
        val needed = requiredBytes(missing)
        if (needed == 0L) return
        if (usableBytes() < needed) {
            throw StoragePressureException("Espacio insuficiente para preparar el modelo. Liberá al menos ${(needed / 1_048_576L) + if (needed % 1_048_576L == 0L) 0 else 1} MiB disponibles en el almacenamiento de la app.")
        }
        val buffer = ByteArray(1024 * 1024)
        for (asset in missing) {
            val target = File(directory, asset.name)
            val temp = Files.createTempFile(directory.toPath(), "parakeet-", ".part")
            try {
                openAsset(asset.name).use { source ->
                    Files.newOutputStream(temp).buffered().use { dest ->
                        var written = 0L
                        while (true) {
                            val n = source.read(buffer)
                            if (n < 0) break
                            if (n.toLong() > asset.maxBytes - written) throw IOException("El modelo incluido supera el tamaño esperado: ${asset.name}.")
                            dest.write(buffer, 0, n)
                            written += n
                        }
                        if (!asset.accepts(written)) throw IOException("El modelo incluido está incompleto: ${asset.name}.")
                    }
                }
                // Same-directory atomic replacement: no delete-first or non-atomic fallback.
                Files.move(temp, target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally {
                // Best-effort removal of this attempt's own temporary only.
                runCatching { Files.deleteIfExists(temp) }
            }
        }
    }
}
