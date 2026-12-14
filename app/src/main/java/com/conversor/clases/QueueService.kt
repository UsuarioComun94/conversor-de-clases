package com.conversor.clases

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import java.io.File
import java.util.UUID

/** Non-exported foreground worker, started only by an explicit user action. */
class QueueService : Service() {
    companion object {
        const val ACTION_RUN = "com.conversor.clases.QUEUE_RUN"
        const val ACTION_STOP = "com.conversor.clases.QUEUE_STOP"
        const val EXTRA_RESUME = "resume_id"
        @Volatile var active = false
            private set
        @Volatile var status = "Cola detenida"
            private set
        private const val CHANNEL = "class_queue"
        private const val NOTIFICATION_ID = 185
    }

    @Volatile private var stop = false
    @Volatile private var interrupted = false
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Cola de clases", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            interrupted = true
            stop = true
            status = "Pausando; esperando el bloque actual"
            if (!active) stopSelf(startId)
            return START_NOT_STICKY
        }
        if (intent?.action != ACTION_RUN) {
            if (!active) stopSelf(startId)
            return START_NOT_STICKY
        }
        if (active) return START_NOT_STICKY
        val token = ExecutionLease.acquire()
        if (token == null) {
            status = "Hay otro procesamiento activo"
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val resume = intent.getStringExtra(EXTRA_RESUME)
        active = true
        stop = false
        interrupted = false
        status = "Preparando cola"
        try {
            if (Build.VERSION.SDK_INT >= 35) {
                startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
            } else startForeground(NOTIFICATION_ID, notification())
            Thread({ runQueue(token, resume) }, "ConversorQueue").start()
        } catch (e: Exception) {
            status = "No se pudo iniciar la cola"
            active = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            ExecutionLease.release(token)
        }
        return START_NOT_STICKY
    }

    private fun runQueue(token: Any, resume: String?) {
        var wakeLock: PowerManager.WakeLock? = null
        try {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ConversorClases:Queue")
            wakeLock.acquire(6L * 60 * 60 * 1000)
            val queue = PersistentJobQueue(File(filesDir, "class-queue"))
            val previous = queue.recoverInterrupted()
            val processor = QueuedJobProcessor(this, queue, { stop }, { interrupted }) { _, blocks, frames ->
                status = "Bloques confirmados: $blocks · Audio: ${frames / 16000}s"
                if (!interrupted) notifications.notify(NOTIFICATION_ID, notification())
            }
            if (previous.isNotEmpty()) {
                if (resume == null || previous.single().id != UUID.fromString(resume)) {
                    status = "Hay un trabajo interrumpido. Elegí Reanudar o Cancelar."
                    return
                }
                if (!stop) {
                    val result = processor.resume(previous.single().id)
                    if (result.state == PersistentJobQueue.State.INTERRUPTED) {
                        status = result.message
                        return
                    }
                }
            } else check(resume == null) { "El trabajo ya no está interrumpido" }
            while (!stop) {
                status = "Procesando siguiente archivo"
                notifications.notify(NOTIFICATION_ID, notification())
                val result = processor.processNext() ?: break
                if (result.state == PersistentJobQueue.State.INTERRUPTED) {
                    status = result.message
                    return
                }
            }
            status = if (interrupted) "Cola pausada; reanudación disponible si hay un trabajo interrumpido"
                else if (stop) "Cola detenida; resultados conservados" else "Cola finalizada"
        } catch (e: Exception) {
            status = "Cola detenida por un error. Revisá los trabajos."
        } finally {
            runCatching { wakeLock?.let { if (it.isHeld) it.release() } }
            // Hold the lease until native inference and all writes have returned.
            android.os.Handler(mainLooper).post {
                try {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } finally {
                    active = false
                    ExecutionLease.release(token)
                }
            }
        }
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(this, 11, Intent(this, QueueActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val cancel = PendingIntent.getService(this, 12, Intent(this, QueueService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Conversor de Clases · Cola")
            .setContentText(status)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Pausar cola", cancel)
            .build()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        interrupted = true
        stop = true
        status = "Límite de Android alcanzado; conservando progreso"
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    override fun onDestroy() {
        if (active) {
            interrupted = true
            stop = true
        }
        super.onDestroy()
    }
}
