package com.conversor.clases

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.SystemClock
import java.io.File
import java.nio.ByteOrder
import java.util.concurrent.CancellationException

/**
 * Voice-oriented fallback for decodable, non-AAC audio. The AAC path still
 * remuxes without recompression. This path uses bounded PCM chunks, mono 16 kHz.
 */
internal object AacFallback {
    private const val SAMPLE_RATE = 16_000
    private const val WAIT_US = 10_000L
    private const val CODEC_TIMEOUT_MS = 30_000L

    internal fun sampleTimeUs(frames: Long): Long = frames * 1_000_000L / SAMPLE_RATE

    internal fun pcm16(value: Float): Short =
        (if (value.isFinite()) (value.coerceIn(-1f, 1f) * 32768f)
            .toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()) else 0).toShort()

    // The decoder may pad its final chunk for ASR. Only queue real frames.
    internal fun realFrameCount(rendered: Long, queued: Long, capacity: Int): Int {
        val frames = rendered - queued
        check(frames in 1..capacity.toLong()) { "Número de muestras PCM inválido" }
        return frames.toInt()
    }

    fun encode(
        context: Context,
        source: Uri,
        staged: File,
        budget: OutputStorage.AudioBudget,
        cancelled: () -> Boolean
    ) {
        val media = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, 1)
        media.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        media.setInteger(MediaFormat.KEY_BIT_RATE, 48_000)
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        var started = false
        try {
            codec.configure(media, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            started = true
            val muxer = MediaMuxer(staged.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var muxerTrack = -1
            var samplesWritten = 0
            var framesQueued = 0L
            var outputEos = false
            val info = MediaCodec.BufferInfo()

            fun checkCancellation() {
                if (cancelled()) throw CancellationException("Extracción cancelada")
            }

            fun drain(timeoutUs: Long): Boolean {
                return when (val index = codec.dequeueOutputBuffer(info, timeoutUs)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        check(muxerTrack == -1) { "El formato AAC cambió durante la conversión" }
                        val track = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerTrack = track
                        true
                    }
                    MediaCodec.INFO_TRY_AGAIN_LATER -> false
                    else -> if (index >= 0) {
                        try {
                            val config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                            if (info.size > 0 && !config) {
                                check(muxerTrack >= 0) { "Salida AAC antes de conocer su formato" }
                                val packet = codec.getOutputBuffer(index) ?: error("Buffer AAC no disponible")
                                packet.position(info.offset)
                                packet.limit(info.offset + info.size)
                                budget.beforePacket(info.size)
                                muxer.writeSampleData(muxerTrack, packet, info)
                                samplesWritten++
                            }
                            outputEos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        } finally {
                            codec.releaseOutputBuffer(index, false)
                        }
                        true
                    } else {
                        false
                    }
                }
            }

            fun awaitInput(): Int {
                var lastProgress = SystemClock.elapsedRealtime()
                while (true) {
                    checkCancellation()
                    val index = codec.dequeueInputBuffer(WAIT_US)
                    if (index >= 0) return index
                    if (drain(WAIT_US)) lastProgress = SystemClock.elapsedRealtime()
                    check(SystemClock.elapsedRealtime() - lastProgress <= CODEC_TIMEOUT_MS) {
                        "La conversión a AAC no respondió"
                    }
                }
            }

            try {
                StreamingPcmDecoder.forEachChunk(context, source, chunkSeconds = 4, overlapSeconds = 0,
                    isCancelled = cancelled
                ) { block, _, _, renderedFrames ->
                    val actual = realFrameCount(renderedFrames, framesQueued, block.size)
                    var offset = 0
                    while (offset < actual) {
                        checkCancellation()
                        val index = awaitInput()
                        val pcm = codec.getInputBuffer(index) ?: error("Buffer PCM no disponible")
                        pcm.clear()
                        pcm.order(ByteOrder.nativeOrder())
                        val count = minOf(pcm.remaining() / Short.SIZE_BYTES, actual - offset)
                        check(count > 0) { "Buffer PCM vacío" }
                        repeat(count) { i -> pcm.putShort(pcm16(block[offset + i])) }
                        codec.queueInputBuffer(index, 0, count * Short.SIZE_BYTES, sampleTimeUs(framesQueued), 0)
                        offset += count
                        framesQueued += count
                        while (drain(0)) checkCancellation()
                    }
                }
                check(framesQueued > 0) { "No se encontraron muestras de audio" }
                codec.queueInputBuffer(awaitInput(), 0, 0, sampleTimeUs(framesQueued), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                var lastProgress = SystemClock.elapsedRealtime()
                while (!outputEos) {
                    checkCancellation()
                    if (drain(WAIT_US)) lastProgress = SystemClock.elapsedRealtime()
                    check(SystemClock.elapsedRealtime() - lastProgress <= CODEC_TIMEOUT_MS) {
                        "La conversión a AAC no pudo finalizar"
                    }
                }
                check(samplesWritten > 0) { "No se generaron muestras AAC" }
                budget.beforeFinalize()
                muxer.stop()
            } finally {
                muxer.release()
            }
        } finally {
            try {
                if (started) codec.stop()
            } finally {
                codec.release()
            }
        }
    }
}
