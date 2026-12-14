package dev.evoui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import dev.evoui.evolution.genome.Genome
import dev.evoui.evolution.genome.LayoutGene
import dev.evoui.evolution.genome.PaletteGene
import dev.evoui.evolution.genome.TypographyGene
import dev.evoui.evolution.phenotype.PhenotypeResolver
import dev.evoui.ui.components.GenomePreview
import dev.evoui.ui.theme.EvoTheme
import org.junit.Rule
import org.junit.Test

/**
 * Renderer contract tests.
 *
 * These require a device or emulator (`connectedDebugAndroidTest`), but they express the
 * invariant that matters: every phenotype the engine can produce must render, in both
 * layout directions, without losing the navigation model.
 */
class AdaptiveRenderingTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val genomes = listOf(
        Genome(),
        Genome(
            palette = PaletteGene(dark = true, hue = 15.0),
            navigation = dev.evoui.evolution.genome.NavigationGene(showLabels = false),
        ),
        Genome(
            typography = TypographyGene(scale = 1.3, letterSpacing = 0.05),
            layout = LayoutGene(cornerRadius = 0.0, gridColumns = 3),
            palette = PaletteGene(hue = 200.0, harmony = dev.evoui.evolution.genome.HarmonyStrategy.TRIADIC),
        ),
    )

    @Test
    fun everyPhenotypeRenders() {
        var genome by mutableStateOf(genomes.first())
        composeRule.setContent {
            val phenotype = PhenotypeResolver.resolve(genome)
            EvoTheme(phenotype) {
                Column { GenomePreview(phenotype) }
            }
        }
        genomes.forEach { candidate ->
            composeRule.runOnUiThread { genome = candidate }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("EvoUI").assertIsDisplayed()
        }
    }

    @Test
    fun navigationLabelsRenderInRtl() {
        val phenotype = PhenotypeResolver.resolve(Genome())
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                EvoTheme(phenotype) { GenomePreview(phenotype) }
            }
        }
        composeRule.onNodeWithText("Home").assertIsDisplayed()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
    }
}