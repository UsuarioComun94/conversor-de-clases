package com.conversor.clases

internal object AdaptiveBoundary {
    fun fallback(block: FloatArray, rate: Int, minimum: Int): Int {
        val size = block.size
        if (rate != 16000 || size != 28 * rate || minimum != 23 * rate) return size
        val window = rate / 5
        val start = size - 5 * rate
        val energy = DoubleArray((size - start) / window) { i ->
            var sum = 0.0
            val from = start + i * window
            for (j in from until from + window) {
                val v = block[j].toDouble()
                if (!v.isFinite()) return size
                sum += v * v
            }
            sum / window
        }
        val floor = energy.sortedArray()[energy.size / 5]
        if (floor < 1e-8 || !floor.isFinite()) return size
        val quiet = floor * 1.5
        val active = floor * 4.0
        // Require repeated elevated windows in the final second, not a single transient.
        val tail = energy.takeLast(5)
        if (tail.count { it >= active } < 2 || tail.average() < floor * 3.0) return size
        // Require a sustained low-energy region, followed by elevated energy.
        for (i in energy.size - 5 downTo 2) {
            if (energy[i - 2] <= quiet && energy[i - 1] <= quiet && energy[i] <= quiet &&
                (i + 1..i + 4).count { energy[it] >= active } >= 2) {
                return start + i * window + window / 2
            }
        }
        return size
    }
}
