package com.conversor.clases

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.util.concurrent.CancellationException
import kotlin.math.roundToInt

class TranscriptionService : Service() {
    companion object {
        const val ACTION_START = "com.conversor.clases.TRANSCRIBE"
        const val ACTION_RESUME = "com.conversor.clases.RESUME_TRANSCRIPTION"
        const val KEY_JOB = "durable_job_id"
        const val KEY_JOB_TITLE = "durable_job_title"
        const val EXTRA_MODE = "output_mode"
        @Volatile var activeInProcess = false
            private set
        private const val PIPELINE = "parakeet-ultra-int8/1.13.6/pcm16k-28s-overlap0-adaptive-fir-render/v2"
        const val ACTION_CANCEL = "com.conversor.clases.CANCEL_TRANSCRIPTION"
        const val EXTRA_URI = "source_uri"
        const val EXTRA_TITLE = "video_title"
        const val EXTRA_VOCABULARY = "vocabulary"
        const val EXTRA_FAST_MODE = "fast_mode"
        const val PREFS = "transcription_status"
        const val OUTPUT_FILE = "transcription_partial.txt"
        const val KEY_STATE = "state"
        const val KEY_DONE = "done"
        const val KEY_CURRENT_TXT = "current_txt_ready"
        const val KEY_TOTAL = "total"
        const val KEY_BLOCK_START = "block_start"
        const val KEY_LAST_BLOCK_MS = "last_block_ms"
        const val KEY_STARTED = "started"
        const val KEY_TITLE = "title"
        const val KEY_MESSAGE = "message"
        const val KEY_HEARTBEAT = "heartbeat"
        const val KEY_AUDIO_MS = "audio_ms"
        const val KEY_DURATION_MS = "duration_ms"
        private const val CHANNEL = "transcription_progress"
        private const val NOTIFICATION_ID = 184
        private const val TAG = "ConversorClases"
    }

    private var executionToken: Any? = null
    @Volatile private var running = false
    @Volatile private var cancelled = false
    @Volatile private var timedOut = false
    @Volatile private var done = 0
    @Volatile private var total = 0
    @Volatile private var blockStart = 0L
    @Volatile private var lastBlockMs = 180_000L
    @Volatile private var title = "Clase"
    @Volatile private var confirmedAudioMs = 0L
    @Volatile private var totalAudioMs = 0L
    private val handler = Handler(Looper.getMainLooper())
    private var wakeLock: PowerManager.WakeLock? = null
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }

    private val ticker = object : Runnable {
        override fun run() {
            if (!running) return
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putLong(KEY_HEARTBEAT, System.currentTimeMillis()).apply()
            notifications.notify(NOTIFICATION_ID, buildNotification(true))
            handler.postDelayed(this, 5_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "Transcripción de clases", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                cancelled = true
                if (running) {
                    updateMessage("Cancelación solicitada. Finalizando el bloque actual…")
                } else {
                    stopSelf(startId)
                }
            }
            ACTION_START, ACTION_RESUME -> {
                if (running) return START_NOT_STICKY
                val source = intent.getStringExtra(EXTRA_URI)?.let { Uri.parse(it) }
                val resume = intent.action == ACTION_RESUME
                val resumeId = if (resume) getSharedPreferences(PREFS, MODE_PRIVATE)
                    .getString(KEY_JOB, null)?.let { runCatching { java.util.UUID.fromString(it) }.getOrNull() } else null
                if ((resume && resumeId == null) || (!resume && source == null)) {
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                executionToken = ExecutionLease.acquire()
                if (executionToken == null) {
                    publish("error", "Hay otro procesamiento activo.", 0, 0)
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                running = true
                activeInProcess = true
                cancelled = false
                timedOut = false
                done = 0
                total = 0
                blockStart = 0L
                confirmedAudioMs = 0L
                totalAudioMs = 0L
                title = intent.getStringExtra(EXTRA_TITLE) ?: "Clase"
                val mode = if (intent.getStringExtra(EXTRA_MODE) == "BOTH") "BOTH" else "TEXT"
                lastBlockMs = getSharedPreferences(PREFS, MODE_PRIVATE)
                    .getLong(KEY_LAST_BLOCK_MS, 180_000L).coerceAtLeast(1_000L)
                val started = SystemClock.elapsedRealtime()
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putString(KEY_STATE, "preparing")
                    .putString(KEY_TITLE, title)
                    .putString(KEY_MESSAGE, "Preparando modelo Parakeet Ultra…")
                    .putInt(KEY_DONE, 0)
                    .putBoolean(KEY_CURRENT_TXT, false)
                    .putInt(KEY_TOTAL, 0)
                    .putLong(KEY_AUDIO_MS, 0L)
                    .putLong(KEY_DURATION_MS, 0L)
                    .putLong(KEY_BLOCK_START, 0L)
                    .putLong(KEY_STARTED, started)
                    .putLong(KEY_HEARTBEAT, System.currentTimeMillis())
                    .apply()

                try {
                    if (Build.VERSION.SDK_INT >= 35) {
                        startForeground(
                            NOTIFICATION_ID, buildNotification(true),
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
                        )
                    } else {
                        startForeground(NOTIFICATION_ID, buildNotification(true))
                    }
                } catch (e: Exception) {
                    running = false
                    activeInProcess = false
                    publish("error", "No se pudo iniciar el servicio.", 0, 0)
                    Log.e(TAG, "SERVICIO_ERROR al iniciar", e)
                    stopSelf(startId)
                    releaseExecution()
                    return START_NOT_STICKY
                }
                handler.post(ticker)
                Thread({ process(source, startId, resumeId, mode) }, "ParakeetBackground").start()
            }
        }
        return START_NOT_STICKY
    }

    private fun process(input: Uri?, startId: Int, resumeId: java.util.UUID?, mode: String) {
        var engine: ParakeetOffline? = null
        val text = StringBuilder()
        val out = File(filesDir, OUTPUT_FILE)
        val storage = OutputStorage()
        var textPublished = false
        try {
            val debugAudit = if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                File(filesDir, "qa_segmentos.jsonl").also { it.writeText("") }
            } else null
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ConversorClases:Parakeet")
            wakeLock?.acquire(6L * 60L * 60L * 1000L)

            if (cancelled) throw CancellationException("Cancelado")
            val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
            val journal = TranscriptionJournal(File(filesDir, "transcription-jobs"))
            val saved = resumeId?.let(journal::read)
            val source = saved?.let { Uri.parse(it.job.uri) } ?: checkNotNull(input)
            val persistable = contentResolver.persistedUriPermissions.any { it.uri == source && it.isReadPermission }
            if (saved != null) {
                title = saved.job.title
                prefs.edit().putString(KEY_TITLE, title).apply()
                check(persistable) { "No hay permiso persistente para el archivo original" }
                check(saved.job.pipeline == PIPELINE) { "Cambió el proceso de transcripción" }
            }
            val identity = if (persistable) {
                updateMessage("Verificando el archivo original para recuperación…")
                sourceHash(source)
            } else null
            if (saved != null) check(saved.job.sourceHash == identity) { "Cambió el archivo original" }
            val checkpoint = saved ?: identity?.let { journal.create(source.toString(), title, mode, it, PIPELINE) }
            if (checkpoint != null) {
                check(prefs.edit().putString(KEY_JOB, checkpoint.job.id.toString())
                    .putString(KEY_JOB_TITLE, checkpoint.job.title).commit()) { "No se pudo guardar el identificador del trabajo" }
            } else {
                check(prefs.edit().remove(KEY_JOB).remove(KEY_JOB_TITLE).commit()) { "No se pudo actualizar el identificador del trabajo" }
            }
            checkpoint?.blocks?.forEach { ProcessingRules.appendSegment(text, it.text) }
            if (saved != null && saved.blocks.isNotEmpty()) {
                if (text.isNotEmpty()) {
                    storage.writeText(out, text.toString())
                    textPublished = prefs.edit().putBoolean(KEY_CURRENT_TXT, true).commit()
                    check(textPublished) { "No se pudo confirmar el TXT actual." }
                }
                done = saved.blocks.size
                confirmedAudioMs = saved.blocks.last().endFrame * 1000L / 16_000L
            }
            if (saved?.complete == true) {
                check(textPublished && RecognitionText.hasRecognizedContent(text.toString())) { "La copia guardada no contiene voz reconocible." }
                total = done
                publish("completed", "Transcripción recuperada. Lista para guardar.", done, total)
                return
            }
            updateMessage("Preparando y cargando Parakeet Ultra…")
            Log.i(TAG, "TRANSCRIPCION_INICIO_SEGUNDO_PLANO motor=parakeet_ultra")
            engine = ParakeetOffline(this)
            if (cancelled) throw CancellationException("Cancelado")
            updateMessage("Decodificando audio…")

            var previousArchived = saved != null
            var decodedThrough = 0
            StreamingPcmDecoder.forEachChunk(
                context = this,
                uri = source,
                chunkSeconds = 28,
                overlapSeconds = 0,
                isCancelled = { cancelled }
            ) { samples, index, lengthSeconds, audioFrames ->
                if (cancelled) throw CancellationException("Cancelado")
                decodedThrough = index
                if (saved != null && journal.verifyReplay(saved, index, audioFrames)) return@forEachChunk
                totalAudioMs = (lengthSeconds ?: 0L) * 1000L
                val possibleTotal = lengthSeconds?.let { ((it + 22L) / 23L).toInt() } ?: 0
                total = maxOf(total, possibleTotal, index)
                blockStart = SystemClock.elapsedRealtime()
                publish("running", "Transcribiendo bloque $index", done, total)
                val startMs = confirmedAudioMs
                val endMs = audioFrames * 1000L / 16_000L
                Log.i(TAG, "BLOQUE_INICIO numero=$index muestras=${samples.size} comienzo_audio_ms=$startMs fin_audio_ms=$endMs motor=parakeet_ultra")
                val raw = engine!!.transcribe(samples)
                val rendered = RecognitionText.render(raw)
                val part = rendered.text
                if (cancelled) throw CancellationException("Cancelado")
                checkpoint?.let { journal.append(it.job.id, TranscriptionJournal.Block(index, audioFrames, part)) }
                ProcessingRules.appendSegment(text, part)
                runCatching {
                    debugAudit?.appendText(org.json.JSONObject()
                        .put("block", index)
                        .put("startMs", startMs)
                        .put("endMs", endMs)
                        .put("timestampSource", "chunk_bounds_not_word_timestamps")
                        .put("text", part)
                        .put("rawText", raw)
                        .put("uncertaintyCount", rendered.uncertaintyCount)
                        .toString() + "\n")
                }
                // Keep the previous output at its path until the staged new text is complete.
                val previous = if (!previousArchived) File(filesDir, "transcription_previous.txt") else null
                if (text.isNotEmpty()) {
                    storage.writeText(out, text.toString(), previous)
                    previousArchived = true
                    if (!textPublished) {
                        textPublished = prefs.edit().putBoolean(KEY_CURRENT_TXT, true).commit()
                        check(textPublished) { "No se pudo confirmar el TXT actual." }
                    }
                }
                done = index
                confirmedAudioMs = endMs
                lastBlockMs = (SystemClock.elapsedRealtime() - blockStart).coerceAtLeast(1_000L)
                blockStart = 0L
                publish("running", "Bloque $index completado", done, total)
                Log.i(TAG, "BLOQUE_FIN numero=$index ms=$lastBlockMs audio_segundos=${endMs / 1000L} caracteres=${part.length}")
            }
            check(decodedThrough >= (saved?.blocks?.size ?: 0)) { "El archivo no alcanzó los bloques registrados" }
            check(RecognitionText.hasRecognizedContent(text.toString())) { "No se detectó voz reconocible en el video" }
            total = done
            checkpoint?.let { journal.complete(it.job.id) }
            publish("completed", "Transcripción completa. Lista para guardar.", done, total)
            Log.i(TAG, "TRANSCRIPCION_FIN bloques=$done")
        } catch (e: CancellationException) {
            if (!textPublished) done = 0
            val recovery = if (textPublished) "TXT parcial disponible." else "No se generó un TXT nuevo."
            publish("cancelled", "Cancelado tras $done bloques. $recovery", done, total)
            Log.w(TAG, "TRANSCRIPCION_CANCELADA bloques=$done")
        } catch (e: Throwable) {
            if (!textPublished) done = 0
            publish("error", "Error: ${e.message}. Bloques guardados de este trabajo: $done.", done, total)
            Log.e(TAG, "TRANSCRIPCION_ERROR", e)
        } finally {
            runCatching { engine?.close() }
            try {
                wakeLock?.let { if (it.isHeld) it.release() }
            } catch (_: Exception) { }
            handler.post {
                try {
                    handler.removeCallbacks(ticker)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } finally {
                    running = false
                    activeInProcess = false
                    releaseExecution()
                }
            }
        }
    }

    private fun releaseExecution() {
        executionToken?.let(ExecutionLease::release)
        executionToken = null
    }

    private fun sourceHash(source: Uri): String {
        val hash = java.security.MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(256 * 1024)
        checkNotNull(contentResolver.openInputStream(source)) { "No se pudo abrir el archivo original" }.use { stream ->
            while (true) {
                if (cancelled) throw CancellationException("Cancelado")
                val count = stream.read(buffer)
                if (count < 0) break
                hash.update(buffer, 0, count)
            }
        }
        val digest = hash.digest()
        val digits = "0123456789abcdef"
        return buildString(64) {
            for (byte in digest) {
                val n = byte.toInt() and 255
                append(digits[n shr 4])
                append(digits[n and 15])
            }
        }
    }

    @Synchronized
    private fun publish(state: String, message: String, count: Int, target: Int) {
        val finalState = if (timedOut) "error" else state
        val finalMessage = if (timedOut) "Android alcanzó el límite de procesamiento en segundo plano. Bloques guardados: $count." else message
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_STATE, finalState)
            .putString(KEY_MESSAGE, finalMessage)
            .putInt(KEY_DONE, count)
            .putInt(KEY_TOTAL, target)
            .putLong(KEY_AUDIO_MS, confirmedAudioMs)
            .putLong(KEY_DURATION_MS, totalAudioMs)
            .putLong(KEY_BLOCK_START, blockStart)
            .putLong(KEY_LAST_BLOCK_MS, lastBlockMs)
            .putLong(KEY_HEARTBEAT, System.currentTimeMillis())
            .apply()
        if (running) notifications.notify(NOTIFICATION_ID, buildNotification(true))
    }

    @Synchronized
    private fun updateMessage(message: String) {
        if (timedOut) return
        val p = getSharedPreferences(PREFS, MODE_PRIVATE)
        p.edit().putString(KEY_MESSAGE, message).apply()
        notifications.notify(NOTIFICATION_ID, buildNotification(true))
    }

    private fun estimatedProgress(): Int {
        if (totalAudioMs <= 0L) return 0
        val fraction = if (blockStart > 0L) {
            ((SystemClock.elapsedRealtime() - blockStart).toDouble() / lastBlockMs)
                .coerceIn(0.0, 0.93)
        } else 0.0
        val estimatedMs = confirmedAudioMs + (fraction * 25_000L).toLong()
        return ((estimatedMs * 100.0) / totalAudioMs).roundToInt().coerceIn(0, 99)
    }

    private fun buildNotification(active: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cancel = PendingIntent.getService(
            this, 2, Intent(this, TranscriptionService::class.java).apply { action = ACTION_CANCEL },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val body = if (total > 0) {
            "≈${estimatedProgress()}% · $done bloques terminados"
        } else "Preparando modelo o audio…"
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Conversor de Clases · $title")
            .setContentText(body)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setOngoing(active)
            .setProgress(100, estimatedProgress(), total <= 0)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancelar", cancel)
            .build()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        timedOut = true
        cancelled = true
        publish("error", "Android alcanzó el límite de procesamiento en segundo plano.", done, total)
        stopSelf(startId)
    }

    override fun onDestroy() {
        cancelled = true
        handler.removeCallbacks(ticker)
        super.onDestroy()
    }
}
