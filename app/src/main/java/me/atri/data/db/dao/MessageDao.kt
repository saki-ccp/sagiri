package me.atri.data.db.dao

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import me.atri.data.db.entity.MessageEntity

data class MessageDayCount(val day: String, val count: Int)

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE isDeleted = 0 AND timestamp < :before ORDER BY timestamp DESC, rowid DESC LIMIT :limit")
    fun observeHistory(before: Long, limit: Int): Flow<List<MessageEntity>>

    @Query("""
        SELECT day, COUNT(*) AS count FROM (
            SELECT date(timestamp / 1000.0, 'unixepoch', '+8 hours') AS day
            FROM messages WHERE isDeleted = 0
        ) WHERE day IS NOT NULL GROUP BY day ORDER BY day DESC
    """)
    fun observeMessageDays(): Flow<List<MessageDayCount>>

    @Query("SELECT * FROM messages WHERE isDeleted = 0 ORDER BY timestamp DESC, rowid DESC LIMIT :limit")
    suspend fun getRecentMessages(limit: Int): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE isDeleted = 0 ORDER BY timestamp ASC, rowid ASC")
    suspend fun getAllMessages(): List<MessageEntity>

    @Query("""
        SELECT m.* FROM messages AS m JOIN messages AS target ON target.id = :id
        WHERE m.isDeleted = 0 AND m.timestamp <= target.timestamp
        AND (m.timestamp < target.timestamp OR m.rowid <= target.rowid)
        ORDER BY m.timestamp DESC, m.rowid DESC LIMIT :limit
    """)
    suspend fun getHistoryThrough(id: String, limit: Int): List<MessageEntity>

    @Query("""
        SELECT m.* FROM messages AS m JOIN messages AS target ON target.id = :id
        WHERE m.isDeleted = 0 AND m.isFromAtri = 0 AND m.timestamp <= target.timestamp
        AND (m.timestamp < target.timestamp OR m.rowid < target.rowid)
        ORDER BY m.timestamp DESC, m.rowid DESC LIMIT 1
    """)
    suspend fun getPreviousUserMessage(id: String): MessageEntity?

    @Query("""
        SELECT m.* FROM messages AS m JOIN messages AS target ON target.id = :id
        WHERE m.isDeleted = 0 AND m.timestamp >= target.timestamp
        AND (m.timestamp > target.timestamp OR m.rowid > target.rowid)
        ORDER BY m.timestamp ASC, m.rowid ASC LIMIT 1
    """)
    suspend fun getNextMessage(id: String): MessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: MessageEntity)

    @Update
    suspend fun update(message: MessageEntity)

    @Query("UPDATE messages SET isDeleted = 1 WHERE id = :id")
    suspend fun softDelete(id: String)

    @Query("UPDATE messages SET isDeleted = 0 WHERE id = :id")
    suspend fun undoDelete(id: String)

    @Query("DELETE FROM messages WHERE isDeleted = 1 AND timestamp < :beforeTimestamp")
    suspend fun deleteOldSoftDeleted(beforeTimestamp: Long)

    @Query("UPDATE messages SET isImportant = :important WHERE id = :id")
    suspend fun updateImportant(id: String, important: Boolean)

    @Query("SELECT COUNT(*) FROM messages WHERE isDeleted = 0")
    suspend fun getMessageCount(): Int

    @Query("SELECT COUNT(*) FROM messages WHERE isDeleted = 0 AND date(timestamp/1000,'unixepoch','localtime') = date('now','localtime')")
    suspend fun getTodayMessageCount(): Int

    @Query("SELECT MIN(timestamp) FROM messages WHERE isDeleted = 0")
    suspend fun getFirstMessageTime(): Long?

    @Query("SELECT * FROM messages WHERE id = :id LIMIT 1")
    suspend fun getMessageById(id: String): MessageEntity?

    // 新增：按时间范围查询消息（升序），用于“问时即取”按日检索
    @Query("SELECT * FROM messages WHERE isDeleted = 0 AND timestamp BETWEEN :startMs AND :endMs ORDER BY timestamp ASC")
    suspend fun getMessagesInRange(startMs: Long, endMs: Long): List<MessageEntity>
}
