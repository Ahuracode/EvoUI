package dev.evoui.evolution.util

import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Small, fully specified pseudo random generator.
 *
 * The evolutionary engine must be reproducible: the same seed and the same feedback must
 * produce the same next generation on every device. `kotlin.random.Random` offers that
 * guarantee today but not across Kotlin versions, so EvoUI ships its own xorshift64*
 * generator with a documented algorithm.
 */
class EvoRandom(seed: Long) {

    private var state: Long = if (seed == 0L) 0x9E3779B97F4A7C15uL.toLong() else seed

    fun nextLong(): Long {
        var x = state
        x = x xor (x ushr 12)
        x = x xor (x shl 25)
        x = x xor (x ushr 27)
        state = x
        return x * -4658895280553007687L // 0x2545F4914F6CDD1D
    }

    fun nextInt(bound: Int): Int {
        require(bound > 0) { "bound must be positive" }
        return ((nextLong() ushr 1) % bound).toInt()
    }

    fun nextInt(from: Int, until: Int): Int = from + nextInt(until - from)

    fun nextDouble(): Double = (nextLong() ushr 11).toDouble() / (1L shl 53).toDouble()

    fun nextDouble(from: Double, until: Double): Double = from + nextDouble() * (until - from)

    fun nextBoolean(probability: Double = 0.5): Boolean = nextDouble() < probability

    /** Box-Muller normal sample, clamped to +/-4 sigma to keep mutations bounded. */
    fun nextGaussian(mean: Double = 0.0, stdDev: Double = 1.0): Double {
        val u1 = nextDouble().coerceAtLeast(1e-12)
        val u2 = nextDouble()
        val z = sqrt(-2.0 * ln(u1)) * kotlin.math.cos(2.0 * Math.PI * u2)
        return mean + z.coerceIn(-4.0, 4.0) * stdDev
    }

    fun <T> pick(items: List<T>): T {
        require(items.isNotEmpty()) { "cannot pick from an empty list" }
        return items[nextInt(items.size)]
    }

    fun <T> pick(items: Array<T>): T {
        require(items.isNotEmpty()) { "cannot pick from an empty array" }
        return items[nextInt(items.size)]
    }

    fun <T> shuffle(items: List<T>): List<T> {
        val mutable = items.toMutableList()
        for (i in mutable.lastIndex downTo 1) {
            val j = nextInt(i + 1)
            val tmp = mutable[i]
            mutable[i] = mutable[j]
            mutable[j] = tmp
        }
        return mutable
    }

    /** Snapshot of the internal state, so a run can be resumed exactly. */
    fun state(): Long = state

    companion object {
        fun fromState(state: Long): EvoRandom = EvoRandom(state)
    }
}