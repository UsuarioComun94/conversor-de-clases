package com.conversor.clases

import java.nio.file.Files
import java.util.UUID

fun main() {
    val root = Files.createTempDirectory("queue-check").toFile()
    try {
        val q = PersistentJobQueue(root)
        val a = PersistentJobQueue.Source("content://provider/a", "Clase á", PersistentJobQueue.Mode.BOTH)
        val b = PersistentJobQueue.Source("content://provider/b", "Clase b", PersistentJobQueue.Mode.AUDIO)
        val jobs = q.enqueue(listOf(a, a, b))
        check(jobs.size == 2 && q.enqueue(listOf(a)).isEmpty())
        val first = q.claimNext()!!
        check(first.id == jobs[0].id && runCatching { q.claimNext() }.isFailure)
        val journal = UUID.randomUUID()
        q.attachJournal(first.id, journal)
        val reopened = PersistentJobQueue(root)
        check(reopened.list()[0].journalId == journal)
        check(reopened.recoverInterrupted().single().id == first.id)
        check(runCatching { reopened.claimNext() }.isFailure)
        reopened.resume(first.id)
        check(runCatching { reopened.attachJournal(first.id, UUID.randomUUID()) }.isFailure)
        check(runCatching { reopened.finish(first.id, PersistentJobQueue.State.COMPLETED) }.isFailure)
        reopened.prepareResults(first.id)
        reopened.resultFile(first.id, "txt").writeText("Texto á")
        reopened.resultFile(first.id, "m4a").writeBytes(byteArrayOf(1))
        reopened.finish(first.id, PersistentJobQueue.State.COMPLETED)
        val second = reopened.claimNext()!!
        check(second.id == jobs[1].id && reopened.resultFile(second.id, "m4a") != reopened.resultFile(first.id, "m4a"))
        reopened.finish(second.id, PersistentJobQueue.State.FAILED, "Error de formato")
        check(reopened.claimNext() == null && reopened.resultFile(first.id, "txt").readText() == "Texto á")
        val manifest = root.resolve("queue.bin")
        val good = manifest.readBytes()
        manifest.writeBytes(good.copyOf().also { it[10] = (it[10].toInt() xor 1).toByte() })
        check(runCatching { reopened.list() }.isFailure)
        manifest.writeBytes(good)
        check(reopened.list().map { it.state } == listOf(PersistentJobQueue.State.COMPLETED, PersistentJobQueue.State.FAILED))
        println("QUEUE_HOST_PASS: persistence, dedup, claim, interruption, journal, result isolation, failure, checksum")
    } finally { root.deleteRecursively() }
}
