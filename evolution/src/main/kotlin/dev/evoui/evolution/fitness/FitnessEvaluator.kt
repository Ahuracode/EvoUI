package dev.evoui.evolution.fitness

import dev.evoui.evolution.genome.CardStyle
import dev.evoui.evolution.genome.Density
import dev.evoui.evolution.genome.Genome
import dev.evoui.evolution.genome.HarmonyStrategy
import dev.evoui.evolution.genome.WeightKey
import dev.evoui.evolution.phenotype.PhenotypeResolver
import dev.evoui.evolution.phenotype.UiPhenotype
import dev.evoui.evolution.registry.FeatureId
import kotlin.math.abs
import kotlin.math.max

/**
 * Multi-objective fitness evaluation.
 *
 * The evaluator is pure: given a genome, the feedback collected for it and its novelty
 * with respect to the current population, it returns a [FitnessVector]. The explicit
 * satisfaction objective dominates by default (55%), but every other objective is a real
 * measured property of the phenotype, not a constant.
 *
 * When no feedback exists the satisfaction term falls back to a neutral prior, so early
 * generations are ranked by structural quality and novelty. This is what lets the very
 * first generation be useful before the user has rated anything.
 */
class FitnessEvaluator(
    private val weights: FitnessWeights = FitnessWeights.DEFAULT,
) {

    private val normalisedWeights = weights.normalized()

    fun evaluate(genome: Genome, feedback: CandidateFeedback, novelty: Double): FitnessVector {
        val phenotype = PhenotypeResolver.resolve(genome)

        val objectives = mapOf(
            Objective.SATISFACTION to satisfaction(feedback),
            Objective.ACCESSIBILITY to accessibility(phenotype),
            Objective.USABILITY to usability(phenotype, genome),
            Objective.EFFICIENCY to efficiency(phenotype),
            Objective.CONSISTENCY to consistency(genome),
            Objective.NOVELTY to novelty.coerceIn(0.0, 1.0),
        )
        val scalar = Objective.entries.sumOf { objectives.getValue(it) * normalisedWeights.weight(it) }
        return FitnessVector(objectives, scalar.coerceIn(0.0, 1.0))
    }

    fun scalarOf(vector: FitnessVector): Double = vector.scalar

    /** Explicit feedback, damped towards a neutral prior so one tap cannot dominate. */
    internal fun satisfaction(feedback: CandidateFeedback): Double {
        val prior = 0.5
        val priorWeight = 2.0
        val overall = feedback.ratingOf(UiProperty.OVERALL)
        val traitRatings = UiProperty.entries
            .filter { it != UiProperty.OVERALL }
            .mapNotNull { feedback.ratingOf(it) }
        // Ratings are 1..5; rescale to 0..1 so they share the scale of the prior.
        fun unit(rating: Double) = ((rating - 1.0) / 4.0).coerceIn(0.0, 1.0)
        val observations = traitRatings.map(::unit) + listOfNotNull(overall?.let(::unit), overall?.let(::unit))
        var score = (prior * priorWeight + observations.sum()) / (priorWeight + observations.size)

        val reactions = feedback.likes + feedback.dislikes
        if (reactions > 0) {
            score += 0.08 * (feedback.likes - feedback.dislikes).toDouble() / (reactions + 2.0)
        }
        val comparisons = feedback.pairwiseWins + feedback.pairwiseLosses
        if (comparisons > 0) {
            score += 0.10 * ((feedback.pairwiseWins.toDouble() / comparisons) - 0.5)
        }
        if (feedback.rejections > 0) {
            score -= minOf(0.15, 0.05 * feedback.rejections)
        }
        if (feedback.behavioral != null) {
            // A tiny usability nudge only; never a stand-in for stated preference.
            val opens = feedback.behavioral.featureOpens.values.sum()
            score += 0.02 * (opens.coerceAtMost(20) / 20.0)
        }
        return score.coerceIn(0.0, 1.0)
    }

    internal fun accessibility(phenotype: UiPhenotype): Double {
        val contrast = phenotype.contrast.minTextContrast
        val contrastScore = ((contrast - 4.5) / 4.5).coerceIn(0.0, 1.0)
        val scaleScore = ((phenotype.typography.scale - 0.85) / 0.45).coerceIn(0.0, 1.0)
        val labelScore = if (phenotype.navigation.showLabels) 1.0 else 0.35
        val spacingScore = ((phenotype.shapes.spacing - 0.85) / 0.45).coerceIn(0.0, 1.0)
        val hapticScore = if (phenotype.motion.haptics) 1.0 else 0.5
        return (0.45 * contrastScore + 0.20 * scaleScore + 0.15 * labelScore +
            0.12 * spacingScore + 0.08 * hapticScore).coerceIn(0.0, 1.0)
    }

    internal fun usability(phenotype: UiPhenotype, genome: Genome): Double {
        val navCount = phenotype.navigation.items.size
        val navScore = 1.0 - (max(0, navCount - 4) / 4.0)
        val widgetCount = phenotype.widgets.size
        val widgetScore = when {
            widgetCount in 2..4 -> 1.0
            widgetCount <= 1 -> 0.55
            else -> (1.0 - (widgetCount - 4) * 0.15).coerceAtLeast(0.4)
        }
        val densityFit = when {
            genome.layout.density == Density.SPACIOUS && genome.layout.gridColumns >= 3 -> 0.4
            genome.layout.gridColumns >= 2 && genome.layout.density == Density.COMPACT -> 0.6
            else -> 1.0
        }
        val typeRhythm = if (genome.typography.lineHeight >= 1.1) 1.0 else 0.6
        val headingScore = if (genome.typography.heading == dev.evoui.evolution.genome.HeadingTreatment.COMPACT) 0.8 else 1.0
        return (0.35 * navScore + 0.25 * widgetScore + 0.20 * densityFit +
            0.10 * typeRhythm + 0.10 * headingScore).coerceIn(0.0, 1.0)
    }

    internal fun efficiency(phenotype: UiPhenotype): Double {
        val featureCoverage = phenotype.enabledFeatures.size.toDouble() / FeatureId.entries.size
        val navFocus = 1.0 - max(0, phenotype.navigation.items.size - 4) / 4.0
        val widgetFocus = 1.0 - max(0, phenotype.widgets.size - 4) / 6.0
        val searchBonus = if (phenotype.enabledFeatures.contains(FeatureId.SEARCH)) 0.05 else 0.0
        return (0.45 * featureCoverage + 0.30 * navFocus + 0.25 * widgetFocus + searchBonus)
            .coerceIn(0.0, 1.0)
    }

    internal fun consistency(genome: Genome): Double {
        val harmonyScore = when (genome.palette.harmony) {
            HarmonyStrategy.MONOCHROME -> 1.0
            HarmonyStrategy.ANALOGOUS -> 0.95
            HarmonyStrategy.COMPLEMENTARY -> 0.85
            HarmonyStrategy.TRIADIC -> 0.8
            HarmonyStrategy.SPLIT_COMPLEMENTARY -> 0.75
        }
        val shapeScore = when (genome.layout.cardStyle) {
            CardStyle.FLAT -> if (genome.layout.elevation <= 0.5) 1.0 else 0.5
            CardStyle.OUTLINED -> if (genome.layout.elevation <= 2.0) 1.0 else 0.6
            CardStyle.ELEVATED -> if (genome.layout.elevation in 1.0..6.0) 1.0 else 0.7
            CardStyle.FILLED -> if (genome.layout.elevation <= 4.0) 0.9 else 0.7
        }
        val letterSpacingPenalty = if (genome.typography.letterSpacing > 0.06 && genome.typography.scale < 0.95) 0.6 else 1.0
        val weightPenalty = if (genome.typography.weight == WeightKey.BOLD && genome.typography.scale > 1.2) 0.7 else 1.0
        val motionScore = if (!genome.motion.animationsEnabled && genome.motion.transition != dev.evoui.evolution.genome.Transition.NONE) 0.8 else 1.0
        val radiusScore = if (genome.layout.cornerRadius > 28 && genome.layout.density == Density.COMPACT) 0.8 else 1.0
        return (0.3 * harmonyScore + 0.25 * shapeScore + 0.15 * letterSpacingPenalty +
            0.1 * weightPenalty + 0.1 * motionScore + 0.1 * radiusScore).coerceIn(0.0, 1.0)
    }

    companion object {
        /** Exposed for the UI: shows how far a value is from its ideal, 0..1. */
        fun normalise(value: Double, min: Double, max: Double): Double {
            if (max <= min) return 0.0
            return ((value - min) / (max - min)).coerceIn(0.0, 1.0)
        }

        fun distanceFromIdeal(value: Double, ideal: Double, tolerance: Double): Double =
            (1.0 - (abs(value - ideal) / tolerance).coerceIn(0.0, 1.0))
    }
}