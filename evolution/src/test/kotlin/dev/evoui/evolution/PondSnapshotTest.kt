package dev.evoui.evolution

import dev.evoui.evolution.engine.EvolutionConfig
import dev.evoui.evolution.engine.EvolutionEngine
import dev.evoui.evolution.engine.Population
import dev.evoui.evolution.fitness.CandidateFeedback
import dev.evoui.evolution.fitness.PropertyRating
import dev.evoui.evolution.fitness.UiProperty
import dev.evoui.evolution.genome.Genome
import dev.evoui.evolution.phenotype.PhenotypeResolver
import dev.evoui.evolution.phenotype.PondSampler
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/**
 * حوضچه در قالب یک تصویر ثابت.
 *
 * تصویر از همان `PondSampler` و همان جمعیت واقعی ساخته می‌شود که صفحهٔ Compose استفاده
 * می‌کند؛ بنابراین پیش‌نمایشی از رفتار واقعی است، نه یک طرح دستی. به‌طور پیش‌فرض خاموش است:
 *
 * ```
 * ./gradlew :evolution:test --tests '*PondSnapshotTest*' -Devoui.snapshots=true
 * ```
 */
class PondSnapshotTest {

    @Test
    fun samplingIsDeterministicAndGenomeDriven() {
        val engine = EvolutionEngine(EvolutionConfig(populationSize = 12, seed = 99))
        val population = engine.bootstrap()
        val first = PondSampler.sample(population.individuals)
        val second = PondSampler.sample(population.individuals)
        assertEquals(first.map { it.x to it.y }, second.map { it.x to it.y })
        assertEquals(population.individuals.size, first.size)
        assertTrue(first.all { it.radius > 0f })
        val colours = first.map { it.colorArgb }.distinct().size
        assertTrue(colours > 3, "organisms should not all share one colour")

        PondSampler.advance(first, seconds = 2f)
        assertTrue(first.all { it.x in 0f..1f && it.y in 0f..1f })
    }

    @Test
    fun renderPondStill() {
        assumeTrue(System.getProperty("evoui.snapshots") == "true")
        System.setProperty("java.awt.headless", "true")

        val engine = EvolutionEngine(EvolutionConfig(populationSize = 24, eliteCount = 3, seed = 20261214L))
        var population: Population = engine.bootstrap()
        repeat(4) {
            val feedback = population.individuals.associate { individual ->
                val genome: Genome = individual.genome
                val score = 1 + (if (genome.palette.dark) 1 else 0) + (if (genome.layout.gridColumns >= 2) 1 else 0)
                individual.id to CandidateFeedback(
                    ratings = UiProperty.entries.map { PropertyRating(it, score.coerceIn(1, 5)) },
                )
            }
            population = engine.nextGeneration(population, feedback).population
        }

        val organisms = PondSampler.sample(population.individuals)
        val best = population.best!!
        val palette = PhenotypeResolver.resolve(best.genome).palette

        val width = 1000
        val height = 640
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)

        g.paint = GradientPaint(0f, 0f, awt(palette.background), width.toFloat(), height.toFloat(), awt(palette.surfaceVariant))
        g.fillRect(0, 0, width, height)

        repeat(5) { index ->
            val phase = index * 1.7
            val cx = width * (0.2 + 0.6 * ((sin(phase) + 1) / 2))
            val cy = height * (0.15 + 0.7 * ((cos(phase * 1.3) + 1) / 2))
            g.color = awt(palette.outline)
            g.stroke = BasicStroke(1.5f)
            val radius = 90.0 + 55 * index
            g.drawOval((cx - radius).toInt(), (cy - radius).toInt(), (radius * 2).toInt(), (radius * 2).toInt())
        }

        val reference = min(width, height).toFloat()
        organisms.forEach { organism ->
            val centerX = organism.x * width
            val centerY = organism.y * height
            val radius = organism.radius * reference
            val color = awt(organism.colorArgb)
            g.color = Color(color.red, color.green, color.blue, 32)
            g.fillOval((centerX - radius * 2.1f).toInt(), (centerY - radius * 2.1f).toInt(), (radius * 4.2f).toInt(), (radius * 4.2f).toInt())
            g.color = color
            g.fillOval((centerX - radius).toInt(), (centerY - radius).toInt(), (radius * 2).toInt(), (radius * 2).toInt())
            g.color = awt(palette.background)
            g.fillOval((centerX - radius * 0.3f).toInt(), (centerY - radius * 0.3f).toInt(), (radius * 0.6f).toInt(), (radius * 0.6f).toInt())
            if (organism.individual.id == best.id) {
                g.color = awt(palette.tertiary)
                g.stroke = BasicStroke(2f)
                g.drawOval((centerX - radius * 1.55f).toInt(), (centerY - radius * 1.55f).toInt(), (radius * 3.1f).toInt(), (radius * 3.1f).toInt())
            }
        }

        g.color = awt(palette.onBackground)
        g.font = Font(Font.SANS_SERIF, Font.BOLD, 24)
        g.drawString("EvoUI pond", 32, 48)
        g.font = Font(Font.SANS_SERIF, Font.PLAIN, 14)
        g.color = awt(palette.onSurfaceVariant)
        g.drawString(
            "generation ${population.generation} · ${organisms.size} genomes · best ${"%.3f".format(population.stats.best)} · " +
                "colour = palette, size = type scale, speed = motion gene",
            32,
            72,
        )
        g.dispose()

        val outputDir = File(System.getProperty("evoui.snapshot.dir") ?: "docs/screenshots")
        outputDir.mkdirs()
        val file = File(outputDir, "pond-preview.png")
        ImageIO.write(image, "png", file)
        assertTrue(file.length() > 0)
        println("Pond still written to ${file.absolutePath}")
    }

    private fun awt(argb: Int): Color = Color((argb shr 16) and 0xFF, (argb shr 8) and 0xFF, argb and 0xFF)
}