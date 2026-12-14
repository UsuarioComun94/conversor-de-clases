package com.conversor.clases

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.*
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors

/** Queue UI; document enumeration, metadata I/O and export stay off the main thread. */
class QueueActivity : Activity() {
    private val queue by lazy { PersistentJobQueue(File(filesDir, "class-queue")) }
    private val importer by lazy { QueueDocumentImporter(contentResolver, queue) }
    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var detail: TextView
    private lateinit var mode: Spinner
    private lateinit var list: ListView
    private lateinit var adapter: ArrayAdapter<String>
    private var jobs = emptyList<PersistentJobQueue.Job>()
    private var selected: UUID? = null
    private var exportId: UUID? = null
    private var exportKind: String? = null
    private var exportPartial = false
    private var pickerMode = PersistentJobQueue.Mode.BOTH
    private var loading = false
    private var importing = false
    @Volatile private var closed = false
    private var notice = ""
    private val refresh = object : Runnable {
        override fun run() {
            refreshJobs()
            handler.postDelayed(this, 2000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selected = savedInstanceState?.getString("selected")?.let { UUID.fromString(it) }
        exportId = savedInstanceState?.getString("exportId")?.let { UUID.fromString(it) }
        exportKind = savedInstanceState?.getString("exportKind")
        exportPartial = savedInstanceState?.getBoolean("exportPartial") ?: false
        pickerMode = savedInstanceState?.getString("pickerMode")?.let(PersistentJobQueue.Mode::valueOf) ?: PersistentJobQueue.Mode.BOTH
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        root.addView(TextView(this).apply { text = "Cola de clases"; textSize = 23f })
        status = TextView(this)
        root.addView(status)
        mode = Spinner(this).apply {
            adapter = ArrayAdapter(this@QueueActivity, android.R.layout.simple_spinner_dropdown_item, listOf("Texto", "Audio", "Ambos"))
            setSelection(pickerMode.ordinal)
        }
        root.addView(mode)
        fun action(label: String, callback: () -> Unit) = Button(this).apply {
            text = label; isAllCaps = false; setOnClickListener { callback() }
        }
        fun pair(first: Button, second: Button) {
            root.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(first, LinearLayout.LayoutParams(0, -2, 1f))
                addView(second, LinearLayout.LayoutParams(0, -2, 1f))
            })
        }
        pair(action("Agregar archivos") { pick(false) }, action("Agregar carpeta") { pick(true) })
        root.addView(action("Importar enlace de Drive") { startActivity(Intent(this, DriveImportActivity::class.java)) })
        pair(action("Procesar cola") { startQueue(null) }, action("Pausar") {
            if (QueueService.active) startService(Intent(this, QueueService::class.java).setAction(QueueService.ACTION_STOP))
        })
        adapter = ArrayAdapter(this, android.R.layout.simple_list_item_activated_1, mutableListOf<String>())
        list = ListView(this).apply {
            adapter = this@QueueActivity.adapter
            choiceMode = ListView.CHOICE_MODE_SINGLE
            setOnItemClickListener { _, _, position, _ -> selected = jobs.getOrNull(position)?.id; showDetail() }
        }
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        detail = TextView(this)
        root.addView(detail)
        pair(action("Reanudar") { selectedJob()?.let { if (it.state == PersistentJobQueue.State.INTERRUPTED) startQueue(it.id) else say("Seleccioná un trabajo interrumpido") } },
             action("Reintentar") { mutate { job -> queue.retry(job.id) } })
        pair(action("Cancelar trabajo") { mutate { job ->
            queue.finish(job.id, PersistentJobQueue.State.CANCELLED, "Cancelado por el usuario")
        } }, action("Volver") { finish() })
        pair(action("Guardar TXT") { export("txt") }, action("Guardar M4A") { export("m4a") })
        setContentView(root)
    }

    private fun selectedJob() = jobs.firstOrNull { it.id == selected }.also { if (it == null) say("Seleccioná un trabajo") }
    private fun say(message: String) { notice = message; status.text = message }

    private fun pick(folder: Boolean) {
        if (importing) return
        pickerMode = PersistentJobQueue.Mode.values()[mode.selectedItemPosition]
        startActivityForResult(if (folder) QueueDocumentImporter.folderPicker() else QueueDocumentImporter.filePicker(), if (folder) 2 else 1)
    }

    private fun startQueue(resume: UUID?) {
        if (ExecutionLease.busy || importing) { say("Hay otro procesamiento activo"); return }
        runCatching {
            startForegroundService(Intent(this, QueueService::class.java).setAction(QueueService.ACTION_RUN).apply {
                resume?.let { putExtra(QueueService.EXTRA_RESUME, it.toString()) }
            })
        }.onFailure { say("No se pudo iniciar la cola") }
    }

    private fun refreshJobs() {
        status.text = if (notice.isEmpty()) QueueService.status else "$notice\n${QueueService.status}"
        if (loading || closed) return
        loading = true
        executor.execute {
            val snapshot = runCatching {
                // Reconcile only when no worker (legacy or queue) can own the lease.
                val existing = queue.list()
                if (existing.any { it.state == PersistentJobQueue.State.RUNNING }) {
                    ExecutionLease.acquire()?.let { token ->
                        try { queue.recoverInterrupted() } finally { ExecutionLease.release(token) }
                    }
                }
                queue.list()
            }
            runOnUiThread {
                loading = false
                if (closed) return@runOnUiThread
                snapshot.onSuccess { next ->
                    if (jobs != next) {
                        jobs = next
                        adapter.clear()
                        adapter.addAll(jobs.map { "${it.source.title}\n${stateLabel(it.state)} · ${it.source.mode.name}" })
                        adapter.notifyDataSetChanged()
                        val index = jobs.indexOfFirst { it.id == selected }
                        if (index >= 0) list.setItemChecked(index, true)
                        else { list.clearChoices(); selected = null }
                    }
                    showDetail()
                }.onFailure { say("No se pudo leer la cola; no se modificaron los archivos") }
            }
        }
    }

    private fun stateLabel(state: PersistentJobQueue.State) = when (state) {
        PersistentJobQueue.State.QUEUED -> "Pendiente"
        PersistentJobQueue.State.RUNNING -> "En proceso"
        PersistentJobQueue.State.INTERRUPTED -> "Interrumpido"
        PersistentJobQueue.State.COMPLETED -> "Completado"
        PersistentJobQueue.State.FAILED -> "Fallido"
        PersistentJobQueue.State.CANCELLED -> "Cancelado"
    }

    private fun showDetail() {
        val job = jobs.firstOrNull { it.id == selected }
        detail.text = if (job == null) "Seleccioná un trabajo para ver sus resultados"
        else "${job.source.title} · ${stateLabel(job.state)}\n${job.message}"
    }

    private fun mutate(action: (PersistentJobQueue.Job) -> Any) {
        val job = selectedJob() ?: return
        if (ExecutionLease.busy) { say("Detené la cola antes de modificar trabajos"); return }
        executor.execute {
            val result = runCatching {
                val token = ExecutionLease.acquire() ?: error("Hay otro procesamiento activo")
                try { action(job) } finally { ExecutionLease.release(token) }
            }
            runOnUiThread { if (!closed) { say(if (result.isSuccess) "Cola actualizada" else result.exceptionOrNull()?.message ?: "No se pudo modificar"); refreshJobs() } }
        }
    }

    private fun export(kind: String) {
        val job = selectedJob() ?: return
        if (job.state == PersistentJobQueue.State.RUNNING || job.state == PersistentJobQueue.State.QUEUED) {
            say("Pausá el trabajo antes de guardar resultados parciales")
            return
        }
        val file = queue.resultFile(job.id, kind)
        if (!file.isFile || file.length() <= 0) { say("Archivo no disponible"); return }
        if (job.state == PersistentJobQueue.State.COMPLETED) chooseDestination(job, kind, false)
        else android.app.AlertDialog.Builder(this)
            .setTitle("Guardar resultado parcial")
            .setMessage("El trabajo no terminó correctamente. El archivo puede estar incompleto o no ser válido. Se exportará con un nombre identificado como parcial.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Guardar parcial") { _, _ -> chooseDestination(job, kind, true) }
            .show()
    }

    private fun chooseDestination(job: PersistentJobQueue.Job, kind: String, partial: Boolean) {
        exportId = job.id
        exportKind = kind
        exportPartial = partial
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = if (kind == "txt") "text/plain" else "audio/mp4"
            putExtra(Intent.EXTRA_TITLE, ProcessingRules.safeBaseName(job.source.title).ifBlank { "Clase" } + "-" + job.id.toString().take(8) + (if (partial) "-parcial" else "") + "." + kind)
        }, 3)
    }

    @Deprecated("SAF result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) {
            if (requestCode == 3) { exportId = null; exportKind = null; exportPartial = false }
            return
        }
        if (requestCode == 1 || requestCode == 2) {
            val chosen = pickerMode
            importing = true
            executor.execute {
                val result = runCatching {
                    if (requestCode == 1) importer.importFiles(data, chosen)
                    else importer.importFolder(requireNotNull(data.data), chosen) { closed }
                }
                runOnUiThread {
                    importing = false
                    if (!closed) {
                        say(result.fold({ "${it.added.size} agregados · ${it.duplicates} duplicados · ${it.rejected.size} rechazados" },
                            { it.message ?: "Importación fallida" }))
                        refreshJobs()
                    }
                }
            }
        } else if (requestCode == 3) {
            val id = exportId
            val kind = exportKind
            val target = data.data
            val partial = exportPartial
            exportId = null; exportKind = null; exportPartial = false
            if (id == null || kind == null || target == null) { say("Destino no disponible"); return }
            executor.execute {
                val result = runCatching {
                    val token = if (partial) ExecutionLease.acquire() ?: error("Hay otro procesamiento activo") else null
                    try {
                        val job = queue.list().single { it.id == id }
                        check(if (partial) job.state in setOf(PersistentJobQueue.State.INTERRUPTED,
                            PersistentJobQueue.State.FAILED, PersistentJobQueue.State.CANCELLED)
                            else job.state == PersistentJobQueue.State.COMPLETED)
                        val file = queue.resultFile(id, kind)
                        check(file.isFile && file.length() > 0)
                        ExportIntegrity.copy(file,
                            { contentResolver.openOutputStream(target, "wt") ?: throw java.io.IOException("Destino no disponible") },
                            { contentResolver.openInputStream(target) ?: throw java.io.IOException("No se puede releer el destino") })
                    } finally { token?.let(ExecutionLease::release) }
                }
                runOnUiThread { if (!closed) say(result.fold({
                    if (it == ExportIntegrity.Result.VERIFIED) "Archivo guardado y verificado"
                    else "Archivo escrito; destino sin verificar. Resultado local conservado."
                }, { "Error al guardar; resultado local conservado" })) }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("selected", selected?.toString())
        outState.putString("exportId", exportId?.toString())
        outState.putString("exportKind", exportKind)
        outState.putBoolean("exportPartial", exportPartial)
        outState.putString("pickerMode", pickerMode.name)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() { super.onResume(); handler.removeCallbacks(refresh); handler.post(refresh) }
    override fun onPause() { handler.removeCallbacks(refresh); super.onPause() }
    override fun onDestroy() { closed = true; handler.removeCallbacks(refresh); executor.shutdown(); super.onDestroy() }
}
