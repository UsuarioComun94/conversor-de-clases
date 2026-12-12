package com.conversor.clases

import java.io.*
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID

/** Single process, serialized callers; durable queue metadata, independent of the ASR journal. */
internal class PersistentJobQueue(private val root: File) {
    enum class Mode { TEXT, AUDIO, BOTH }
    enum class State { QUEUED, RUNNING, INTERRUPTED, COMPLETED, FAILED, CANCELLED }
    data class Source(val uri: String, val title: String, val mode: Mode)
    data class Job(val id: UUID, val source: Source, val state: State, val journalId: UUID? = null,
                   val message: String = "")

    private val manifest get() = File(root, "queue.bin")
    private fun <T> locked(action: () -> T): T = synchronized(lock) { action() }

    fun list(): List<Job> = locked { read() }

    fun enqueue(sources: List<Source>): List<Job> = locked {
        val current = read()
        sources.forEach(::validate)
        val known = current.map { it.source.uri to it.source.mode }.toMutableSet()
        val added = sources.filter { known.add(it.uri to it.mode) }.map { Job(UUID.randomUUID(), it, State.QUEUED) }
        if (added.isNotEmpty()) save(current + added)
        added
    }

    fun claimNext(): Job? = locked {
        val jobs = read()
        check(jobs.none { it.state == State.RUNNING || it.state == State.INTERRUPTED }) { "Resolver el trabajo activo o interrumpido primero" }
        val next = jobs.firstOrNull { it.state == State.QUEUED } ?: return@locked null
        replace(jobs, next.copy(state = State.RUNNING))
    }

    /** Called only after confirming the original worker is no longer running. */
    fun recoverInterrupted(): List<Job> = locked {
        val jobs = read()
        val recovered = jobs.map { if (it.state == State.RUNNING) it.copy(state = State.INTERRUPTED, message = "Proceso interrumpido") else it }
        if (recovered != jobs) save(recovered)
        recovered.filter { it.state == State.INTERRUPTED }
    }

    fun resume(id: UUID): Job = locked {
        val jobs = read()
        val job = find(jobs, id)
        check(job.state == State.INTERRUPTED && jobs.none { it.state == State.RUNNING })
        replace(jobs, job.copy(state = State.RUNNING, message = ""))
    }

    fun interrupt(id: UUID, message: String): Job = locked {
        val jobs = read()
        val job = find(jobs, id)
        check(job.state == State.RUNNING)
        replace(jobs, job.copy(state = State.INTERRUPTED, message = message.take(2000)))
    }

    /** An explicit retry gets a new identity and never overwrites a prior result. */
    fun retry(id: UUID): Job = locked {
        val jobs = read()
        val old = find(jobs, id)
        check(old.state == State.FAILED || old.state == State.CANCELLED)
        check(jobs.none { it.source.uri == old.source.uri && it.source.mode == old.source.mode &&
            it.state in setOf(State.QUEUED, State.RUNNING, State.INTERRUPTED) })
        val job = Job(UUID.randomUUID(), old.source, State.QUEUED)
        save(jobs + job)
        job
    }

    fun attachJournal(id: UUID, journalId: UUID): Job = locked {
        val jobs = read()
        val job = find(jobs, id)
        check(job.state == State.RUNNING && job.source.mode != Mode.AUDIO)
        check(job.journalId == null || job.journalId == journalId) { "No se puede cambiar el registro confirmado" }
        check(jobs.none { it.id != id && it.journalId == journalId })
        replace(jobs, job.copy(journalId = journalId))
    }

    fun finish(id: UUID, state: State, message: String = ""): Job = locked {
        require(state in setOf(State.COMPLETED, State.FAILED, State.CANCELLED))
        val jobs = read()
        val job = find(jobs, id)
        check(job.state == State.RUNNING || (job.state == State.INTERRUPTED && state != State.COMPLETED) ||
            (job.state == State.QUEUED && state == State.CANCELLED))
        if (state == State.COMPLETED) {
            val modes = when (job.source.mode) {
                Mode.TEXT -> listOf("txt")
                Mode.AUDIO -> listOf("m4a")
                Mode.BOTH -> listOf("txt", "m4a")
            }
            check(modes.all { kind -> resultFile(id, kind).let { it.isFile && it.length() > 0 } }) { "Faltan resultados de este trabajo" }
        }
        replace(jobs, job.copy(state = state, message = message.take(2000)))
    }

    fun resultFile(id: UUID, kind: String): File {
        require(kind == "txt" || kind == "m4a")
        return File(File(File(root, "results"), id.toString()), if (kind == "txt") "transcription.txt" else "audio.m4a")
    }

    fun prepareResults(id: UUID): File = locked {
        val job = find(read(), id)
        check(job.state == State.RUNNING)
        val folder = resultFile(id, "txt").parentFile!!
        check(folder.isDirectory || folder.mkdirs())
        folder
    }

    private fun validate(source: Source) {
        require(source.uri.startsWith("content://") && source.uri.length <= 4096)
        require(source.title.isNotBlank() && source.title.length <= 512)
    }

    private fun find(jobs: List<Job>, id: UUID): Job = jobs.firstOrNull { it.id == id } ?: error("Trabajo inexistente")
    private fun replace(jobs: List<Job>, job: Job): Job {
        save(jobs.map { if (it.id == job.id) job else it })
        return job
    }

    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)

    private fun read(): List<Job> {
        if (!manifest.exists()) return emptyList()
        check(manifest.isFile && manifest.length() in 40L..LIMIT.toLong()) { "Cola dañada" }
        val all = manifest.readBytes()
        check(all.size in 40..LIMIT)
        val payload = all.copyOfRange(0, all.size - 32)
        check(MessageDigest.isEqual(digest(payload), all.copyOfRange(payload.size, all.size))) { "Cola dañada" }
        return DataInputStream(payload.inputStream()).use { input ->
            check(input.readInt() == MAGIC)
            val count = input.readInt()
            check(count in 0..MAX_JOBS)
            val jobs = List(count) {
                val id = UUID.fromString(input.readUTF())
                val source = Source(input.readUTF(), input.readUTF(), Mode.valueOf(input.readUTF()))
                validate(source)
                val state = State.valueOf(input.readUTF())
                val journal = if (input.readBoolean()) UUID.fromString(input.readUTF()) else null
                Job(id, source, state, journal, input.readUTF())
            }
            check(input.read() == -1 && jobs.map { it.id }.toSet().size == jobs.size)
            check(jobs.count { it.state == State.RUNNING || it.state == State.INTERRUPTED } <= 1)
            jobs
        }
    }

    private fun save(jobs: List<Job>) {
        require(jobs.size <= MAX_JOBS)
        check(root.isDirectory || root.mkdirs())
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { output ->
            output.writeInt(MAGIC)
            output.writeInt(jobs.size)
            jobs.forEach { job ->
                output.writeUTF(job.id.toString())
                output.writeUTF(job.source.uri)
                output.writeUTF(job.source.title)
                output.writeUTF(job.source.mode.name)
                output.writeUTF(job.state.name)
                output.writeBoolean(job.journalId != null)
                job.journalId?.let { output.writeUTF(it.toString()) }
                output.writeUTF(job.message)
                check(buffer.size() <= LIMIT - 32)
            }
        }
        val payload = buffer.toByteArray()
        val temp = File.createTempFile("queue-", ".part", root)
        try {
            FileOutputStream(temp).use { out -> out.write(payload); out.write(digest(payload)); out.fd.sync() }
            Files.move(temp.toPath(), manifest.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { temp.delete() }
    }

    private companion object {
        val lock = Any()
        const val MAGIC = 0x514a4231
        const val MAX_JOBS = 1000
        const val LIMIT = 16 * 1024 * 1024
    }
}
