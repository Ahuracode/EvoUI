package dev.evoui.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "generations")
data class GenerationEntity(
    @PrimaryKey val generation: Int,
    val createdAt: Long,
    val best: Double,
    val average: Double,
    val worst: Double,
    val diversity: Double,
    val uniqueShare: Double,
    val mutationRate: Double,
    val seed: Long,
    val rejectedMutations: Int,
    val championHash: String,
    /** Complete population snapshot: genomes, lineage and fitness. */
    val populationJson: String,
)

@Entity(tableName = "feedback")
data class FeedbackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val genomeHash: String,
    /** A [dev.evoui.evolution.fitness.UiProperty] name, or LIKE / DISLIKE / REJECT. */
    val property: String,
    val score: Int,
    val createdAt: Long,
)

@Entity(tableName = "comparisons")
data class ComparisonEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val winnerHash: String,
    val loserHash: String,
    val createdAt: Long,
)

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val body: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val done: Boolean = false,
    val createdAt: Long,
)

@Dao
interface EvoDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGeneration(generation: GenerationEntity)

    @Query("SELECT * FROM generations WHERE generation = :generation")
    suspend fun generation(generation: Int): GenerationEntity?

    @Query("SELECT * FROM generations ORDER BY generation DESC LIMIT 1")
    suspend fun latestGeneration(): GenerationEntity?

    @Query("SELECT * FROM generations ORDER BY generation ASC")
    fun generations(): Flow<List<GenerationEntity>>

    @Query("SELECT * FROM generations ORDER BY generation ASC")
    suspend fun allGenerations(): List<GenerationEntity>

    @Query("DELETE FROM generations")
    suspend fun clearGenerations()

    @Query("SELECT MAX(generation) FROM generations")
    suspend fun maxGeneration(): Int?

    @Insert
    suspend fun insertFeedback(feedback: FeedbackEntity)

    @Query("SELECT * FROM feedback ORDER BY createdAt ASC")
    suspend fun allFeedback(): List<FeedbackEntity>

    @Query("SELECT * FROM feedback ORDER BY createdAt ASC")
    fun feedbackFlow(): Flow<List<FeedbackEntity>>

    @Query("DELETE FROM feedback WHERE genomeHash = :hash")
    suspend fun clearFeedbackFor(hash: String)

    @Query("DELETE FROM feedback")
    suspend fun clearFeedback()

    @Insert
    suspend fun insertComparison(comparison: ComparisonEntity)

    @Query("SELECT * FROM comparisons ORDER BY createdAt ASC")
    suspend fun allComparisons(): List<ComparisonEntity>

    @Query("DELETE FROM comparisons")
    suspend fun clearComparisons()

    @Query("SELECT * FROM notes ORDER BY updatedAt DESC")
    fun notes(): Flow<List<NoteEntity>>

    @Insert
    suspend fun insertNote(note: NoteEntity): Long

    @Query("UPDATE notes SET title = :title, body = :body, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateNote(id: Long, title: String, body: String, updatedAt: Long)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteNote(id: Long)

    @Query("SELECT * FROM tasks ORDER BY done ASC, createdAt DESC")
    fun tasks(): Flow<List<TaskEntity>>

    @Insert
    suspend fun insertTask(task: TaskEntity): Long

    @Query("UPDATE tasks SET done = :done WHERE id = :id")
    suspend fun setTaskDone(id: Long, done: Boolean)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteTask(id: Long)

    @Query("DELETE FROM notes")
    suspend fun clearNotes()

    @Query("DELETE FROM tasks")
    suspend fun clearTasks()
}

@Database(
    entities = [
        GenerationEntity::class,
        FeedbackEntity::class,
        ComparisonEntity::class,
        NoteEntity::class,
        TaskEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class EvoDatabase : RoomDatabase() {
    abstract fun dao(): EvoDao

    companion object {
        const val NAME = "evoui.db"
    }
}