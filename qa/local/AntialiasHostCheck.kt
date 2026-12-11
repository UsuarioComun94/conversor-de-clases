package com.conversor.clases

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.system.measureNanoTime

private fun resample(rate: Int, input: FloatArray): FloatArray {
    val out = ArrayList<Float>()
    val filter = AntialiasDownsampler(rate) { out.add(it) }
    input.forEach(filter::push)
    filter.finish()
    val count = if (input.isEmpty()) 0 else ((input.size - 1L) * 16000 / rate + 1).toInt()
    check(out.size == count) { "Sample count: ${out.size} != $count at $rate" }
    return out.toFloatArray()
}

private fun tone(rate: Int, hz: Int, seconds: Int = 1) = FloatArray(rate * seconds) { sin(2 * PI * hz * it / rate).toFloat() }
private fun rms(data: FloatArray, edge: Int = 160): Double {
    check(data.size > 2 * edge)
    var sum = 0.0
    for (i in edge until data.size - edge) sum += data[i].toDouble() * data[i]
    return sqrt(sum / (data.size - 2 * edge))
}
private fun db(a: Double, b: Double) = 20 * log10(a / b)

fun main() {
    var checks = 0
    val metrics = mutableListOf<String>()
    for (rate in intArrayOf(44100, 48000)) {
        val low = rms(resample(rate, tone(rate, 1000)))
        val high = rms(resample(rate, tone(rate, 6500)))
        val alias9 = rms(resample(rate, tone(rate, 9000)))
        val alias12 = rms(resample(rate, tone(rate, 12000)))
        check(abs(db(low, 1 / sqrt(2.0))) < .1); checks++
        check(abs(db(high, 1 / sqrt(2.0))) < .1); checks++
        check(db(alias9, low) < -60); checks++
        check(db(alias12, low) < -60); checks++
        metrics += """{"rate":$rate,"passband_1k_db":${db(low, 1 / sqrt(2.0))},"passband_6_5k_db":${db(high, 1 / sqrt(2.0))},"stopband_9k_db":${db(alias9, low)},"stopband_12k_db":${db(alias12, low)}}"""
    }
    for (rate in intArrayOf(22050, 44100, 48000, 96000, 192000, 47999)) {
        for (n in intArrayOf(0, 1, 2, 3, 193, 4097)) {
            val output = resample(rate, FloatArray(n) { .25f })
            check(output.all { abs(it - .25f) < 1e-6 }); checks++
        }
    }
    val zero = resample(48000, FloatArray(48000))
    check(zero.all { it == 0f }); checks++
    val impulse = FloatArray(48000).apply { this[24000] = 1f }
    val filtered = resample(48000, impulse)
    check(filtered.indices.maxBy { abs(filtered[it]) } == 8000); checks++
    val input = tone(48000, 1000, 10)
    val expected = resample(48000, input)
    val streamed = ArrayList<Float>()
    val filter = AntialiasDownsampler(48000) { streamed.add(it) }
    for (i in input.indices step 137) {
        for (j in i until minOf(i + 137, input.size)) filter.push(input[j])
    }
    filter.finish()
    check(expected.contentEquals(streamed.toFloatArray())); checks++
    val bad = AntialiasDownsampler(48000) {}
    check(runCatching { bad.push(Float.NaN) }.isFailure); checks++
    bad.finish()
    check(runCatching { bad.push(0f) }.isFailure); checks++
    check(runCatching { bad.finish() }.isFailure); checks++
    val time = measureNanoTime { resample(48000, input) } / 1e9
    println("""{"status":"HOST_CANDIDATE_ONLY","checks_passed":$checks,"frequency_checks":[${metrics.joinToString(",")}],"host_10s_processing_seconds":$time,"host_rtf":${time/10}}""")
}
