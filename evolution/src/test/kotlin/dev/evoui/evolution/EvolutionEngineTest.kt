package dev.evoui.evolution

import dev.evoui.evolution.engine.EvolutionConfig
import dev.evoui.evolution.engine.EvolutionEngine
import dev.evoui.evolution.engine.Origin
import dev.evoui.evolution.engine.Population
import dev.evoui.evolution.fitness.CandidateFeedback
import dev.evoui.evolution.fitness.PropertyRating
import dev.evoui.evolution.fitness.UiProperty
import dev.evoui.evolution.genome.GenomeCodec
import dev.evoui.evolution.genome.GenomeDistance
import dev.evoui.evolution.genome.GenomeValidator
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class EvolutionEngineTest {

    private fun engine(seed: Long = 1234L, size: Int = 12) = EvolutionEngine(
        EvolutionConfig(populationSize = size, eliteCount = 2, seed = seed, adaptiveMutation = true),
    )

    @Test
    fun `bootstrap creates a full, valid, diverse population`() {
        val population = engine().bootstrap()
        assertEquals(0, population.generation)
        assertEquals(population.individuals.size, population.individuals.map { it.id }.distinct().size)
        assertEquals(12, population.individuals.size)
        population.individuals.forEach { individual ->
            assertTrue(GenomeValidator.validate(individual.genome).isValid)
            assertTrue(individual.fitness != null)
        }
        assertTrue(population.stats.diversity > 0.05)
    }

    @Test
    fun `generation transition keeps population size and generations in sync`() {
        val engine = engine()
        var population = engine.bootstrap()
        repeat(5) {
            val result = engine.nextGeneration(population, emptyMap())
            population = result.population
            assertEquals(result.population.generation, population.generation)
            assertEquals(12, population.individuals.size)
            assertEquals(population.generation, population.stats.generation)
            population.individuals.forEach { assertTrue(GenomeValidator.validate(it.genome).isValid) }
        }
        assertEquals(5, population.generation)
    }

    @Test
    fun `elites are carried over unchanged`() {
        val engine = engine()
        val population = engine.bootstrap()
        val previousBest = population.individuals.maxByOrNull { it.scalar }!!
        val result = engine.nextGeneration(population, emptyMap())
        val elites = result.population.individuals.filter { it.origin == Origin.ELITE }
        assertEquals(2, elites.size)
        assertTrue(elites.any { it.id == previousBest.id }, "the previous best genome must survive")
        assertTrue(elites.all { GenomeValidator.validate(it.genome).isValid })
    }

    @Test
    fun `strong feedback makes an individual the champion`() {
        val engine = engine()
        var population = engine.bootstrap()
        // Pick the worst individual and praise it, while disliking the best one.
        val worst = population.individuals.minByOrNull { it.scalar }!!
        val best = population.individuals.maxByOrNull { it.scalar }!!
        val feedback = mapOf(
            worst.id to CandidateFeedback(
                ratings = UiProperty.entries.map { PropertyRating(it, 5) },
                likes = 5,
                pairwiseWins = 5,
            ),
            best.id to CandidateFeedback(
                ratings = UiProperty.entries.map { PropertyRating(it, 1) },
                dislikes = 5,
                rejections = 2,
            ),
            best.id + "-copy" to CandidateFeedback.EMPTY,
        )
        val result = engine.nextGeneration(population, feedback)
        population = result.population
        val champion = population.individuals.maxByOrNull { it.scalar }!!
        assertEquals(worst.id, champion.id)
        assertTrue(population.individuals.any { it.id == worst.id })
    }

    @Test
    fun `identical seeds reproduce identical populations`() {
        val a = engine(seed = 777).bootstrap()
        val b = engine(seed = 777).bootstrap()
        assertEquals(a.individuals.map { it.id }, b.individuals.map { it.id })

        val engineA = engine(seed = 777)
        val engineB = engine(seed = 777)
        val nextA = engineA.nextGeneration(a, emptyMap())
        val nextB = engineB.nextGeneration(b, emptyMap())
        assertEquals(nextA.population.individuals.map { it.id }, nextB.population.individuals.map { it.id })
        assertEquals(nextA.population.stats.best, nextB.population.stats.best, 1e-9)
    }

    @Test
    fun `different seeds produce different populations`() {
        val a = engine(seed = 1).bootstrap()
        val b = engine(seed = 2).bootstrap()
        assertNotEquals(a.individuals.map { it.id }, b.individuals.map { it.id })
    }

    @Test
    fun `population stays diverse over generations`() {
        val engine = engine(size = 16)
        var population = engine.bootstrap()
        val diversities = mutableListOf(population.stats.diversity)
        repeat(8) {
            population = engine.nextGeneration(population, emptyMap()).population
            diversities += population.stats.diversity
        }
        assertTrue(population.stats.diversity > 0.10, "diversity collapsed: ${population.stats.diversity}")
        assertTrue(population.individuals.map { it.id }.distinct().size >= 10)
    }

    @Test
    fun `adapts mutation rate when progress stalls`() {
        val engine = EvolutionEngine(
            EvolutionConfig(populationSize = 10, seed = 5, baseMutationRate = 0.12, adaptiveMutation = true),
        )
        var population = engine.bootstrap()
        val initial = engine.mutationRate
        repeat(6) { population = engine.nextGeneration(population, emptyMap()).population }
        assertTrue(engine.mutationRate in 0.06..0.50)
        assertNotEquals(initial, engine.mutationRate)
    }

    @Test
    fun `population survives a json round trip`() {
        val engine = engine()
        val population = engine.nextGeneration(engine.bootstrap(), emptyMap()).population
        val json = Json.encodeToString(Population.serializer(), population)
        val restored = Json.decodeFromString(Population.serializer(), json)
        assertEquals(population.individuals.map { GenomeCodec.hash(it.genome) }, restored.individuals.map { GenomeCodec.hash(it.genome) })
        assertEquals(population.stats, restored.stats)
        assertEquals(population.generation, restored.generation)
    }

    @Test
    fun `identical seeds with different feedback evolve different interfaces`() {
        val engineA = engine(seed = 99L, size = 16)
        val engineB = engine(seed = 99L, size = 16)
        var userA = engineA.bootstrap()
        var userB = engineB.bootstrap()

        fun feedback(population: dev.evoui.evolution.engine.Population, preferDark: Boolean): Map<String, CandidateFeedback> =
            population.individuals.associate { individual ->
                val matches = individual.genome.palette.dark == preferDark
                individual.id to CandidateFeedback(
                    ratings = UiProperty.entries.map { PropertyRating(it, if (matches) 5 else 1) },
                    likes = if (matches) 1 else 0,
                )
            }

        repeat(14) {
            userA = engineA.nextGeneration(userA, feedback(userA, preferDark = true)).population
            userB = engineB.nextGeneration(userB, feedback(userB, preferDark = false)).population
        }

        val championA = userA.best!!
        val championB = userB.best!!
        assertNotEquals(championA.id, championB.id)
        assertTrue(championA.genome.palette.dark)
        assertTrue(!championB.genome.palette.dark)
    }

    @Test
    fun `distance between unrelated genomes is larger than between siblings`() {
        val engine = engine(size = 10)
        val population = engine.bootstrap()
        val result = engine.nextGeneration(population, emptyMap())
        val child = result.offspring.first()
        val parent = population.individuals.first { it.id == child.parents.first() }
        val stranger = population.individuals.maxByOrNull { GenomeDistance.between(it.genome, parent.genome) }!!
        assertTrue(
            GenomeDistance.between(child.genome, parent.genome) <= GenomeDistance.between(parent.genome, stranger.genome),
        )
    }
}