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
        val dir = File(context.filesDir, "parakeet_ultra")
        val modelFiles = listOf(
            ModelCacheStorage.Asset("encoder.int8.onnx", 881596722L),
            ModelCacheStorage.Asset("decoder.int8.onnx", 47233744L),
            ModelCacheStorage.Asset("joiner.int8.onnx", 25286331L),
            ModelCacheStorage.Asset("tokens.txt", 90000L, 100000L)
        )
        ModelCacheStorage.initialize(dir, modelFiles) { name ->
            context.assets.open("models/parakeet_ultra/$name")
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
