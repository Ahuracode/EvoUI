package be.ppareit.nanopond.core

import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Deterministic trajectory test.
 *
 * NanoPond's evolution depends on the exact order of Mersenne-Twister calls, so a change in
 * the VM, the interaction rules or the RNG wiring silently changes every lineage. This test
 * seeds the shared generator, builds a fixed pond, advances a fixed number of ticks and
 * hashes every observable cell field plus the report counters.
 *
 * The digest is a regression lock on the ported reference implementation: it was recorded
 * from the sources pinned in docs/NANOPOND_PORT.md and must never change accidentally.
 */
class NanoPondDeterminismTest {

    @Test
    fun trajectoryIsReproducible() {
        val first = run(SEED)
        val second = run(SEED)
        assertEquals(first, second)
        println("NanoPond trajectory digest: $first")
        assertEquals(GOLDEN_DIGEST, first)
    }

    @Test
    fun aDifferentSeedProducesADifferentTrajectory() {
        assertEquals(false, run(SEED) == run(SEED + 1))
    }

    /**
     * Seeds both reference generators without touching the ported sources. `NanoPond.rg`
     * drives the simulation, `Cell.rg` drives the random genomes injected by the energy
     * inflow; both objects are reached through reflection and reseeded in place.
     */
    private fun seedReferenceRandom(seed: Long) {
        listOf(
            NanoPond::class.java.getDeclaredField("rg"),
            Cell::class.java.getDeclaredField("rg"),
        ).forEach { field ->
            field.isAccessible = true
            (field.get(null) as MTRandom).setSeed(seed)
        }
    }

    private fun run(seed: Long): String {
        seedReferenceRandom(seed)

        val pond = NanoPond(40, 28)
        val genomes = listOf(
            "030a0b0708010e0b".repeat(4),
            "0d0a0e090b010e0a".repeat(4),
            "0a0e0b06010e0907".repeat(4),
            "020e0b08010e0a09".repeat(4),
        )
        val positions = listOf(3 to 4, 10 to 9, 21 to 12, 33 to 20, 7 to 24, 36 to 5)
        positions.forEachIndexed { index, (x, y) ->
            val cell = pond.pond[x][y]
            cell.energy = 7000
            cell.generation = 5
            cell.genome = genomes[index % genomes.size].toPaddedGenome()
        }

        repeat(STEPS) { pond.singleStep() }

        val report = pond.getReport()
        val digest = MessageDigest.getInstance("SHA-256")
        fun feed(text: String) {
            digest.update(text.toByteArray(Charsets.UTF_8))
            digest.update(0)
        }

        feed("clock=${report.year}")
        feed("energy=${report.energy}")
        feed("maxGeneration=${report.maxGeneration}")
        feed("active=${report.activeCells}")
        feed("replicators=${report.viableReplicators}")
        feed("kills=${report.kills}")
        feed("replaced=${report.replaced}")
        feed("shares=${report.shares}")

        for (x in 0 until pond.pondSizeX) {
            for (y in 0 until pond.pondSizeY) {
                val cell = pond.pond[x][y]
                feed("$x,$y:${cell.ID},${cell.parentID},${cell.lineage},${cell.generation},${cell.energy}")
                cell.genome.forEach { byte -> digest.update(byte) }
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val SEED = 20260822L
        const val STEPS = 4000
        const val GOLDEN_DIGEST = "f064e0f96302b9c1f19a748cf32789ff218fcca1abb9637669991f873122239b"
    }
}