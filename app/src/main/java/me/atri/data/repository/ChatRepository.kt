package me.atri.data.repository

import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import me.atri.data.api.OpenAiClient
import me.atri.data.api.request.OpenAiChatRequest
import me.atri.data.db.AtriDatabase
import me.atri.data.db.dao.MessageDao
import me.atri.data.db.dao.MessageVersionDao
import me.atri.data.db.entity.MessageEntity
import me.atri.data.db.entity.MessageVersionEntity
import me.atri.data.model.LastConversationInfo
import me.atri.data.model.SakiPrompts
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.ZonedDateTime
import java.util.Locale
import me.atri.utils.TimeUtils

data class ChatResult(
    val reply: String
)

class ChatRepository(
    private val messageDao: MessageDao,
    private val messageVersionDao: MessageVersionDao,
    private val database: AtriDatabase,
    private val openAiClient: OpenAiClient,
    private val todoRepository: TodoRepository
) {
    fun observeMessages(before: Long, limit: Int): Flow<List<MessageEntity>> = messageDao.observeHistory(before, limit)

    fun observeMessageDays() = messageDao.observeMessageDays()

    private val zoneId: ZoneId = TimeUtils.CHINA_ZONE
    private val isoFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    private fun buildTodoSummary(todos: List<me.atri.data.db.entity.TodoEntity>): String {
        if (todos.isEmpty()) {
            return "待办清单（本地实时）：空。"
        }
        val todayKey = LocalDate.now(zoneId).toString()
        val todayTodos = todos.filter { it.date == todayKey }
        val pendingToday = todayTodos.filter { !it.isDone }
        val doneToday = todayTodos.filter { it.isDone }
        val pendingAll = todos.filter { !it.isDone }
        val pendingOtherDates = pendingAll.filter { it.date != todayKey }
        val groupedPending = pendingOtherDates
            .groupBy { it.date }
            .toSortedMap(compareByDescending { it })

        val lines = mutableListOf<String>()
        lines.add("待办清单（本地实时）：")
        lines.add("今天($todayKey)：待办 ${pendingToday.size} 条，已完成 ${doneToday.size} 条。")
        if (pendingToday.isNotEmpty()) {
            lines.add("今天未完成：" + pendingToday.sortedBy { it.createdAt }.joinToString("；") { it.content })
        }
        if (doneToday.isNotEmpty()) {
            lines.add("今天已完成：" + doneToday.sortedBy { it.completedAt ?: it.createdAt }.joinToString("；") { it.content })
        }
        if (pendingAll.isEmpty()) {
            lines.add("当前没有未完成的待办。")
        } else if (groupedPending.isNotEmpty()) {
            lines.add("其他日期未完成（按日期）：")
            groupedPending.forEach { (date, list) ->
                lines.add("$date：" + list.sortedBy { it.createdAt }.joinToString("；") { it.content })
            }
        }
        lines.add("如果用户询问待办/任务完成情况，请以上述清单为准。")
        return lines.joinToString("\n")
    }

    private fun buildTimeHeader(): String {
        val now = ZonedDateTime.now(zoneId)
        val dateText = now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
        val timeText = now.format(DateTimeFormatter.ofPattern("HH:mm"))
        val weekday = now.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.CHINA)
        return "【实时信息】当前北京时间：$dateText $timeText（$weekday，UTC+8）"
    }

    private fun shouldIncludeTodo(content: String?): Boolean {
        val trimmed = content?.trim().orEmpty()
        if (trimmed.isBlank()) return false
        val keywords = Regex("(待办|任务|清单|计划|日程|todo|未完成|还差|剩下|打勾|勾选|勾掉|完成了|已完成|^完成)", RegexOption.IGNORE_CASE)
        return keywords.containsMatchIn(trimmed)
    }

    private fun shouldIncludeTime(content: String?): Boolean {
        val trimmed = content?.trim().orEmpty()
        if (trimmed.isBlank()) return false
        val keywords = Regex("(几点|时间|日期|几号|星期|周几|几月|几日|哪天|什么时候|多少号)")
        return keywords.containsMatchIn(trimmed)
    }

    suspend fun sendMessage(
        content: String,
        onUserMessagePrepared: (MessageEntity) -> Unit = {}
    ): Result<ChatResult> = withContext(Dispatchers.IO) {
        try {
            val userMessage = MessageEntity(
                content = content,
                isFromAtri = false,
                timestamp = System.currentTimeMillis(),
                attachments = emptyList()
            )
            onUserMessagePrepared(userMessage)
            messageDao.insert(userMessage)
            Result.success(ChatResult(reply = requestReply(userMessage)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun regenerateResponse(messageId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val target = messageDao.getMessageById(messageId)?.takeUnless { it.isDeleted } ?: error("这条消息已不存在")
            val userMessage = if (target.isFromAtri) {
                messageDao.getPreviousUserMessage(target.id)
                    ?: error("找不到这条回复对应的用户消息")
            } else {
                target
            }
            val nextMessage = messageDao.getNextMessage(userMessage.id)
            val previousReply = if (target.isFromAtri) target else nextMessage?.takeIf { it.isFromAtri }
            val history = messageDao.getHistoryThrough(userMessage.id, 20).asReversed()
            check(history.lastOrNull()?.id == userMessage.id) { "原消息已删除" }
            val reply = requestReply(userMessage, history)

            database.withTransaction {
                val currentUser = messageDao.getMessageById(userMessage.id)
                check(currentUser?.isDeleted == false && currentUser.content == userMessage.content) {
                    "原消息已更改，请重新生成"
                }
                if (previousReply == null) {
                    val timestamp = if (nextMessage == null) {
                        maxOf(System.currentTimeMillis(), userMessage.timestamp + 1)
                    } else {
                        userMessage.timestamp
                    }
                    messageDao.insert(MessageEntity(content = reply, isFromAtri = true, timestamp = timestamp))
                } else {
                    val currentReply = messageDao.getMessageById(previousReply.id)
                    check(currentReply?.isDeleted == false && currentReply == previousReply) {
                        "原回复已更改，请重新生成"
                    }
                    saveMessageVersion(currentReply, reply, currentReply.attachments)
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun persistAtriMessage(userMessageId: String, finalMessage: MessageEntity) = withContext(Dispatchers.IO) {
        database.withTransaction {
            check(messageDao.getMessageById(userMessageId)?.isDeleted == false) { "原消息已删除" }
            messageDao.insert(finalMessage)
        }
    }

    suspend fun editMessage(
        id: String,
        newContent: String,
        newAttachments: List<me.atri.data.model.Attachment>? = null
    ) = withContext(Dispatchers.IO) {
        database.withTransaction {
            val message = messageDao.getMessageById(id)?.takeUnless { it.isDeleted } ?: return@withTransaction
            saveMessageVersion(message, newContent, newAttachments ?: message.attachments)
        }
    }

    suspend fun deleteMessage(id: String) = withContext(Dispatchers.IO) {
        messageDao.softDelete(id)
    }

    suspend fun undoDelete(id: String) {
        messageDao.undoDelete(id)
    }

    suspend fun toggleImportant(id: String, important: Boolean) {
        messageDao.updateImportant(id, important)
    }

    private suspend fun saveMessageVersion(
        message: MessageEntity,
        newContent: String,
        newAttachments: List<me.atri.data.model.Attachment>
    ): MessageEntity {
        val existingVersions = messageVersionDao.getVersions(message.id)
        if (existingVersions.isEmpty()) {
            messageVersionDao.insert(
                MessageVersionEntity(
                    messageId = message.id,
                    content = message.content,
                    attachments = message.attachments,
                    timestamp = message.timestamp,
                    versionIndex = 0
                )
            )
        }

        val newVersionIndex = ((existingVersions.lastOrNull()?.versionIndex ?: 0) + 1).coerceAtMost(4)
        val version = existingVersions.firstOrNull { it.versionIndex == newVersionIndex }
            ?: MessageVersionEntity(messageId = message.id, content = newContent, versionIndex = newVersionIndex)
        messageVersionDao.insert(
            version.copy(content = newContent, attachments = newAttachments, timestamp = System.currentTimeMillis())
        )
        val updatedMessage = message.copy(
            content = newContent,
            attachments = newAttachments,
            currentVersionIndex = newVersionIndex,
            totalVersions = newVersionIndex + 1
        )
        messageDao.update(updatedMessage)
        return updatedMessage
    }

    suspend fun switchMessageVersion(messageId: String, versionIndex: Int) = withContext(Dispatchers.IO) {
        database.withTransaction {
            val message = messageDao.getMessageById(messageId)?.takeUnless { it.isDeleted } ?: return@withTransaction
            val version = messageVersionDao.getVersion(messageId, versionIndex) ?: return@withTransaction
            messageDao.update(
                message.copy(content = version.content, attachments = version.attachments, currentVersionIndex = versionIndex)
            )
        }
    }

    suspend fun getMessageVersions(messageId: String): List<MessageVersionEntity> =
        withContext(Dispatchers.IO) {
            messageVersionDao.getVersions(messageId)
        }

    private suspend fun requestReply(
        userMessage: MessageEntity,
        earlierHistory: List<MessageEntity>? = null
    ): String {
        val includeTodo = shouldIncludeTodo(userMessage.content)
        val askingTime = shouldIncludeTime(userMessage.content)
        val historyLimit = if (askingTime || includeTodo) 12 else 20
        val history = earlierHistory?.takeLast(historyLimit)
            ?: (messageDao.getRecentMessages(historyLimit).filter { it.id != userMessage.id }
                .take(historyLimit - 1).reversed() + userMessage)
        val systemPrompt = StringBuilder(SakiPrompts.CHAT_SYSTEM_PROMPT.trim())
            .appendLine().appendLine(buildTimeHeader())
        if (askingTime) systemPrompt.appendLine("请严格根据以上时间回答用户的问题。")
        if (includeTodo) {
            systemPrompt.appendLine(buildTodoSummary(todoRepository.getAllTodos()))
            systemPrompt.appendLine("仅在用户明确询问待办、任务或完成情况时引用清单。")
        }
        val messages = listOf(OpenAiChatRequest.Message(role = "system", content = systemPrompt.toString())) +
            history.map { message ->
                val role = if (message.isFromAtri) "assistant" else "user"
                OpenAiChatRequest.Message(role = role, content = message.content)
            }
        return openAiClient.chat(messages, temperature = if (askingTime || includeTodo) 0.2 else 0.7).getOrThrow()
    }

    suspend fun fetchLastConversationInfo(): Result<LastConversationInfo?> = withContext(Dispatchers.IO) {
        val latest = messageDao.getRecentMessages(1).firstOrNull() ?: return@withContext Result.success(null)
        val date = Instant.ofEpochMilli(latest.timestamp).atZone(zoneId).toLocalDate()
        val today = LocalDate.now(zoneId)
        val diff = ChronoUnit.DAYS.between(date, today).toInt()
        Result.success(LastConversationInfo(date.format(isoFormatter), diff))
    }
}




