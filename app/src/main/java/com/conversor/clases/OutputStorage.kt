package com.conversor.clases

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal class StoragePressureException(message: String) : IOException(message)

/** Advisory budgets plus atomic publication; native writers may still fail after a preflight. */
internal class OutputStorage(
    private val usable: (File) -> Long = { it.usableSpace },
    private val reserve: Long = 16L * 1024L * 1024L
) {
    init { require(reserve >= 0L) }

    fun checkSpace(directory: File, additional: Long): Long {
        require(additional >= 0L)
        val available = usable(directory)
        if (available < reserve || additional > available - reserve) {
            throw StoragePressureException("Espacio insuficiente para guardar el resultado. El archivo anterior no se reemplazó.")
        }
        return available - reserve
    }

    fun writeText(target: File, text: String, archivePrevious: File? = null) {
        val utf8 = text.toByteArray(Charsets.UTF_8)
        val old = if (archivePrevious != null && target.isFile) target.length() else 0L
        val directory = parent(target)
        publish(target, Math.addExact(utf8.size.toLong(), old)) { staged ->
            staged.writeBytes(utf8)
            if (archivePrevious != null && old > 0L) {
                require(parent(archivePrevious) == directory && archivePrevious != target)
                publish(archivePrevious, old) { copy ->
                    target.inputStream().use { input ->
                        copy.outputStream().use { output ->
                            check(input.copyTo(output) == old) { "El TXT anterior cambió durante la copia." }
                        }
                    }
                }
            }
        }
    }

    fun publish(
        target: File,
        expectedMinimum: Long,
        beforeReplace: () -> Unit = {},
        produce: (File) -> Unit
    ) {
        val folder = parent(target)
        checkSpace(folder, expectedMinimum)
        val staged = Files.createTempFile(folder.toPath(), ".conversor-output-", ".tmp").toFile()
        try {
            produce(staged)
            if (staged.length() <= 0L) throw IOException("El resultado generado está vacío.")
            checkSpace(folder, 0L)
            RandomAccessFile(staged, "rw").use { it.fd.sync() }
            beforeReplace()
            Files.move(staged.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            runCatching { Files.deleteIfExists(staged.toPath()) }
        }
    }

    fun publishAudio(
        target: File,
        verifyNotCancelled: () -> Unit,
        write: (File, AudioBudget) -> Unit
    ) {
        verifyNotCancelled()
        publish(target, AUDIO_BASE_OVERHEAD, beforeReplace = verifyNotCancelled) { staged ->
            write(staged, AudioBudget(staged, verifyNotCancelled))
        }
    }

    private fun parent(file: File): File = requireNotNull(file.absoluteFile.parentFile)

    /** Container overhead estimate + staged bytes; it is not a promise about native muxer growth. */
    inner class AudioBudget(
        private val staged: File,
        private val verifyNotCancelled: () -> Unit = {}
    ) {
        private val folder = parent(staged)
        private var totalPacketBytes = 0L
        private var packets = 0L
        private var lastAvailable = 0L
        private var nextProbe = 0L

        fun beforePacket(packetBytes: Int) {
            verifyNotCancelled()
            require(packetBytes > 0)
            totalPacketBytes = Math.addExact(totalPacketBytes, packetBytes.toLong())
            packets = Math.addExact(packets, 1L)
            val trailer = trailerBytes()
            if (lastAvailable < packetBytes || packets >= nextProbe || lastAvailable - packetBytes < trailer) {
                val pending = maxOf(packetBytes.toLong(), totalPacketBytes - staged.length())
                val overhead = Math.addExact(trailer, pending)
                lastAvailable = checkSpace(folder, overhead) - (pending - packetBytes)
                nextProbe = packets + 64
            }
            // Reserve a portion of the current probe until the next OS-space query.
            lastAvailable -= packetBytes
        }

        fun beforeFinalize() {
            verifyNotCancelled()
            val pending = maxOf(0L, totalPacketBytes - staged.length())
            checkSpace(folder, Math.addExact(trailerBytes(), pending))
        }

        private fun trailerBytes(): Long = Math.addExact(AUDIO_BASE_OVERHEAD, Math.multiplyExact(packets, 64L))
    }

    companion object { const val AUDIO_BASE_OVERHEAD = 1024L * 1024L }
}
