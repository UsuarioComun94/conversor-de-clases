package com.conversor.clases

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.CancellationException

internal object AudioOutput {
    fun write(context: Context, input: Uri, target: File, cancelled: () -> Boolean) {
        val storage = OutputStorage()
        val verifyNotCancelled: () -> Unit = {
            if (cancelled()) throw CancellationException("Extracción cancelada")
        }
        storage.publishAudio(target, verifyNotCancelled) { temp, budget ->
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(context, input, null)
                val index = (0 until extractor.trackCount).firstOrNull {
                    extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == "audio/mp4a-latm"
                }
                if (index == null) {
                    val hasAudio = (0 until extractor.trackCount).any {
                        extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                    }
                    check(hasAudio) { "El archivo no tiene una pista de audio" }
                    AacFallback.encode(context, input, temp, budget, cancelled)
                    return@publishAudio
                }
                val format = extractor.getTrackFormat(index)
                val muxer = MediaMuxer(temp.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                try {
                    val track = muxer.addTrack(format)
                    extractor.selectTrack(index)
                    muxer.start()
                    val buffer = ByteBuffer.allocateDirect(2 * 1024 * 1024)
                    val info = MediaCodec.BufferInfo()
                    var samples = 0
                    while (true) {
                        verifyNotCancelled()
                        buffer.clear()
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) break
                        if (size == 0) {
                            if (!extractor.advance()) break
                            continue
                        }
                        check(size <= buffer.capacity()) { "La muestra AAC supera el tamaño admitido." }
                        budget.beforePacket(size)
                        val muxerFlags = ProcessingRules.muxerFlags(extractor.sampleFlags)
                        info.set(0, size, extractor.sampleTime, muxerFlags)
                        buffer.position(0)
                        buffer.limit(size)
                        muxer.writeSampleData(track, buffer, info)
                        samples++
                        if (!extractor.advance()) break
                    }
                    check(samples > 0) { "No se encontraron muestras AAC" }
                    budget.beforeFinalize()
                    muxer.stop()
                } finally { muxer.release() }
            } finally { extractor.release() }
        }
    }
}
