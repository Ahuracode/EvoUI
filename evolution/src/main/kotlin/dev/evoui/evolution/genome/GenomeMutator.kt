package dev.evoui.evolution.genome

import dev.evoui.evolution.registry.FeatureId
import dev.evoui.evolution.registry.FeatureRegistry
import dev.evoui.evolution.registry.WidgetId
import dev.evoui.evolution.util.EvoRandom

/**
 * Safe mutation operator.
 *
 * Two rules make this operator usable as the only source of variation:
 *  1. every mutation is a bounded, typed edit of a known gene (never code, never an
 *     unknown identifier);
 *  2. the result is normalised and validated, and a mutation that cannot be repaired is
 *     rolled back to the parent genome. The engine therefore cannot produce a broken UI.
 *
 * A per-generation mutation rate is applied per gene block, so a rate of 0.25 means each
 * of the seven blocks has a 25% chance of being edited.
 */
class GenomeMutator(private val random: EvoRandom) {

    fun mutate(genome: Genome, rate: Double): MutationOutcome {
        require(rate in 0.0..1.0) { "mutation rate must be within 0..1" }
        var candidate = genome
        val records = mutableListOf<MutationRecord>()

        if (random.nextBoolean(rate)) candidate = mutateTypography(candidate, records)
        if (random.nextBoolean(rate)) candidate = mutatePalette(candidate, records)
        if (random.nextBoolean(rate)) candidate = mutateLayout(candidate, records)
        if (random.nextBoolean(rate)) candidate = mutateNavigation(candidate, records)
        if (random.nextBoolean(rate)) candidate = mutateMotion(candidate, records)
        if (random.nextBoolean(rate)) candidate = mutateFeatures(candidate, records)
        if (random.nextBoolean(rate)) candidate = mutateDashboard(candidate, records)

        if (records.isEmpty()) {
            // Even at a low rate, a child must differ from its parent: nudge one gene.
            candidate = mutateTypography(candidate, records)
        }

        val normalized = GenomeValidator.normalize(candidate)
        val result = GenomeValidator.validate(normalized)
        if (!result.isValid) {
            return MutationOutcome(genome = genome, records = records, accepted = false)
        }
        if (normalized != candidate) {
            records += MutationRecord("genome", "normalisation", "raw mutation", "repaired", MutationKind.REPAIR)
        }
        return MutationOutcome(genome = normalized, records = records, accepted = true)
    }

    private fun mutateTypography(genome: Genome, records: MutableList<MutationRecord>): Genome {
        var gene = genome.typography
        when (random.nextInt(6)) {
            0 -> {
                val next = random.pick(FontFamilyKey.entries)
                records += MutationRecord("typography", "family", gene.family.name, next.name, MutationKind.CATEGORICAL)
                gene = gene.copy(family = next)
            }
            1 -> {
                val next = random.pick(WeightKey.entries)
                records += MutationRecord("typography", "weight", gene.weight.name, next.name, MutationKind.CATEGORICAL)
                gene = gene.copy(weight = next)
            }
            2 -> {
                val next = (gene.scale + random.nextGaussian(0.0, 0.07)).coerceIn(TypographyGene.SCALE_RANGE)
                records += MutationRecord("typography", "scale", "%.3f".format(gene.scale), "%.3f".format(next))
                gene = gene.copy(scale = next)
            }
            3 -> {
                val next = (gene.lineHeight + random.nextGaussian(0.0, 0.06)).coerceIn(TypographyGene.LINE_HEIGHT_RANGE)
                records += MutationRecord("typography", "lineHeight", "%.3f".format(gene.lineHeight), "%.3f".format(next))
                gene = gene.copy(lineHeight = next)
            }
            4 -> {
                val next = (gene.letterSpacing + random.nextGaussian(0.0, 0.015)).coerceIn(TypographyGene.LETTER_SPACING_RANGE)
                records += MutationRecord("typography", "letterSpacing", "%.3f".format(gene.letterSpacing), "%.3f".format(next))
                gene = gene.copy(letterSpacing = next)
            }
            else -> {
                val next = random.pick(HeadingTreatment.entries)
                records += MutationRecord("typography", "heading", gene.heading.name, next.name, MutationKind.CATEGORICAL)
                gene = gene.copy(heading = next)
            }
        }
        return genome.copy(typography = gene)
    }

    private fun mutatePalette(genome: Genome, records: MutableList<MutationRecord>): Genome {
        var gene = genome.palette
        when (random.nextInt(5)) {
            0 -> {
                val next = ((gene.hue + random.nextGaussian(0.0, 30.0)) % 360.0 + 360.0) % 360.0
                records += MutationRecord("palette", "hue", "%.1f".format(gene.hue), "%.1f".format(next))
                gene = gene.copy(hue = next)
            }
            1 -> {
                val next = (gene.chroma + random.nextGaussian(0.0, 0.10)).coerceIn(PaletteGene.CHROMA_RANGE)
                records += MutationRecord("palette", "chroma", "%.3f".format(gene.chroma), "%.3f".format(next))
                gene = gene.copy(chroma = next)
            }
            2 -> {
                val next = random.pick(HarmonyStrategy.entries)
                records += MutationRecord("palette", "harmony", gene.harmony.name, next.name, MutationKind.CATEGORICAL)
                gene = gene.copy(harmony = next)
            }
            3 -> {
                records += MutationRecord("palette", "dark", gene.dark.toString(), (!gene.dark).toString(), MutationKind.CATEGORICAL)
                gene = gene.copy(dark = !gene.dark)
            }
            else -> {
                val next = (gene.neutralTint + random.nextGaussian(0.0, 0.07)).coerceIn(PaletteGene.NEUTRAL_TINT_RANGE)
                records += MutationRecord("palette", "neutralTint", "%.3f".format(gene.neutralTint), "%.3f".format(next))
                gene = gene.copy(neutralTint = next)
            }
        }
        return genome.copy(palette = gene)
    }

    private fun mutateLayout(genome: Genome, records: MutableList<MutationRecord>): Genome {
        var gene = genome.layout
        when (random.nextInt(7)) {
            0 -> {
                val next = random.pick(Density.entries)
                records += MutationRecord("layout", "density", gene.density.name, next.name, MutationKind.CATEGORICAL)
                gene = gene.copy(density = next)
            }
            1 -> {
                val next = (gene.cornerRadius + random.nextGaussian(0.0, 4.0)).coerceIn(LayoutGene.CORNER_RANGE)
                records += MutationRecord("layout", "cornerRadius", "%.1f".format(gene.cornerRadius), "%.1f".format(next))
                gene = gene.copy(cornerRadius = next)
            }
            2 -> {
                val next = (gene.elevation + random.nextGaussian(0.0, 1.6)).coerceIn(LayoutGene.ELEVATION_RANGE)
                records += MutationRecord("layout", "elevation", "%.1f".format(gene.elevation), "%.1f".format(next))
                gene = gene.copy(elevation = next)
            }
            3 -> {
                val next = random.pick(CardStyle.entries)
                records += MutationRecord("layout", "cardStyle", gene.cardStyle.name, next.name, MutationKind.CATEGORICAL)
                gene = gene.copy(cardStyle = next)
            }
            4 -> {
                val next = if (gene.gridColumns == 3) 1 else gene.gridColumns + 1
                records += MutationRecord("layout", "gridColumns", gene.gridColumns.toString(), next.toString())
                gene = gene.copy(gridColumns = next)
            }
            5 -> {
                val next = (gene.spacingScale + random.nextGaussian(0.0, 0.06)).coerceIn(LayoutGene.SPACING_RANGE)
                records += MutationRecord("layout", "spacingScale", "%.3f".format(gene.spacingScale), "%.3f".format(next))
                gene = gene.copy(spacingScale = next)
            }
            else -> {
                val next = if (gene.gridColumns > 1) 1 else 2
                records += MutationRecord("layout", "gridColumns", gene.gridColumns.toString(), next.toString())
                gene = gene.copy(gridColumns = next)
            }
        }
        return genome.copy(layout = gene)
    }

    private fun mutateNavigation(genome: Genome, records: MutableList<MutationRecord>): Genome {
        val nav = genome.navigation
        return when (random.nextInt(4)) {
            0 -> {
                val next = random.pick(NavigationStyle.entries)
                records += MutationRecord("navigation", "style", nav.style.name, next.name, MutationKind.CATEGORICAL)
                genome.copy(navigation = nav.copy(style = next))
            }
            1 -> {
                records += MutationRecord("navigation", "showLabels", nav.showLabels.toString(), (!nav.showLabels).toString())
                genome.copy(navigation = nav.copy(showLabels = !nav.showLabels))
            }
            2 -> {
                val next = random.pick(IconStyle.entries)
                records += MutationRecord("navigation", "iconStyle", nav.iconStyle.name, next.name, MutationKind.CATEGORICAL)
                genome.copy(navigation = nav.copy(iconStyle = next))
            }
            else -> {
                val optional = FeatureRegistry.allDestinations.filterNot { it.required }
                val present = optional.filter { it.name in nav.order }
                val absent = optional.filterNot { it.name in nav.order }
                when {
                    present.isNotEmpty() && (absent.isEmpty() || random.nextBoolean(0.5)) -> {
                        val victim = random.pick(present)
                        records += MutationRecord("navigation", "order", victim.name, "-", MutationKind.LIST_REMOVE)
                        genome.copy(navigation = nav.copy(order = nav.order - victim.name))
                    }
                    absent.isNotEmpty() -> {
                        val added = random.pick(absent)
                        val index = random.nextInt(nav.order.size + 1)
                        val order = nav.order.toMutableList().apply { add(index, added.name) }
                        records += MutationRecord("navigation", "order", "-", added.name, MutationKind.LIST_ADD)
                        genome.copy(navigation = nav.copy(order = order))
                    }
                    nav.order.size >= 2 -> {
                        val shuffled = random.shuffle(nav.order)
                        records += MutationRecord("navigation", "order", nav.order.joinToString(","), shuffled.joinToString(","), MutationKind.LIST_REORDER)
                        genome.copy(navigation = nav.copy(order = shuffled))
                    }
                    else -> genome
                }
            }
        }
    }

    private fun mutateMotion(genome: Genome, records: MutableList<MutationRecord>): Genome {
        val motion = genome.motion
        return when (random.nextInt(4)) {
            0 -> {
                records += MutationRecord("motion", "animationsEnabled", motion.animationsEnabled.toString(), (!motion.animationsEnabled).toString())
                genome.copy(motion = motion.copy(animationsEnabled = !motion.animationsEnabled))
            }
            1 -> {
                val next = (motion.durationScale + random.nextGaussian(0.0, 0.14)).coerceIn(MotionGene.DURATION_RANGE)
                records += MutationRecord("motion", "durationScale", "%.3f".format(motion.durationScale), "%.3f".format(next))
                genome.copy(motion = motion.copy(durationScale = next))
            }
            2 -> {
                val next = random.pick(Transition.entries)
                records += MutationRecord("motion", "transition", motion.transition.name, next.name, MutationKind.CATEGORICAL)
                genome.copy(motion = motion.copy(transition = next))
            }
            else -> {
                records += MutationRecord("motion", "haptics", motion.haptics.toString(), (!motion.haptics).toString())
                genome.copy(motion = motion.copy(haptics = !motion.haptics))
            }
        }
    }

    private fun mutateFeatures(genome: Genome, records: MutableList<MutationRecord>): Genome {
        val features = genome.features
        val optional = FeatureId.entries.filterNot { it.required }
        val enabledOptional = optional.filter { it.name in features.enabled }
        val disabledOptional = optional.filterNot { it.name in features.enabled }
        return when {
            disabledOptional.isNotEmpty() && (enabledOptional.isEmpty() || random.nextBoolean(0.55)) -> {
                val added = random.pick(disabledOptional)
                val enabled = features.enabled + added.name
                records += MutationRecord("features", "enabled", "-", added.name, MutationKind.LIST_ADD)
                val order = if (added.name in features.order) features.order else features.order + added.name
                genome.copy(features = features.copy(enabled = enabled, order = order))
            }
            enabledOptional.isNotEmpty() -> {
                val removed = random.pick(enabledOptional)
                records += MutationRecord("features", "enabled", removed.name, "-", MutationKind.LIST_REMOVE)
                genome.copy(features = features.copy(enabled = features.enabled - removed.name))
            }
            features.order.size >= 2 -> {
                val shuffled = random.shuffle(features.order)
                records += MutationRecord("features", "order", features.order.joinToString(","), shuffled.joinToString(","), MutationKind.LIST_REORDER)
                genome.copy(features = features.copy(order = shuffled))
            }
            else -> genome
        }
    }

    private fun mutateDashboard(genome: Genome, records: MutableList<MutationRecord>): Genome {
        val dashboard = genome.dashboard
        val all = FeatureRegistry.allWidgets
        return when (random.nextInt(4)) {
            0 -> {
                val shuffled = random.shuffle(dashboard.widgets)
                records += MutationRecord("dashboard", "widgets", dashboard.widgets.joinToString(","), shuffled.joinToString(","), MutationKind.LIST_REORDER)
                genome.copy(dashboard = dashboard.copy(widgets = shuffled))
            }
            1 -> {
                val missing = all.filterNot { it.name in dashboard.widgets }
                if (missing.isEmpty()) {
                    val shuffled = random.shuffle(dashboard.widgets)
                    records += MutationRecord("dashboard", "widgets", dashboard.widgets.joinToString(","), shuffled.joinToString(","), MutationKind.LIST_REORDER)
                    genome.copy(dashboard = dashboard.copy(widgets = shuffled))
                } else {
                    val added = random.pick(missing)
                    val index = random.nextInt(dashboard.widgets.size + 1)
                    val widgets = dashboard.widgets.toMutableList().apply { add(index, added.name) }
                    records += MutationRecord("dashboard", "widgets", "-", added.name, MutationKind.LIST_ADD)
                    genome.copy(dashboard = dashboard.copy(widgets = widgets))
                }
            }
            2 -> {
                val removable = dashboard.widgets.mapNotNull(FeatureRegistry::widget).filterNot { it.essential }
                if (removable.size > 1) {
                    val victim = random.pick(removable)
                    records += MutationRecord("dashboard", "widgets", victim.name, "-", MutationKind.LIST_REMOVE)
                    genome.copy(dashboard = dashboard.copy(widgets = dashboard.widgets - victim.name))
                } else {
                    val next = random.pick(WidgetLayout.entries)
                    records += MutationRecord("dashboard", "layout", dashboard.layout.name, next.name, MutationKind.CATEGORICAL)
                    genome.copy(dashboard = dashboard.copy(layout = next))
                }
            }
            else -> {
                val next = random.pick(WidgetLayout.entries)
                records += MutationRecord("dashboard", "layout", dashboard.layout.name, next.name, MutationKind.CATEGORICAL)
                genome.copy(dashboard = dashboard.copy(layout = next))
            }
        }
    }
}