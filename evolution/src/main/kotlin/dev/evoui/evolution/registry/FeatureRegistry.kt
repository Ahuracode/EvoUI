package dev.evoui.evolution.registry

/**
 * The single source of truth for everything a genome is allowed to reference.
 *
 * Genomes only ever store stable string identifiers. This registry is what turns those
 * identifiers into real, implemented application capabilities. A mutated genome that
 * names an unknown feature, widget or destination is rejected by the validator, which
 * means a genome can never introduce behaviour the shipped app does not already contain.
 */
object FeatureRegistry {

    val allFeatures: List<FeatureId> = FeatureId.entries.toList()
    val allWidgets: List<WidgetId> = WidgetId.entries.toList()
    val allDestinations: List<DestinationId> = DestinationId.entries.toList()

    fun feature(id: String): FeatureId? = FeatureId.entries.firstOrNull { it.name == id }
    fun widget(id: String): WidgetId? = WidgetId.entries.firstOrNull { it.name == id }
    fun destination(id: String): DestinationId? = DestinationId.entries.firstOrNull { it.name == id }

    fun isFeatureEnabled(features: List<String>, feature: FeatureId): Boolean {
        if (feature.required) return true
        return features.contains(feature.name)
    }

    fun requiredDestinations(): List<DestinationId> = allDestinations.filter { it.required }
}

enum class FeatureId(
    val label: String,
    val tagline: String,
    val required: Boolean = false,
) {
    NOTES("Notes", "Capture and search everything worth keeping", required = true),
    TASKS("Tasks", "A lightweight checklist for the current day"),
    FOCUS("Focus", "A quiet timer for deep work sessions"),
    SEARCH("Search", "Jump straight to any note or task"),
    INSIGHTS("Insights", "Local, private statistics about your evolutions"),
}

enum class WidgetId(
    val label: String,
    val requiredFeature: FeatureId? = null,
    /** Always kept, so the dashboard can never be rendered empty. */
    val essential: Boolean = false,
) {
    EVOLUTION_RECAP("Evolution recap", requiredFeature = null, essential = true),
    QUICK_CAPTURE("Quick capture", requiredFeature = FeatureId.NOTES),
    TASK_PROGRESS("Task progress", requiredFeature = FeatureId.TASKS),
    FOCUS_TIMER("Focus timer", requiredFeature = FeatureId.FOCUS),
    RECENT_NOTES("Recent notes", requiredFeature = FeatureId.NOTES),
}

enum class DestinationId(
    val label: String,
    val route: String,
    val required: Boolean = false,
    val requiresFeature: FeatureId? = null,
) {
    HOME("Home", "home", required = true),
    NOTES("Notes", "notes", required = true, requiresFeature = FeatureId.NOTES),
    TASKS("Tasks", "tasks", requiresFeature = FeatureId.TASKS),
    FOCUS("Focus", "focus", requiresFeature = FeatureId.FOCUS),
    LAB("Laboratory", "lab", required = true),
    HISTORY("History", "history"),
    INSPECTOR("Inspector", "inspector"),
    SETTINGS("Settings", "settings", required = true),
}