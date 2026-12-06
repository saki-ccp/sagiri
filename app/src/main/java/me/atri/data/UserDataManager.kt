package me.atri.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.atri.data.db.AtriDatabase
import me.atri.data.db.entity.DiaryEntity

class UserDataManager(private val database: AtriDatabase) {
    private val dataLock = Mutex()
    private var diaryGeneration = 0L

    suspend fun clearLocalData() {
        withContext(Dispatchers.IO) {
            dataLock.withLock {
                diaryGeneration++
                database.clearAllTables()
            }
        }
    }

    internal suspend fun currentDiaryGeneration(): Long = dataLock.withLock { diaryGeneration }

    internal suspend fun saveGeneratedDiary(generation: Long, entry: DiaryEntity): Boolean = dataLock.withLock {
        if (generation != diaryGeneration) return@withLock false
        database.diaryDao().insert(entry)
        true
    }
}
