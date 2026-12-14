package dev.evoui.evolution

import dev.evoui.evolution.genome.DashboardGene
import dev.evoui.evolution.genome.FeaturesGene
import dev.evoui.evolution.genome.Genome
import dev.evoui.evolution.genome.GenomeValidator
import dev.evoui.evolution.genome.LayoutGene
import dev.evoui.evolution.genome.NavigationGene
import dev.evoui.evolution.phenotype.PhenotypeResolver
import dev.evoui.evolution.registry.DestinationId
import dev.evoui.evolution.registry.FeatureId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GenomeValidatorTest {

    @Test
    fun `unknown identifiers are errors`() {
        val genome = Genome(
            dashboard = DashboardGene(widgets = listOf("EVOLUTION_RECAP", "TELEPATHY")),
        )
        val result = GenomeValidator.validate(genome)
        assertFalse(result.isValid)
        assertTrue(result.errors.any { it.field == "dashboard.widgets" })
    }

    @Test
    fun `required features cannot be removed`() {
        val genome = Genome(features = FeaturesGene(enabled = listOf("TASKS"), order = listOf("TASKS")))
        val result = GenomeValidator.validate(genome)
        assertFalse(result.isValid)
        assertTrue(result.errors.any { it.message.contains("NOTES") })
    }

    @Test
    fun `out of range numeric genes are errors`() {
        val genome = Genome(layout = LayoutGene(cornerRadius = 400.0, gridColumns = 9))
        val result = GenomeValidator.validate(genome)
        assertFalse(result.isValid)
        assertTrue(result.errors.any { it.field == "layout.cornerRadius" })
        assertTrue(result.errors.any { it.field == "layout.gridColumns" })
    }

    @Test
    fun `normalize repairs a broken genome into a valid one`() {
        val broken = Genome(
            features = FeaturesGene(enabled = listOf("TASKS"), order = listOf("TASKS", "NOPE")),
            navigation = NavigationGene(order = listOf("TASKS", "GHOST")),
            dashboard = DashboardGene(widgets = listOf("FOCUS_TIMER", "TASK_PROGRESS")),
            layout = LayoutGene(cornerRadius = 90.0, gridColumns = 0),
        )
        val repaired = GenomeValidator.normalize(broken)
        val result = GenomeValidator.validate(repaired)
        assertTrue(result.isValid, result.summary())

        val phenotype = PhenotypeResolver.resolve(repaired)
        assertTrue(phenotype.navigation.items.any { it.destination == DestinationId.HOME })
        assertTrue(phenotype.navigation.items.any { it.destination == DestinationId.SETTINGS })
        assertTrue(phenotype.enabledFeatures.contains(FeatureId.NOTES))
        assertTrue(phenotype.widgets.isNotEmpty())
    }

    @Test
    fun `normalize keeps already valid genomes unchanged`() {
        val genome = Genome()
        assertEquals(genome, GenomeValidator.normalize(genome))
    }

    @Test
    fun `navigation destinations that need a disabled feature are flagged`() {
        val genome = Genome(
            features = FeaturesGene(enabled = listOf("NOTES", "INSIGHTS"), order = listOf("NOTES", "INSIGHTS")),
            navigation = NavigationGene(order = listOf("HOME", "NOTES", "FOCUS", "LAB", "SETTINGS")),
        )
        val result = GenomeValidator.validate(genome)
        assertTrue(result.warnings.any { it.field == "navigation.order" })
    }

    @Test
    fun `contrast constraint is enforced`() {
        // A palette is required to keep readable text; every generated palette passes.
        val genomes = listOf(
            Genome(palette = dev.evoui.evolution.genome.PaletteGene(dark = true)),
            Genome(palette = dev.evoui.evolution.genome.PaletteGene(hue = 20.0, chroma = 0.0)),
            Genome(palette = dev.evoui.evolution.genome.PaletteGene(hue = 300.0, chroma = 0.9, neutralTint = 0.6)),
        )
        genomes.forEach { genome ->
            val phenotype = PhenotypeResolver.resolve(genome)
            assertTrue(phenotype.contrast.passesWcagAA, "contrast ${phenotype.contrast}")
        }
    }
}