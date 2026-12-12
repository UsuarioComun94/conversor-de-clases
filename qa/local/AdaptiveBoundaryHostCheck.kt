package com.conversor.clases

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.abs
import kotlin.random.Random

private const val RATE = 16000
private data class Block(val data: FloatArray, val end: Long)

private fun capture(input: FloatArray, candidate: Boolean, seconds: Int = 28, overlap: Int = 0): List<Block> {
    val blocks = mutableListOf<Block>()
    val cb: (FloatArray, Int, Long?, Long) -> Unit = { data, index, _, end ->
        check(index == blocks.size + 1 && end > (blocks.lastOrNull()?.end ?: 0L))
        blocks += Block(data.copyOf(), end)
    }
    if (candidate) {
        val c = CandidateDecoder.Chunker(RATE, seconds * RATE, overlap, null, cb)
        input.forEach(c::push); c.finish()
    } else {
        val c = BaselineDecoder.Chunker(RATE, seconds * RATE, overlap, null, cb)
        input.forEach(c::push); c.finish()
    }
    var prev = 0
    for ((index, block) in blocks.withIndex()) {
        val end = block.end.toInt()
        val prefix = if (index == 0) 0 else minOf(overlap * RATE, prev - (blocks.getOrNull(index - 2)?.end?.toInt() ?: 0))
        check(block.data.size >= prefix + end - prev)
        for (i in 0 until prefix) check(abs(block.data[i] - input[prev-prefix+i]) <= 2e-7f)
        for (i in prev until end) check(abs(block.data[prefix+i-prev] - input[i]) <= 2e-7f)
        check((prefix+end-prev until block.data.size).all { block.data[it] == 0f })
        prev = end
    }
    check(prev == input.size)
    return blocks
}

private fun equal(a: List<Block>, b: List<Block>) = a.size == b.size && a.indices.all { a[it].end == b[it].end && a[it].data.contentEquals(b[it].data) }
private fun noise(seconds: Int, amp: Float, seed: Int): FloatArray {
    val rng = Random(seed)
    return FloatArray(seconds * RATE) { (rng.nextFloat()*2-1)*amp }
}
private fun active(input: FloatArray, from: Int, to: Int, amp: Float) {
    for (i in from until to) input[i] += amp * sin(2*PI*317*i/RATE).toFloat()
}

fun main(args: Array<String>) {
    var checks = 0
    val changed = mutableListOf<String>()
    fun unchanged(signal: FloatArray, seconds: Int = 28, overlap: Int = 0) {
        check(equal(capture(signal,false,seconds,overlap),capture(signal,true,seconds,overlap)))
        checks++
    }
    unchanged(FloatArray(0)); unchanged(FloatArray(13){.02f}); unchanged(FloatArray(59*RATE))
    unchanged(FloatArray(59*RATE){.2f*sin(2*PI*317*it/RATE).toFloat()})
    for (seed in 1..4) {
        unchanged(noise(59,.055f,seed))
        val signal=noise(34,.055f,seed)
        active(signal,27*RATE,32*RATE,.24f)
        val a=capture(signal,false); val b=capture(signal,true)
        check(a.first().end==28L*RATE && b.first().end in 26L*RATE until 27L*RATE)
        check(b.all { it.data.size <= 28*RATE }); checks++
        changed += "${b.first().end}"
        unchanged(signal,28,2); unchanged(signal,26,0)
    }
    val quiet=FloatArray(59*RATE){.2f*sin(2*PI*317*it/RATE).toFloat()}
    for (i in 25*RATE until 26*RATE) quiet[i]=0f
    unchanged(quiet)
    val impulse=noise(34,.055f,42); impulse[28*RATE-10]=.9f; unchanged(impulse)
    val isolated=noise(34,.055f,43); active(isolated,27*RATE,27*RATE+RATE/5,.24f); unchanged(isolated)
    val continuous=noise(34,.055f,44); active(continuous,0,continuous.size,.24f); unchanged(continuous)
    val noPause=noise(34,.055f,45); active(noPause,22*RATE,32*RATE,.24f); unchanged(noPause)
    val short=noise(28,.055f,46); active(short,27*RATE,28*RATE,.24f)
    val b=capture(short,true); check(b.first().end<28*RATE && b.last().end==28L*RATE); checks++
    val speech = ByteBuffer.wrap(File(args.single()).readBytes()).order(ByteOrder.LITTLE_ENDIAN)
    check(speech.remaining() == 34 * RATE * 2)
    val pcm = FloatArray(34 * RATE) { speech.short / 32768f }
    val originalSpeech = capture(pcm, false)
    val adaptiveSpeech = capture(pcm, true)
    check(originalSpeech.first().end == 28L * RATE && adaptiveSpeech.first().end < 27L * RATE)
    checks++
    println("""{"status":"HOST_ADAPTIVE_ONLY","checks_passed":$checks,"synthetic_adaptive_first_end_frames":[${changed.joinToString(",")}],"host_espeak_baseline_end_frames":${originalSpeech.first().end},"host_espeak_candidate_end_frames":${adaptiveSpeech.first().end},"scope":"Synthetic PCM, original extracted Chunker, no ASR or Android"}""")
}
