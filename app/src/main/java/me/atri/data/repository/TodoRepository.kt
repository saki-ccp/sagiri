package me.atri.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import me.atri.data.db.dao.TodoDao
import me.atri.data.db.entity.TodoEntity
import java.time.LocalDate
import me.atri.utils.TimeUtils

class TodoRepository(
    private val todoDao: TodoDao
) {
    fun observeAll(): Flow<List<TodoEntity>> = todoDao.observeAll()

    fun observeByDate(date: String): Flow<List<TodoEntity>> = todoDao.observeByDate(date)

    suspend fun addTodo(content: String, date: LocalDate = LocalDate.now(TimeUtils.CHINA_ZONE)): Long = withContext(Dispatchers.IO) {
        val trimmed = content.trim()
        if (trimmed.isBlank()) return@withContext -1L
        todoDao.insert(
            TodoEntity(
                date = date.toString(),
                content = trimmed
            )
        )
    }

    suspend fun getAllTodos(): List<TodoEntity> = withContext(Dispatchers.IO) {
        todoDao.getAllList()
    }

    suspend fun getTodayTodos(date: LocalDate = LocalDate.now(TimeUtils.CHINA_ZONE)): List<TodoEntity> = withContext(Dispatchers.IO) {
        todoDao.getByDateList(date.toString())
    }

    suspend fun markTodoDoneByContent(content: String): TodoEntity? = withContext(Dispatchers.IO) {
        val trimmed = content.trim()
        if (trimmed.isBlank()) return@withContext null
        val candidates = todoDao.getAllList().filter { !it.isDone }
        val exactMatches = candidates.filter { it.content.equals(trimmed, ignoreCase = true) }
        val matched = if (exactMatches.isNotEmpty()) {
            exactMatches.singleOrNull()
        } else {
            candidates.singleOrNull {
                it.content.contains(trimmed, ignoreCase = true) || trimmed.contains(it.content, ignoreCase = true)
            }
        }
        if (matched != null) {
            todoDao.updateDone(matched.id, true, System.currentTimeMillis())
        }
        matched
    }

    suspend fun updateTodo(todo: TodoEntity, newContent: String) = withContext(Dispatchers.IO) {
        val trimmed = newContent.trim()
        if (trimmed.isBlank()) return@withContext
        todoDao.update(todo.copy(content = trimmed))
    }

    suspend fun toggleTodo(todo: TodoEntity, isDone: Boolean) = withContext(Dispatchers.IO) {
        val completedAt = if (isDone) System.currentTimeMillis() else null
        todoDao.updateDone(todo.id, isDone, completedAt)
    }

    suspend fun deleteTodo(todo: TodoEntity) = withContext(Dispatchers.IO) {
        todoDao.delete(todo)
    }
}
