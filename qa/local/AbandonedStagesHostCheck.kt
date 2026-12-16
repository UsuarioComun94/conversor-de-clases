package com.conversor.clases

import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

fun main() {
    val root = Files.createTempDirectory("conversor-stage-check")
    try {
        val drive = Files.createDirectory(root.resolve("drive"))
        val old = Files.createTempFile(drive, "download-", ".part")
        val negative = Files.write(drive.resolve("download--321.part"), byteArrayOf(9))
        val confirmed = Files.write(drive.resolve("a".repeat(64)), byteArrayOf(1))
        val unknown = Files.write(drive.resolve("download-manual.part"), byteArrayOf(2))
        val directory = Files.createDirectory(drive.resolve("download-999.part"))
        val symlink = Files.createSymbolicLink(drive.resolve("download-888.part"), confirmed)
        val ready = CountDownLatch(1)
        val release = CountDownLatch(1)
        val done = CountDownLatch(1)
        var workerError: Throwable? = null
        lateinit var active: java.nio.file.Path
        val worker = thread {
            try {
                AbandonedStages.withDriveImport(drive.toFile()) {
                    active = Files.createTempFile(drive, "download-", ".part")
                    ready.countDown()
                    check(release.await(5, TimeUnit.SECONDS))
                }
            } catch (t: Throwable) { workerError = t } finally { done.countDown() }
        }
        check(ready.await(5, TimeUnit.SECONDS))
        try {
            check(!Files.exists(old))
            check(!Files.exists(negative))
            check(Files.readAllBytes(confirmed).contentEquals(byteArrayOf(1)))
            check(Files.readAllBytes(unknown).contentEquals(byteArrayOf(2)))
            check(Files.isDirectory(directory))
            check(Files.isSymbolicLink(symlink))
            check(runCatching { AbandonedStages.withDriveImport(drive.toFile()) { error("ran second import") } }.exceptionOrNull()?.message == "Ya hay una importación de Drive activa")
            check(Files.exists(active))
        } finally { release.countDown(); check(done.await(5, TimeUnit.SECONDS)); worker.join() }
        check(workerError == null)
        check(runCatching { AbandonedStages.withDriveImport(drive.toFile()) { error("network failure") } }.exceptionOrNull()?.message == "network failure")
        check(!Files.exists(active))
        check(AbandonedStages.withDriveImport(drive.toFile()) { 7 } == 7)
        val job = Files.createDirectory(root.resolve("job"))
        val staged = Files.createTempFile(job, ".conversor-output-", ".tmp")
        val result = Files.write(job.resolve("transcription.txt"), byteArrayOf(3))
        val marker = Files.write(job.resolve("audio.checkpoint"), byteArrayOf(4))
        val other = Files.write(job.resolve(".conversor-output-manual.tmp"), byteArrayOf(5))
        val link = Files.createSymbolicLink(job.resolve(".conversor-output-111.tmp"), result)
        check(AbandonedStages.discardJobOutput(job.toFile()) == 1)
        check(!Files.exists(staged))
        check(Files.readAllBytes(result).contentEquals(byteArrayOf(3)))
        check(Files.readAllBytes(marker).contentEquals(byteArrayOf(4)))
        check(Files.readAllBytes(other).contentEquals(byteArrayOf(5)))
        check(Files.isSymbolicLink(link))
        check(AbandonedStages.discardJobOutput(job.toFile()) == 0)
        val directoryLink = Files.createSymbolicLink(root.resolve("job-link"), job)
        check(runCatching { AbandonedStages.discardJobOutput(directoryLink.toFile()) }.isFailure)
        println("ABANDONED_STAGES_HOST_PASS: 20 assertions")
    } finally {
        Files.walk(root).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) } }
    }
}
