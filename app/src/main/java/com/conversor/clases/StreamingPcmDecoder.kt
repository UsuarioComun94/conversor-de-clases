package com.conversor.clases

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import java.nio.ByteOrder
import java.util.concurrent.CancellationException

object StreamingPcmDecoder {
    private const val OUTPUT_RATE = 16_000
    private const val TIMEOUT_US = 10_000L

    fun forEachChunk(
        context: Context,
        uri: Uri,
        chunkSeconds: Int = 28,
        overlapSeconds: Int = 2,
        isCancelled: () -> Boolean = { false },
        onChunk: (FloatArray, Int, Long?, Long) -> Unit
    ) {
        require(chunkSeconds in 1..29)
        require(overlapSeconds in 0..3)
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)
                    ?.startsWith("audio/") == true
            } ?: error("El video no contiene una pista de audio")
            val sourceFormat = extractor.getTrackFormat(track)
            val mime = sourceFormat.getString(MediaFormat.KEY_MIME)
                ?: error("No se pudo identificar el códec de audio")
            val durationSeconds: Long? = if (sourceFormat.containsKey(MediaFormat.KEY_DURATION)) {
                (sourceFormat.getLong(MediaFormat.KEY_DURATION) / 1_000_000L)
                    .takeIf { it > 0L }
            } else null
            extractor.selectTrack(track)

            val decoder = MediaCodec.createDecoderByType(mime)
            var started = false
            try {
                decoder.configure(sourceFormat, null, null, 0)
                decoder.start()
                started = true

                val info = MediaCodec.BufferInfo()
                var sampleRate = sourceFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                var channels = sourceFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                var encoding = AudioFormat.ENCODING_PCM_16BIT
                var chunker: Chunker? = null
                var inputFinished = false
                var outputFinished = false
                var lastProgress = SystemClock.elapsedRealtime()
                var decodedSamples = 0L

                while (!outputFinished) {
                    if (isCancelled()) throw CancellationException("Cancelado por el usuario")
                    if (SystemClock.elapsedRealtime() - lastProgress > 120_000L) {
                        error("La decodificación no respondió durante dos minutos")
                    }

                    if (!inputFinished) {
                        val index = decoder.dequeueInputBuffer(TIMEOUT_US)
                        if (index >= 0) {
                            val buffer = decoder.getInputBuffer(index)
                                ?: error("Buffer de entrada no disponible")
                            buffer.clear()
                            val size = extractor.readSampleData(buffer, 0)
                            if (size < 0) {
                                decoder.queueInputBuffer(
                                    index, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputFinished = true
                            } else {
                                decoder.queueInputBuffer(
                                    index, 0, size, extractor.sampleTime, 0
                                )
                                extractor.advance()
                            }
                            lastProgress = SystemClock.elapsedRealtime()
                        }
                    }

                    when (val index = decoder.dequeueOutputBuffer(info, TIMEOUT_US)) {
                        MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val format = decoder.outputFormat
                            val newRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            require(newRate > 0) { "Frecuencia de audio inválida" }
                            if (chunker != null && newRate != sampleRate) {
                                error("El audio cambia de frecuencia durante la reproducción")
                            }
                            sampleRate = newRate
                            channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            require(channels in 1..8) { "Cantidad de canales no compatible" }
                            encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                format.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            } else AudioFormat.ENCODING_PCM_16BIT
                            require(
                                encoding == AudioFormat.ENCODING_PCM_16BIT ||
                                    encoding == AudioFormat.ENCODING_PCM_FLOAT
                            ) { "Formato PCM no compatible: $encoding" }
                            lastProgress = SystemClock.elapsedRealtime()
                        }
                        MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                        else -> if (index >= 0) {
                            try {
                                if (info.size > 0) {
                                    if (chunker == null) {
                                        require(channels in 1..8)
                                        chunker = Chunker(
                                            sourceRate = sampleRate,
                                            blockFrames = chunkSeconds * OUTPUT_RATE,
                                            overlapSeconds = overlapSeconds,
                                            durationSeconds = durationSeconds,
                                            onChunk = onChunk
                                        )
                                    }
                                    val buffer = decoder.getOutputBuffer(index)
                                        ?: error("Buffer de salida no disponible")
                                    buffer.order(ByteOrder.nativeOrder())
                                    buffer.position(info.offset)
                                    buffer.limit(info.offset + info.size)
                                    val bytesPerSample = when (encoding) {
                                        AudioFormat.ENCODING_PCM_16BIT -> 2
                                        AudioFormat.ENCODING_PCM_FLOAT -> 4
                                        else -> error("Formato PCM no compatible: $encoding")
                                    }
                                    val frameBytes = bytesPerSample * channels
                                    require(buffer.remaining() % frameBytes == 0) {
                                        "Tamaño de muestra PCM inesperado"
                                    }
                                    val frames = buffer.remaining() / frameBytes
                                    repeat(frames) {
                                        if ((decodedSamples++ and 8191L) == 0L && isCancelled()) {
                                            throw CancellationException("Cancelado por el usuario")
                                        }
                                        var mixed = 0f
                                        repeat(channels) {
                                            mixed += if (encoding == AudioFormat.ENCODING_PCM_FLOAT) {
                                                buffer.float
                                            } else {
                                                buffer.short / 32768f
                                            }
                                        }
                                        chunker!!.push(mixed / channels)
                                    }
                                }
                            } finally {
                                decoder.releaseOutputBuffer(index, false)
                            }
                            lastProgress = SystemClock.elapsedRealtime()
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                outputFinished = true
                            }
                        }
                    }
                }
                val result = chunker ?: error("No se pudo decodificar audio")
                result.finish()
                check(result.emittedChunks > 0) { "No se encontró audio procesable" }
            } finally {
                if (started) decoder.stop()
                decoder.release()
            }
        } finally {
            extractor.release()
        }
    }

    internal class Chunker(
        private val sourceRate: Int,
        private val blockFrames: Int,
        private val overlapSeconds: Int,
        private val durationSeconds: Long?,
        private val onChunk: (FloatArray, Int, Long?, Long) -> Unit
    ) {
        private val downsampler = if (sourceRate in 16001..192000) AntialiasDownsampler(sourceRate, ::emit) else null
        private val step = sourceRate.toDouble() / OUTPUT_RATE
        private var nextPosition = 0.0
        private var inputIndex = 0L
        private var previous = 0f
        private var block = FloatArray(blockFrames)
        private var fill = 0
        var emittedChunks = 0
            private set
        private var previousTail = FloatArray(0)
        private val overlapFrames = OUTPUT_RATE * overlapSeconds
        private var accountedFrames = 0L
        private val minimumFrames = OUTPUT_RATE * 23
        private val quietWindowFrames = OUTPUT_RATE / 5

        fun push(value: Float) {
            downsampler?.let { it.push(value); return }
            if (inputIndex == 0L) {
                emit(value)
                nextPosition += step
            } else {
                val left = (inputIndex - 1L).toDouble()
                while (nextPosition <= inputIndex.toDouble()) {
                    val fraction = (nextPosition - left).toFloat().coerceIn(0f, 1f)
                    emit(previous + (value - previous) * fraction)
                    nextPosition += step
                }
            }
            previous = value
            inputIndex++
        }

        private fun emit(sample: Float) {
            block[fill++] = sample
            if (fill == blockFrames) {
                val cut = findSilenceBoundary()
                emitChunk(block, cut, cut)
                val remainder = blockFrames - cut
                val nextBlock = FloatArray(blockFrames)
                if (remainder > 0) block.copyInto(nextBlock, 0, cut, blockFrames)
                block = nextBlock
                fill = remainder
            }
        }

        private fun findSilenceBoundary(): Int {
            val window = quietWindowFrames
            if (blockFrames <= minimumFrames + window) return blockFrames

            var globalEnergy = 0.0
            var count = 0
            for (i in 0 until blockFrames step 32) {
                val sample = block[i].toDouble()
                globalEnergy += sample * sample
                count++
            }
            val globalRms = kotlin.math.sqrt(globalEnergy / maxOf(1, count))
            val threshold = (globalRms * 0.20).coerceIn(0.004, 0.018)
            val thresholdSquared = threshold * threshold

            val lastStart = blockFrames - window
            for (start in lastStart downTo minimumFrames step (window / 2)) {
                var energy = 0.0
                var samples = 0
                for (i in start until start + window step 8) {
                    val value = block[i].toDouble()
                    energy += value * value
                    samples++
                }
                if (energy / maxOf(1, samples) <= thresholdSquared) {
                    return start + window / 2
                }
            }
            return if (overlapSeconds == 0) AdaptiveBoundary.fallback(block, OUTPUT_RATE, minimumFrames) else blockFrames
        }

        fun finish() {
            downsampler?.finish()
            if (fill > 0) {
                val finalSamples = block.copyOf(maxOf(fill, OUTPUT_RATE))
                emitChunk(finalSamples, finalSamples.size, fill)
            }
        }

        private fun emitChunk(samples: FloatArray, count: Int, realFrames: Int) {
            val combined = FloatArray(previousTail.size + count)
            previousTail.copyInto(combined)
            samples.copyInto(combined, previousTail.size, 0, count)
            accountedFrames += realFrames
            onChunk(combined, ++emittedChunks, durationSeconds, accountedFrames)
            val keep = minOf(overlapFrames, realFrames)
            previousTail = samples.copyOfRange(realFrames - keep, realFrames)
        }
    }
}
