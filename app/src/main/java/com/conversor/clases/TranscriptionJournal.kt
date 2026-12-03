package com.conversor.clases

import java.io.*
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID

/** One producer (the Android transcription service); immutable snapshots for readers. */
internal class TranscriptionJournal(private val root: File, private val beforeMove: () -> Unit = {}) {
    data class Job(val id: UUID, val uri: String, val title: String, val mode: String, val sourceHash: String, val pipeline: String)
    data class Block(val index: Int, val endFrame: Long, val text: String)
    data class Snapshot(val job: Job, val blocks: List<Block>, val complete: Boolean)

    fun create(uri: String, title: String, mode: String, sourceHash: String, pipeline: String): Snapshot {
        require(uri.startsWith("content://") && mode in setOf("TEXT", "BOTH"))
        require(sourceHash.matches(Regex("[a-f0-9]{64}")))
        return Snapshot(Job(UUID.randomUUID(), uri, title, mode, sourceHash, pipeline), emptyList(), false).also(::save)
    }

    fun read(id: UUID): Snapshot {
        val file = path(id)
        check(file.length() in 33L..LIMIT.toLong()) { "Registro de transcripción inválido" }
        val bytes = file.readBytes()
        check(bytes.size in 33..LIMIT)
        val payload = bytes.copyOfRange(0, bytes.size - 32)
        check(MessageDigest.isEqual(hash(payload), bytes.copyOfRange(payload.size, bytes.size))) { "Registro de transcripción dañado" }
        return DataInputStream(payload.inputStream()).use { input ->
            check(input.readInt() == MAGIC && UUID(input.readLong(), input.readLong()) == id)
            val job = Job(id, input.readUTF(), input.readUTF(), input.readUTF(), input.readUTF(), input.readUTF())
            val complete = input.readBoolean()
            val count = input.readInt()
            check(count in 0..MAX_BLOCKS && (!complete || count > 0))
            var previous = 0L
            val blocks = List(count) { offset ->
                val index = input.readInt()
                val end = input.readLong()
                check(index == offset + 1 && end > previous) { "Registro no contiguo" }
                previous = end
                Block(index, end, input.readUTF())
            }
            check(input.read() == -1)
            Snapshot(job, blocks, complete)
        }
    }

    fun verifyReplay(snapshot: Snapshot, index: Int, endFrame: Long): Boolean {
        require(index > 0 && endFrame > 0)
        val saved = snapshot.blocks.getOrNull(index - 1) ?: return false
        check(saved.index == index && saved.endFrame == endFrame) { "El corte de audio cambió; no se mezclaron bloques" }
        return true
    }

    fun append(id: UUID, block: Block): Snapshot {
        val current = read(id)
        require(block.index > 0 && block.endFrame > 0)
        if (block.index <= current.blocks.size) {
            check(current.blocks[block.index - 1] == block) { "Un bloque confirmado no se puede reemplazar" }
            return current
        }
        check(!current.complete && block.index == current.blocks.size + 1)
        check(block.endFrame > (current.blocks.lastOrNull()?.endFrame ?: 0))
        return current.copy(blocks = current.blocks + block).also(::save)
    }

    fun complete(id: UUID): Snapshot {
        val current = read(id)
        check(current.blocks.isNotEmpty())
        return if (current.complete) current else current.copy(complete = true).also(::save)
    }

    private fun path(id: UUID) = File(root, id.toString() + ".job")
    private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)

    private fun save(snapshot: Snapshot) {
        check(root.isDirectory || root.mkdirs()) { "No se pudo crear el registro" }
        check(snapshot.blocks.size <= MAX_BLOCKS)
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { output ->
            output.writeInt(MAGIC)
            output.writeLong(snapshot.job.id.mostSignificantBits)
            output.writeLong(snapshot.job.id.leastSignificantBits)
            with(snapshot.job) {
                listOf(uri, title, mode, sourceHash, pipeline).forEach { output.writeUTF(it) }
            }
            output.writeBoolean(snapshot.complete)
            output.writeInt(snapshot.blocks.size)
            for (block in snapshot.blocks) {
                output.writeInt(block.index)
                output.writeLong(block.endFrame)
                output.writeUTF(block.text)
                check(bytes.size() <= LIMIT - 32) { "Registro de transcripción demasiado grande" }
            }
        }
        val payload = bytes.toByteArray()
        val temp = File.createTempFile(snapshot.job.id.toString() + "-", ".part", root)
        try {
            FileOutputStream(temp).use { stream ->
                stream.write(payload)
                stream.write(hash(payload))
                stream.fd.sync()
            }
            beforeMove()
            Files.move(temp.toPath(), path(snapshot.job.id).toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
    }

    private companion object {
        const val MAGIC = 0x4a4f4231
        const val MAX_BLOCKS = 4096
        const val LIMIT = 8 * 1024 * 1024
    }
}
