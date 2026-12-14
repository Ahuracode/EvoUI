package dev.evoui.data

import dev.evoui.data.db.ComparisonEntity
import dev.evoui.data.db.EvoDao
import dev.evoui.data.db.FeedbackEntity
import dev.evoui.data.db.GenerationEntity
import dev.evoui.data.prefs.EvoSettings
import dev.evoui.data.prefs.SettingsRepository
import dev.evoui.evolution.engine.EvolutionEngine
import dev.evoui.evolution.engine.GenerationStats
import dev.evoui.evolution.engine.Individual
import dev.evoui.evolution.engine.Population
import dev.evoui.evolution.fitness.BehavioralSignals
import dev.evoui.evolution.fitness.CandidateFeedback
import dev.evoui.evolution.fitness.FitnessWeights
import dev.evoui.evolution.fitness.PropertyRating
import dev.evoui.evolution.fitness.UiProperty
import dev.evoui.evolution.genome.Genome
import dev.evoui.evolution.genome.GenomeCodec
import dev.evoui.evolution.genome.GenomeDecodingException
import dev.evoui.evolution.genome.GenomeValidator
import dev.evoui.evolution.phenotype.PhenotypeResolver
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.Json

/**
 * Single source of truth for the evolutionary state of this installation.
 *
 * Everything is local: the population, every rating, every generation snapshot. Nothing
 * leaves the device unless the user explicitly exports a genome file.
 */
class EvolutionRepository(
    private val dao: EvoDao,
    private val settingsRepository: SettingsRepository,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {

    private val _state = MutableStateFlow(EvoUiState())
    val state: StateFlow<EvoUiState> = _state.asStateFlow()

    private val mutex = Mutex()

    /** Opt-in, in-memory only: feature opens per genome. Never written to disk. */
    private val behavioralSignals = ConcurrentHashMap<String, ConcurrentHashMap<String, Int>>()

    suspend fun initialize() = withContext(dispatcher) {
        var evolveOnStart = false
        mutex.withLock {
            val settings = settingsRepository.current()
            val storedGenerations = dao.allGenerations()
            val latest = storedGenerations.lastOrNull()
            val feedback = aggregate(dao.allFeedback(), dao.allComparisons())

            var population: Population? = latest?.let { record ->
                runCatching {
                    Json.decodeFromString(Population.serializer(), record.populationJson)
                }.getOrNull()?.let { restored ->
                    EvolutionEngine(settingsRepository.engineConfig(settings)).rescore(restored, feedback, System.currentTimeMillis())
                }
            }
            if (population == null) {
                population = EvolutionEngine(settingsRepository.engineConfig(settings)).bootstrap()
                persist(population)
            }

            val active = resolveActiveGenome(settings, population)
            _state.value = EvoUiState(
                ready = true,
                population = population,
                activeGenome = active,
                history = storedGenerations.map { it.toStats() },
                feedback = feedback,
                settings = settings,
                championId = population.best?.id,
            )
            evolveOnStart = settings.autoEvolve
        }
        // "Automatic adaptation": exactly one generation per app session, off the main thread.
        if (evolveOnStart) evolve()
    }

    /** Records an opted-in behavioural signal for the interface that is currently live. */
    fun recordBehavior(destination: String) {
        val current = _state.value
        if (!current.settings.behavioralEnabled) return
        val hash = GenomeCodec.hash(current.activeGenome)
        val counters = behavioralSignals.computeIfAbsent(hash) { ConcurrentHashMap() }
        counters.merge(destination, 1, Int::plus)
    }

    private fun withBehavioralSignals(feedback: Map<String, CandidateFeedback>): Map<String, CandidateFeedback> {
        val current = _state.value
        if (!current.settings.behavioralEnabled) return feedback
        val hash = GenomeCodec.hash(current.activeGenome)
        val counters = behavioralSignals[hash]?.toMap() ?: return feedback
        if (counters.isEmpty()) return feedback
        val signals = BehavioralSignals(
            sessions = 1,
            featureOpens = counters,
            navigationActions = counters.values.sum(),
        )
        val existing = feedback[hash] ?: CandidateFeedback.EMPTY
        return feedback + (hash to existing.copy(behavioral = signals))
    }

    /** Runs exactly one generation. Expensive work never touches the main thread. */
    suspend fun evolve(): Boolean = withContext(dispatcher) {
        mutex.withLock {
            val current = _state.value
            if (current.isEvolving) return@withLock false
            _state.value = current.copy(isEvolving = true, message = null)
            try {
                val population = current.population
                    ?: EvolutionEngine(settingsRepository.engineConfig(current.settings)).bootstrap()
                val feedback = withBehavioralSignals(aggregate(dao.allFeedback(), dao.allComparisons()))
                // Seeded per generation: a re-run of generation N reproduces generation N+1.
                val config = settingsRepository.engineConfig(current.settings)
                    .copy(seed = current.settings.seed + population.generation * 7919L)
                val engine = EvolutionEngine(config)
                val result = engine.nextGeneration(population, feedback)
                val next = result.population
                persist(next)

                val settings = current.settings
                val champion = next.best ?: population.best
                var activeGenome = current.activeGenome
                if (champion != null && !settings.requireApproval) {
                    activeGenome = champion.genome
                    settingsRepository.setActiveGenome(GenomeCodec.encode(champion.genome))
                }
                val history = dao.allGenerations().map { it.toStats() }
                _state.value = current.copy(
                    population = next,
                    activeGenome = activeGenome,
                    history = history,
                    feedback = feedback,
                    settings = settingsRepository.current(),
                    isEvolving = false,
                    championId = next.best?.id,
                    message = buildString {
                        append("Generation ${next.generation} evolved")
                        if (result.rejectedMutations > 0) append(" · ${result.rejectedMutations} unsafe mutations rejected")
                        if (result.improved) append(" · best improved")
                    },
                )
                true
            } catch (t: Throwable) {
                _state.value = _state.value.copy(
                    isEvolving = false,
                    message = "Evolution failed: ${t.message ?: t::class.simpleName}",
                )
                false
            }
        }
    }

    suspend fun rate(genomeHash: String, property: UiProperty, score: Int) = withContext(dispatcher) {
        if (!_state.value.settings.feedbackEnabled) return@withContext
        dao.insertFeedback(
            FeedbackEntity(
                genomeHash = genomeHash,
                property = property.name,
                score = score.coerceIn(1, 5),
                createdAt = System.currentTimeMillis(),
            ),
        )
        refreshAfterFeedback()
    }

    suspend fun react(genomeHash: String, reaction: Reaction) = withContext(dispatcher) {
        if (!_state.value.settings.feedbackEnabled) return@withContext
        dao.insertFeedback(
            FeedbackEntity(
                genomeHash = genomeHash,
                property = reaction.name,
                score = 1,
                createdAt = System.currentTimeMillis(),
            ),
        )
        refreshAfterFeedback()
    }

    suspend fun compare(winnerHash: String, loserHash: String) = withContext(dispatcher) {
        if (!_state.value.settings.feedbackEnabled) return@withContext
        dao.insertComparison(
            ComparisonEntity(
                winnerHash = winnerHash,
                loserHash = loserHash,
                createdAt = System.currentTimeMillis(),
            ),
        )
        refreshAfterFeedback()
    }

    /** Manual approval: makes a candidate the live interface. */
    suspend fun apply(individual: Individual): Boolean = withContext(dispatcher) {
        val validation = GenomeValidator.validate(individual.genome)
        if (!validation.isValid) {
            _state.value = _state.value.copy(message = "Rejected: ${validation.summary()}")
            return@withContext false
        }
        settingsRepository.setActiveGenome(GenomeCodec.encode(individual.genome))
        _state.value = _state.value.copy(
            activeGenome = individual.genome,
            message = "Interface updated to ${individual.shortId}",
        )
        true
    }

    /** Restores the champion interface recorded for a historical generation. */
    suspend fun restoreGeneration(generation: Int): Boolean = withContext(dispatcher) {
        val record = dao.generation(generation) ?: return@withContext false
        val population = runCatching {
            Json.decodeFromString(Population.serializer(), record.populationJson)
        }.getOrNull() ?: return@withContext false
        val champion = population.best ?: return@withContext false
        val applied = apply(champion)
        if (applied) {
            _state.value = _state.value.copy(message = "Restored generation $generation (${champion.shortId})")
        }
        applied
    }

    suspend fun revertToDefault() = withContext(dispatcher) {
        settingsRepository.setActiveGenome(GenomeCodec.encode(PhenotypeResolver.DEFAULT_GENOME))
        _state.value = _state.value.copy(
            activeGenome = PhenotypeResolver.DEFAULT_GENOME,
            message = "Reverted to the reference interface",
        )
    }

    suspend fun resetEvolution() = withContext(dispatcher) {
        dao.clearGenerations()
        dao.clearFeedback()
        dao.clearComparisons()
        settingsRepository.clearActiveGenome()
        val settings = settingsRepository.current()
        val population = EvolutionEngine(settingsRepository.engineConfig(settings)).bootstrap()
        persist(population)
        _state.value = _state.value.copy(
            population = population,
            activeGenome = PhenotypeResolver.DEFAULT_GENOME,
            history = dao.allGenerations().map { it.toStats() },
            feedback = emptyMap(),
            championId = population.best?.id,
            message = "Evolution reset to generation 0",
        )
    }

    suspend fun updateSettings(transform: (EvoSettings) -> EvoSettings) = withContext(dispatcher) {
        settingsRepository.update(transform)
        _state.value = _state.value.copy(settings = settingsRepository.current())
    }

    suspend fun exportJson(): String = withContext(dispatcher) {
        val snapshot = _state.value
        val rows = dao.allFeedback()
        val comparisons = dao.allComparisons()
        val payload = EvoExport(
            schema = EXPORT_SCHEMA,
            exportedAt = System.currentTimeMillis(),
            population = snapshot.population,
            feedback = rows.map { ExportedFeedback(it.genomeHash, it.property, it.score, it.createdAt) },
            comparisons = comparisons.map { ExportedComparison(it.winnerHash, it.loserHash, it.createdAt) },
            weights = snapshot.settings.weights,
        )
        exportJson.encodeToString(EvoExport.serializer(), payload)
    }

    suspend fun importJson(text: String): Boolean = withContext(dispatcher) {
        try {
            val payload = exportJson.decodeFromString(EvoExport.serializer(), text)
            if (payload.schema != EXPORT_SCHEMA) {
                _state.value = _state.value.copy(message = "Unsupported export schema ${payload.schema}")
                return@withContext false
            }
            val population = payload.population ?: run {
                _state.value = _state.value.copy(message = "Export contains no population")
                return@withContext false
            }
            val invalid = population.individuals.firstOrNull { !GenomeValidator.validate(it.genome).isValid }
            if (invalid != null) {
                _state.value = _state.value.copy(message = "Import rejected: genome ${invalid.shortId} is invalid")
                return@withContext false
            }
            dao.clearGenerations()
            dao.clearFeedback()
            dao.clearComparisons()
            persist(population)
            payload.feedback.forEach {
                dao.insertFeedback(FeedbackEntity(genomeHash = it.genomeHash, property = it.property, score = it.score, createdAt = it.createdAt))
            }
            payload.comparisons.forEach {
                dao.insertComparison(ComparisonEntity(winnerHash = it.winnerHash, loserHash = it.loserHash, createdAt = it.createdAt))
            }
            settingsRepository.update { it.copy(weights = payload.weights) }
            val feedback = aggregate(dao.allFeedback(), dao.allComparisons())
            val champion = population.best ?: population.individuals.first()
            settingsRepository.setActiveGenome(GenomeCodec.encode(champion.genome))
            _state.value = EvoUiState(
                ready = true,
                population = population,
                activeGenome = champion.genome,
                history = dao.allGenerations().map { it.toStats() },
                feedback = feedback,
                settings = settingsRepository.current(),
                championId = champion.id,
                message = "Imported ${population.individuals.size} genomes from generation ${population.generation}",
            )
            true
        } catch (e: GenomeDecodingException) {
            _state.value = _state.value.copy(message = "Import failed: ${e.message}")
            false
        } catch (e: Exception) {
            _state.value = _state.value.copy(message = "Import failed: ${e.message}")
            false
        }
    }

    suspend fun deletePersonalizationData() = withContext(dispatcher) {
        dao.clearGenerations()
        dao.clearFeedback()
        dao.clearComparisons()
        dao.clearNotes()
        dao.clearTasks()
        settingsRepository.clearActiveGenome()
        val population = EvolutionEngine(settingsRepository.engineConfig(settingsRepository.current())).bootstrap()
        persist(population)
        _state.value = EvoUiState(
            ready = true,
            population = population,
            activeGenome = PhenotypeResolver.DEFAULT_GENOME,
            history = dao.allGenerations().map { it.toStats() },
            settings = settingsRepository.current(),
            feedback = emptyMap(),
            championId = population.best?.id,
            message = "All personalization data deleted",
        )
    }

    suspend fun refreshFitness() = withContext(dispatcher) {
        val feedback = withBehavioralSignals(aggregate(dao.allFeedback(), dao.allComparisons()))
        val current = _state.value
        val population = current.population ?: return@withContext
        val rescored = EvolutionEngine(settingsRepository.engineConfig(current.settings))
            .rescore(population, feedback, System.currentTimeMillis())
        _state.value = current.copy(
            population = rescored,
            feedback = feedback,
            championId = rescored.best?.id,
            history = dao.allGenerations().map { it.toStats() },
        )
    }

    private suspend fun refreshAfterFeedback() {
        val feedback = withBehavioralSignals(aggregate(dao.allFeedback(), dao.allComparisons()))
        val current = _state.value
        val population = current.population ?: return
        val rescored = EvolutionEngine(settingsRepository.engineConfig(current.settings))
            .rescore(population, feedback, System.currentTimeMillis())
        _state.value = current.copy(
            population = rescored,
            feedback = feedback,
            championId = rescored.best?.id,
            message = "Feedback recorded",
        )
    }

    private suspend fun persist(population: Population) {
        val champion = population.best ?: return
        dao.insertGeneration(
            GenerationEntity(
                generation = population.generation,
                createdAt = population.stats.createdAt,
                best = population.stats.best,
                average = population.stats.average,
                worst = population.stats.worst,
                diversity = population.stats.diversity,
                uniqueShare = population.stats.uniqueShare,
                mutationRate = population.stats.mutationRate,
                seed = population.stats.seed,
                rejectedMutations = population.stats.rejectedMutations,
                championHash = champion.id,
                populationJson = Json.encodeToString(Population.serializer(), population),
            ),
        )
    }

    private fun resolveActiveGenome(settings: EvoSettings, population: Population): Genome {
        val candidates = listOfNotNull(settings.activeGenomeJson, settings.lastKnownGoodJson)
        for (json in candidates) {
            val genome = runCatching { GenomeCodec.decode(json) }.getOrNull() ?: continue
            val validation = GenomeValidator.validate(genome)
            if (validation.isValid && PhenotypeResolver.isRenderable(PhenotypeResolver.resolve(genome))) {
                return genome
            }
        }
        // Crash recovery: an unusable persisted genome falls back to the champion, then
        // to the hand-written reference genome. The app can never start unrendered.
        val champion = population.best?.genome
        if (champion != null && GenomeValidator.validate(champion).isValid) return champion
        return PhenotypeResolver.DEFAULT_GENOME
    }

    companion object {
        const val EXPORT_SCHEMA = 1

        val exportJson = Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
            prettyPrint = true
        }

        fun aggregate(
            feedbackRows: List<FeedbackEntity>,
            comparisons: List<ComparisonEntity>,
        ): Map<String, CandidateFeedback> {
            val builders = mutableMapOf<String, FeedbackBuilder>()
            feedbackRows.forEach { row ->
                val builder = builders.getOrPut(row.genomeHash) { FeedbackBuilder() }
                when (row.property) {
                    Reaction.LIKE.name -> builder.likes++
                    Reaction.DISLIKE.name -> builder.dislikes++
                    Reaction.REJECT.name -> builder.rejections++
                    else -> UiProperty.entries.firstOrNull { it.name == row.property }?.let { property ->
                        if (row.score in 1..5) builder.ratings += PropertyRating(property, row.score)
                    }
                }
            }
            comparisons.forEach { comparison ->
                builders.getOrPut(comparison.winnerHash) { FeedbackBuilder() }.wins++
                builders.getOrPut(comparison.loserHash) { FeedbackBuilder() }.losses++
            }
            return builders.mapValues { it.value.build() }
        }
    }

    private class FeedbackBuilder {
        val ratings = mutableListOf<PropertyRating>()
        var likes = 0
        var dislikes = 0
        var rejections = 0
        var wins = 0
        var losses = 0

        fun build(): CandidateFeedback = CandidateFeedback(
            ratings = ratings.toList(),
            likes = likes,
            dislikes = dislikes,
            rejections = rejections,
            pairwiseWins = wins,
            pairwiseLosses = losses,
        )
    }
}

enum class Reaction { LIKE, DISLIKE, REJECT }

data class EvoUiState(
    val ready: Boolean = false,
    val population: Population? = null,
    val activeGenome: Genome = PhenotypeResolver.DEFAULT_GENOME,
    val history: List<GenerationStats> = emptyList(),
    val feedback: Map<String, CandidateFeedback> = emptyMap(),
    val settings: EvoSettings = EvoSettings(),
    val isEvolving: Boolean = false,
    val championId: String? = null,
    val message: String? = null,
) {
    val champion: Individual? get() = population?.individuals?.firstOrNull { it.id == championId }
    val generation: Int get() = population?.generation ?: 0
    val bestFitness: Double get() = population?.stats?.best ?: 0.0
    val averageFitness: Double get() = population?.stats?.average ?: 0.0
    val diversity: Double get() = population?.stats?.diversity ?: 0.0
    val mutationRate: Double get() = population?.stats?.mutationRate ?: settings.mutationRate
    val ratingCountForActive: Int get() = feedback[GenomeCodec.hash(activeGenome)]?.ratingCount ?: 0
}

@Serializable
data class EvoExport(
    val schema: Int = EvolutionRepository.EXPORT_SCHEMA,
    val exportedAt: Long = 0,
    val population: Population? = null,
    val feedback: List<ExportedFeedback> = emptyList(),
    val comparisons: List<ExportedComparison> = emptyList(),
    val weights: FitnessWeights = FitnessWeights.DEFAULT,
)

@Serializable
data class ExportedFeedback(
    val genomeHash: String,
    val property: String,
    val score: Int,
    val createdAt: Long,
)

@Serializable
data class ExportedComparison(
    val winnerHash: String,
    val loserHash: String,
    val createdAt: Long,
)

private fun GenerationEntity.toStats(): GenerationStats = GenerationStats(
    generation = generation,
    best = best,
    average = average,
    worst = worst,
    diversity = diversity,
    uniqueShare = uniqueShare,
    mutationRate = mutationRate,
    validIndividuals = 0,
    rejectedMutations = rejectedMutations,
    seed = seed,
    createdAt = createdAt,
)