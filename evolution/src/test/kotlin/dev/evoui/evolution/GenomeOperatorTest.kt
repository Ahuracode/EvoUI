package dev.evoui.evolution

import dev.evoui.evolution.genome.Genome
import dev.evoui.evolution.genome.GenomeCrossover
import dev.evoui.evolution.genome.GenomeMutator
import dev.evoui.evolution.genome.GenomeValidator
import dev.evoui.evolution.genome.LayoutGene
import dev.evoui.evolution.genome.TypographyGene
import dev.evoui.evolution.util.EvoRandom
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class GenomeOperatorTest {

    @Test
    fun `mutation always produces a valid genome`() {
        val mutator = GenomeMutator(EvoRandom(7))
        var genome = Genome()
        repeat(300) { index ->
            val outcome = mutator.mutate(genome, 0.9)
            assertTrue(outcome.accepted, "mutation $index was rejected")
            assertTrue(GenomeValidator.validate(outcome.genome).isValid)
            assertNotEquals(genome, outcome.genome, "mutation $index did not change the genome")
            genome = outcome.genome
        }
    }

    @Test
    fun `mutation respects gene bounds`() {
        val mutator = GenomeMutator(EvoRandom(11))
        var genome = Genome()
        repeat(200) { genome = mutator.mutate(genome, 1.0).genome }
        assertTrue(genome.typography.scale in TypographyGene.SCALE_RANGE)
        assertTrue(genome.layout.cornerRadius in LayoutGene.CORNER_RANGE)
        assertTrue(genome.layout.gridColumns in LayoutGene.GRID_RANGE)
        assertTrue(genome.palette.chroma in dev.evoui.evolution.genome.PaletteGene.CHROMA_RANGE)
    }

    @Test
    fun `mutation is reproducible for the same seed`() {
        val a = GenomeMutator(EvoRandom(99))
        val b = GenomeMutator(EvoRandom(99))
        assertEquals(a.mutate(Genome(), 1.0).genome, b.mutate(Genome(), 1.0).genome)
    }

    @Test
    fun `mutation records are auditable`() {
        val mutator = GenomeMutator(EvoRandom(5))
        val outcome = mutator.mutate(Genome(), 1.0)
        assertTrue(outcome.records.isNotEmpty())
        outcome.records.forEach {
            assertTrue(it.block.isNotBlank())
            assertTrue(it.field.isNotBlank())
        }
    }

    @Test
    fun `crossover mixes genes from both parents and stays valid`() {
        val crossover = GenomeCrossover(EvoRandom(3))
        val a = Genome()
        val b = Genome(
            palette = dev.evoui.evolution.genome.PaletteGene(hue = 10.0, dark = true),
            layout = LayoutGene(density = dev.evoui.evolution.genome.Density.SPACIOUS, gridColumns = 2),
        )
        val child = GenomeValidator.normalize(crossover.crossover(a, b))
        assertTrue(GenomeValidator.validate(child).isValid)
        val paletteFromParent = child.palette == a.palette || child.palette == b.palette
        val layoutFromParent = child.layout == a.layout || child.layout == b.layout
        assertTrue(paletteFromParent)
        assertTrue(layoutFromParent)
    }

    @Test
    fun `order crossover keeps a valid permutation`() {
        val crossover = GenomeCrossover(EvoRandom(17))
        val first = listOf("HOME", "NOTES", "LAB", "SETTINGS")
        val second = listOf("SETTINGS", "LAB", "NOTES", "HOME")
        val child = crossover.orderCrossover(first, second)
        assertEquals(first.toSet(), child.toSet())
        assertEquals(child.size, child.distinct().size)
    }

    @Test
    fun `different seeds explore different genomes`() {
        val outcomes = (1L..8L).map { seed ->
            GenomeMutator(EvoRandom(seed)).mutate(Genome(), 1.0).genome
        }
        assertTrue(outcomes.distinct().size >= 6)
    }
}