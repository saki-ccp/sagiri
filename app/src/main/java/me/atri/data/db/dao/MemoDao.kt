package me.atri.data.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import me.atri.data.db.entity.MemoEntity

@Dao
interface MemoDao {
    @Query("SELECT * FROM memos ORDER BY pinned DESC, updatedAt DESC")
    fun observeAll(): Flow<List<MemoEntity>>

    @Insert
    suspend fun insert(memo: MemoEntity): Long

    @Update
    suspend fun update(memo: MemoEntity)

    @Delete
    suspend fun delete(memo: MemoEntity)

    @Query("DELETE FROM memos WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE memos SET pinned = 0")
    suspend fun clearPinned()

    @Query("UPDATE memos SET pinned = :pinned WHERE id = :id")
    suspend fun updatePinned(id: Long, pinned: Boolean)
}
