package me.atri.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import me.atri.data.db.dao.MemoDao
import me.atri.data.db.entity.MemoEntity

class MemoRepository(
    private val memoDao: MemoDao
) {
    fun observeAll(): Flow<List<MemoEntity>> = memoDao.observeAll()

    suspend fun addMemo(title: String, content: String, pinned: Boolean = false): Long = withContext(Dispatchers.IO) {
        val trimmedTitle = title.trim()
        val trimmedContent = content.trim()
        if (trimmedTitle.isBlank() && trimmedContent.isBlank()) return@withContext -1L
        if (pinned) memoDao.clearPinned()
        memoDao.insert(
            MemoEntity(
                title = trimmedTitle,
                content = trimmedContent,
                pinned = pinned
            )
        )
    }

    suspend fun updateMemo(memo: MemoEntity, title: String, content: String) = withContext(Dispatchers.IO) {
        val trimmedTitle = title.trim()
        val trimmedContent = content.trim()
        if (trimmedTitle.isBlank() && trimmedContent.isBlank()) return@withContext
        memoDao.update(
            memo.copy(
                title = trimmedTitle,
                content = trimmedContent,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun setPinned(memo: MemoEntity, pinned: Boolean) = withContext(Dispatchers.IO) {
        if (pinned) {
            memoDao.clearPinned()
        }
        memoDao.updatePinned(memo.id, pinned)
    }

    suspend fun deleteMemo(memo: MemoEntity) = withContext(Dispatchers.IO) {
        memoDao.delete(memo)
    }
}
