package com.conversor.clases

import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.abs
import kotlin.math.sqrt

private data class Block(val data: FloatArray, val end: Long)

private fun capture(rate: Int, input: FloatArray, overlap: Int, baseline: Boolean): List<Block> {
    val out = mutableListOf<Block>()
    val callback: (FloatArray, Int, Long?, Long) -> Unit = { samples, index, _, end ->
        check(index == out.size + 1 && end > (out.lastOrNull()?.end ?: 0))
        out.add(Block(samples.copyOf(), end))
    }
    if (baseline) {
        val chunker = BaselineDecoder.Chunker(rate, 28 * 16000, overlap, null, callback)
        input.forEach(chunker::push)
        chunker.finish()
    } else {
        val chunker = StreamingPcmDecoder.Chunker(rate, 28 * 16000, overlap, null, callback)
        input.forEach(chunker::push)
        chunker.finish()
    }
    return out
}

fun main() {
    var checks = 0
    for (rate in intArrayOf(8000, 16000, 192001)) {
        val signal = FloatArray(rate / 4) { (it % 101 - 50) / 50f }
        for (overlap in intArrayOf(0, 2)) {
            val a = capture(rate, signal, overlap, true)
            val b = capture(rate, signal, overlap, false)
            check(a.size == b.size && a.indices.all { a[it].end == b[it].end && a[it].data.contentEquals(b[it].data) })
            checks++
        }
    }
    val rate = 48000
    val signal = FloatArray(rate * 59) { if (it in rate * 26..rate * 27) 0f else sin(2 * PI * 1000 * it / rate).toFloat() }
    val standalone = ArrayList<Float>()
    val filter = AntialiasDownsampler(rate) { standalone.add(it) }
    signal.forEach(filter::push)
    filter.finish()
    for (overlap in intArrayOf(0, 2)) {
        val blocks = capture(rate, signal, overlap, false)
        var previous = 0
        for ((index, block) in blocks.withIndex()) {
            val real = block.end.toInt() - previous
            val prefix = if (index == 0) 0 else minOf(overlap * 16000, previous - (blocks.getOrNull(index - 2)?.end?.toInt() ?: 0))
            check((0 until prefix).all { block.data[it] == standalone[previous - prefix + it] })
            check((0 until real).all { block.data[prefix + it] == standalone[previous + it] })
            check(block.data.drop(prefix + real).all { it == 0f })
            previous = block.end.toInt()
        }
        check(blocks.size >= 3 && previous == standalone.size && previous == 944000)
        checks++
    }
    val empty = capture(rate, FloatArray(0), 0, false)
    check(empty.isEmpty()); checks++
    val short = capture(rate, floatArrayOf(.25f, .25f), 0, false).single()
    check(short.end == 1L && short.data.size == 16000 && abs(short.data[0] - .25f) < 1e-6 && short.data.drop(1).all { it == 0f }); checks++
    val high = FloatArray(rate) { sin(2 * PI * 12000 * it / rate).toFloat() }
    val b = capture(rate, high, 0, true).single().data
    val a = capture(rate, high, 0, false).single().data
    fun rms(x: FloatArray) = sqrt((160 until 15840).sumOf { x[it].toDouble() * x[it] } / 15680)
    check(rms(a) < rms(b) / 1000); checks++
    println("""{"status":"HOST_CHUNKER_INTEGRATION_ONLY","checks_passed":$checks,"samples_59s":944000,"baseline_12k_rms":${rms(b)},"candidate_12k_rms":${rms(a)}}""")
}
