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
    NOTES("یادداشت‌ها", "هر چیزی که ارزش نگه داشتن دارد را ثبت کنید", required = true),
    TASKS("کارها", "چک‌لیست سبک برای امروز"),
    FOCUS("تمرکز", "زمان‌سنج آرام برای کار عمیق"),
    SEARCH("جست‌وجو", "پرش سریع به هر یادداشت یا کار"),
    INSIGHTS("بینش‌ها", "آمار محلی و خصوصی تکامل شما"),
}

enum class WidgetId(
    val label: String,
    val requiredFeature: FeatureId? = null,
    /** Always kept, so the dashboard can never be rendered empty. */
    val essential: Boolean = false,
) {
    EVOLUTION_RECAP("مرور تکامل", requiredFeature = null, essential = true),
    QUICK_CAPTURE("ثبت سریع", requiredFeature = FeatureId.NOTES),
    TASK_PROGRESS("پیشرفت کارها", requiredFeature = FeatureId.TASKS),
    FOCUS_TIMER("زمان‌سنج تمرکز", requiredFeature = FeatureId.FOCUS),
    RECENT_NOTES("یادداشت‌های اخیر", requiredFeature = FeatureId.NOTES),
}

enum class DestinationId(
    val label: String,
    val route: String,
    val required: Boolean = false,
    val requiresFeature: FeatureId? = null,
) {
    HOME("خانه", "home", required = true),
    POND("حوضچه", "pond"),
    NOTES("یادداشت‌ها", "notes", required = true, requiresFeature = FeatureId.NOTES),
    TASKS("کارها", "tasks", requiresFeature = FeatureId.TASKS),
    FOCUS("تمرکز", "focus", requiresFeature = FeatureId.FOCUS),
    LAB("آزمایشگاه", "lab", required = true),
    HISTORY("تاریخچه", "history"),
    INSPECTOR("بازرس", "inspector"),
    SETTINGS("تنظیمات", "settings", required = true),
}