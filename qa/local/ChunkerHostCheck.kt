import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

private const val RATE = 16000
private data class Block(val samples: FloatArray, val end: Long)

private fun capture(rate: Int, input: FloatArray, overlap: Int = 0): List<Block> {
    val blocks = mutableListOf<Block>()
    val chunker = StreamingPcmDecoder.Chunker(rate, RATE * 28, overlap, null) { data, index, _, end ->
        check(index == blocks.size + 1)
        check(end > (blocks.lastOrNull()?.end ?: 0L))
        blocks += Block(data.copyOf(), end)
    }
    input.forEach(chunker::push)
    chunker.finish()
    check(chunker.emittedChunks == blocks.size)
    return blocks
}

private fun realSamples(blocks: List<Block>): FloatArray {
    val out = FloatArray(blocks.lastOrNull()?.end?.toInt() ?: 0)
    var start = 0
    for (block in blocks) {
        val end = block.end.toInt()
        check(block.samples.size >= end - start)
        block.samples.copyInto(out, start, 0, end - start)
        start = end
    }
    return out
}

private fun tone(rate: Int, hz: Int) = FloatArray(rate) { sin(2 * PI * hz * it / rate).toFloat() }
private fun rms(data: FloatArray) = sqrt(data.sumOf { it.toDouble() * it } / data.size)

fun main() {
    val identity = FloatArray(RATE * 59) { if (it in 432000..435999) 0f else (it % 101) / 100f + .1f }
    val split = capture(RATE, identity)
    val reconstructed = realSamples(split)
    check(split.size >= 3 && reconstructed.size == identity.size) { "Gap or duplication at split" }
    val maxError = identity.indices.maxOf { abs(identity[it] - reconstructed[it]) }
    check(maxError <= 2e-7f) { "Unexpected identity error: $maxError" }
    val short = floatArrayOf(.25f, -.5f, .75f)
    val tail = capture(RATE, short).single()
    check(tail.end == 3L && tail.samples.size == RATE && tail.samples.take(3) == short.toList() && tail.samples.drop(3).all { it == 0f })
    check(capture(RATE, FloatArray(0)).isEmpty())
    val down48 = realSamples(capture(48000, tone(48000, 1000)))
    check(down48.size == RATE && rms(down48) in 0.70..0.72)
    val down44 = realSamples(capture(44100, tone(44100, 1000)))
    check(down44.size == RATE && rms(down44) in 0.69..0.72)
    val overlap = capture(RATE, identity, 2)
    val end1 = overlap.first().end.toInt()
    check((0 until RATE * 2).all { abs(overlap[1].samples[it] - identity[end1 - RATE * 2 + it]) <= 2e-7f })
    check(overlap.last().end == identity.size.toLong())
    val high = realSamples(capture(48000, tone(48000, 12000)))
    val alias = rms(high)
    val up = realSamples(capture(8000, tone(8000, 1000)))
    val low = rms(down48)
    check(alias.isFinite() && up.isNotEmpty())
    println("""{"status":"HOST_CHUNKER_CHECK_ONLY","checks_passed":6,"identity_blocks":${split.size},"identity_samples":${identity.size},"identity_max_abs_error":$maxError,"tail_real_samples":${tail.end},"tail_delivered_samples":${tail.samples.size},"downsample_48k_samples":${down48.size},"downsample_44k_samples":${down44.size},"upsample_8k_samples":${up.size},"tone_1k_rms":$low,"tone_12k_alias_rms":$alias,"alias_attenuation_db":${20 * kotlin.math.log10(alias / low)}}""")
}
