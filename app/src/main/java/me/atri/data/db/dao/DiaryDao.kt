package me.atri.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import me.atri.data.db.entity.DiaryEntity

@Dao
interface DiaryDao {
    @Query("SELECT * FROM diary ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<DiaryEntity>>

    @Query("SELECT * FROM diary WHERE date = :date LIMIT 1")
    suspend fun getByDate(date: String): DiaryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(diary: DiaryEntity)

    @Update
    suspend fun update(diary: DiaryEntity)
}
