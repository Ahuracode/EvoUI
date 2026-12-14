package dev.evoui.evolution.genome

import kotlinx.serialization.Serializable

/** A single auditable genetic operation. Stored with every individual for the inspector. */
@Serializable
data class MutationRecord(
    val block: String,
    val field: String,
    val before: String,
    val after: String,
    val kind: MutationKind = MutationKind.POINT,
)

@Serializable
enum class MutationKind { POINT, CATEGORICAL, LIST_REORDER, LIST_ADD, LIST_REMOVE, REPAIR }

/** Result of mutating one genome. [accepted] is false when the mutation was rolled back. */
data class MutationOutcome(
    val genome: Genome,
    val records: List<MutationRecord>,
    val accepted: Boolean,
)