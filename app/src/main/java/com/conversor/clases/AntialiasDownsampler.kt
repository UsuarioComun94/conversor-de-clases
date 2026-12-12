package com.conversor.clases

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/** Experimental centered FIR; output timestamps remain on the original 16 kHz grid. */
internal class AntialiasDownsampler(
    private val inputRate: Int,
    private val emit: (Float) -> Unit
) {
    init { require(inputRate in 16001..192000) }

    private val radius = ceil(64.0 * inputRate / RATE).toInt()
    private val taps = 2 * radius + 1
    private val phases = minOf(RATE / gcd(inputRate, RATE), 256)
    private val ring = FloatArray(taps + 1)
    private val kernels = Array(phases) { phase ->
        val fraction = phase.toDouble() / phases
        val cutoff = 7200.0 / inputRate
        val weights = DoubleArray(taps) { i ->
            val x = i - radius - fraction
            if (kotlin.math.abs(x) > radius) 0.0 else {
                val sinc = if (x == 0.0) 2 * cutoff else sin(2 * PI * cutoff * x) / (PI * x)
                val window = 0.42 + 0.5 * cos(PI * x / radius) + 0.08 * cos(2 * PI * x / radius)
                sinc * window
            }
        }
        val sum = weights.sum()
        FloatArray(taps) { (weights[it] / sum).toFloat() }
    }
    private var received = 0L
    private var outputPosition = 0L
    private var first = 0f
    private var last = 0f
    private var finished = false

    fun push(sample: Float) {
        check(!finished)
        require(sample.isFinite()) { "PCM no finito" }
        if (received == 0L) first = sample
        last = sample
        ring[(received % ring.size).toInt()] = sample
        received++
        drain(false)
    }

    fun finish() {
        check(!finished)
        finished = true
        drain(true)
    }

    private fun drain(eos: Boolean) {
        while (received > 0 && outputPosition <= (received - 1) * RATE) {
            val center = outputPosition / RATE
            if (!eos && center + radius >= received) return
            val phase = ((outputPosition % RATE) * phases / RATE).toInt()
            val weights = kernels[phase]
            var sum = 0.0
            var index = center - radius
            for (w in weights) {
                val value = when {
                    index < 0 -> first
                    index >= received -> last
                    else -> ring[(index % ring.size).toInt()]
                }
                sum += w.toDouble() * value
                index++
            }
            emit(sum.toFloat())
            outputPosition += inputRate
        }
    }

    private companion object {
        const val RATE = 16000
        fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
    }
}
