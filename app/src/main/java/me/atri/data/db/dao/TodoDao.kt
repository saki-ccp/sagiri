package me.atri.data.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import me.atri.data.db.entity.TodoEntity

@Dao
interface TodoDao {
    @Query("SELECT * FROM todos ORDER BY date DESC, createdAt ASC")
    fun observeAll(): Flow<List<TodoEntity>>

    @Query("SELECT * FROM todos WHERE date = :date ORDER BY createdAt ASC")
    fun observeByDate(date: String): Flow<List<TodoEntity>>

    @Query("SELECT * FROM todos ORDER BY date DESC, createdAt ASC")
    suspend fun getAllList(): List<TodoEntity>

    @Query("SELECT * FROM todos WHERE date = :date ORDER BY createdAt ASC")
    suspend fun getByDateList(date: String): List<TodoEntity>

    @Insert
    suspend fun insert(todo: TodoEntity): Long

    @Update
    suspend fun update(todo: TodoEntity)

    @Delete
    suspend fun delete(todo: TodoEntity)

    @Query("UPDATE todos SET isDone = :isDone, completedAt = :completedAt WHERE id = :id")
    suspend fun updateDone(id: Long, isDone: Boolean, completedAt: Long?)
}
