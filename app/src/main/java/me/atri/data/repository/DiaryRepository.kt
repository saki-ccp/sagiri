package me.atri.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.atri.data.UserDataManager
import me.atri.data.api.OpenAiClient
import me.atri.data.db.dao.DiaryDao
import me.atri.data.db.dao.MessageDao
import me.atri.data.db.entity.DiaryEntity
import me.atri.data.model.SakiPrompts
import me.atri.utils.ConversationFormatter
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import me.atri.utils.TimeUtils

class DiaryRepository(
    private val diaryDao: DiaryDao,
    private val messageDao: MessageDao,
    private val openAiClient: OpenAiClient,
    private val userDataManager: UserDataManager
) {
    fun observeAllDiaries(): Flow<List<DiaryEntity>> = diaryDao.observeAll()

    private val zoneId: ZoneId = TimeUtils.CHINA_ZONE
    private val dateFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val generationLock = Mutex()

    suspend fun maybeGenerateTodayDiary(force: Boolean = false): Result<DiaryEntity?> = withContext(Dispatchers.IO) {
        val now = ZonedDateTime.now(zoneId)
        if (!force && now.toLocalTime().isBefore(java.time.LocalTime.of(21, 0))) {
            return@withContext Result.success(null)
        }
        generateDiaryForDate(now.toLocalDate(), force)
    }

    suspend fun regenerateDiary(date: String): Result<DiaryEntity?> = withContext(Dispatchers.IO) {
        val parsed = runCatching { LocalDate.parse(date) }.getOrNull()
            ?: return@withContext Result.failure(IllegalArgumentException("日期格式错误"))
        generateDiaryForDate(parsed, force = true)
    }

    private suspend fun generateDiaryForDate(date: LocalDate, force: Boolean): Result<DiaryEntity?> {
        val generation = userDataManager.currentDiaryGeneration()
        return generationLock.withLock {
            if (generation != userDataManager.currentDiaryGeneration()) return@withLock Result.success(null)
            requestDiary(date, force, generation)
        }
    }

    private suspend fun requestDiary(date: LocalDate, force: Boolean, generation: Long): Result<DiaryEntity?> {
        val dateKey = date.format(dateFormatter)
        val existing = diaryDao.getByDate(dateKey)
        if (existing != null && !force) return Result.success(existing)

        val start = date.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli() - 1
        val messages = messageDao.getMessagesInRange(start, end)
        if (messages.isEmpty() && !force) return Result.success(null)
        val conversationLog = ConversationFormatter.buildConversationLog(messages).ifBlank {
            "今天没有聊天记录。"
        }
        val prompt = SakiPrompts.buildDiaryPrompt(dateKey, conversationLog).trim()

        val reply = try {
            openAiClient.chat(
                messages = listOf(
                    me.atri.data.api.request.OpenAiChatRequest.Message(
                        role = "system",
                        content = SakiPrompts.CHAT_SYSTEM_PROMPT.trim()
                    ),
                    me.atri.data.api.request.OpenAiChatRequest.Message(
                        role = "user",
                        content = prompt
                    )
                ),
                temperature = 0.6
            ).getOrThrow()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (generation != userDataManager.currentDiaryGeneration()) return Result.success(null)
            return Result.failure(e)
        }

        val trimmedLines = reply.lines().map { it.trim() }.filter { it.isNotBlank() }
        val moodLine = trimmedLines.lastOrNull { it.startsWith("心情：") }
        val mood = moodLine?.substringAfter("心情：")?.trim()?.takeIf { it.isNotBlank() }
        val summaryLine = trimmedLines.firstOrNull { !it.startsWith("心情：") } ?: trimmedLines.firstOrNull().orEmpty()
        val summary = summaryLine.take(50)
        val entry = DiaryEntity(
            date = dateKey,
            summary = summary.ifBlank { reply.take(50) },
            content = reply.trim(),
            mood = mood,
            timestamp = System.currentTimeMillis()
        )
        return Result.success(entry.takeIf { userDataManager.saveGeneratedDiary(generation, it) })
    }
}
