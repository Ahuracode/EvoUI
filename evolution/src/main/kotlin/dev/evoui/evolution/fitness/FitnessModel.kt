package dev.evoui.evolution.fitness

import kotlinx.serialization.Serializable

/** The optimisation objectives. Every objective is normalised to 0..1. */
@Serializable
enum class Objective(val label: String, val description: String) {
    SATISFACTION("Satisfaction", "Explicit user ratings, likes and pairwise preferences"),
    ACCESSIBILITY("Accessibility", "Contrast, type size, labelling and touch spacing"),
    USABILITY("Usability", "Navigation size, density and widget load"),
    EFFICIENCY("Efficiency", "How directly the interface exposes the enabled features"),
    CONSISTENCY("Consistency", "Internal coherence of palette, shapes and motion"),
    NOVELTY("Novelty", "Genetic distance from the current population"),
}

/**
 * Multi-objective weights. Users can re-balance these from Settings; the engine
 * re-normalises them so the scalar fitness always stays within 0..1.
 */
@Serializable
data class FitnessWeights(
    val satisfaction: Double = 0.55,
    val accessibility: Double = 0.15,
    val usability: Double = 0.12,
    val efficiency: Double = 0.08,
    val consistency: Double = 0.06,
    val novelty: Double = 0.04,
) {

    fun weight(objective: Objective): Double = when (objective) {
        Objective.SATISFACTION -> satisfaction
        Objective.ACCESSIBILITY -> accessibility
        Objective.USABILITY -> usability
        Objective.EFFICIENCY -> efficiency
        Objective.CONSISTENCY -> consistency
        Objective.NOVELTY -> novelty
    }

    val sum: Double get() = Objective.entries.sumOf { weight(it) }

    fun isValid(): Boolean = Objective.entries.all { weight(it) >= 0.0 } && sum > 0.0

    fun normalized(): FitnessWeights {
        val total = if (sum <= 0.0) 1.0 else sum
        return FitnessWeights(
            satisfaction = satisfaction / total,
            accessibility = accessibility / total,
            usability = usability / total,
            efficiency = efficiency / total,
            consistency = consistency / total,
            novelty = novelty / total,
        )
    }

    companion object {
        val DEFAULT = FitnessWeights()
    }
}

/** A full objective vector plus its weighted scalarisation. */
@Serializable
data class FitnessVector(
    val objectives: Map<Objective, Double>,
    val scalar: Double,
) {
    operator fun get(objective: Objective): Double = objectives[objective] ?: 0.0

    /** Pareto dominance: at least as good everywhere, strictly better somewhere. */
    fun dominates(other: FitnessVector): Boolean {
        var strictlyBetter = false
        for (objective in Objective.entries) {
            val mine = this[objective]
            val theirs = other[objective]
            if (mine < theirs - 1e-9) return false
            if (mine > theirs + 1e-9) strictlyBetter = true
        }
        return strictlyBetter
    }

    fun asList(): List<Pair<Objective, Double>> = Objective.entries.map { it to this[it] }

    companion object {
        val NEUTRAL = FitnessVector(Objective.entries.associateWith { 0.0 }, 0.0)
    }
}

/** Returns the non-dominated individuals (Pareto front) of a fitness set. */
fun paretoFront(vectors: List<FitnessVector>): List<Int> {
    val front = mutableListOf<Int>()
    vectors.forEachIndexed { index, candidate ->
        val dominated = vectors.any { other -> other !== candidate && other.dominates(candidate) }
        if (!dominated) front += index
    }
    return front
}