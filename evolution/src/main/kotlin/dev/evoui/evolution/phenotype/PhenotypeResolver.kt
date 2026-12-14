package dev.evoui.evolution.phenotype

import dev.evoui.evolution.genome.Genome
import dev.evoui.evolution.genome.HeadingTreatment
import dev.evoui.evolution.registry.DestinationId
import dev.evoui.evolution.registry.FeatureId
import dev.evoui.evolution.registry.FeatureRegistry
import dev.evoui.evolution.registry.WidgetId
import kotlin.math.min

/**
 * Genotype -> phenotype.
 *
 * The resolver is deliberately defensive: unknown identifiers are dropped, required
 * capabilities are re-inserted, and the navigation model is capped to a size that a
 * phone can actually render. It never throws for a structurally decodable genome, so
 * the renderer always has a usable interface even while a better one is being evolved.
 */
object PhenotypeResolver {

    /** Maximum number of primary navigation destinations (Material guidance). */
    const val MAX_NAV_ITEMS = 5

    fun resolve(genome: Genome): UiPhenotype {
        val palette = resolvePalette(genome)
        val typography = ResolvedTypography(
            family = genome.typography.family,
            weight = genome.typography.weight,
            scale = genome.typography.scale,
            lineHeight = genome.typography.lineHeight,
            letterSpacing = genome.typography.letterSpacing,
            heading = genome.typography.heading,
        )
        val shapes = ResolvedShapes(
            cornerRadiusDp = genome.layout.cornerRadius,
            elevationDp = if (genome.layout.cardStyle == dev.evoui.evolution.genome.CardStyle.FLAT) 0.0 else genome.layout.elevation,
            cardStyle = genome.layout.cardStyle,
            spacing = genome.layout.density.spacingFactor * genome.layout.spacingScale,
        )
        val enabledFeatures = resolveFeatures(genome)
        val widgets = resolveWidgets(genome, enabledFeatures)
        val navigation = resolveNavigation(genome, enabledFeatures)
        val motion = ResolvedMotion(
            enabled = genome.motion.animationsEnabled,
            durationScale = genome.motion.durationScale,
            transition = genome.motion.transition,
            haptics = genome.motion.haptics,
        )
        val contrast = ContrastReport(
            textOnBackground = ColorMath.contrastRatio(palette.onBackground, palette.background),
            secondaryTextOnSurface = ColorMath.contrastRatio(palette.onSurfaceVariant, palette.surface),
            onPrimary = ColorMath.contrastRatio(palette.onPrimary, palette.primary),
            minTextContrast = min(
                ColorMath.contrastRatio(palette.onBackground, palette.background),
                ColorMath.contrastRatio(palette.onSurfaceVariant, palette.surface),
            ),
        )
        return UiPhenotype(
            palette = palette,
            typography = typography,
            shapes = shapes,
            navigation = navigation,
            widgets = widgets,
            widgetLayout = genome.dashboard.layout,
            showHeader = genome.dashboard.showHeader,
            motion = motion,
            enabledFeatures = enabledFeatures,
            density = genome.layout.density,
            gridColumns = genome.layout.gridColumns,
            contrast = contrast,
        )
    }

    fun resolvePalette(genome: Genome): ResolvedPalette {
        val p = genome.palette
        val dark = p.dark
        val hue = p.hue
        val chroma = p.chroma
        val neutral = p.neutralTint

        val primary = if (dark) {
            ColorMath.hslToArgb(hue, chroma * 0.72, 0.80)
        } else {
            ColorMath.hslToArgb(hue, chroma * 0.95, 0.38)
        }
        val onPrimary = ColorMath.readableOn(primary)
        val primaryContainer = if (dark) {
            ColorMath.hslToArgb(hue, chroma * 0.65, 0.26)
        } else {
            ColorMath.hslToArgb(hue, (chroma * 0.55).coerceAtMost(0.7), 0.90)
        }
        val onPrimaryContainer = if (dark) {
            ColorMath.hslToArgb(hue, chroma * 0.5, 0.90)
        } else {
            ColorMath.hslToArgb(hue, chroma * 0.8, 0.16)
        }

        val secondary = ColorMath.hslToArgb(hue + p.harmony.secondaryOffset, chroma * 0.62, if (dark) 0.78 else 0.40)
        val onSecondary = ColorMath.readableOn(secondary)
        val tertiary = ColorMath.hslToArgb(hue + p.harmony.tertiaryOffset, chroma * 0.70, if (dark) 0.74 else 0.44)

        // Neutrals carry a visible tint of the primary hue: two genomes with different
        // hues must look different, not just differ in one accent colour.
        val background = if (dark) {
            ColorMath.hslToArgb(hue, neutral * 0.45, 0.075)
        } else {
            ColorMath.hslToArgb(hue, neutral * 0.45, 0.965)
        }
        val surface = if (dark) {
            ColorMath.hslToArgb(hue, neutral * 0.45, 0.105)
        } else {
            ColorMath.hslToArgb(hue, neutral * 0.38, 0.955)
        }
        val surfaceVariant = if (dark) {
            ColorMath.hslToArgb(hue, neutral * 0.45, 0.18)
        } else {
            ColorMath.hslToArgb(hue, neutral * 0.45, 0.90)
        }
        val onBackground = if (dark) {
            ColorMath.hslToArgb(hue, neutral * 0.20, 0.93)
        } else {
            ColorMath.hslToArgb(hue, neutral * 0.30, 0.11)
        }
        val onSurface = onBackground
        val onSurfaceVariant = ColorMath.hslToArgb(hue, neutral * 0.30, if (dark) 0.76 else 0.34)
        val outline = ColorMath.hslToArgb(hue, neutral * 0.25, if (dark) 0.55 else 0.52)
        val error = ColorMath.hslToArgb(4.0, 0.72, if (dark) 0.72 else 0.42)
        val onError = ColorMath.readableOn(error)

        return ResolvedPalette(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onSecondary,
            tertiary = tertiary,
            background = background,
            onBackground = onBackground,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            outline = outline,
            error = error,
            onError = onError,
            dark = dark,
        )
    }

    fun resolveFeatures(genome: Genome): List<FeatureId> {
        val enabled = genome.features.enabled.mapNotNull(FeatureRegistry::feature).toMutableSet()
        FeatureRegistry.allFeatures.filter { it.required }.forEach { enabled.add(it) }
        val ordered = genome.features.order.mapNotNull(FeatureRegistry::feature).filter { enabled.contains(it) }
        val missing = FeatureRegistry.allFeatures.filter { enabled.contains(it) && !ordered.contains(it) }
        return ordered + missing
    }

    fun resolveWidgets(genome: Genome, enabledFeatures: List<FeatureId>): List<WidgetId> {
        val valid = genome.dashboard.widgets.mapNotNull(FeatureRegistry::widget)
            .filter { widget -> widget.requiredFeature == null || enabledFeatures.contains(widget.requiredFeature) }
            .distinct()
        val withEssentials = valid.toMutableList()
        FeatureRegistry.allWidgets.filter { it.essential && !withEssentials.contains(it) }
            .forEach { withEssentials.add(0, it) }
        return if (withEssentials.isEmpty()) listOf(WidgetId.EVOLUTION_RECAP) else withEssentials
    }

    fun resolveNavigation(genome: Genome, enabledFeatures: List<FeatureId>): NavModel {
        val allowed = genome.navigation.order.mapNotNull(FeatureRegistry::destination)
            .filter { it.requiresFeature == null || enabledFeatures.contains(it.requiresFeature) }
            .distinct()
        val result = allowed.toMutableList()
        FeatureRegistry.requiredDestinations().forEach { required ->
            if (!result.contains(required)) result.add(required)
        }
        // Keep the genome's ordering but fold required destinations back in a stable place.
        val required = result.filter { it.required }
        val optional = result.filterNot { it.required }
        val ranked = (optional.take((MAX_NAV_ITEMS - required.size).coerceAtLeast(0)) + required)
            .sortedBy { destination ->
                val index = allowed.indexOf(destination)
                if (index >= 0) index else Int.MAX_VALUE
            }
        return NavModel(
            style = genome.navigation.style,
            showLabels = genome.navigation.showLabels,
            iconStyle = genome.navigation.iconStyle,
            items = ranked.mapIndexed { index, destination ->
                NavItem(destination = destination, label = destination.label, rank = index)
            },
        )
    }

    /** True when the phenotype can be rendered without losing required functionality. */
    fun isRenderable(phenotype: UiPhenotype): Boolean {
        val items = phenotype.navigation.items.map { it.destination }.toSet()
        return items.contains(DestinationId.HOME) &&
            items.contains(DestinationId.SETTINGS) &&
            phenotype.widgets.isNotEmpty() &&
            phenotype.contrast.passesWcagAA
    }

    /** A safe, hand written reference genome. Never produced by mutation, always valid. */
    val DEFAULT_GENOME: Genome = Genome(
        typography = dev.evoui.evolution.genome.TypographyGene(heading = HeadingTreatment.STANDARD),
    )
}