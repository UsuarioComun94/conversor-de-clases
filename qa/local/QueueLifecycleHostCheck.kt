package com.conversor.clases

import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

fun main() {
    val root = Files.createTempDirectory("queue-lifecycle").toFile()
    val pool = Executors.newFixedThreadPool(8)
    try {
        val ready = CountDownLatch(8)
        val release = CountDownLatch(1)
        val results = (1..8).map {
            pool.submit<Boolean> {
                val token = ExecutionLease.acquire()
                ready.countDown()
                check(release.await(10, TimeUnit.SECONDS))
                if (token != null) ExecutionLease.release(token)
                token != null
            }
        }
        check(ready.await(10, TimeUnit.SECONDS) && ExecutionLease.busy)
        check(runCatching { ExecutionLease.release(Any()) }.isFailure)
        release.countDown()
        check(results.count { it.get(10, TimeUnit.SECONDS) } == 1 && !ExecutionLease.busy)
        val mode = "BOTH".let(PersistentJobQueue.Mode::valueOf)
        val queue = PersistentJobQueue(root)
        val initial = queue.enqueue(listOf(PersistentJobQueue.Source("content://test/class", "Clase", mode))).single()
        check(queue.claimNext()!!.id == initial.id)
        val journal = UUID.randomUUID()
        queue.attachJournal(initial.id, journal)
        queue.prepareResults(initial.id)
        queue.resultFile(initial.id, "txt").writeText("Parcial á")
        queue.interrupt(initial.id, "Timeout")
        val reopened = PersistentJobQueue(root)
        check(reopened.recoverInterrupted().single().journalId == journal)
        check(runCatching { reopened.claimNext() }.isFailure)
        check(reopened.resume(initial.id).journalId == journal)
        reopened.finish(initial.id, PersistentJobQueue.State.CANCELLED)
        val retry = reopened.retry(initial.id)
        check(retry.id != initial.id && retry.journalId == null && retry.state == PersistentJobQueue.State.QUEUED)
        check(runCatching { reopened.retry(initial.id) }.isFailure)
        check(reopened.enqueue(listOf(initial.source)).isEmpty())
        check(reopened.resultFile(initial.id, "txt").readText() == "Parcial á")
        check(!reopened.resultFile(retry.id, "txt").exists())
        check(reopened.claimNext()!!.id == retry.id)
        check(runCatching { reopened.finish(retry.id, PersistentJobQueue.State.COMPLETED) }.isFailure)
        reopened.finish(retry.id, PersistentJobQueue.State.FAILED)
        println("QUEUE_LIFECYCLE_HOST_PASS: exclusive lease, interruption, journal, retry isolation, duplicate guard, incomplete result rejection")
    } finally {
        pool.shutdownNow()
        root.deleteRecursively()
    }
}
