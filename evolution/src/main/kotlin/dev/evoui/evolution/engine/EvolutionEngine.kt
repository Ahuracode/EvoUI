package dev.evoui.evolution.engine

import dev.evoui.evolution.fitness.CandidateFeedback
import dev.evoui.evolution.fitness.FitnessEvaluator
import dev.evoui.evolution.genome.Genome
import dev.evoui.evolution.genome.GenomeCrossover
import dev.evoui.evolution.genome.GenomeDistance
import dev.evoui.evolution.genome.GenomeMutator
import dev.evoui.evolution.genome.GenomeValidator
import dev.evoui.evolution.genome.MutationRecord
import dev.evoui.evolution.phenotype.PhenotypeResolver
import dev.evoui.evolution.util.EvoRandom
import kotlin.math.max
import kotlin.math.min

/**
 * The evolutionary loop.
 *
 * One generation is:
 *  1. score every individual with the multi-objective evaluator,
 *  2. rank, and copy the elites unchanged,
 *  3. breed children with tournament selection, crossover and safe mutation,
 *  4. validate every child; reject unsafe genomes and fall back to a parent clone,
 *  5. re-score the new population (so novelty is measured against the new gene pool),
 *  6. publish statistics and the next adaptive mutation rate.
 *
 * The engine is single-threaded by design and is always driven from a background
 * coroutine. [EvoRandom] makes a run with a fixed seed byte-for-byte reproducible.
 */
class EvolutionEngine(
    configuration: EvolutionConfig,
    val evaluator: FitnessEvaluator,
    private val random: EvoRandom,
) {

    val config: EvolutionConfig = configuration.sanitized()

    private val mutator = GenomeMutator(random)
    private val crossoverer = GenomeCrossover(random)

    var mutationRate: Double = config.baseMutationRate
        private set

    private var stagnationCounter: Int = 0
    private var bestEver: Double = 0.0

    /** Fitness weights the engine was built with (used by the UI to explain scores). */
    val weights = config.weights

    constructor(config: EvolutionConfig) : this(
        configuration = config,
        evaluator = FitnessEvaluator(config.sanitized().weights),
        random = EvoRandom(config.sanitized().seed),
    )

    /** Creates generation zero: one reference genome plus diverse, valid variants. */
    fun bootstrap(now: Long = System.currentTimeMillis()): Population {
        val genomes = mutableListOf<Genome>()
        genomes += PhenotypeResolver.DEFAULT_GENOME
        var attempts = 0
        while (genomes.size < config.populationSize && attempts < config.populationSize * 30) {
            attempts++
            val seed = PhenotypeResolver.DEFAULT_GENOME
            val first = mutator.mutate(seed, 1.0)
            val second = mutator.mutate(first.genome, 1.0)
            if (second.accepted && GenomeValidator.validate(second.genome).isValid) {
                if (genomes.none { GenomeDistance.between(it, second.genome) < 0.02 }) {
                    genomes += second.genome
                }
            }
        }
        val individuals = genomes.mapIndexed { index, genome ->
            Individual(
                genome = genome,
                generation = 0,
                origin = if (index == 0) Origin.SEED else Origin.MUTATION,
                fitness = null,
            )
        }
        val scored = scoreAll(individuals, emptyMap(), 0)
        val stats = computeStats(scored, 0, 0)
        mutationRate = config.baseMutationRate
        bestEver = stats.best
        return Population(
            generation = 0,
            individuals = scored,
            stats = stats,
            mutationRate = mutationRate,
            seed = config.seed,
        )
    }

    /** Re-scores a restored population, e.g. after a process death or an import. */
    fun rescore(population: Population, feedback: Map<String, CandidateFeedback>, now: Long): Population {
        val scored = scoreAll(population.individuals, feedback, population.generation)
        val stats = computeStats(scored, population.generation, 0)
        bestEver = max(bestEver, stats.best)
        return population.copy(individuals = scored, stats = stats)
    }

    fun nextGeneration(
        current: Population,
        feedback: Map<String, CandidateFeedback>,
        now: Long = System.currentTimeMillis(),
    ): NextGenerationResult {
        val nextIndex = current.generation + 1
        val scored = scoreAll(current.individuals, feedback, current.generation)
        val ranked = scored.sortedWith(compareByDescending<Individual> { it.scalar }.thenBy { it.id })

        val previousBest = current.stats.best
        val newBest = ranked.firstOrNull()?.scalar ?: 0.0
        val improved = newBest > previousBest + 1e-4 || newBest > bestEver + 1e-4
        adaptMutation(improved, genomicDiversity(ranked))

        val elites = ranked.take(config.eliteCount).map {
            it.copy(
                generation = nextIndex,
                origin = Origin.ELITE,
                mutations = emptyList(),
                parents = listOf(it.id),
            )
        }

        val offspring = mutableListOf<Individual>()
        val taken = elites.map { it.id }.toMutableSet()
        var rejected = 0
        var guard = 0

        while (elites.size + offspring.size < config.populationSize && guard < config.populationSize * 40) {
            guard++
            val parentA = tournament(ranked)
            val parentB = tournament(ranked)
            val useCrossover = random.nextBoolean(config.crossoverRate)

            var child: Individual? = null
            var attempts = 0
            while (child == null && attempts < config.maxChildAttempts) {
                attempts++
                val base = if (useCrossover) {
                    crossoverer.crossover(parentA.genome, parentB.genome)
                } else {
                    parentA.genome
                }
                val outcome = mutator.mutate(base, mutationRate)
                if (!outcome.accepted) {
                    rejected++
                    continue
                }
                val candidate = Individual(
                    genome = outcome.genome,
                    generation = nextIndex,
                    parents = if (useCrossover) listOf(parentA.id, parentB.id) else listOf(parentA.id),
                    origin = if (useCrossover) Origin.CROSSOVER else Origin.MUTATION,
                    mutations = outcome.records,
                    fitness = null,
                )
                if (candidate.id in taken) continue
                if (!GenomeValidator.validate(candidate.genome).isValid) {
                    rejected++
                    continue
                }
                child = candidate
            }

            if (child == null) {
                // Deterministic fallback: a fresh but slightly mutated copy of the best parent.
                val fallback = mutator.mutate(parentA.genome, config.maxMutationRate)
                if (fallback.accepted && fallback.genome != parentA.genome) {
                    child = Individual(
                        genome = fallback.genome,
                        generation = nextIndex,
                        parents = listOf(parentA.id),
                        origin = Origin.MUTATION,
                        mutations = fallback.records + MutationRecord(
                            block = "engine",
                            field = "fallback",
                            before = "rejected child",
                            after = "best parent mutated",
                        ),
                    )
                }
            }

            if (child != null && child.id !in taken) {
                taken += child.id
                offspring += child
            }
        }

        val assembled = (elites + offspring).take(config.populationSize)
        val rescored = scoreAll(assembled, feedback, nextIndex)
        val stats = computeStats(rescored, nextIndex, rejected)
        bestEver = max(bestEver, stats.best)

        return NextGenerationResult(
            population = Population(
                generation = nextIndex,
                individuals = rescored,
                stats = stats,
                mutationRate = mutationRate,
                seed = config.seed,
            ),
            elites = rescored.filter { it.origin == Origin.ELITE },
            offspring = rescored.filter { it.origin != Origin.ELITE },
            rejectedMutations = rejected,
            previousBest = previousBest,
            improved = improved,
        )
    }

    /**
     * 1/5 success rule with a stagnation trigger.
     *
     * Improvement shrinks the step size to exploit the neighbourhood; stagnation inflates
     * it, and a population that has collapsed below [EvolutionConfig.diversityFloor] is
     * pushed harder still. This prevents premature convergence without random restarts.
     */
    private fun adaptMutation(improved: Boolean, diversity: Double) {
        if (!config.adaptiveMutation) return
        if (improved) {
            stagnationCounter = 0
            mutationRate = max(config.minMutationRate, mutationRate * 0.92)
        } else {
            stagnationCounter++
            if (stagnationCounter >= config.stagnationWindow) {
                mutationRate = min(config.maxMutationRate, mutationRate * 1.18)
            }
        }
        if (diversity < config.diversityFloor) {
            mutationRate = min(config.maxMutationRate, mutationRate * 1.08)
        }
        mutationRate = mutationRate.coerceIn(config.minMutationRate, config.maxMutationRate)
    }

    private fun genomicDiversity(individuals: List<Individual>): Double =
        GenomeDistance.meanPairwise(individuals.map { it.genome })

    private fun tournament(ranked: List<Individual>): Individual {
        val pool = mutableListOf<Individual>()
        val available = ranked.toMutableList()
        repeat(min(config.tournamentSize, available.size)) {
            val pick = available[random.nextInt(available.size)]
            pool += pick
        }
        return pool.maxWithOrNull(compareBy<Individual> { it.scalar }.thenByDescending { it.id }) ?: ranked.first()
    }

    private fun scoreAll(
        individuals: List<Individual>,
        feedback: Map<String, CandidateFeedback>,
        generation: Int,
    ): List<Individual> {
        if (individuals.isEmpty()) return individuals
        val genomes = individuals.map { it.genome }
        val diversity = GenomeDistance.meanPairwise(genomes)
        return individuals.mapIndexed { index, individual ->
            val novelty = if (genomes.size < 2) 1.0 else {
                var sum = 0.0
                genomes.forEachIndexed { otherIndex, other ->
                    if (otherIndex != index) sum += GenomeDistance.between(individual.genome, other)
                }
                (sum / (genomes.size - 1)).coerceIn(0.0, 1.0)
            }
            val userFeedback = feedback[individual.id] ?: CandidateFeedback.EMPTY
            val vector = evaluator.evaluate(individual.genome, userFeedback, novelty)
            individual.copy(generation = generation, fitness = vector)
        }
    }

    private fun computeStats(individuals: List<Individual>, generation: Int, rejected: Int): GenerationStats {
        val scores = individuals.map { it.scalar }
        val genomes = individuals.map { it.genome }
        val diversity = GenomeDistance.meanPairwise(genomes)
        return GenerationStats(
            generation = generation,
            best = scores.maxOrNull() ?: 0.0,
            average = if (scores.isEmpty()) 0.0 else scores.average(),
            worst = scores.minOrNull() ?: 0.0,
            diversity = diversity,
            uniqueShare = if (individuals.isEmpty()) 0.0 else individuals.map { it.id }.distinct().size.toDouble() / individuals.size,
            mutationRate = mutationRate,
            validIndividuals = individuals.count { GenomeValidator.validate(it.genome).isValid },
            rejectedMutations = rejected,
            seed = config.seed,
            createdAt = System.currentTimeMillis(),
        )
    }
}