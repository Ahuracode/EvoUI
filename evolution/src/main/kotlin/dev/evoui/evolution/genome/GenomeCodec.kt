package dev.evoui.evolution.genome

import dev.evoui.evolution.util.Hashing
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Thrown when a persisted or imported genome cannot be decoded. */
class GenomeDecodingException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Canonical JSON serialisation for genomes.
 *
 * `encodeDefaults = true` is essential: two genomes that differ only in an omitted
 * default must still hash identically, and a decoded genome must re-encode byte for
 * byte. That property is what makes the evolutionary history auditable.
 */
object GenomeCodec {

    val json: Json = Json {
        encodeDefaults = true
        prettyPrint = false
        ignoreUnknownKeys = false
        explicitNulls = true
    }

    private val pretty: Json = Json(from = json) { prettyPrint = true }

    fun encode(genome: Genome): String = json.encodeToString(Genome.serializer(), genome)

    fun encodePretty(genome: Genome): String = pretty.encodeToString(Genome.serializer(), genome)

    fun decode(text: String): Genome = try {
        json.decodeFromString(Genome.serializer(), text)
    } catch (e: SerializationException) {
        throw GenomeDecodingException("Genome is not valid JSON for schema ${Genome.SCHEMA_VERSION}: ${e.message}", e)
    } catch (e: IllegalArgumentException) {
        throw GenomeDecodingException("Genome payload is malformed: ${e.message}", e)
    }

    /** Stable content hash, used as the identity of an individual across generations. */
    fun hash(genome: Genome): String = Hashing.sha256(encode(genome))

    fun shortHash(genome: Genome): String = hash(genome).take(8)
}