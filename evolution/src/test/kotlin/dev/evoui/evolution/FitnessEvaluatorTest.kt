package dev.evoui.evolution

import dev.evoui.evolution.fitness.CandidateFeedback
import dev.evoui.evolution.fitness.FitnessEvaluator
import dev.evoui.evolution.fitness.FitnessWeights
import dev.evoui.evolution.fitness.Objective
import dev.evoui.evolution.fitness.PropertyRating
import dev.evoui.evolution.fitness.UiProperty
import dev.evoui.evolution.fitness.paretoFront
import dev.evoui.evolution.genome.Genome
import dev.evoui.evolution.genome.LayoutGene
import dev.evoui.evolution.genome.PaletteGene
import dev.evoui.evolution.genome.TypographyGene
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FitnessEvaluatorTest {

    private val evaluator = FitnessEvaluator()

    private fun ratings(vararg pairs: Pair<UiProperty, Int>): CandidateFeedback =
        CandidateFeedback(ratings = pairs.map { PropertyRating(it.first, it.second) })

    @Test
    fun `explicit ratings drive satisfaction`() {
        val loved = evaluator.satisfaction(ratings(UiProperty.OVERALL to 5, UiProperty.COLORS to 5))
        val neutral = evaluator.satisfaction(CandidateFeedback.EMPTY)
        val disliked = evaluator.satisfaction(ratings(UiProperty.OVERALL to 1, UiProperty.COLORS to 1))
        assertTrue(loved > neutral)
        assertTrue(neutral > disliked)
    }

    @Test
    fun `likes and rejections move the score in the expected direction`() {
        val base = evaluator.satisfaction(ratings(UiProperty.OVERALL to 3))
        val liked = evaluator.satisfaction(ratings(UiProperty.OVERALL to 3).copy(likes = 4))
        val rejected = evaluator.satisfaction(ratings(UiProperty.OVERALL to 3).copy(rejections = 3))
        assertTrue(liked > base)
        assertTrue(rejected < base)
    }

    @Test
    fun `fitness stays inside zero and one`() {
        val genomes = listOf(
            Genome(),
            Genome(palette = PaletteGene(dark = true), layout = LayoutGene(cornerRadius = 0.0)),
            Genome(typography = TypographyGene(scale = 1.3), layout = LayoutGene(gridColumns = 3)),
        )
        genomes.forEach {
            val vector = evaluator.evaluate(it, CandidateFeedback.EMPTY, novelty = 0.4)
            assertTrue(vector.scalar in 0.0..1.0)
            Objective.entries.forEach { objective -> assertTrue(vector[objective] in 0.0..1.0) }
        }
    }

    @Test
    fun `positive feedback increases the scalar fitness of the same genome`() {
        val genome = Genome()
        val low = evaluator.evaluate(genome, ratings(UiProperty.OVERALL to 1), 0.5)
        val high = evaluator.evaluate(genome, ratings(UiProperty.OVERALL to 5), 0.5)
        assertTrue(high.scalar > low.scalar)
    }

    @Test
    fun `weights are normalised and change the ranking`() {
        val weights = FitnessWeights(satisfaction = 0.1, accessibility = 0.9)
        val normalised = weights.normalized()
        assertEquals(1.0, normalised.sum, 1e-9)
        val strict = FitnessEvaluator(weights)
        val genome = Genome()
        val vector = strict.evaluate(genome, CandidateFeedback.EMPTY, 0.0)
        assertEquals(vector.scalar, Objective.entries.sumOf { vector[it] * normalised.weight(it) }, 1e-9)
    }

    @Test
    fun `pareto dominance works`() {
        val strong = evaluator.evaluate(Genome(), ratings(UiProperty.OVERALL to 5), 0.8)
        val weak = evaluator.evaluate(Genome(), ratings(UiProperty.OVERALL to 1), 0.2)
        assertTrue(strong.dominates(weak))
        assertFalse(weak.dominates(strong))
        assertEquals(1, paretoFront(listOf(strong, weak)).size)
    }

    @Test
    fun `accessibility rewards labels and larger type`() {
        val accessible = Genome(typography = TypographyGene(scale = 1.3), navigation = dev.evoui.evolution.genome.NavigationGene(showLabels = true))
        val inaccessible = Genome(typography = TypographyGene(scale = 0.85), navigation = dev.evoui.evolution.genome.NavigationGene(showLabels = false))
        val a = evaluator.evaluate(accessible, CandidateFeedback.EMPTY, 0.5)
        val b = evaluator.evaluate(inaccessible, CandidateFeedback.EMPTY, 0.5)
        assertTrue(a[Objective.ACCESSIBILITY] > b[Objective.ACCESSIBILITY])
    }

    @Test
    fun `behavioral signals cannot replace explicit feedback`() {
        val behavioral = CandidateFeedback(
            behavioral = dev.evoui.evolution.fitness.BehavioralSignals(sessions = 500, featureOpens = mapOf("NOTES" to 400)),
        )
        val disliked = CandidateFeedback(
            ratings = listOf(PropertyRating(UiProperty.OVERALL, 1)),
            behavioral = dev.evoui.evolution.fitness.BehavioralSignals(sessions = 500, featureOpens = mapOf("NOTES" to 400)),
        )
        assertTrue(evaluator.satisfaction(behavioral) < 0.6)
        assertTrue(evaluator.satisfaction(disliked) < evaluator.satisfaction(behavioral))
    }
}