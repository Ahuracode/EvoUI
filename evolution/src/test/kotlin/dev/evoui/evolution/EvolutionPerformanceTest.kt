package dev.evoui.evolution

import dev.evoui.evolution.engine.EvolutionConfig
import dev.evoui.evolution.engine.EvolutionEngine
import dev.evoui.evolution.fitness.CandidateFeedback
import dev.evoui.evolution.fitness.PropertyRating
import dev.evoui.evolution.fitness.UiProperty
import dev.evoui.evolution.genome.GenomeCodec
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Budget test with a realistic population size.
 *
 * The engine is CPU bound but each generation is small; this guards against accidental
 * O(n^3) work in distance or fitness calculations. The bound is deliberately generous
 * (slow CI machines) while still catching an order-of-magnitude regression.
 */
class EvolutionPerformanceTest {

    @Test
    fun `twenty generations of a forty individual population stay within budget`() {
        val engine = EvolutionEngine(EvolutionConfig(populationSize = 40, eliteCount = 3, seed = 2026))
        var population = engine.bootstrap()
        val feedback = population.individuals.take(6).associate { individual ->
            individual.id to CandidateFeedback(
                ratings = UiProperty.entries.map { PropertyRating(it, 4) },
                likes = 1,
            )
        }
        val started = System.nanoTime()
        repeat(20) {
            population = engine.nextGeneration(population, feedback).population
        }
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        println("20 generations x 40 individuals: ${elapsedMs}ms (${elapsedMs / 20}ms/generation)")
        assertTrue(elapsedMs < 20_000, "evolution took ${elapsedMs}ms")
        assertTrue(population.individuals.all { GenomeCodec.hash(it.genome).isNotEmpty() })
        assertTrue(population.stats.diversity > 0.05)
    }

    @Test
    fun `genome encoding is cheap enough for per-frame comparisons`() {
        val genomes = listOf(dev.evoui.evolution.genome.Genome()).map { GenomeCodec.encode(it) }
        val started = System.nanoTime()
        repeat(2_000) {
            genomes.forEach { GenomeCodec.decode(it) }
        }
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        println("2000 genome decodes: ${elapsedMs}ms")
        assertTrue(elapsedMs < 10_000)
    }
}