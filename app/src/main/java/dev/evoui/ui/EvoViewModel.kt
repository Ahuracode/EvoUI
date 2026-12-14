package dev.evoui.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.evoui.AppContainer
import dev.evoui.data.ContentRepository
import dev.evoui.data.EvolutionRepository
import dev.evoui.data.Reaction
import dev.evoui.evolution.engine.Individual
import dev.evoui.evolution.fitness.UiProperty
import dev.evoui.evolution.phenotype.PhenotypeResolver
import dev.evoui.evolution.phenotype.UiPhenotype
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class EvoViewModel(
    private val evolution: EvolutionRepository,
    private val content: ContentRepository,
) : ViewModel() {

    val state = evolution.state

    val phenotype: StateFlow<UiPhenotype> = state
        .map { PhenotypeResolver.resolve(it.activeGenome) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PhenotypeResolver.resolve(state.value.activeGenome))

    val notes = content.notes.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val tasks = content.tasks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var message by mutableStateOf<String?>(null)
        private set

    var focusRunning by mutableStateOf(false)
        private set
    var focusMinutes by mutableIntStateOf(25)
        private set
    var focusRemainingSeconds by mutableIntStateOf(25 * 60)
        private set

    private var focusJob: Job? = null

    fun consumeMessage() {
        message = null
    }

    fun onDestinationOpened(destination: String) {
        evolution.recordBehavior(destination)
    }

    fun evolve() {
        viewModelScope.launch {
            evolution.evolve()
            message = evolution.state.value.message
        }
    }

    fun rate(genomeHash: String, property: UiProperty, score: Int) {
        viewModelScope.launch {
            evolution.rate(genomeHash, property, score)
            message = "${property.label} با امتیاز $score از ۵ ثبت شد"
        }
    }

    fun react(genomeHash: String, reaction: Reaction) {
        viewModelScope.launch {
            evolution.react(genomeHash, reaction)
            message = when (reaction) {
                Reaction.LIKE -> "این گزینه پسندیده شد"
                Reaction.DISLIKE -> "این گزینه نپسندیده شد"
                Reaction.REJECT -> "این گزینه برای این نسل رد شد"
            }
        }
    }

    fun compare(winner: Individual, loser: Individual) {
        viewModelScope.launch {
            evolution.compare(winner.id, loser.id)
            message = "ترجیح ثبت شد: ${winner.shortId} بر ${loser.shortId}"
        }
    }

    fun applyCandidate(individual: Individual) {
        viewModelScope.launch {
            evolution.apply(individual)
            message = evolution.state.value.message
        }
    }

    fun restoreGeneration(generation: Int) {
        viewModelScope.launch {
            evolution.restoreGeneration(generation)
            message = evolution.state.value.message
        }
    }

    fun revertToDefault() {
        viewModelScope.launch { evolution.revertToDefault() }
    }

    fun resetEvolution() {
        viewModelScope.launch { evolution.resetEvolution() }
    }

    fun deletePersonalization() {
        viewModelScope.launch { evolution.deletePersonalizationData() }
    }

    fun setPopulationSize(size: Int) {
        viewModelScope.launch {
            evolution.updateSettings { it.copy(populationSize = size) }
            message = "اندازهٔ جمعیت روی $size تنظیم شد (از نسل بعد اعمال می‌شود)"
        }
    }

    fun setMutationRate(rate: Double) {
        viewModelScope.launch { evolution.updateSettings { it.copy(mutationRate = rate) } }
    }

    fun setAutoEvolve(enabled: Boolean) {
        viewModelScope.launch { evolution.updateSettings { it.copy(autoEvolve = enabled) } }
    }

    fun setRequireApproval(required: Boolean) {
        viewModelScope.launch { evolution.updateSettings { it.copy(requireApproval = required) } }
    }

    fun setFeedbackEnabled(enabled: Boolean) {
        viewModelScope.launch { evolution.updateSettings { it.copy(feedbackEnabled = enabled) } }
    }

    fun setBehavioralEnabled(enabled: Boolean) {
        viewModelScope.launch { evolution.updateSettings { it.copy(behavioralEnabled = enabled) } }
    }

    fun setWeight(update: (dev.evoui.evolution.fitness.FitnessWeights) -> dev.evoui.evolution.fitness.FitnessWeights) {
        viewModelScope.launch {
            evolution.updateSettings { settings -> settings.copy(weights = update(settings.weights)) }
            evolution.refreshFitness()
        }
    }

    fun exportJson(onReady: (String) -> Unit) {
        viewModelScope.launch { onReady(evolution.exportJson()) }
    }

    fun importJson(text: String) {
        viewModelScope.launch {
            evolution.importJson(text)
            message = evolution.state.value.message
        }
    }

    fun addNote(title: String, body: String) {
        if (title.isBlank() && body.isBlank()) return
        viewModelScope.launch {
            content.addNote(title.ifBlank { body.take(40) }, body)
            message = "یادداشت ذخیره شد"
        }
    }

    fun updateNote(id: Long, title: String, body: String) {
        viewModelScope.launch { content.updateNote(id, title, body) }
    }

    fun deleteNote(id: Long) {
        viewModelScope.launch { content.deleteNote(id) }
    }

    fun addTask(title: String) {
        viewModelScope.launch { content.addTask(title) }
    }

    fun toggleTask(id: Long, done: Boolean) {
        viewModelScope.launch { content.setTaskDone(id, done) }
    }

    fun deleteTask(id: Long) {
        viewModelScope.launch { content.deleteTask(id) }
    }

    fun chooseFocusMinutes(minutes: Int) {
        val safe = minutes.coerceIn(5, 60)
        stopFocus()
        focusMinutes = safe
        focusRemainingSeconds = safe * 60
    }

    fun toggleFocus() {
        if (focusRunning) stopFocus() else startFocus()
    }

    private fun startFocus() {
        focusJob?.cancel()
        focusRunning = true
        focusJob = viewModelScope.launch {
            while (focusRemainingSeconds > 0) {
                delay(1000)
                focusRemainingSeconds -= 1
            }
            focusRunning = false
            message = "جلسهٔ تمرکز کامل شد"
        }
    }

    fun stopFocus() {
        focusJob?.cancel()
        focusJob = null
        focusRunning = false
    }

    override fun onCleared() {
        focusJob?.cancel()
        super.onCleared()
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                EvoViewModel(container.evolutionRepository, container.contentRepository)
            }
        }
    }
}