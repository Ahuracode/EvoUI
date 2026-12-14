package dev.evoui.evolution

import dev.evoui.evolution.genome.Genome
import dev.evoui.evolution.genome.GenomeCodec
import dev.evoui.evolution.genome.GenomeDecodingException
import dev.evoui.evolution.genome.GenomeValidator
import dev.evoui.evolution.genome.PaletteGene
import dev.evoui.evolution.genome.TypographyGene
import dev.evoui.evolution.phenotype.PhenotypeResolver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class GenomeCodecTest {

    @Test
    fun `round trip preserves every gene`() {
        val genome = Genome(
            typography = TypographyGene(
                family = dev.evoui.evolution.genome.FontFamilyKey.SERIF,
                scale = 1.12,
                weight = dev.evoui.evolution.genome.WeightKey.MEDIUM,
                lineHeight = 1.35,
                letterSpacing = 0.03,
            ),
            palette = PaletteGene(hue = 133.5, chroma = 0.62, dark = true, neutralTint = 0.24),
        )
        val decoded = GenomeCodec.decode(GenomeCodec.encode(genome))
        assertEquals(genome, decoded)
    }

    @Test
    fun `encoding is canonical and stable`() {
        val genome = PhenotypeResolver.DEFAULT_GENOME
        val first = GenomeCodec.encode(genome)
        val second = GenomeCodec.encode(GenomeCodec.decode(first))
        assertEquals(first, second)
        assertEquals(GenomeCodec.hash(genome), GenomeCodec.hash(GenomeCodec.decode(first)))
        assertEquals(64, GenomeCodec.hash(genome).length)
    }

    @Test
    fun `identical genomes hash identically and different genomes do not`() {
        val a = Genome()
        val b = Genome()
        val c = Genome(palette = PaletteGene(hue = 12.0))
        assertEquals(GenomeCodec.hash(a), GenomeCodec.hash(b))
        assertNotEquals(GenomeCodec.hash(a), GenomeCodec.hash(c))
    }

    @Test
    fun `default genome is valid and renderable`() {
        val result = GenomeValidator.validate(Genome())
        assertTrue(result.isValid, result.summary())
        assertTrue(PhenotypeResolver.isRenderable(PhenotypeResolver.resolve(Genome())))
    }

    @Test
    fun `malformed json is rejected with a domain exception`() {
        assertFailsWith<GenomeDecodingException> { GenomeCodec.decode("{ not json") }
        assertFailsWith<GenomeDecodingException> {
            GenomeCodec.decode("""{"schema":1,"unknownGene":{"a":1}}""")
        }
    }

    @Test
    fun `unsupported schema version is rejected`() {
        val json = GenomeCodec.encode(Genome()).replace("\"schema\":1", "\"schema\":99")
        val genome = GenomeCodec.decode(json)
        assertTrue(GenomeValidator.validate(genome).issues.any { it.field == "schema" })
    }
}