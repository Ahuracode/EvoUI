package dev.evoui

import dev.evoui.data.EvolutionRepository
import dev.evoui.data.EvoUiState
import dev.evoui.data.Reaction
import dev.evoui.data.db.ComparisonEntity
import dev.evoui.data.db.FeedbackEntity
import dev.evoui.evolution.fitness.UiProperty
import dev.evoui.evolution.genome.Genome
import dev.evoui.evolution.genome.GenomeCodec
import dev.evoui.evolution.phenotype.PhenotypeResolver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FeedbackAggregationTest {

    private fun row(hash: String, property: String, score: Int = 1) =
        FeedbackEntity(genomeHash = hash, property = property, score = score, createdAt = 0)

    @Test
    fun `ratings likes dislikes and rejections are aggregated per genome`() {
        val hash = "abc"
        val aggregated = EvolutionRepository.aggregate(
            listOf(
                row(hash, UiProperty.COLORS.name, 5),
                row(hash, UiProperty.OVERALL.name, 4),
                row(hash, Reaction.LIKE.name),
                row(hash, Reaction.LIKE.name),
                row(hash, Reaction.DISLIKE.name),
                row(hash, Reaction.REJECT.name),
            ),
            emptyList(),
        )
        val feedback = aggregated.getValue(hash)
        assertEquals(2, feedback.ratingCount)
        assertEquals(2, feedback.likes)
        assertEquals(1, feedback.dislikes)
        assertEquals(1, feedback.rejections)
    }

    @Test
    fun `pairwise comparisons are counted from both sides`() {
        val aggregated = EvolutionRepository.aggregate(
            emptyList(),
            listOf(
                ComparisonEntity(winnerHash = "a", loserHash = "b", createdAt = 0),
                ComparisonEntity(winnerHash = "a", loserHash = "c", createdAt = 0),
            ),
        )
        assertEquals(2, aggregated.getValue("a").pairwiseWins)
        assertEquals(0, aggregated.getValue("a").pairwiseLosses)
        assertEquals(1, aggregated.getValue("b").pairwiseLosses)
        assertEquals(1, aggregated.getValue("c").pairwiseLosses)
    }

    @Test
    fun `unknown properties and out of range scores are ignored`() {
        val aggregated = EvolutionRepository.aggregate(
            listOf(
                row("x", "TELEPATHY", 5),
                row("x", UiProperty.LAYOUT.name, 9),
                row("x", UiProperty.LAYOUT.name, 3),
            ),
            emptyList(),
        )
        val feedback = aggregated.getValue("x")
        assertEquals(1, feedback.ratingCount)
        assertEquals(3.0, feedback.ratingOf(UiProperty.LAYOUT))
    }

    @Test
    fun `state exposes derived metrics used by the dashboard`() {
        val genome = Genome()
        val state = EvoUiState(
            ready = true,
            activeGenome = genome,
            message = null,
        )
        assertEquals(0, state.generation)
        assertEquals(0.0, state.bestFitness)
        assertEquals(GenomeCodec.hash(genome), GenomeCodec.hash(state.activeGenome))
        assertTrue(PhenotypeResolver.isRenderable(PhenotypeResolver.resolve(state.activeGenome)))
    }
}