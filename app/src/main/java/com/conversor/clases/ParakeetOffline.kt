package com.conversor.clases

import android.content.Context
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import java.io.Closeable
import java.io.File

/** Modelo incluido en el APK; sin permisos de red ni descargas durante la ejecución. */
class ParakeetOffline(context: Context) : Closeable {
    private val recognizer: OfflineRecognizer

    init {
        val dir = File(context.filesDir, "parakeet_ultra").apply { mkdirs() }
        val modelFiles = mapOf(
            "encoder.int8.onnx" to 881596722L,
            "decoder.int8.onnx" to 47233744L,
            "joiner.int8.onnx" to 25286331L,
            "tokens.txt" to 0L
        )
        modelFiles.forEach { (name, size) ->
            val target = File(dir, name)
            val valid = if (size == 0L) target.length() in 90_000L..100_000L else target.length() == size
            if (!valid) {
                val part = File(dir, "$name.part")
                if (part.exists()) part.delete()
                context.assets.open("models/parakeet_ultra/$name").use { source ->
                    part.outputStream().buffered().use { dest -> source.copyTo(dest, 1024 * 1024) }
                }
                val validPart = if (size == 0L) part.length() in 90_000L..100_000L else part.length() == size
                check(validPart) { "Modelo incompleto: $name" }
                if (target.exists()) check(target.delete())
                check(part.renameTo(target)) { "No se pudo guardar $name" }
            }
        }
        val config = OfflineRecognizerConfig(
            modelConfig = OfflineModelConfig(
                transducer = OfflineTransducerModelConfig(
                    encoder = File(dir, "encoder.int8.onnx").absolutePath,
                    decoder = File(dir, "decoder.int8.onnx").absolutePath,
                    joiner = File(dir, "joiner.int8.onnx").absolutePath
                ),
                tokens = File(dir, "tokens.txt").absolutePath,
                modelType = "nemo_transducer",
                numThreads = 2,
                provider = "cpu"
            ),
            decodingMethod = "greedy_search"
        )
        recognizer = OfflineRecognizer(config = config)
    }

    fun transcribe(samples16k: FloatArray): String {
        val stream = recognizer.createStream()
        try {
            stream.acceptWaveform(samples16k, 16000)
            recognizer.decode(stream)
            return recognizer.getResult(stream).text.trim()
        } finally {
            stream.release()
        }
    }

    override fun close() = recognizer.release()
}
