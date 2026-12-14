package dev.evoui.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.evoui.evolution.engine.EvolutionConfig
import dev.evoui.evolution.fitness.FitnessWeights
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Lightweight, synchronous-to-read preferences. Evolutionary state lives in Room. */
class SettingsRepository(private val context: Context) {

    private val store: DataStore<Preferences> get() = context.settingsDataStore

    val settings: Flow<EvoSettings> = store.data.map { prefs ->
        EvoSettings(
            populationSize = prefs[Keys.POPULATION_SIZE] ?: 18,
            mutationRate = prefs[Keys.MUTATION_RATE] ?: 0.22,
            autoEvolve = prefs[Keys.AUTO_EVOLVE] ?: false,
            requireApproval = prefs[Keys.REQUIRE_APPROVAL] ?: true,
            feedbackEnabled = prefs[Keys.FEEDBACK_ENABLED] ?: true,
            behavioralEnabled = prefs[Keys.BEHAVIORAL_ENABLED] ?: false,
            seed = prefs[Keys.SEED] ?: System.nanoTime(),
            weights = FitnessWeights(
                satisfaction = prefs[Keys.W_SATISFACTION] ?: 0.55,
                accessibility = prefs[Keys.W_ACCESSIBILITY] ?: 0.15,
                usability = prefs[Keys.W_USABILITY] ?: 0.12,
                efficiency = prefs[Keys.W_EFFICIENCY] ?: 0.08,
                consistency = prefs[Keys.W_CONSISTENCY] ?: 0.06,
                novelty = prefs[Keys.W_NOVELTY] ?: 0.04,
            ),
            activeGenomeJson = prefs[Keys.ACTIVE_GENOME],
            lastKnownGoodJson = prefs[Keys.LAST_KNOWN_GOOD],
            schemaVersion = prefs[Keys.SCHEMA] ?: 1,
        )
    }

    suspend fun current(): EvoSettings = settings.first()

    suspend fun update(transform: (EvoSettings) -> EvoSettings) {
        val current = current()
        val next = transform(current)
        store.edit { prefs ->
            prefs[Keys.POPULATION_SIZE] = next.populationSize
            prefs[Keys.MUTATION_RATE] = next.mutationRate
            prefs[Keys.AUTO_EVOLVE] = next.autoEvolve
            prefs[Keys.REQUIRE_APPROVAL] = next.requireApproval
            prefs[Keys.FEEDBACK_ENABLED] = next.feedbackEnabled
            prefs[Keys.BEHAVIORAL_ENABLED] = next.behavioralEnabled
            prefs[Keys.SEED] = next.seed
            prefs[Keys.W_SATISFACTION] = next.weights.satisfaction
            prefs[Keys.W_ACCESSIBILITY] = next.weights.accessibility
            prefs[Keys.W_USABILITY] = next.weights.usability
            prefs[Keys.W_EFFICIENCY] = next.weights.efficiency
            prefs[Keys.W_CONSISTENCY] = next.weights.consistency
            prefs[Keys.W_NOVELTY] = next.weights.novelty
            next.activeGenomeJson?.let { prefs[Keys.ACTIVE_GENOME] = it }
            next.lastKnownGoodJson?.let { prefs[Keys.LAST_KNOWN_GOOD] = it }
            prefs[Keys.SCHEMA] = next.schemaVersion
        }
    }

    suspend fun setActiveGenome(json: String, markAsKnownGood: Boolean = true) {
        store.edit { prefs ->
            prefs[Keys.ACTIVE_GENOME] = json
            if (markAsKnownGood) prefs[Keys.LAST_KNOWN_GOOD] = json
        }
    }

    suspend fun clearActiveGenome() {
        store.edit { prefs ->
            prefs.remove(Keys.ACTIVE_GENOME)
            prefs.remove(Keys.LAST_KNOWN_GOOD)
        }
    }

    fun engineConfig(settings: EvoSettings): EvolutionConfig = EvolutionConfig(
        populationSize = settings.populationSize,
        baseMutationRate = settings.mutationRate,
        seed = settings.seed,
        weights = settings.weights,
    ).sanitized()

    private object Keys {
        val POPULATION_SIZE = intPreferencesKey("population_size")
        val MUTATION_RATE = doublePreferencesKey("mutation_rate")
        val AUTO_EVOLVE = booleanPreferencesKey("auto_evolve")
        val REQUIRE_APPROVAL = booleanPreferencesKey("require_approval")
        val FEEDBACK_ENABLED = booleanPreferencesKey("feedback_enabled")
        val BEHAVIORAL_ENABLED = booleanPreferencesKey("behavioral_enabled")
        val SEED = longPreferencesKey("seed")
        val W_SATISFACTION = doublePreferencesKey("w_satisfaction")
        val W_ACCESSIBILITY = doublePreferencesKey("w_accessibility")
        val W_USABILITY = doublePreferencesKey("w_usability")
        val W_EFFICIENCY = doublePreferencesKey("w_efficiency")
        val W_CONSISTENCY = doublePreferencesKey("w_consistency")
        val W_NOVELTY = doublePreferencesKey("w_novelty")
        val ACTIVE_GENOME = stringPreferencesKey("active_genome")
        val LAST_KNOWN_GOOD = stringPreferencesKey("last_known_good")
        val SCHEMA = intPreferencesKey("settings_schema")
    }
}

data class EvoSettings(
    val populationSize: Int = 18,
    val mutationRate: Double = 0.22,
    val autoEvolve: Boolean = false,
    val requireApproval: Boolean = true,
    val feedbackEnabled: Boolean = true,
    val behavioralEnabled: Boolean = false,
    val seed: Long = 0L,
    val weights: FitnessWeights = FitnessWeights.DEFAULT,
    val activeGenomeJson: String? = null,
    val lastKnownGoodJson: String? = null,
    val schemaVersion: Int = 1,
)

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "evoui_settings")