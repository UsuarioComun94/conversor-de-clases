package com.conversor.clases

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.CancellationException

class MainActivity : Activity() {
    private companion object {
        const val PICK_VIDEO = 1001
        const val SAVE_AUDIO = 1002
        const val SAVE_TEXT = 1004
        val BLUE = 0xFF1368D6.toInt()
        val NAVY = 0xFF142845.toInt()
        val TEAL = 0xFF009F9A.toInt()
        val MUTED = 0xFF60728C.toInt()
        val BG = 0xFFF4F8FE.toInt()
        val OUTLINE = 0xFFDCE6F4.toInt()
    }

    private enum class Output { TEXT, AUDIO, BOTH }
    private var output = Output.BOTH
    private var videoUri: Uri? = null
    private var videoName = "video.mp4"
    private var extracting = false
    @Volatile private var cancelExtraction = false
    private var showHomeAfterCompletion = false
    private lateinit var resumeJobButton: Button
    private var pendingServiceStart = false
    private var audioError: String? = null
    private var currentScreen = ""
    private var pendingExportGeneration: String? = null

    private lateinit var home: LinearLayout
    private lateinit var progressScreen: LinearLayout
    private lateinit var resultScreen: LinearLayout
    private lateinit var videoLabel: TextView
    private lateinit var status: TextView
    private lateinit var progressLabel: TextView
    private lateinit var progressDetails: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var resultHeading: TextView
    private lateinit var textResult: TextView
    private lateinit var audioResult: TextView
    private lateinit var previewText: TextView
    private lateinit var exportTextButton: Button
    private lateinit var exportAudioButton: Button
    private lateinit var copyButton: Button
    private lateinit var partialButton: Button
    private lateinit var processButton: Button
    private lateinit var textChoice: Button
    private lateinit var audioChoice: Button
    private lateinit var bothChoice: Button

    private val handler = Handler(Looper.getMainLooper())
    private val audioFile get() = File(filesDir, "audio_result.m4a")
    private val outputPrefs get() = getSharedPreferences("ui_processing", MODE_PRIVATE)

    private fun resultIsCurrent(kind: String): Boolean {
        val mode = outputPrefs.getString("output", Output.BOTH.name)
        val file = if (kind == "txt") transcriptFile else audioFile
        if (!file.isFile || file.length() <= 0L) return false
        return if (kind == "txt") {
            mode != Output.AUDIO.name && getSharedPreferences(TranscriptionService.PREFS, MODE_PRIVATE)
                .getBoolean(TranscriptionService.KEY_CURRENT_TXT, false)
        } else mode != Output.TEXT.name && outputPrefs.getBoolean("current_audio_ready", false)
    }
    private val transcriptFile get() = File(filesDir, TranscriptionService.OUTPUT_FILE)

    private val refreshTicker = object : Runnable {
        override fun run() {
            refreshFromService()
            handler.postDelayed(this, 900L)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + .5f).toInt()

    private fun rounded(color: Int, border: Int? = null, radius: Int = 18): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (border != null) setStroke(dp(1), border)
        }

    private fun text(value: String, size: Float = 15f, color: Int = NAVY, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
            includeFontPadding = true
        }

    private fun button(label: String, strong: Boolean = false): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(if (strong) Color.WHITE else BLUE)
            background = rounded(if (strong) BLUE else 0xFFE9F2FF.toInt(), null, 13)
            elevation = 0f
            minimumHeight = dp(49)
        }

    private fun vertical(gap: Int = 0): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        if (gap > 0) setPadding(dp(gap), dp(gap), dp(gap), dp(gap))
    }

    private fun addSpace(target: LinearLayout, height: Int = 12) {
        target.addView(View(this), LinearLayout.LayoutParams(1, dp(height)))
    }

    private fun card(): LinearLayout = vertical(17).apply {
        background = rounded(Color.WHITE, OUTLINE, 19)
        elevation = dp(2).toFloat()
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) }
    }

    private fun addTitle(target: LinearLayout, heading: String, hint: String? = null) {
        target.addView(text(heading, 17f, NAVY, true))
        if (hint != null) {
            addSpace(target, 5)
            target.addView(text(hint, 13f, MUTED))
        }
        addSpace(target, 14)
    }

    private fun selectorButton(label: String, kind: Output): Button = button(label).apply {
        setOnClickListener {
            output = kind
            updateSelections()
        }
    }

    private fun updateSelections() {
        if (!::textChoice.isInitialized) return
        listOf(Triple(textChoice, Output.TEXT, "Texto"),
            Triple(audioChoice, Output.AUDIO, "Audio"),
            Triple(bothChoice, Output.BOTH, "Ambos")).forEach { (view, kind, title) ->
            val selected = output == kind
            view.text = if (selected) "✓ $title" else title
            view.setTextColor(if (selected) BLUE else MUTED)
            view.background = rounded(if (selected) 0xFFEAF3FF.toInt() else Color.WHITE,
                if (selected) BLUE else OUTLINE, 12)
        }
    }

    private fun show(screen: String) {
        if (currentScreen == screen) return
        currentScreen = screen
        home.visibility = if (screen == "home") View.VISIBLE else View.GONE
        progressScreen.visibility = if (screen == "progress") View.VISIBLE else View.GONE
        resultScreen.visibility = if (screen == "result") View.VISIBLE else View.GONE
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingExportGeneration = savedInstanceState?.getString("pending_export_generation")
        window.statusBarColor = Color.WHITE
        window.navigationBarColor = BG
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1810)
        }

        val root = vertical().apply {
            setPadding(dp(18), dp(20), dp(18), dp(32))
            setBackgroundColor(BG)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val mark = ImageView(this).apply {
            setImageResource(R.drawable.brand_mark)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Ícono de Conversor de Clases"
        }
        header.addView(mark, LinearLayout.LayoutParams(dp(66), dp(66)))
        val heading = vertical().apply { setPadding(dp(10), 0, 0, 0) }
        heading.addView(text("Conversor de Clases", 20f, NAVY, true))
        heading.addView(text("Tus clases en texto y audio", 13f, MUTED))
        header.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(header)
        addSpace(root, 8)
        root.addView(text("●  MOTOR OFFLINE · PARAKEET ULTRA", 11f, TEAL, true))
        addSpace(root, 20)

        home = vertical()
        progressScreen = vertical()
        resultScreen = vertical()
        root.addView(home)
        root.addView(progressScreen)
        root.addView(resultScreen)

        val sourceCard = card()
        addTitle(sourceCard, "1   Origen de la clase", "Elegí un video almacenado en el teléfono o disponible desde Archivos.")
        val choose = button("▣   Elegir video", true)
        choose.setOnClickListener {
            if (isTranscribing()) {
                Toast.makeText(this, "Primero completá o cancelá la transcripción actual", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "video/*"
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            }, PICK_VIDEO)
        }
        sourceCard.addView(choose, LinearLayout.LayoutParams(-1, dp(51)))
        addSpace(sourceCard, 10)
        videoLabel = text("Todavía no seleccionaste un archivo", 13f, MUTED)
        sourceCard.addView(videoLabel)
        addSpace(sourceCard, 8)
        sourceCard.addView(text("Enlaces públicos de Drive: disponibles desde Cola de clases. La transcripción es local.", 12f, MUTED))
        home.addView(sourceCard)

        val outputCard = card()
        addTitle(outputCard, "2   ¿Qué querés obtener?")
        val choices = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        textChoice = selectorButton("Texto", Output.TEXT)
        audioChoice = selectorButton("Audio", Output.AUDIO)
        bothChoice = selectorButton("Ambos", Output.BOTH)
        listOf(textChoice, audioChoice, bothChoice).forEachIndexed { i, item ->
            choices.addView(item, LinearLayout.LayoutParams(0, dp(49), 1f).apply {
                if (i != 2) rightMargin = dp(6)
            })
        }
        outputCard.addView(choices)
        addSpace(outputCard, 9)
        outputCard.addView(text("Audio M4A: conserva AAC o convierte pistas compatibles. El TXT usa Parakeet Ultra.", 12f, MUTED))
        home.addView(outputCard)

        val destinationCard = card()
        addTitle(destinationCard, "3   ¿Dónde querés guardarlo?")
        destinationCard.addView(text("Teléfono o Google Drive", 15f, NAVY, true))
        addSpace(destinationCard, 6)
        destinationCard.addView(text("Al terminar, tocá Guardar y elegí la carpeta desde el selector de Android. También podés seleccionar Drive si está disponible.", 13f, MUTED))
        home.addView(destinationCard)

        processButton = button("▶   Procesar clase", true).apply {
            isEnabled = false
            setOnClickListener { videoUri?.let(::startProcessing) }
        }
        home.addView(processButton, LinearLayout.LayoutParams(-1, dp(56)))
        resumeJobButton = button("Reanudar última transcripción").apply {
            visibility = View.GONE
            setOnClickListener { resumeLastTranscription() }
        }
        home.addView(resumeJobButton)
        home.addView(button("Cola de clases").apply {
            setOnClickListener { startActivity(Intent(this@MainActivity, QueueActivity::class.java)) }
        })
        addSpace(home, 10)
        home.addView(text("Procesamiento dentro del celular. No se sube tu clase a ningún servidor.", 12f, MUTED))

        val progressCard = card()
        addTitle(progressCard, "Procesando tu clase", "Podés dejar la app en segundo plano mientras se transcribe.")
        status = text("Preparando…", 15f, NAVY, true)
        progressCard.addView(status)
        addSpace(progressCard, 18)
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(BLUE)
        }
        progressCard.addView(progressBar, LinearLayout.LayoutParams(-1, dp(9)))
        addSpace(progressCard, 12)
        progressLabel = text("Preparando modelo y audio…", 14f, NAVY, true)
        progressCard.addView(progressLabel)
        addSpace(progressCard, 10)
        progressDetails = text("La primera carga del motor puede requerir espacio adicional.", 13f, MUTED)
        progressCard.addView(progressDetails)
        progressScreen.addView(progressCard)
        val background = button("▣   Segundo plano")
        background.setOnClickListener { moveTaskToBack(true) }
        progressScreen.addView(background)
        addSpace(progressScreen, 8)
        val cancel = button("✕   Cancelar")
        cancel.setOnClickListener {
            cancelExtraction = true
            if (!extracting) startService(Intent(this, TranscriptionService::class.java).apply {
                action = TranscriptionService.ACTION_CANCEL
            })
            status.text = "Cancelación solicitada. Esperando a finalizar el bloque…"
        }
        progressScreen.addView(cancel)
        addSpace(progressScreen, 8)
        partialButton = button("Guardar TXT parcial")
        partialButton.isEnabled = false
        partialButton.setOnClickListener {
            saveDocument("text/plain", safeBaseName() + "_parcial.txt", SAVE_TEXT)
        }
        progressScreen.addView(partialButton)
        addSpace(progressScreen, 8)
        val backFromProgress = button("Volver al inicio")
        backFromProgress.setOnClickListener { show("home") }
        progressScreen.addView(backFromProgress)

        val successCard = card()
        val successIcon = text("✓", 58f, TEAL, true).apply { gravity = Gravity.CENTER_HORIZONTAL }
        successCard.addView(successIcon)
        resultHeading = text("¡Proceso completado!", 22f, NAVY, true).apply { gravity = Gravity.CENTER_HORIZONTAL }
        successCard.addView(resultHeading)
        addSpace(successCard, 8)
        successCard.addView(text("Tus archivos se generaron en el dispositivo.", 13f, MUTED).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        resultScreen.addView(successCard)

        val txtCard = card()
        addTitle(txtCard, "TXT · Transcripción")
        textResult = text("Comprobando archivo…", 13f, MUTED)
        txtCard.addView(textResult)
        addSpace(txtCard, 12)
        previewText = text("", 12f, MUTED)
        txtCard.addView(previewText)
        addSpace(txtCard, 12)
        exportTextButton = button("Guardar TXT", true)
        exportTextButton.setOnClickListener {
            saveDocument("text/plain", safeBaseName() + "_transcripcion.txt", SAVE_TEXT)
        }
        txtCard.addView(exportTextButton)
        addSpace(txtCard, 6)
        copyButton = button("Copiar texto")
        copyButton.setOnClickListener {
            if (resultIsCurrent("txt")) {
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Transcripción", transcriptFile.readText(Charsets.UTF_8)))
                Toast.makeText(this, "Transcripción copiada", Toast.LENGTH_SHORT).show()
            }
        }
        txtCard.addView(copyButton)
        addSpace(txtCard, 6)
        val shareTextButton = button("Compartir TXT")
        shareTextButton.setOnClickListener { shareResult("txt") }
        txtCard.addView(shareTextButton)
        resultScreen.addView(txtCard)

        val audioCard = card()
        addTitle(audioCard, "M4A · Audio")
        audioResult = text("Comprobando audio…", 13f, MUTED)
        audioCard.addView(audioResult)
        addSpace(audioCard, 12)
        exportAudioButton = button("Guardar M4A", true)
        exportAudioButton.setOnClickListener {
            saveDocument("audio/mp4", safeBaseName() + ".m4a", SAVE_AUDIO)
        }
        audioCard.addView(exportAudioButton)
        addSpace(audioCard, 6)
        val shareAudioButton = button("Compartir audio")
        shareAudioButton.setOnClickListener { shareResult("m4a") }
        audioCard.addView(shareAudioButton)
        resultScreen.addView(audioCard)

        val returnHome = button("⌂   Volver al inicio")
        returnHome.setOnClickListener {
            showHomeAfterCompletion = true
            show("home")
        }
        resultScreen.addView(returnHome)
        updateSelections()

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
        show("home")
        refreshFromService()
    }

    private fun safeBaseName(): String = ProcessingRules.safeBaseName(videoName)

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("pending_export_generation", pendingExportGeneration)
        super.onSaveInstanceState(outState)
    }

    private fun resultGeneration(): String? {
        val previous = outputPrefs.getString(ResultGeneration.KEY, null)
        if (ResultGeneration.matches(previous, previous)) return previous
        val next = java.util.UUID.randomUUID().toString()
        return if (outputPrefs.edit().putString(ResultGeneration.KEY, next).commit()) next else null
    }

    private fun invalidateResultGeneration(): Boolean =
        outputPrefs.edit().remove(ResultGeneration.KEY).commit()

    private fun saveDocument(type: String, name: String, code: Int) {
        if (!resultIsCurrent(if (code == SAVE_TEXT) "txt" else "m4a")) {
            Toast.makeText(this, "No hay un archivo de este proceso para guardar", Toast.LENGTH_LONG).show()
            return
        }
        pendingExportGeneration = resultGeneration()
        if (pendingExportGeneration == null) {
            Toast.makeText(this, "No se pudo identificar el resultado", Toast.LENGTH_LONG).show()
            return
        }
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            this.type = type
            putExtra(Intent.EXTRA_TITLE, name)
        }, code)
    }

    @Deprecated("API de selección de documentos compatible con el proyecto")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data?.data == null) {
            if (requestCode == SAVE_TEXT || requestCode == SAVE_AUDIO) pendingExportGeneration = null
            return
        }
        val uri = data.data ?: return
        when (requestCode) {
            PICK_VIDEO -> {
                if (isTranscribing()) {
                    Toast.makeText(this, "Ya hay una transcripción activa", Toast.LENGTH_LONG).show()
                    return
                }
                videoUri = uri
                try {
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: SecurityException) { }
                videoName = getName(uri)
                videoLabel.text = "✓  $videoName"
                processButton.isEnabled = true
                showHomeAfterCompletion = true
                getSharedPreferences(TranscriptionService.PREFS, MODE_PRIVATE).edit()
                    .putString(TranscriptionService.KEY_STATE, "idle").apply()
            }
            SAVE_TEXT, SAVE_AUDIO -> {
                val generation = pendingExportGeneration
                pendingExportGeneration = null
                if (requestCode == SAVE_TEXT) exportFile(transcriptFile, uri, "TXT", generation)
                else exportFile(audioFile, uri, "M4A", generation)
            }
        }
    }

    private fun shareResult(kind: String) {
        if (!resultIsCurrent(kind)) {
            Toast.makeText(this, "No hay un archivo de este proceso para compartir", Toast.LENGTH_LONG).show()
            return
        }
        if (extracting || isTranscribing()) {
            Toast.makeText(this, "Esperá a que termine el proceso para compartir", Toast.LENGTH_LONG).show()
            return
        }
        val generation = resultGeneration() ?: return
        val uri = Uri.parse("content://${packageName}.files/$generation/$kind")
        val mime = if (kind == "txt") "text/plain" else "audio/mp4"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(contentResolver, "Conversor de Clases", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "Compartir resultado"))
    }

    private fun exportFile(file: File, uri: Uri, type: String, generation: String?) {
        val kind = if (type == "TXT") "txt" else "m4a"
        fun validate() {
            check(ResultGeneration.matches(generation, outputPrefs.getString(ResultGeneration.KEY, null)) &&
                resultIsCurrent(kind)) { "El resultado seleccionado cambió" }
        }
        Thread {
            val outcome = runCatching {
                validate()
                ExportIntegrity.copy(file,
                    { contentResolver.openOutputStream(uri, "wt") ?: throw java.io.IOException("Destino no disponible") },
                    { contentResolver.openInputStream(uri) ?: throw java.io.IOException("No se puede releer el destino") },
                    ::validate)
            }
            runOnUiThread {
                val message = outcome.fold({
                    if (it == ExportIntegrity.Result.VERIFIED) "$type guardado y verificado"
                    else "$type escrito; no se pudo verificar el destino. Conservá el resultado local."
                }, { "Error al guardar; resultado local conservado. ${it.message}" })
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    private fun isTranscribing(): Boolean = TranscriptionService.activeInProcess || pendingServiceStart

    private fun resumeLastTranscription() {
        if (extracting || isTranscribing() || ExecutionLease.busy) return
        if (!invalidateResultGeneration()) {
            Toast.makeText(this, "No se pudo invalidar el resultado anterior", Toast.LENGTH_LONG).show()
            return
        }
        val prefs = getSharedPreferences(TranscriptionService.PREFS, MODE_PRIVATE)
        val previousTitle = prefs.getString(TranscriptionService.KEY_JOB_TITLE, "Clase") ?: "Clase"
        videoName = previousTitle
        showHomeAfterCompletion = false
        show("progress")
        status.text = "Verificando la transcripción guardada…"
        // M4A is not part of the checkpoint. Never present an earlier audio as this job's result.
        if (!outputPrefs.edit()
                .putString("output", Output.TEXT.name).putString("title", previousTitle)
                .putBoolean("current_audio_ready", false).commit()) {
            status.text = "No se pudo preparar la recuperación. Los archivos anteriores se conservan."
            return
        }
        launchTranscription(Intent(this, TranscriptionService::class.java).apply {
            action = TranscriptionService.ACTION_RESUME
            putExtra(TranscriptionService.EXTRA_TITLE, previousTitle)
        })
    }

    private fun launchTranscription(intent: Intent) {
        pendingServiceStart = true
        try {
            startForegroundService(intent)
            handler.postDelayed({ pendingServiceStart = false }, 2000L)
        } catch (e: Exception) {
            pendingServiceStart = false
            getSharedPreferences(TranscriptionService.PREFS, MODE_PRIVATE).edit()
                .putString(TranscriptionService.KEY_STATE, "error")
                .putString(TranscriptionService.KEY_MESSAGE, "No se pudo iniciar: " + e.message)
                .apply()
            status.text = "No se pudo iniciar: " + e.message
        }
    }

    private fun startProcessing(uri: Uri) {
        if (extracting || isTranscribing() || ExecutionLease.busy) {
            Toast.makeText(this, "Ya hay un proceso activo", Toast.LENGTH_LONG).show()
            return
        }
        if (!invalidateResultGeneration()) {
            Toast.makeText(this, "No se pudo invalidar el resultado anterior", Toast.LENGTH_LONG).show()
            return
        }
        cancelExtraction = false
        showHomeAfterCompletion = false
        audioError = null
        progressBar.isIndeterminate = true
        status.text = "Preparando la clase…"
        progressLabel.text = "Iniciando procesamiento"
        progressDetails.text = videoName
        show("progress")
        val savedMode = outputPrefs.edit().putString("output", output.name).putString("title", videoName)
            .putBoolean("current_audio_ready", false).commit()
        val resetTxt = getSharedPreferences(TranscriptionService.PREFS, MODE_PRIVATE).edit()
            .putString(TranscriptionService.KEY_STATE, "idle").putBoolean(TranscriptionService.KEY_CURRENT_TXT, false).commit()
        if (!savedMode || !resetTxt) {
            status.text = "No se pudo iniciar un proceso nuevo. Los archivos anteriores se conservaron."
            progressBar.isIndeterminate = false
            return
        }

        if (output == Output.TEXT) {
            transcribe(uri)
            return
        }
        val extractionToken = ExecutionLease.acquire()
        if (extractionToken == null) {
            status.text = "Ya hay un proceso activo"
            progressBar.isIndeterminate = false
            return
        }
        extracting = true
        Thread {
            val result = runCatching {
                extractM4a(uri, audioFile)
                if (cancelExtraction) throw CancellationException("Extracción cancelada")
                check(outputPrefs.edit().putBoolean("current_audio_ready", true).commit()) {
                    "No se pudo confirmar el audio actual."
                }
            }
            runOnUiThread {
                ExecutionLease.release(extractionToken)
                extracting = false
                if (cancelExtraction) {
                    status.text = "Extracción cancelada"
                    progressBar.isIndeterminate = false
                    return@runOnUiThread
                }
                if (result.isFailure) audioError = result.exceptionOrNull()?.message
                if (output == Output.BOTH) {
                    progressDetails.text = if (audioError == null) "Audio preparado; iniciando transcripción…"
                    else "Audio M4A no disponible: $audioError. Continuamos con el TXT."
                    transcribe(uri)
                } else {
                    if (result.isSuccess) showResults() else {
                        status.text = "No se pudo extraer M4A: $audioError"
                        progressBar.isIndeterminate = false
                    }
                }
            }
        }.start()
    }

    private fun transcribe(uri: Uri) {
        try {
            getSharedPreferences(TranscriptionService.PREFS, MODE_PRIVATE).edit()
                .putString(TranscriptionService.KEY_STATE, "preparing")
                .putString(TranscriptionService.KEY_MESSAGE, "Iniciando Parakeet Ultra…")
                .putLong(TranscriptionService.KEY_HEARTBEAT, System.currentTimeMillis())
                .apply()
            launchTranscription(Intent(this, TranscriptionService::class.java).apply {
                action = TranscriptionService.ACTION_START
                putExtra(TranscriptionService.EXTRA_URI, uri.toString())
                putExtra(TranscriptionService.EXTRA_TITLE, videoName)
                putExtra(TranscriptionService.EXTRA_VOCABULARY, "")
                putExtra(TranscriptionService.EXTRA_FAST_MODE, false)
                putExtra(TranscriptionService.EXTRA_MODE, output.name)
            })
            status.text = "Transcribiendo en segundo plano…"
        } catch (e: Exception) {
            status.text = "No se pudo iniciar: ${e.message}"
        }
    }

    private fun refreshFromService() {
        val prefs = getSharedPreferences(TranscriptionService.PREFS, MODE_PRIVATE)
        val state = prefs.getString(TranscriptionService.KEY_STATE, "idle") ?: "idle"
        val done = prefs.getInt(TranscriptionService.KEY_DONE, 0)
        if (::resumeJobButton.isInitialized) {
            resumeJobButton.visibility = if (!extracting && !isTranscribing() && state != "completed" &&
                prefs.contains(TranscriptionService.KEY_JOB)) View.VISIBLE else View.GONE
        }
        if (::partialButton.isInitialized) {
            partialButton.isEnabled = !extracting && state != "preparing" && state != "idle" &&
                done > 0 && resultIsCurrent("txt")
        }
        if (extracting || state == "idle") return
        val total = prefs.getInt(TranscriptionService.KEY_TOTAL, 0)
        val audioMs = prefs.getLong(TranscriptionService.KEY_AUDIO_MS, 0L)
        val durationMs = prefs.getLong(TranscriptionService.KEY_DURATION_MS, 0L)
        val started = prefs.getLong(TranscriptionService.KEY_STARTED, SystemClock.elapsedRealtime())
        val heartbeat = prefs.getLong(TranscriptionService.KEY_HEARTBEAT, 0L)
        val active = state == "running" || state == "preparing"
        val interrupted = active && (!isTranscribing() || System.currentTimeMillis() - heartbeat > 40_000L)
        val elapsed = ((SystemClock.elapsedRealtime() - started).coerceAtLeast(0L) / 1000L)

        if (active && isTranscribing() && !showHomeAfterCompletion) show("progress")
        if (state == "completed" && !showHomeAfterCompletion) {
            if (currentScreen != "result") showResults()
            return
        }
        if ((state == "cancelled" || state == "error") && !showHomeAfterCompletion) show("progress")
        status.text = if (interrupted) "Servicio interrumpido. Puede existir un TXT parcial." else
            prefs.getString(TranscriptionService.KEY_MESSAGE, "Procesando…")
        val percent = ProcessingRules.confirmedProgress(audioMs, durationMs)
        progressBar.isIndeterminate = durationMs <= 0 && active
        if (!progressBar.isIndeterminate) progressBar.progress = if (state == "completed") 100 else percent
        progressLabel.text = if (durationMs > 0) "$percent% confirmado · Bloques $done/${maxOf(done, total)}" else
            "$done bloques completados"
        progressDetails.text = "Audio: ${audioMs / 1000}s / ${durationMs / 1000}s · Tiempo: ${elapsed / 60}m ${elapsed % 60}s"
    }

    private fun showResults() {
        val textReady = resultIsCurrent("txt")
        val audioReady = resultIsCurrent("m4a")
        val previousMode = getSharedPreferences("ui_processing", MODE_PRIVATE)
            .getString("output", Output.BOTH.name)
        val wantsText = previousMode != Output.AUDIO.name
        val wantsAudio = previousMode != Output.TEXT.name
        textResult.text = if (textReady && wantsText) "✓ Archivo TXT listo (${transcriptFile.length() / 1024} KB)" else
            "No se generó una transcripción en este proceso."
        exportTextButton.isEnabled = textReady && wantsText
        copyButton.isEnabled = textReady && wantsText
        previewText.text = if (textReady && wantsText) {
            val content = transcriptFile.readText(Charsets.UTF_8)
            content.take(420) + if (content.length > 420) "…" else ""
        } else ""
        audioResult.text = if (audioReady && wantsAudio) "✓ Archivo M4A listo (${audioFile.length() / 1024} KB)" else
            "Audio M4A no disponible${audioError?.let { ": $it" } ?: ""}."
        exportAudioButton.isEnabled = audioReady && wantsAudio
        resultHeading.text = if ((textReady && wantsText) || (audioReady && wantsAudio)) "¡Proceso completado!" else "Sin archivos generados"
        show("result")
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(refreshTicker)
        handler.post(refreshTicker)
    }

    override fun onPause() {
        handler.removeCallbacks(refreshTicker)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacks(refreshTicker)
        super.onDestroy()
    }

    private fun getName(uri: Uri): String = contentResolver.query(uri,
        arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    } ?: "video.mp4"

    private fun extractM4a(input: Uri, target: File) =
        AudioOutput.write(this, input, target) { cancelExtraction }
}
