package dev.evoui.evolution.genome

import kotlinx.serialization.Serializable

/**
 * The complete, serialisable genotype of one candidate interface.
 *
 * A genome is pure data: it contains no code, no class names and no layout scripts.
 * Every value is bounded by [dev.evoui.evolution.genome.GenomeValidator], and every
 * identifier comes from the fixed [dev.evoui.evolution.registry.FeatureRegistry], so a
 * malformed or malicious genome can never execute anything on the device.
 */
@Serializable
data class Genome(
    val schema: Int = SCHEMA_VERSION,
    val typography: TypographyGene = TypographyGene(),
    val palette: PaletteGene = PaletteGene(),
    val layout: LayoutGene = LayoutGene(),
    val navigation: NavigationGene = NavigationGene(),
    val motion: MotionGene = MotionGene(),
    val features: FeaturesGene = FeaturesGene(),
    val dashboard: DashboardGene = DashboardGene(),
) {
    companion object {
        /** Bumped whenever a field changes meaning; migrations live in GenomeMigrations. */
        const val SCHEMA_VERSION: Int = 1
    }
}

@Serializable
enum class FontFamilyKey(val label: String) {
    SANS("Sans"),
    SERIF("Serif"),
    MONO("Mono"),
    ROUNDED("Rounded"),
    CONDENSED("Condensed"),
}

@Serializable
enum class WeightKey(val label: String, val materialWeight: Int) {
    LIGHT("Light", 300),
    REGULAR("Regular", 400),
    MEDIUM("Medium", 500),
    BOLD("Bold", 700),
}

@Serializable
enum class HeadingTreatment(val label: String) {
    STANDARD("Standard"),
    EMPHASISED("Emphasised"),
    COMPACT("Compact"),
}

@Serializable
data class TypographyGene(
    val family: FontFamilyKey = FontFamilyKey.SANS,
    /** Multiplier applied to the Material 3 type scale. */
    val scale: Double = 1.0,
    val weight: WeightKey = WeightKey.REGULAR,
    /** Multiplier applied to every line height. */
    val lineHeight: Double = 1.2,
    /** Letter spacing in em units. */
    val letterSpacing: Double = 0.0,
    val heading: HeadingTreatment = HeadingTreatment.STANDARD,
) {
    companion object {
        val SCALE_RANGE = 0.85..1.30
        val LINE_HEIGHT_RANGE = 1.05..1.60
        val LETTER_SPACING_RANGE = -0.02..0.10
    }
}

@Serializable
enum class HarmonyStrategy(val label: String, val secondaryOffset: Double, val tertiaryOffset: Double) {
    ANALOGOUS("Analogous", 28.0, -32.0),
    COMPLEMENTARY("Complementary", 180.0, 152.0),
    SPLIT_COMPLEMENTARY("Split", 150.0, -150.0),
    TRIADIC("Triadic", 120.0, 240.0),
    MONOCHROME("Monochrome", 0.0, 0.0),
}

@Serializable
enum class CardStyle(val label: String) {
    FILLED("Filled"),
    OUTLINED("Outlined"),
    ELEVATED("Elevated"),
    FLAT("Flat"),
}

@Serializable
data class PaletteGene(
    /** Base hue in degrees. */
    val hue: Double = 245.0,
    /** Chroma, 0 = grey, 1 = fully saturated. */
    val chroma: Double = 0.55,
    val harmony: HarmonyStrategy = HarmonyStrategy.ANALOGOUS,
    val dark: Boolean = false,
    /** How strongly neutral surfaces are tinted towards the primary hue. */
    val neutralTint: Double = 0.18,
) {
    companion object {
        val CHROMA_RANGE = 0.0..0.9
        val NEUTRAL_TINT_RANGE = 0.0..0.6
    }
}

@Serializable
enum class Density(val label: String, val spacingFactor: Double) {
    COMPACT("Compact", 0.82),
    COMFORTABLE("Comfortable", 1.0),
    SPACIOUS("Spacious", 1.22),
}

@Serializable
data class LayoutGene(
    val density: Density = Density.COMFORTABLE,
    /** Corner radius in dp. */
    val cornerRadius: Double = 16.0,
    /** Card elevation in dp. */
    val elevation: Double = 1.0,
    val cardStyle: CardStyle = CardStyle.ELEVATED,
    /** Dashboard column count on a phone-sized window. */
    val gridColumns: Int = 1,
    /** Extra multiplier on top of [density]. */
    val spacingScale: Double = 1.0,
) {
    companion object {
        val CORNER_RANGE = 0.0..32.0
        val ELEVATION_RANGE = 0.0..10.0
        val SPACING_RANGE = 0.8..1.3
        val GRID_RANGE = 1..3
    }
}

@Serializable
enum class NavigationStyle(val label: String) {
    BOTTOM_BAR("Bottom bar"),
    NAVIGATION_RAIL("Rail"),
    DRAWER("Drawer"),
    SCROLLABLE_TABS("Tabs"),
}

@Serializable
enum class IconStyle(val label: String) {
    OUTLINED("Outlined"),
    FILLED("Filled"),
    ROUNDED("Rounded"),
}

@Serializable
data class NavigationGene(
    val style: NavigationStyle = NavigationStyle.BOTTOM_BAR,
    val showLabels: Boolean = true,
    val iconStyle: IconStyle = IconStyle.OUTLINED,
    /** Ordered set of destinations. Missing required destinations are re-inserted by the validator. */
    val order: List<String> = listOf("HOME", "NOTES", "LAB", "SETTINGS"),
)

@Serializable
enum class Transition(val label: String) {
    NONE("None"),
    FADE("Fade"),
    SLIDE("Slide"),
    SHARED_AXIS("Shared axis"),
}

@Serializable
data class MotionGene(
    val animationsEnabled: Boolean = true,
    /** Global animation speed multiplier, 0.5 = fast, 1.5 = slow. */
    val durationScale: Double = 1.0,
    val transition: Transition = Transition.FADE,
    val haptics: Boolean = true,
) {
    companion object {
        val DURATION_RANGE = 0.5..1.6
    }
}

@Serializable
data class FeaturesGene(
    /** Ordering of the feature registry entries; required features can never be removed. */
    val order: List<String> = listOf("NOTES", "TASKS", "FOCUS", "SEARCH", "INSIGHTS"),
    val enabled: List<String> = listOf("NOTES", "TASKS", "INSIGHTS"),
)

@Serializable
enum class WidgetLayout(val label: String) {
    STACK("Stack"),
    TWO_COLUMN("Two column"),
    FEATURED("Featured"),
}

@Serializable
data class DashboardGene(
    val widgets: List<String> = listOf("EVOLUTION_RECAP", "QUICK_CAPTURE", "TASK_PROGRESS", "RECENT_NOTES"),
    val layout: WidgetLayout = WidgetLayout.STACK,
    val showHeader: Boolean = true,
)