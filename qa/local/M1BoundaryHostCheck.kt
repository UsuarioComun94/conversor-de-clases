import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

private const val RATE = 16000
private data class Block(val samples: FloatArray, val end: Long)

private fun readPcm(path: File): FloatArray {
    val bytes = path.readBytes()
    val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    check(String(bytes, 0, 4) == "RIFF" && String(bytes, 8, 4) == "WAVE")
    check(String(bytes, 12, 4) == "fmt " && b.getInt(16) == 16)
    check(b.getShort(20).toInt() == 1 && b.getShort(22).toInt() == 1 && b.getInt(24) == RATE && b.getShort(34).toInt() == 16)
    check(String(bytes, 36, 4) == "data" && b.getInt(40) == bytes.size - 44 && (bytes.size - 44) % 2 == 0)
    return FloatArray((bytes.size - 44) / 2) { b.getShort(44 + it * 2) / 32768f }
}

private fun capture(input: FloatArray, seconds: Int, overlap: Int): List<Block> {
    val out = mutableListOf<Block>()
    val chunker = StreamingPcmDecoder.Chunker(RATE, seconds * RATE, overlap, null) { data, index, _, end ->
        check(index == out.size + 1 && end > (out.lastOrNull()?.end ?: 0))
        out.add(Block(data.copyOf(), end))
    }
    input.forEach(chunker::push)
    chunker.finish()
    var prior = 0
    for ((i, block) in out.withIndex()) {
        val real = block.end.toInt() - prior
        val prefix = if (i == 0) 0 else minOf(overlap * RATE, prior - (out.getOrNull(i - 2)?.end?.toInt() ?: 0))
        check(block.samples.size >= prefix + real)
        check((0 until prefix).all { abs(block.samples[it] - input[prior - prefix + it]) <= 2e-7f })
        check((0 until real).all { abs(block.samples[prefix + it] - input[prior + it]) <= 2e-7f })
        check((prefix + real until block.samples.size).all { block.samples[it] == 0f })
        prior = block.end.toInt()
    }
    check(prior == input.size)
    return out
}

fun main(args: Array<String>) {
    val folder = File(args.single())
    val report = mutableListOf<String>()
    for (name in listOf("silence", "noise", "boundary", "repetition")) {
        val input = readPcm(File(folder, "$name.wav"))
        check(input.size == 544000)
        val baseline = capture(input, 28, 0)
        val one = capture(input, 28, 1)
        val two = capture(input, 27, 2)
        check(baseline.all { it.samples.size <= 28 * RATE })
        check(one.all { it.samples.size <= 29 * RATE })
        check(two.all { it.samples.size <= 29 * RATE })
        if (name == "boundary" || name == "noise") check(baseline.first().end == 28L * RATE)
        if (name == "silence") check(baseline.first().end < 28L * RATE)
        fun ends(blocks: List<Block>) = blocks.joinToString(",") { it.end.toString() }
        report.add("""{"case":"$name","samples":${input.size},"baseline_ends":[${ends(baseline)}],"overlap1_ends":[${ends(one)}],"overlap2_ends":[${ends(two)}],"max_delivered_overlap1":${one.maxOf { it.samples.size }},"max_delivered_overlap2":${two.maxOf { it.samples.size }}}""")
    }
    val longNoise = readPcm(File(folder, "noise.wav"))
    val twoFull = FloatArray(2 * 28 * RATE + RATE) { longNoise[it % longNoise.size] }
    val unsafe = capture(twoFull, 28, 2)
    check(unsafe.any { it.samples.size == 30 * RATE })
    println("""{"status":"HOST_SEGMENT_ACCOUNTING_ONLY","fixture_checks":12,"baseline_28_overlap2_max_samples":${unsafe.maxOf { it.samples.size }},"cases":[${report.joinToString(",")}]}""")
}
