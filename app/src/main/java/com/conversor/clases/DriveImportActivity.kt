package com.conversor.clases

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.WindowManager
import android.widget.*
import java.io.File
import java.util.concurrent.CancellationException

class DriveImportActivity : Activity() {
    @Volatile private var cancelled = false
    @Volatile private var destroyed = false
    private var running = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        root.addView(TextView(this).apply { text = "Importar desde Google Drive"; textSize = 22f })
        root.addView(TextView(this).apply {
            text = "Solo archivos o carpetas públicos autorizados. La descarga usa Internet; la transcripción posterior es local. La clave API de Drive se usa únicamente en esta importación y no se guarda. Para archivos privados, usá el selector de Android."
        })
        val url = EditText(this).apply { hint = "https://drive.google.com/…"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI; isSaveEnabled = false }
        val key = EditText(this).apply { hint = "Clave API de Drive"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; isSaveEnabled = false; importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO }
        root.addView(url); root.addView(key)
        val mode = Spinner(this).apply {
            adapter = ArrayAdapter(this@DriveImportActivity, android.R.layout.simple_spinner_dropdown_item, listOf("Texto", "Audio", "Ambos"))
            setSelection(2)
        }
        root.addView(mode)
        val status = TextView(this).apply { text = "Sin importaciones activas" }
        root.addView(status)
        val start = Button(this).apply { text = "Descargar y agregar a la cola"; isAllCaps = false }
        root.addView(start)
        root.addView(Button(this).apply {
            text = "Cancelar descarga"; isAllCaps = false
            setOnClickListener { if (running) { cancelled = true; status.text = "Cancelando…" } }
        })
        root.addView(Button(this).apply { text = "Volver a la cola"; isAllCaps = false; setOnClickListener { finish() } })
        start.setOnClickListener {
            if (running) return@setOnClickListener
            val link = runCatching { DriveLink.parse(url.text.toString()) }.getOrElse {
                status.text = "Enlace de Drive no válido"; return@setOnClickListener
            }
            val apiKey = key.text.toString().trim()
            if (!apiKey.matches(Regex("[A-Za-z0-9_-]{20,200}"))) {
                status.text = "Ingresá una clave API válida restringida a Drive"; return@setOnClickListener
            }
            key.text.clear()
            val selected = PersistentJobQueue.Mode.values()[mode.selectedItemPosition]
            running = true; cancelled = false; start.isEnabled = false
            status.text = "Consultando Drive…"
            Thread {
                val queue = PersistentJobQueue(File(filesDir, "class-queue"))
                val result = runCatching {
                    PublicDriveImporter(applicationContext, queue, apiKey, { cancelled || destroyed }) { message ->
                        runOnUiThread { if (!destroyed && !cancelled) status.text = message }
                    }.import(link, selected)
                }
                runOnUiThread {
                    running = false
                    if (!destroyed) {
                        start.isEnabled = true
                        status.text = result.fold({
                            "${it.added} agregados · ${it.duplicates} duplicados · ${it.rejected} rechazados\n" + it.issues.distinct().joinToString("\n")
                        }, {
                            if (it is CancellationException) "Cancelado. Se conservan los trabajos ya agregados."
                            else "No se pudo completar la importación. Revisá acceso, clave, cuota y conexión. Se conservan los trabajos agregados."
                        })
                    }
                }
            }.start()
        }
        setContentView(ScrollView(this).apply { addView(root) })
    }
    override fun onDestroy() { destroyed = true; cancelled = true; super.onDestroy() }
}
