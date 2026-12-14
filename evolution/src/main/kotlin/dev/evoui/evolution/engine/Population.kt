package dev.evoui.evolution.engine

import dev.evoui.evolution.fitness.FitnessVector
import dev.evoui.evolution.genome.Genome
import dev.evoui.evolution.genome.GenomeCodec
import dev.evoui.evolution.genome.MutationRecord
import kotlinx.serialization.Serializable

@Serializable
enum class Origin { SEED, MUTATION, CROSSOVER, ELITE, RESTORED }

/**
 * One member of the population.
 *
 * [id] is the content hash of the genome, so the same interface keeps its identity (and
 * its feedback) even when it is re-created in a later generation.
 */
@Serializable
data class Individual(
    val genome: Genome,
    val generation: Int = 0,
    val parents: List<String> = emptyList(),
    val origin: Origin = Origin.SEED,
    val mutations: List<MutationRecord> = emptyList(),
    val fitness: FitnessVector? = null,
) {
    val id: String get() = GenomeCodec.hash(genome)
    val shortId: String get() = id.take(8)
    val scalar: Double get() = fitness?.scalar ?: 0.0

    fun withFitness(vector: FitnessVector): Individual = copy(fitness = vector)
}

/** Aggregate metrics for one generation. Persisted with the generation row. */
@Serializable
data class GenerationStats(
    val generation: Int,
    val best: Double,
    val average: Double,
    val worst: Double,
    val diversity: Double,
    val uniqueShare: Double,
    val mutationRate: Double,
    val validIndividuals: Int,
    val rejectedMutations: Int,
    val seed: Long,
    val createdAt: Long,
)

/** A coherent, self-contained population snapshot. */
@Serializable
data class Population(
    val generation: Int,
    val individuals: List<Individual>,
    val stats: GenerationStats,
    val mutationRate: Double,
    val seed: Long,
) {
    val best: Individual? get() = individuals.maxByOrNull { it.scalar }
    val average: Double get() = if (individuals.isEmpty()) 0.0 else individuals.sumOf { it.scalar } / individuals.size
    val uniqueShare: Double get() = if (individuals.isEmpty()) 0.0 else individuals.map { it.id }.distinct().size.toDouble() / individuals.size
}

/**
 * Static description of one evolution step. Kept separate from [Population] so the UI can
 * show exactly what the engine did: which genomes were carried over, which were children
 * of which parents, and which candidate mutations were rejected as unsafe.
 */
data class NextGenerationResult(
    val population: Population,
    val elites: List<Individual>,
    val offspring: List<Individual>,
    val rejectedMutations: Int,
    val previousBest: Double,
    val improved: Boolean,
)