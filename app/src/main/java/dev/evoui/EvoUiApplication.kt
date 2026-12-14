package dev.evoui

import android.app.Application
import android.content.Context
import androidx.room.Room
import dev.evoui.data.ContentRepository
import dev.evoui.data.EvolutionRepository
import dev.evoui.data.db.EvoDatabase
import dev.evoui.data.prefs.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Manual dependency container: three repositories, no reflection, no service locator magic. */
class AppContainer(context: Context) {

    private val database: EvoDatabase = Room.databaseBuilder(context, EvoDatabase::class.java, EvoDatabase.NAME)
        .fallbackToDestructiveMigration()
        .build()

    val settingsRepository = SettingsRepository(context)
    val evolutionRepository = EvolutionRepository(database.dao(), settingsRepository)
    val contentRepository = ContentRepository(database.dao())
}

class EvoUiApplication : Application() {

    lateinit var container: AppContainer
        private set

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        applicationScope.launch {
            // Restores the last known good interface before the first frame if possible.
            container.evolutionRepository.initialize()
        }
    }
}