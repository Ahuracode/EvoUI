package dev.evoui.evolution.phenotype

import dev.evoui.evolution.genome.CardStyle
import dev.evoui.evolution.genome.Density
import dev.evoui.evolution.genome.FontFamilyKey
import dev.evoui.evolution.genome.HeadingTreatment
import dev.evoui.evolution.genome.IconStyle
import dev.evoui.evolution.genome.NavigationStyle
import dev.evoui.evolution.genome.Transition
import dev.evoui.evolution.genome.WeightKey
import dev.evoui.evolution.genome.WidgetLayout
import dev.evoui.evolution.registry.DestinationId
import dev.evoui.evolution.registry.FeatureId
import dev.evoui.evolution.registry.WidgetId

/**
 * The phenotype: everything the renderer needs, derived from a genotype.
 *
 * The UI layer contains no genome logic at all. It only consumes this immutable value,
 * which makes it possible to test the entire genotype -> phenotype mapping on the JVM.
 */
data class UiPhenotype(
    val palette: ResolvedPalette,
    val typography: ResolvedTypography,
    val shapes: ResolvedShapes,
    val navigation: NavModel,
    val widgets: List<WidgetId>,
    val widgetLayout: WidgetLayout,
    val showHeader: Boolean,
    val motion: ResolvedMotion,
    val enabledFeatures: List<FeatureId>,
    val density: Density,
    val gridColumns: Int,
    val contrast: ContrastReport,
)

data class ResolvedPalette(
    val primary: Int,
    val onPrimary: Int,
    val primaryContainer: Int,
    val onPrimaryContainer: Int,
    val secondary: Int,
    val onSecondary: Int,
    val tertiary: Int,
    val background: Int,
    val onBackground: Int,
    val surface: Int,
    val onSurface: Int,
    val surfaceVariant: Int,
    val onSurfaceVariant: Int,
    val outline: Int,
    val error: Int,
    val onError: Int,
    val dark: Boolean,
)

data class ResolvedTypography(
    val family: FontFamilyKey,
    val weight: WeightKey,
    val scale: Double,
    val lineHeight: Double,
    val letterSpacing: Double,
    val heading: HeadingTreatment,
)

data class ResolvedShapes(
    val cornerRadiusDp: Double,
    val elevationDp: Double,
    val cardStyle: CardStyle,
    val spacing: Double,
)

data class NavModel(
    val style: NavigationStyle,
    val showLabels: Boolean,
    val iconStyle: IconStyle,
    val items: List<NavItem>,
)

data class NavItem(
    val destination: DestinationId,
    val label: String,
    val rank: Int,
)

data class ResolvedMotion(
    val enabled: Boolean,
    val durationScale: Double,
    val transition: Transition,
    val haptics: Boolean,
) {
    /** Concrete duration for page transitions, in milliseconds. */
    val pageTransitionMillis: Int
        get() = if (!enabled) 0 else (320 * durationScale).toInt().coerceIn(120, 640)

    val contentTransitionMillis: Int
        get() = if (!enabled) 0 else (220 * durationScale).toInt().coerceIn(80, 420)
}

data class ContrastReport(
    val textOnBackground: Double,
    val secondaryTextOnSurface: Double,
    val onPrimary: Double,
    val minTextContrast: Double,
) {
    val passesWcagAA: Boolean get() = minTextContrast >= 4.5
    val passesWcagAAA: Boolean get() = minTextContrast >= 7.0
}