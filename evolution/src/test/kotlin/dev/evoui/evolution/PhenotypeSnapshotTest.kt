package dev.evoui.evolution

import dev.evoui.evolution.engine.EvolutionConfig
import dev.evoui.evolution.engine.EvolutionEngine
import dev.evoui.evolution.engine.Population
import dev.evoui.evolution.fitness.CandidateFeedback
import dev.evoui.evolution.fitness.PropertyRating
import dev.evoui.evolution.fitness.UiProperty
import dev.evoui.evolution.genome.FontFamilyKey
import dev.evoui.evolution.genome.Genome
import dev.evoui.evolution.genome.PaletteGene
import dev.evoui.evolution.genome.TypographyGene
import dev.evoui.evolution.phenotype.PhenotypeResolver
import dev.evoui.evolution.phenotype.UiPhenotype
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/**
 * Renders phenotype posters from real genomes produced by the engine.
 *
 * These are not screenshots: they are data-driven drawings of `UiPhenotype` (the same value the Compose
 * renderer consumes), produced so that the visual effect of evolution can be reviewed without an
 * emulator. Disabled by default; run with:
 *
 * ```
 * ./gradlew :evolution:test --tests '*PhenotypeSnapshotTest*' -Devoui.snapshots=true
 * ```
 */
class PhenotypeSnapshotTest {

    private val panelWidth = 440
    private val panelHeight = 860
    private val gap = 28

    @Test
    fun renderEvolvedPhenotypes() {
        assumeTrue(System.getProperty("evoui.snapshots") == "true")
        System.setProperty("java.awt.headless", "true")

        val reference = Genome()
        val warmTaste = UserTaste(hue = 25.0, dark = false, serif = true, mono = false, dense = false)
        val coolTaste = UserTaste(hue = 205.0, dark = true, serif = false, mono = true, dense = true)
        val warmUser = evolveFor(warmTaste)
        val coolUser = evolveFor(coolTaste)
        assertTrue(warmTaste.matches(warmUser.first), "warm run did not converge: ${warmUser.first}")
        assertTrue(coolTaste.matches(coolUser.first), "cool run did not converge: ${coolUser.first}")

        val outputDir = File(System.getProperty("evoui.snapshot.dir") ?: "docs/screenshots")
        outputDir.mkdirs()

        renderPanel(reference, 0).let { ImageIO.write(it, "png", File(outputDir, "generation-0.png")) }
        renderPanel(warmUser.first, warmUser.second).let { ImageIO.write(it, "png", File(outputDir, "evolved-warm.png")) }
        renderPanel(coolUser.first, coolUser.second).let { ImageIO.write(it, "png", File(outputDir, "evolved-cool.png")) }

        val comparison = BufferedImage(panelWidth * 3 + gap * 4, panelHeight + 120, BufferedImage.TYPE_INT_RGB)
        val g = comparison.createGraphics()
        g.color = Color(0x12, 0x14, 0x18)
        g.fillRect(0, 0, comparison.width, comparison.height)
        listOf(
            "Generation 0 · reference" to reference,
            "Evolved · warm, serif, light" to warmUser.first,
            "Evolved · cool, mono, dark" to coolUser.first,
        ).forEachIndexed { index, (caption, genome) ->
            val panel = renderPanel(genome, 0)
            val x = gap + index * (panelWidth + gap)
            g.drawImage(panel, x, 24, null)
            g.color = Color(0xE8, 0xEA, 0xF0)
            g.font = Font(Font.SANS_SERIF, Font.PLAIN, 16)
            g.drawString(caption, x, panelHeight + 58)
            g.color = Color(0x8A, 0x90, 0x9C)
            g.font = Font(Font.MONOSPACED, Font.PLAIN, 12)
            g.drawString(
                "hue ${genome.palette.hue.roundToInt()} · ${genome.typography.family.name.lowercase()} · " +
                    "${if (genome.palette.dark) "dark" else "light"} · ${genome.layout.gridColumns} col · " +
                    genome.navigation.style.name.lowercase(),
                x,
                panelHeight + 80,
            )
        }
        g.dispose()
        ImageIO.write(comparison, "png", File(outputDir, "phenotype-comparison.png"))

        assertTrue(File(outputDir, "phenotype-comparison.png").length() > 0)
        println("Phenotype posters written to ${outputDir.absolutePath}")
    }

    private data class UserTaste(
        val hue: Double,
        val dark: Boolean,
        val serif: Boolean,
        val mono: Boolean,
        val dense: Boolean,
    ) {
        fun matches(genome: Genome): Boolean {
            val hueDistance = kotlin.math.abs(((genome.palette.hue - hue + 540) % 360) - 180)
            val family = when {
                serif -> FontFamilyKey.SERIF
                mono -> FontFamilyKey.MONO
                else -> genome.typography.family
            }
            val columns = if (dense) genome.layout.gridColumns >= 2 else genome.layout.gridColumns == 1
            return hueDistance < 45 && genome.palette.dark == dark && genome.typography.family == family && columns
        }
    }

    /** A synthetic but honest user: rates genomes higher when they match their taste. */
    private fun evolveFor(taste: UserTaste): Pair<Genome, Int> {
        val engine = EvolutionEngine(EvolutionConfig(populationSize = 20, eliteCount = 2, seed = 20261214L))
        var population: Population = engine.bootstrap()
        var generation = 0
        repeat(40) {
            if (taste.matches(population.best!!.genome)) return population.best!!.genome to generation
            val feedback = population.individuals.associate { individual ->
                val genome = individual.genome
                // Graded feedback: closer hues are rated better, which gives selection a gradient
                // to climb instead of a single pass/fail cliff.
                val hueDistance = kotlin.math.abs(((genome.palette.hue - taste.hue + 540) % 360) - 180)
                val hueScore = when {
                    hueDistance < 30 -> 5
                    hueDistance < 75 -> 4
                    hueDistance < 130 -> 3
                    else -> 1
                }
                val traitMatches = listOf(
                    genome.palette.dark == taste.dark,
                    when {
                        taste.serif -> genome.typography.family == FontFamilyKey.SERIF
                        taste.mono -> genome.typography.family == FontFamilyKey.MONO
                        else -> true
                    },
                    if (taste.dense) genome.layout.gridColumns >= 2 else genome.layout.gridColumns == 1,
                ).count { it }
                val score = (hueScore - if (traitMatches >= 3) 0 else 1).coerceIn(1, 5)
                individual.id to CandidateFeedback(
                    ratings = UiProperty.entries.map { PropertyRating(it, score) },
                    likes = if (hueDistance < 30 && traitMatches >= 3) 1 else 0,
                )
            }
            val result = engine.nextGeneration(population, feedback)
            population = result.population
            generation = population.generation
        }
        return population.best!!.genome to generation
    }

    private fun renderPanel(genome: Genome, generation: Int): BufferedImage {
        val phenotype = PhenotypeResolver.resolve(genome)
        val palette = phenotype.palette
        val image = BufferedImage(panelWidth, panelHeight, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)

        val spacing = (16 * phenotype.shapes.spacing).coerceIn(10.0, 30.0).toFloat()
        val radius = phenotype.shapes.cornerRadiusDp.toFloat()
        val scale = phenotype.typography.scale.toFloat()
        val family = when (phenotype.typography.family) {
            FontFamilyKey.SERIF -> Font.SERIF
            FontFamilyKey.MONO -> Font.MONOSPACED
            else -> Font.SANS_SERIF
        }
        fun font(size: Float, bold: Boolean = false) =
            Font(family, if (bold) Font.BOLD else Font.PLAIN, (size * scale).roundToInt())

        g.color = awt(palette.background)
        g.fillRect(0, 0, panelWidth, panelHeight)

        // App bar
        g.color = awt(palette.primary)
        g.fillRect(0, 0, panelWidth, 84)
        g.color = awt(palette.onPrimary)
        g.font = font(20f, bold = true)
        g.drawString("EvoUI", spacing.toInt(), 40)
        g.font = font(11f)
        g.color = awt(palette.onPrimary)
        g.drawString("generation $generation · ${phenotype.navigation.style.label}", spacing.toInt(), 64)

        var y = 84f + spacing
        g.color = awt(palette.onBackground)
        g.font = font(26f, bold = true)
        g.drawString("Your interface", spacing.toInt(), (y + 26).toInt())
        y += 40
        g.drawString("evolves", spacing.toInt(), (y + 26).toInt())
        y += 40
        g.font = font(12f)
        g.color = awt(palette.onSurfaceVariant)
        g.drawString("${phenotype.typography.family.label} · ${if (palette.dark) "dark" else "light"} · ${genome.layout.density.label}", spacing.toInt(), (y + 14).toInt())
        y += 34

        val cardWidth = panelWidth - spacing * 2
        // Primary card
        drawCard(g, spacing, y, cardWidth, 132f, radius, awt(palette.primaryContainer))
        g.color = awt(palette.onPrimaryContainer)
        g.font = font(15f, bold = true)
        g.drawString("Evolution", (spacing + 16).toInt(), (y + 34).toInt())
        g.font = font(11f)
        g.drawString("best 0.82 · diversity 0.41", (spacing + 16).toInt(), (y + 56).toInt())
        drawLine(g, spacing + 16, y + 76, cardWidth - 32, awt(palette.primary), 3f)
        g.font = font(11f)
        g.drawString("Evolve now", (spacing + 16).toInt(), (y + 108).toInt())
        y += 150

        // Secondary cards, honouring the genome's column count
        val cols = genome.layout.gridColumns.coerceAtLeast(1)
        if (cols >= 2) {
            val width = (cardWidth - spacing) / 2
            drawCard(g, spacing, y, width, 110f, radius, awt(palette.surfaceVariant))
            drawCard(g, spacing + width + spacing, y, width, 110f, radius, awt(palette.surfaceVariant))
            g.color = awt(palette.onSurfaceVariant)
            g.font = font(12f, bold = true)
            g.drawString("Notes", (spacing + 14).toInt(), (y + 30).toInt())
            g.drawString("Tasks", (spacing + width + spacing + 14).toInt(), (y + 30).toInt())
            g.font = font(10f)
            g.drawString("12 items", (spacing + 14).toInt(), (y + 52).toInt())
            g.drawString("4 open", (spacing + width + spacing + 14).toInt(), (y + 52).toInt())
            y += 128
        } else {
            drawCard(g, spacing, y, cardWidth, 110f, radius, awt(palette.surfaceVariant))
            g.color = awt(palette.onSurfaceVariant)
            g.font = font(13f, bold = true)
            g.drawString("Recent notes", (spacing + 16).toInt(), (y + 32).toInt())
            g.font = font(11f)
            g.drawString("A quieter interface, one card at a time.", (spacing + 16).toInt(), (y + 56).toInt())
            y += 128
        }

        // Tertiary accent strip
        drawCard(g, spacing, y, cardWidth, 76f, radius, awt(palette.secondary).let { blend(it, awt(palette.surface), 0.25f) })
        g.color = awt(palette.onSurface)
        g.font = font(12f, bold = true)
        g.drawString(phenotype.widgets.joinToString(" · ") { it.label }, (spacing + 16).toInt(), (y + 34).toInt())
        y += 96

        // A short list, so the panel reads like an interface rather than a colour chart
        listOf("Design review notes", "Ship the adaptive theme", "Rate generation ${generation + 1}").forEachIndexed { index, label ->
            g.color = awt(palette.surfaceVariant)
            g.fillOval((spacing + 4).toInt(), (y + index * 44 + 6).toInt(), 10, 10)
            g.color = awt(palette.onSurface)
            g.font = font(11f)
            g.drawString(label, (spacing + 24).toInt(), (y + index * 44 + 16).toInt())
            g.color = awt(palette.outline)
            g.fillRect((spacing + 24).toInt(), (y + index * 44 + 28).toInt(), (cardWidth - 30).toInt(), 1)
        }

        // Navigation bar with the genome's own items
        val navHeight = 92f
        g.color = awt(palette.surface)
        g.fillRect(0, (panelHeight - navHeight).toInt(), panelWidth, navHeight.toInt())
        g.color = awt(palette.outline)
        g.fillRect(0, (panelHeight - navHeight).toInt(), panelWidth, 1)
        val items = phenotype.navigation.items.take(5)
        val step = panelWidth.toFloat() / (items.size.coerceAtLeast(1))
        items.forEachIndexed { index, item ->
            val cx = step * index + step / 2
            g.color = awt(if (index == 0) palette.primary else palette.outline)
            g.fillOval((cx - 7).toInt(), (panelHeight - navHeight + 20).toInt(), 14, 14)
            if (phenotype.navigation.showLabels) {
                g.font = font(9f)
                val width = g.fontMetrics.stringWidth(item.label)
                g.drawString(item.label, (cx - width / 2).toInt(), (panelHeight - navHeight + 54).toInt())
            }
        }
        g.dispose()
        return image
    }

    private fun drawCard(g: Graphics2D, x: Float, y: Float, width: Float, height: Float, radius: Float, color: Color) {
        g.color = color
        g.fill(RoundRectangle2D.Float(x, y, width, height, radius * 2, radius * 2))
        if (radius <= 0.5f) {
            g.color = color.darker()
            g.stroke = BasicStroke(1f)
            g.draw(RoundRectangle2D.Float(x, y, width, height, 0f, 0f))
        }
    }

    private fun drawLine(g: Graphics2D, x: Float, y: Float, width: Float, color: Color, stroke: Float) {
        g.color = color
        g.stroke = BasicStroke(stroke)
        g.drawLine(x.toInt(), y.toInt(), (x + width).toInt(), y.toInt())
    }

    private fun blend(a: Color, b: Color, ratio: Float): Color = Color(
        (a.red * ratio + b.red * (1 - ratio)).toInt(),
        (a.green * ratio + b.green * (1 - ratio)).toInt(),
        (a.blue * ratio + b.blue * (1 - ratio)).toInt(),
    )

    private fun awt(argb: Int): Color = Color(
        (argb shr 16) and 0xFF,
        (argb shr 8) and 0xFF,
        argb and 0xFF,
    )
}