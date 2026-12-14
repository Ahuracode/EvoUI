package dev.evoui.evolution.fitness

import kotlinx.serialization.Serializable

/** The individual UI characteristics a user can rate, 1 (bad) to 5 (excellent). */
@Serializable
enum class UiProperty(val label: String) {
    TYPOGRAPHY("Typography"),
    COLORS("Colours"),
    LAYOUT("Layout"),
    NAVIGATION("Navigation"),
    ANIMATIONS("Animations"),
    FEATURES("Feature selection"),
    OVERALL("Overall satisfaction"),
}

@Serializable
data class PropertyRating(
    val property: UiProperty,
    val score: Int,
) {
    init {
        require(score in 1..5) { "rating must be between 1 and 5" }
    }
}

/**
 * Optional behavioural signals. Collection is opt-in and never active by default; when it
 * is enabled the signals only ever add a small, clearly bounded component to usability.
 * Screen time is deliberately not modelled: more time is not the same as satisfaction.
 */
@Serializable
data class BehavioralSignals(
    val sessions: Int = 0,
    val featureOpens: Map<String, Int> = emptyMap(),
    val navigationActions: Int = 0,
)

/** Everything the user told us about one candidate interface. */
@Serializable
data class CandidateFeedback(
    val ratings: List<PropertyRating> = emptyList(),
    val likes: Int = 0,
    val dislikes: Int = 0,
    val pairwiseWins: Int = 0,
    val pairwiseLosses: Int = 0,
    val rejections: Int = 0,
    val behavioral: BehavioralSignals? = null,
) {

    fun ratingOf(property: UiProperty): Double? =
        ratings.filter { it.property == property }.map { it.score.toDouble() }.averageOrNull()

    val ratingCount: Int get() = ratings.size
    val hasSignal: Boolean
        get() = ratings.isNotEmpty() || likes + dislikes + pairwiseWins + pairwiseLosses + rejections > 0

    companion object {
        val EMPTY = CandidateFeedback()
    }
}

private fun List<Double>.averageOrNull(): Double? = if (isEmpty()) null else average()