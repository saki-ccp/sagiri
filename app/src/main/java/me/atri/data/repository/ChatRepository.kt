package me.atri.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import me.atri.data.api.OpenAiClient
import me.atri.data.api.request.OpenAiChatRequest
import me.atri.data.datastore.PreferencesStore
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
    private val preferencesStore: PreferencesStore,
    private val openAiClient: OpenAiClient,
    private val todoRepository: TodoRepository
) {
    fun observeMessages(): Flow<List<MessageEntity>> = messageDao.observeAll()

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

    private fun buildRealtimeContext(
        todos: List<me.atri.data.db.entity.TodoEntity>,
        includeTodo: Boolean
    ): String {
        val lines = mutableListOf<String>()
        lines.add(buildTimeHeader())
        if (includeTodo) {
            lines.add(buildTodoSummary(todos))
            lines.add("仅在用户明确询问待办/任务/完成情况时才引用清单内容。")
        }
        return lines.joinToString("\n")
    }

    private fun shouldIncludeTodo(content: String?): Boolean {
        val trimmed = content?.trim().orEmpty()
        if (trimmed.isBlank()) return false
        val keywords = Regex("(待办|任务|清单|计划|日程|todo|todolist|未完成|还差|剩下|打勾|勾选|完成了|已完成)")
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
            markConversationTouched(userMessage.timestamp)

            val needsTimeFocus = shouldIncludeTime(content) || shouldIncludeTodo(content)
            val messages = buildChatMessages(content)
            val reply = openAiClient.chat(
                messages,
                temperature = if (needsTimeFocus) 0.2 else 0.7
            ).getOrThrow()
            Result.success(ChatResult(reply = reply))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun regenerateResponse(
        userMessageId: String,
        userContent: String
    ): Result<ChatResult> = withContext(Dispatchers.IO) {
        try {
            val needsTimeFocus = shouldIncludeTime(userContent) || shouldIncludeTodo(userContent)
            val messages = buildChatMessages(userContent)
            val reply = openAiClient.chat(
                messages,
                temperature = if (needsTimeFocus) 0.2 else 0.7
            ).getOrThrow()
            Result.success(ChatResult(reply = reply))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun persistAtriMessage(finalMessage: MessageEntity) = withContext(Dispatchers.IO) {
        val existing = messageDao.getMessageById(finalMessage.id)
        val persisted = if (existing == null) {
            messageDao.insert(finalMessage)
            finalMessage
        } else {
            saveMessageVersion(
                message = existing,
                newContent = finalMessage.content,
                newAttachments = finalMessage.attachments
            )
        }
        markConversationTouched(persisted.timestamp)
    }

    suspend fun editMessage(
        id: String,
        newContent: String,
        newAttachments: List<me.atri.data.model.Attachment>? = null
    ) = withContext(Dispatchers.IO) {
        val message = messageDao.getMessageById(id) ?: return@withContext
        val attachmentsToUse = newAttachments ?: message.attachments
        saveMessageVersion(
            message = message,
            newContent = newContent,
            newAttachments = attachmentsToUse
        )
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

    suspend fun regenerateMessage(messageId: String, newContent: String) = withContext(Dispatchers.IO) {
        val message = messageDao.getRecentMessages(1000).find { it.id == messageId } ?: return@withContext
        if (!message.isFromAtri) return@withContext
        saveMessageVersion(
            message = message,
            newContent = newContent,
            newAttachments = message.attachments
        )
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

        val newVersionIndex = message.totalVersions
        val maxVersions = 5

        val updatedMessage = if (newVersionIndex < maxVersions) {
            messageVersionDao.insert(
                MessageVersionEntity(
                    messageId = message.id,
                    content = newContent,
                    attachments = newAttachments,
                    versionIndex = newVersionIndex
                )
            )

            message.copy(
                content = newContent,
                attachments = newAttachments,
                currentVersionIndex = newVersionIndex,
                totalVersions = newVersionIndex + 1
            )
        } else {
            message.copy(
                content = newContent,
                attachments = newAttachments
            )
        }

        messageDao.update(updatedMessage)
        return updatedMessage
    }

    suspend fun switchMessageVersion(messageId: String, versionIndex: Int) = withContext(Dispatchers.IO) {
        val message = messageDao.getRecentMessages(1000).find { it.id == messageId } ?: return@withContext
        val version = messageVersionDao.getVersion(messageId, versionIndex) ?: return@withContext

        messageDao.update(
            message.copy(
                content = version.content,
                attachments = version.attachments,
                currentVersionIndex = versionIndex
            )
        )
    }

    suspend fun getMessageVersions(messageId: String): List<MessageVersionEntity> =
        withContext(Dispatchers.IO) {
            messageVersionDao.getVersions(messageId)
        }

    private suspend fun buildChatMessages(latestUserContent: String? = null): List<OpenAiChatRequest.Message> {
        val includeTodo = shouldIncludeTodo(latestUserContent)
        val askingTime = shouldIncludeTime(latestUserContent)
        val historyLimit = if (askingTime || includeTodo) 12 else 20
        val history = messageDao.getRecentMessages(historyLimit).reversed()
        val messages = mutableListOf<OpenAiChatRequest.Message>()
        val todos = if (includeTodo) todoRepository.getAllTodos() else emptyList()

        // 系统提示词始终包含当前时间，让模型始终有时间感知
        val systemPrompt = SakiPrompts.CHAT_SYSTEM_PROMPT.trim() + "\n" + buildTimeHeader()
        messages.add(
            OpenAiChatRequest.Message(role = "system", content = systemPrompt)
        )

        // 如果涉及待办，额外注入待办信息
        if (includeTodo) {
            messages.add(
                OpenAiChatRequest.Message(
                    role = "system",
                    content = buildRealtimeContext(todos, includeTodo = true)
                )
            )
        }

        history.forEachIndexed { index, message ->
            val role = if (message.isFromAtri) "assistant" else "user"
            val isLastUser = !message.isFromAtri && index == history.lastIndex
            // 用户问时间/待办时，在最后一条用户消息前再次强调实时信息
            if (isLastUser && (askingTime || includeTodo)) {
                val reminder = if (askingTime) {
                    buildTimeHeader() + "\n请严格根据以上时间回答用户的问题。"
                } else {
                    buildRealtimeContext(todos, includeTodo = true)
                }
                messages.add(OpenAiChatRequest.Message(role = "system", content = reminder))
            }
            messages.add(OpenAiChatRequest.Message(role = role, content = message.content))
        }
        return messages
    }

    private suspend fun markConversationTouched(timestamp: Long) {
        val date = Instant.ofEpochMilli(timestamp)
            .atZone(zoneId)
            .toLocalDate()
            .format(isoFormatter)
        preferencesStore.setLastConversationDate(date)
    }

    suspend fun fetchLastConversationInfo(): Result<LastConversationInfo?> = withContext(Dispatchers.IO) {
        val latest = messageDao.getRecentMessages(1).firstOrNull() ?: return@withContext Result.success(null)
        val date = Instant.ofEpochMilli(latest.timestamp).atZone(zoneId).toLocalDate()
        val today = LocalDate.now(zoneId)
        val diff = ChronoUnit.DAYS.between(date, today).toInt()
        Result.success(LastConversationInfo(date.format(isoFormatter), diff))
    }
}




