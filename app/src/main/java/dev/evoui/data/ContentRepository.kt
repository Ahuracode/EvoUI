package dev.evoui.data

import dev.evoui.data.db.EvoDao
import dev.evoui.data.db.NoteEntity
import dev.evoui.data.db.TaskEntity
import kotlinx.coroutines.flow.Flow

/** The functional content of the app. Independent of the evolutionary engine. */
class ContentRepository(private val dao: EvoDao) {

    val notes: Flow<List<NoteEntity>> = dao.notes()
    val tasks: Flow<List<TaskEntity>> = dao.tasks()

    suspend fun addNote(title: String, body: String): Long {
        val now = System.currentTimeMillis()
        return dao.insertNote(NoteEntity(title = title.trim(), body = body.trim(), createdAt = now, updatedAt = now))
    }

    suspend fun updateNote(id: Long, title: String, body: String) {
        dao.updateNote(id, title.trim(), body.trim(), System.currentTimeMillis())
    }

    suspend fun deleteNote(id: Long) = dao.deleteNote(id)

    suspend fun addTask(title: String) {
        if (title.isBlank()) return
        dao.insertTask(TaskEntity(title = title.trim(), createdAt = System.currentTimeMillis()))
    }

    suspend fun setTaskDone(id: Long, done: Boolean) = dao.setTaskDone(id, done)

    suspend fun deleteTask(id: Long) = dao.deleteTask(id)

    suspend fun clear() {
        dao.clearNotes()
        dao.clearTasks()
    }
}