package dev.evoui.evolution.engine

import dev.evoui.evolution.fitness.FitnessWeights
import kotlinx.serialization.Serializable

/**
 * All evolutionary parameters in one place, documented and user configurable.
 *
 * | parameter          | meaning                                                        |
 * |--------------------|----------------------------------------------------------------|
 * | populationSize     | number of live candidates per generation (bounded 6..48)       |
 * | eliteCount         | best individuals copied unchanged into the next generation     |
 * | tournamentSize     | contestants per tournament selection (higher = more pressure)  |
 * | crossoverRate      | probability that two parents recombine instead of cloning      |
 * | baseMutationRate   | starting per-gene-block mutation probability                   |
 * | min/maxMutationRate| bounds for the adaptive mutation controller                    |
 * | stagnationWindow   | generations without improvement before a diversity boost       |
 * | maxChildAttempts   | repair attempts before a child falls back to its parent         |
 * | diversityFloor     | mean pairwise distance below which mutation is accelerated     |
 * | seed               | PRNG seed; identical seeds reproduce identical populations     |
 * | weights            | multi-objective fitness weights                                |
 */
@Serializable
data class EvolutionConfig(
    val populationSize: Int = 18,
    val eliteCount: Int = 2,
    val tournamentSize: Int = 3,
    val crossoverRate: Double = 0.85,
    val baseMutationRate: Double = 0.22,
    val minMutationRate: Double = 0.06,
    val maxMutationRate: Double = 0.50,
    val adaptiveMutation: Boolean = true,
    val stagnationWindow: Int = 2,
    val maxChildAttempts: Int = 10,
    val diversityFloor: Double = 0.30,
    val seed: Long = 20261214L,
    val weights: FitnessWeights = FitnessWeights.DEFAULT,
) {

    /** Guarantees a runnable configuration even if the user imports hostile values. */
    fun sanitized(): EvolutionConfig {
        val size = populationSize.coerceIn(6, 48)
        val elites = eliteCount.coerceIn(1, size / 2)
        val tournament = tournamentSize.coerceIn(2, minOf(7, size))
        val minRate = minMutationRate.coerceIn(0.0, 1.0)
        val maxRate = maxMutationRate.coerceIn(minRate, 1.0)
        val base = baseMutationRate.coerceIn(minRate, maxRate)
        val safeWeights = if (weights.isValid()) weights.normalized() else FitnessWeights.DEFAULT.normalized()
        return copy(
            populationSize = size,
            eliteCount = elites,
            tournamentSize = tournament,
            baseMutationRate = base,
            minMutationRate = minRate,
            maxMutationRate = maxRate,
            crossoverRate = crossoverRate.coerceIn(0.0, 1.0),
            stagnationWindow = stagnationWindow.coerceIn(1, 20),
            maxChildAttempts = maxChildAttempts.coerceIn(1, 50),
            diversityFloor = diversityFloor.coerceIn(0.0, 1.0),
            weights = safeWeights,
        )
    }

    companion object {
        /** Small and fast: used by unit tests and by the "quick demo" laboratory mode. */
        val FAST: EvolutionConfig = EvolutionConfig(populationSize = 8, eliteCount = 1, tournamentSize = 2, seed = 42L)
    }
}