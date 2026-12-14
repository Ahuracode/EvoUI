package dev.evoui.evolution.genome

import dev.evoui.evolution.registry.FeatureRegistry
import dev.evoui.evolution.util.EvoRandom

/**
 * Crossover operator.
 *
 * Genes are exchanged at block granularity (typography from one parent, palette from the
 * other, ...) which keeps combinations meaningful, while list genes use order crossover
 * (OX) so navigation and dashboard orderings stay valid permutations. The child is
 * normalised and validated by the caller.
 */
class GenomeCrossover(private val random: EvoRandom) {

    fun crossover(a: Genome, b: Genome): Genome {
        val typography = if (random.nextBoolean()) a.typography else b.typography
        val palette = if (random.nextBoolean()) a.palette else b.palette
        val layout = if (random.nextBoolean()) a.layout else b.layout
        val motion = if (random.nextBoolean()) a.motion else b.motion
        val navigation = a.navigation.copy(
            style = if (random.nextBoolean()) a.navigation.style else b.navigation.style,
            showLabels = if (random.nextBoolean()) a.navigation.showLabels else b.navigation.showLabels,
            iconStyle = if (random.nextBoolean()) a.navigation.iconStyle else b.navigation.iconStyle,
            order = orderCrossover(a.navigation.order, b.navigation.order),
        )
        val features = a.features.copy(
            enabled = sortByOrder(a.features.enabled, if (random.nextBoolean()) a.features.order else b.features.order),
            order = orderCrossover(a.features.order, b.features.order),
        )
        val dashboard = a.dashboard.copy(
            widgets = orderCrossover(a.dashboard.widgets, b.dashboard.widgets),
            layout = if (random.nextBoolean()) a.dashboard.layout else b.dashboard.layout,
            showHeader = if (random.nextBoolean()) a.dashboard.showHeader else b.dashboard.showHeader,
        )
        return Genome(
            schema = Genome.SCHEMA_VERSION,
            typography = typography,
            palette = palette,
            layout = layout,
            navigation = navigation,
            motion = motion,
            features = features,
            dashboard = dashboard,
        )
    }

    /** Order crossover: keep a prefix of [first], append the rest in [second]'s order. */
    internal fun orderCrossover(first: List<String>, second: List<String>): List<String> {
        val union = (first + second).distinct()
        if (union.isEmpty()) return emptyList()
        val cut = random.nextInt(union.size + 1)
        val head = first.distinct().take(cut)
        val tail = union.filterNot { head.contains(it) }
        return (head + tail).distinct()
    }

    /** Keeps the parent order but limits the set to features that exist in the registry. */
    internal fun sortByOrder(values: List<String>, order: List<String>): List<String> {
        val known = values.filter { FeatureRegistry.feature(it) != null }
        return known.sortedBy { value ->
            val index = order.indexOf(value)
            if (index >= 0) index else Int.MAX_VALUE
        }
    }
}