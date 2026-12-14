package dev.evoui.evolution.genome

import dev.evoui.evolution.phenotype.PhenotypeResolver
import dev.evoui.evolution.registry.FeatureRegistry
import dev.evoui.evolution.registry.WidgetId

enum class Severity { ERROR, WARNING }

data class ValidationIssue(
    val field: String,
    val message: String,
    val severity: Severity = Severity.ERROR,
)

data class ValidationResult(val issues: List<ValidationIssue>) {

    val isValid: Boolean get() = issues.none { it.severity == Severity.ERROR }
    val errors: List<ValidationIssue> get() = issues.filter { it.severity == Severity.ERROR }
    val warnings: List<ValidationIssue> get() = issues.filter { it.severity == Severity.WARNING }

    fun summary(): String = if (isValid) {
        "valid" + if (warnings.isEmpty()) "" else " (${warnings.size} warnings)"
    } else {
        errors.joinToString("; ") { "${it.field}: ${it.message}" }
    }

    companion object {
        val OK = ValidationResult(emptyList())
    }
}

/**
 * Structural validation of a genome.
 *
 * This is the gate between evolution and the renderer. Nothing reaches the screen
 * without passing [validate]; the mutation operator calls [normalize] first so that
 * ordinary drift stays inside the legal space, while crossover offspring that violate a
 * constraint are rejected outright.
 */
object GenomeValidator {

    private val SUPPORTED_SCHEMAS = setOf(Genome.SCHEMA_VERSION)

    fun validate(genome: Genome): ValidationResult {
        val issues = mutableListOf<ValidationIssue>()

        if (genome.schema !in SUPPORTED_SCHEMAS) {
            issues += ValidationIssue("schema", "unsupported schema ${genome.schema}", Severity.ERROR)
        }

        val t = genome.typography
        range(issues, "typography.scale", t.scale, TypographyGene.SCALE_RANGE)
        range(issues, "typography.lineHeight", t.lineHeight, TypographyGene.LINE_HEIGHT_RANGE)
        range(issues, "typography.letterSpacing", t.letterSpacing, TypographyGene.LETTER_SPACING_RANGE)

        val p = genome.palette
        if (p.hue !in 0.0..360.0) issues += ValidationIssue("palette.hue", "hue must be within 0..360")
        range(issues, "palette.chroma", p.chroma, PaletteGene.CHROMA_RANGE)
        range(issues, "palette.neutralTint", p.neutralTint, PaletteGene.NEUTRAL_TINT_RANGE)

        val l = genome.layout
        range(issues, "layout.cornerRadius", l.cornerRadius, LayoutGene.CORNER_RANGE)
        range(issues, "layout.elevation", l.elevation, LayoutGene.ELEVATION_RANGE)
        range(issues, "layout.spacingScale", l.spacingScale, LayoutGene.SPACING_RANGE)
        if (l.gridColumns !in LayoutGene.GRID_RANGE) {
            issues += ValidationIssue("layout.gridColumns", "grid columns must be 1..3")
        }

        range(issues, "motion.durationScale", genome.motion.durationScale, MotionGene.DURATION_RANGE)

        val knownFeatures = genome.features.enabled.mapNotNull(FeatureRegistry::feature)
        if (knownFeatures.size != genome.features.enabled.size) {
            issues += ValidationIssue("features.enabled", "genome references an unknown feature")
        }
        if (genome.features.enabled.size != genome.features.enabled.distinct().size) {
            issues += ValidationIssue("features.enabled", "duplicate feature entries")
        }
        FeatureRegistry.allFeatures.filter { it.required }.forEach { required ->
            if (required.name !in genome.features.enabled) {
                issues += ValidationIssue("features.enabled", "required feature ${required.name} is missing")
            }
        }
        if (genome.features.order.any { FeatureRegistry.feature(it) == null }) {
            issues += ValidationIssue("features.order", "genome references an unknown feature")
        }
        if (genome.features.order.size != genome.features.order.distinct().size) {
            issues += ValidationIssue("features.order", "duplicate entries in feature order")
        }

        val enabled = knownFeatures.toSet()
        if (genome.navigation.order.size != genome.navigation.order.distinct().size) {
            issues += ValidationIssue("navigation.order", "duplicate destinations")
        }
        genome.navigation.order.forEach { id ->
            val destination = FeatureRegistry.destination(id)
            if (destination == null) {
                issues += ValidationIssue("navigation.order", "unknown destination '$id'")
            } else if (destination.requiresFeature != null && destination.requiresFeature !in enabled) {
                issues += ValidationIssue(
                    "navigation.order",
                    "destination ${id} requires disabled feature ${destination.requiresFeature.name}",
                    Severity.WARNING,
                )
            }
        }
        FeatureRegistry.requiredDestinations().filter { it.requiresFeature == null || it.requiresFeature in enabled }
            .forEach { required ->
                if (required.name !in genome.navigation.order) {
                    issues += ValidationIssue("navigation.order", "required destination ${required.name} is missing")
                }
            }

        if (genome.dashboard.widgets.size != genome.dashboard.widgets.distinct().size) {
            issues += ValidationIssue("dashboard.widgets", "duplicate widgets")
        }
        if (genome.dashboard.widgets.isEmpty()) {
            issues += ValidationIssue("dashboard.widgets", "dashboard needs at least one widget")
        }
        genome.dashboard.widgets.forEach { id ->
            val widget = FeatureRegistry.widget(id)
            if (widget == null) {
                issues += ValidationIssue("dashboard.widgets", "unknown widget '$id'")
            } else if (widget.requiredFeature != null && widget.requiredFeature !in enabled) {
                issues += ValidationIssue(
                    "dashboard.widgets",
                    "widget ${id} requires disabled feature ${widget.requiredFeature.name}",
                )
            }
        }

        // Contrast is a hard constraint, not a preference: text must remain readable.
        val phenotype = PhenotypeResolver.resolve(genome)
        if (!phenotype.contrast.passesWcagAA) {
            issues += ValidationIssue(
                "palette",
                "text contrast %.2f is below the 4.5 WCAG AA threshold".format(phenotype.contrast.minTextContrast),
            )
        }
        if (phenotype.navigation.items.size > PhenotypeResolver.MAX_NAV_ITEMS) {
            issues += ValidationIssue("navigation", "too many primary destinations")
        }
        return ValidationResult(issues.toList())
    }

    /**
     * Repairs a genome so that it satisfies every hard constraint.
     *
     * Repairs are deterministic and never invent capabilities: they clamp numbers, drop
     * unknown identifiers, restore required features and destinations, and re-add an
     * essential widget. Contrast is repaired by de-saturating neutral surfaces.
     */
    fun normalize(genome: Genome): Genome {
        var candidate = genome.copy(
            schema = Genome.SCHEMA_VERSION,
            typography = genome.typography.copy(
                scale = genome.typography.scale.coerceIn(TypographyGene.SCALE_RANGE),
                lineHeight = genome.typography.lineHeight.coerceIn(TypographyGene.LINE_HEIGHT_RANGE),
                letterSpacing = genome.typography.letterSpacing.coerceIn(TypographyGene.LETTER_SPACING_RANGE),
            ),
            palette = genome.palette.copy(
                hue = ((genome.palette.hue % 360.0) + 360.0) % 360.0,
                chroma = genome.palette.chroma.coerceIn(PaletteGene.CHROMA_RANGE),
                neutralTint = genome.palette.neutralTint.coerceIn(PaletteGene.NEUTRAL_TINT_RANGE),
            ),
            layout = genome.layout.copy(
                cornerRadius = genome.layout.cornerRadius.coerceIn(LayoutGene.CORNER_RANGE),
                elevation = genome.layout.elevation.coerceIn(LayoutGene.ELEVATION_RANGE),
                spacingScale = genome.layout.spacingScale.coerceIn(LayoutGene.SPACING_RANGE),
                gridColumns = genome.layout.gridColumns.coerceIn(LayoutGene.GRID_RANGE),
            ),
            motion = genome.motion.copy(
                durationScale = genome.motion.durationScale.coerceIn(MotionGene.DURATION_RANGE),
            ),
        )

        val featureOrder = candidate.features.order.mapNotNull(FeatureRegistry::feature).distinct()
            .map { it.name }
        val enabled = candidate.features.enabled.mapNotNull(FeatureRegistry::feature).toMutableSet()
        FeatureRegistry.allFeatures.filter { it.required }.forEach { enabled.add(it) }
        val orderedEnabled = featureOrder.mapNotNull(FeatureRegistry::feature).filter { enabled.contains(it) }.map { it.name } +
            FeatureRegistry.allFeatures.filter { enabled.contains(it) && it.name !in featureOrder }.map { it.name }
        // Keep the declared order of disabled features too: they can be re-enabled later
        // without losing their position, and normalisation stays idempotent.
        candidate = candidate.copy(
            features = FeaturesGene(
                order = (featureOrder + orderedEnabled.filterNot { featureOrder.contains(it) }),
                enabled = orderedEnabled,
            ),
        )

        val enabledIds = candidate.features.enabled.mapNotNull(FeatureRegistry::feature).toSet()
        val destinations = candidate.navigation.order.mapNotNull(FeatureRegistry::destination)
            .filter { it.requiresFeature == null || it.requiresFeature in enabledIds }
            .distinct()
            .toMutableList()
        FeatureRegistry.requiredDestinations().forEach { required ->
            if (!destinations.contains(required)) destinations.add(required)
        }
        candidate = candidate.copy(
            navigation = candidate.navigation.copy(order = destinations.map { it.name }),
        )

        val widgets = candidate.dashboard.widgets.mapNotNull(FeatureRegistry::widget)
            .filter { it.requiredFeature == null || it.requiredFeature in enabledIds }
            .distinct()
            .toMutableList()
        if (widgets.none { it.essential }) widgets.add(0, WidgetId.EVOLUTION_RECAP)
        if (widgets.isEmpty()) widgets.add(WidgetId.EVOLUTION_RECAP)
        candidate = candidate.copy(dashboard = candidate.dashboard.copy(widgets = widgets.map { it.name }))

        // Final defensive pass for contrast: if a palette still fails, reduce tinting.
        var attempts = 0
        while (!PhenotypeResolver.resolve(candidate).contrast.passesWcagAA && attempts < 12) {
            candidate = candidate.copy(palette = candidate.palette.copy(neutralTint = (candidate.palette.neutralTint * 0.85).coerceAtLeast(0.0)))
            attempts++
        }
        return candidate
    }

    private fun range(issues: MutableList<ValidationIssue>, field: String, value: Double, range: ClosedFloatingPointRange<Double>) {
        if (value !in range) {
            issues += ValidationIssue(field, "value $value is outside $range")
        }
    }
}