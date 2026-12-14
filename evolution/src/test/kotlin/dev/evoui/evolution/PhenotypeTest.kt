package dev.evoui.evolution

import dev.evoui.evolution.genome.DashboardGene
import dev.evoui.evolution.genome.FeaturesGene
import dev.evoui.evolution.genome.Genome
import dev.evoui.evolution.genome.NavigationGene
import dev.evoui.evolution.genome.TypographyGene
import dev.evoui.evolution.phenotype.PhenotypeResolver
import dev.evoui.evolution.registry.DestinationId
import dev.evoui.evolution.registry.FeatureId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class PhenotypeTest {

    @Test
    fun `resolution is deterministic`() {
        val genome = Genome()
        assertEquals(PhenotypeResolver.resolve(genome), PhenotypeResolver.resolve(genome))
    }

    @Test
    fun `different palettes produce different colours`() {
        val warm = PhenotypeResolver.resolve(Genome(palette = dev.evoui.evolution.genome.PaletteGene(hue = 20.0)))
        val cool = PhenotypeResolver.resolve(Genome(palette = dev.evoui.evolution.genome.PaletteGene(hue = 220.0)))
        assertNotEquals(warm.palette.primary, cool.palette.primary)
        assertNotEquals(warm.palette.background, cool.palette.background)
    }

    @Test
    fun `navigation is bounded and always contains required destinations`() {
        val crowded = Genome(
            navigation = NavigationGene(
                order = listOf("HOME", "NOTES", "TASKS", "FOCUS", "LAB", "HISTORY", "INSPECTOR", "SETTINGS"),
            ),
        )
        val phenotype = PhenotypeResolver.resolve(crowded)
        assertTrue(phenotype.navigation.items.size <= PhenotypeResolver.MAX_NAV_ITEMS)
        val destinations = phenotype.navigation.items.map { it.destination }
        assertTrue(destinations.contains(DestinationId.HOME))
        assertTrue(destinations.contains(DestinationId.NOTES))
        assertTrue(destinations.contains(DestinationId.SETTINGS))
        assertTrue(phenotype.navigation.items.all { it.label.isNotBlank() })
    }

    @Test
    fun `disabling a feature removes its UI but keeps the core`() {
        val genome = Genome(
            features = FeaturesGene(enabled = listOf("NOTES"), order = listOf("NOTES", "TASKS", "FOCUS")),
            dashboard = DashboardGene(widgets = listOf("EVOLUTION_RECAP", "TASK_PROGRESS", "RECENT_NOTES")),
            navigation = NavigationGene(order = listOf("HOME", "NOTES", "TASKS", "LAB", "SETTINGS")),
        )
        val phenotype = PhenotypeResolver.resolve(genome)
        assertTrue(phenotype.enabledFeatures.contains(FeatureId.NOTES))
        assertTrue(phenotype.enabledFeatures.none { it == FeatureId.TASKS })
        assertTrue(phenotype.navigation.items.none { it.destination == DestinationId.TASKS })
        assertTrue(phenotype.widgets.none { it.name == "TASK_PROGRESS" })
        assertTrue(phenotype.widgets.isNotEmpty())
    }

    @Test
    fun `typography and motion are carried through`() {
        val genome = Genome(
            typography = TypographyGene(scale = 1.25, letterSpacing = 0.04),
            motion = dev.evoui.evolution.genome.MotionGene(animationsEnabled = false, durationScale = 1.5),
        )
        val phenotype = PhenotypeResolver.resolve(genome)
        assertEquals(1.25, phenotype.typography.scale)
        assertEquals(0.04, phenotype.typography.letterSpacing)
        assertEquals(0, phenotype.motion.pageTransitionMillis)
    }

    @Test
    fun `every random genome renders an accessible interface`() {
        val random = dev.evoui.evolution.util.EvoRandom(4242)
        val mutator = dev.evoui.evolution.genome.GenomeMutator(random)
        var genome = Genome()
        repeat(50) {
            genome = mutator.mutate(genome, 1.0).genome
            val phenotype = PhenotypeResolver.resolve(genome)
            assertTrue(phenotype.contrast.passesWcagAA)
            assertTrue(PhenotypeResolver.isRenderable(phenotype))
        }
    }
}