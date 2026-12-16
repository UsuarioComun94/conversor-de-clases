package com.conversor.clases

import android.content.Context
import android.net.Uri
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CancellationException

/** Synchronous queue worker. Caller must own a single foreground execution lease. */
internal class QueuedJobProcessor(
    private val context: Context,
    private val queue: PersistentJobQueue,
    private val cancelled: () -> Boolean = { false },
    private val interrupted: () -> Boolean = { false },
    private val onProgress: (UUID, Int, Long) -> Unit = { _, _, _ -> }
) {
    private val journal = TranscriptionJournal(File(context.filesDir, "transcription-jobs"))
    private val storage = OutputStorage()

    fun processNext(): PersistentJobQueue.Job? {
        if (cancelled()) return null
        return queue.claimNext()?.let(::process)
    }

    fun resume(id: UUID): PersistentJobQueue.Job {
        checkCancellation()
        return process(queue.resume(id))
    }

    private fun process(job: PersistentJobQueue.Job): PersistentJobQueue.Job {
        try {
            checkCancellation()
            val source = Uri.parse(job.source.uri)
            val folder = queue.prepareResults(job.id)
            AbandonedStages.discardJobOutput(folder)
            val identity = sourceHash(source)
            if (source.authority == context.packageName + ".drive-sources") {
                check(source.pathSegments.singleOrNull() == identity) { "La descarga local no coincide con su SHA256" }
            }
            val identityFile = File(folder, "source.sha256")
            if (identityFile.exists()) {
                check(identityFile.readText(Charsets.UTF_8) == identity) { "Cambió el archivo original" }
            } else {
                check(job.journalId == null && !queue.resultFile(job.id, "txt").exists() &&
                    !queue.resultFile(job.id, "m4a").exists()) { "Falta la identidad del trabajo anterior" }
                storage.writeText(identityFile, identity)
            }

            var audioError: Exception? = null
            if (job.source.mode != PersistentJobQueue.Mode.TEXT) {
                try {
                    val target = queue.resultFile(job.id, "m4a")
                    val marker = File(folder, "audio.checkpoint")
                    if (!AudioCheckpoint.matches(marker, identity, target, ::checkCancellation)) {
                        AudioOutput.write(context, source, target, cancelled)
                        checkCancellation()
                        check(sourceHash(source) == identity) { "El archivo original cambió durante la extracción" }
                        storage.writeText(marker, AudioCheckpoint.record(identity, target, ::checkCancellation))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: StoragePressureException) {
                    throw e
                } catch (e: Exception) {
                    if (job.source.mode == PersistentJobQueue.Mode.AUDIO) throw e
                    audioError = e
                }
            }
            if (job.source.mode != PersistentJobQueue.Mode.AUDIO) {
                transcribe(job, source, identity)
            }
            checkCancellation()
            check(sourceHash(source) == identity) { "El archivo original cambió durante el procesamiento" }
            if (audioError != null) throw IllegalStateException("Audio no disponible; TXT conservado", audioError)
            checkCancellation()
            return queue.finish(job.id, PersistentJobQueue.State.COMPLETED)
        } catch (e: CancellationException) {
            return if (interrupted()) queue.interrupt(job.id, "Interrumpido; se conserva el progreso confirmado")
            else queue.finish(job.id, PersistentJobQueue.State.CANCELLED, "Cancelado; se conserva el progreso confirmado")
        } catch (e: StoragePressureException) {
            return queue.interrupt(job.id, "Espacio insuficiente; liberá espacio y reanudá el trabajo. " + e.message)
        } catch (e: Exception) {
            return if (interrupted() && cancelled()) queue.interrupt(job.id, "Interrumpido; se conserva el progreso confirmado")
            else queue.finish(job.id, PersistentJobQueue.State.FAILED, e.message ?: "No se pudo procesar el archivo")
        }
    }

    private fun transcribe(job: PersistentJobQueue.Job, source: Uri, identity: String) {
        val snapshot = job.journalId?.let(journal::read) ?: journal.create(
            source.toString(), job.source.title, job.source.mode.name, identity, PIPELINE
        ).also { queue.attachJournal(job.id, it.job.id) }
        check(snapshot.job.uri == source.toString() && snapshot.job.sourceHash == identity &&
            snapshot.job.mode == job.source.mode.name && snapshot.job.pipeline == PIPELINE) { "Registro incompatible" }
        val text = StringBuilder()
        snapshot.blocks.forEach { ProcessingRules.appendSegment(text, it.text) }
        val target = queue.resultFile(job.id, "txt")
        if (text.isNotBlank()) storage.writeText(target, text.toString())
        if (snapshot.complete) {
            check(RecognitionText.hasRecognizedContent(text.toString())) { "No se detectó voz reconocible" }
            return
        }
        var decodedThrough = 0
        ParakeetOffline(context).use { engine ->
            StreamingPcmDecoder.forEachChunk(context, source, chunkSeconds = 28, overlapSeconds = 0, isCancelled = cancelled) {
                samples, index, _, frames ->
                checkCancellation()
                decodedThrough = index
                if (!journal.verifyReplay(snapshot, index, frames)) {
                    val part = RecognitionText.render(engine.transcribe(samples)).text
                    checkCancellation()
                    journal.append(snapshot.job.id, TranscriptionJournal.Block(index, frames, part))
                    ProcessingRules.appendSegment(text, part)
                    if (text.isNotBlank()) storage.writeText(target, text.toString())
                }
                onProgress(job.id, index, frames)
            }
        }
        check(decodedThrough >= snapshot.blocks.size) { "El archivo no alcanzó el punto guardado" }
        check(RecognitionText.hasRecognizedContent(text.toString())) { "No se detectó voz reconocible" }
        journal.complete(snapshot.job.id)
    }

    private fun sourceHash(source: Uri): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(256 * 1024)
        checkNotNull(context.contentResolver.openInputStream(source)) { "No se pudo abrir el archivo original" }.use { stream ->
            while (true) {
                checkCancellation()
                val count = stream.read(buffer)
                if (count < 0) break
                if (count > 0) digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    private fun checkCancellation() {
        if (cancelled()) throw CancellationException("Cancelado")
    }

    private companion object {
        const val PIPELINE = "parakeet-ultra-int8/1.13.6/pcm16k-28s-overlap0-adaptive-fir-render/queue-v2"
    }
}
