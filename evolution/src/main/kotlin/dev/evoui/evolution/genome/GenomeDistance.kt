package dev.evoui.evolution.genome

import kotlin.math.abs
import kotlin.math.min

/**
 * Genomic distance and population diversity.
 *
 * Distance is a weighted mean of normalised gene deltas, so it is bounded in 0..1 and
 * comparable between generations. Diversity is the mean pairwise distance plus the share
 * of unique genomes; both are persisted per generation and shown on the dashboard.
 */
object GenomeDistance {

    fun between(a: Genome, b: Genome): Double {
        var total = 0.0
        var weight = 0.0

        fun add(delta: Double, w: Double) {
            total += delta.coerceIn(0.0, 1.0) * w
            weight += w
        }

        add(abs(a.typography.scale - b.typography.scale) / 0.45, 1.0)
        add(abs(a.typography.lineHeight - b.typography.lineHeight) / 0.55, 0.8)
        add(abs(a.typography.letterSpacing - b.typography.letterSpacing) / 0.12, 0.6)
        add(categorical(a.typography.family != b.typography.family), 1.2)
        add(categorical(a.typography.weight != b.typography.weight), 0.9)
        add(categorical(a.typography.heading != b.typography.heading), 0.5)

        add(circular(abs(a.palette.hue - b.palette.hue)) / 180.0, 1.5)
        add(abs(a.palette.chroma - b.palette.chroma) / 0.9, 1.2)
        add(abs(a.palette.neutralTint - b.palette.neutralTint) / 0.6, 0.6)
        add(categorical(a.palette.harmony != b.palette.harmony), 0.8)
        add(categorical(a.palette.dark != b.palette.dark), 1.4)

        add(abs(a.layout.cornerRadius - b.layout.cornerRadius) / 32.0, 0.7)
        add(abs(a.layout.elevation - b.layout.elevation) / 10.0, 0.5)
        add(abs(a.layout.spacingScale - b.layout.spacingScale) / 0.5, 0.5)
        add(abs(a.layout.gridColumns - b.layout.gridColumns) / 2.0, 0.6)
        add(categorical(a.layout.density != b.layout.density), 0.8)
        add(categorical(a.layout.cardStyle != b.layout.cardStyle), 0.7)

        add(categorical(a.navigation.style != b.navigation.style), 1.0)
        add(categorical(a.navigation.showLabels != b.navigation.showLabels), 0.5)
        add(categorical(a.navigation.iconStyle != b.navigation.iconStyle), 0.4)
        add(listDistance(a.navigation.order, b.navigation.order), 0.9)

        add(categorical(a.motion.animationsEnabled != b.motion.animationsEnabled), 0.8)
        add(abs(a.motion.durationScale - b.motion.durationScale) / 1.1, 0.4)
        add(categorical(a.motion.transition != b.motion.transition), 0.4)
        add(categorical(a.motion.haptics != b.motion.haptics), 0.2)

        add(setDistance(a.features.enabled.toSet(), b.features.enabled.toSet()), 1.0)
        add(listDistance(a.features.order, b.features.order), 0.5)

        add(listDistance(a.dashboard.widgets, b.dashboard.widgets), 1.0)
        add(categorical(a.dashboard.layout != b.dashboard.layout), 0.5)
        add(categorical(a.dashboard.showHeader != b.dashboard.showHeader), 0.2)

        return if (weight == 0.0) 0.0 else (total / weight).coerceIn(0.0, 1.0)
    }

    /** Mean pairwise distance, 0 when the population has a single member. */
    fun meanPairwise(genomes: List<Genome>): Double {
        if (genomes.size < 2) return 0.0
        var sum = 0.0
        var pairs = 0
        for (i in genomes.indices) {
            for (j in i + 1 until genomes.size) {
                sum += between(genomes[i], genomes[j])
                pairs++
            }
        }
        return if (pairs == 0) 0.0 else sum / pairs
    }

    private fun categorical(different: Boolean): Double = if (different) 1.0 else 0.0

    private fun circular(delta: Double): Double = min(delta, 360.0 - delta)

    private fun setDistance(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() && b.isEmpty()) return 0.0
        val union = a.union(b)
        val intersection = a.intersect(b)
        return 1.0 - intersection.size.toDouble() / union.size
    }

    /** Normalised order distance: 0 = same order, 1 = reversed permutation. */
    internal fun listDistance(a: List<String>, b: List<String>): Double {
        if (a == b) return 0.0
        if (a.isEmpty() && b.isEmpty()) return 0.0
        val union = (a + b).distinct()
        if (union.size <= 1) return 0.0
        var inversions = 0
        var pairs = 0
        for (i in union.indices) {
            for (j in i + 1 until union.size) {
                val ai = a.indexOf(union[i])
                val aj = a.indexOf(union[j])
                val bi = b.indexOf(union[i])
                val bj = b.indexOf(union[j])
                if (ai < 0 || aj < 0 || bi < 0 || bj < 0) continue
                pairs++
                if ((ai - aj) * (bi - bj) < 0) inversions++
            }
        }
        if (pairs == 0) return 0.0
        // Two opposite orderings produce at most pairs inversions.
        return (inversions.toDouble() / (union.size * (union.size - 1) / 2.0)).coerceIn(0.0, 1.0)
    }
}

data class DiversityReport(
    val meanDistance: Double,
    val uniqueGenomes: Int,
    val populationSize: Int,
    val share: Double,
) {
    /** 0..1 novelty of one genome with respect to the rest of the population. */
    fun noveltyOf(index: Int, genomes: List<Genome>): Double {
        if (genomes.size < 2) return 1.0
        var sum = 0.0
        var count = 0
        genomes.forEachIndexed { otherIndex, other ->
            if (otherIndex != index) {
                sum += GenomeDistance.between(genomes[index], other)
                count++
            }
        }
        return if (count == 0) 1.0 else (sum / count).coerceIn(0.0, 1.0)
    }

    companion object {
        fun of(genomes: List<Genome>): DiversityReport = DiversityReport(
            meanDistance = GenomeDistance.meanPairwise(genomes),
            uniqueGenomes = genomes.distinct().size,
            populationSize = genomes.size,
            share = if (genomes.isEmpty()) 0.0 else genomes.distinct().size.toDouble() / genomes.size,
        )
    }
}