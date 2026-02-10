package me.atri.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import me.atri.data.model.AtriStatus
import me.atri.data.repository.ChatRepository
import me.atri.data.repository.DiaryRepository
import me.atri.data.repository.MemoRepository
import me.atri.data.repository.TodoRepository
import me.atri.data.db.entity.MessageEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import me.atri.utils.TimeUtils

sealed interface ChatItem {
    data class MessageItem(val message: MessageEntity, val showTimestamp: Boolean) : ChatItem
    data class DateHeaderItem(val label: String, val date: LocalDate) : ChatItem
}

data class ChatDateSection(
    val date: LocalDate,
    val label: String,
    val firstIndex: Int,
    val count: Int
)

data class ChatUiState(
    val historyMessages: List<MessageEntity> = emptyList(),
    val displayItems: List<ChatItem> = emptyList(),
    val dateSections: List<ChatDateSection> = emptyList(),
    val currentDateLabel: String = "",
    val isLoading: Boolean = false,
    val currentStatus: AtriStatus = AtriStatus.idle(),
    val error: String? = null,
    val showRegeneratePrompt: Boolean = false,
    val editedMessageId: String? = null
)

class ChatViewModel(
    private val chatRepository: ChatRepository,
    private val diaryRepository: DiaryRepository,
    private val todoRepository: TodoRepository,
    private val memoRepository: MemoRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()
    private var currentSendJob: Job? = null
    private var pendingUserMessageId: String? = null

    data class WelcomeUiState(
        val greeting: String = "",
        val subline: String = "",
        val daysSinceLastChat: Int? = null,
        val isLoading: Boolean = true
    )

    private val _welcomeUiState = MutableStateFlow(WelcomeUiState())
    val welcomeUiState: StateFlow<WelcomeUiState> = _welcomeUiState.asStateFlow()

    private val zoneId: ZoneId = TimeUtils.CHINA_ZONE

    private fun extractTodoCompletion(content: String): String? {
        val trimmed = content.trim()
        if (trimmed.isBlank()) return null
        val patterns = listOf(
            Regex("^(完成|已完成|打勾|勾选|勾掉)[:：\\s]+(.+)$"),
            Regex("^(.+?)(完成了|已完成)$")
        )
        for (pattern in patterns) {
            val match = pattern.find(trimmed) ?: continue
            val candidate = match.groupValues.getOrNull(2)?.trim().orEmpty()
            if (candidate.isNotBlank()) return candidate
            if (match.groupValues.size > 1) {
                val fallback = match.groupValues[1].trim()
                if (fallback.isNotBlank()) return fallback
            }
        }
        return null
    }

    private fun extractTodoContent(content: String): String? {
        val trimmed = content.trim()
        if (trimmed.isBlank()) return null
        val patterns = listOf(
            Regex("^(待办事项|待办|todo)[:：\\s]+(.+)$", RegexOption.IGNORE_CASE),
            Regex("^(添加待办|加入待办|记到待办)[:：\\s]*(.+)$")
        )
        for (pattern in patterns) {
            val match = pattern.find(trimmed) ?: continue
            val candidate = match.groupValues.getOrNull(2)?.trim().orEmpty()
            if (candidate.isNotBlank()) return candidate
        }
        return null
    }

    fun addTodoFromChat(content: String) {
        val trimmed = content.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            todoRepository.addTodo(trimmed)
        }
    }

    fun addMemoFromChat(content: String) {
        val trimmed = content.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            memoRepository.addMemo("", trimmed)
        }
    }

    fun addMemoQuick(title: String, content: String) {
        viewModelScope.launch {
            memoRepository.addMemo(title, content)
        }
    }

    private fun buildDisplayPayload(messages: List<MessageEntity>): Triple<List<ChatItem>, List<ChatDateSection>, String> {
        val items = mutableListOf<ChatItem>()
        val sections = mutableListOf<ChatDateSection>()
        var lastDate: LocalDate? = null
        var lastMessage: MessageEntity? = null

        messages.forEach { message ->
            val date = Instant.ofEpochMilli(message.timestamp).atZone(zoneId).toLocalDate()
            if (date != lastDate) {
                val label = buildDateDisplayLabel(date, zoneId)
                sections.add(ChatDateSection(date = date, label = label, firstIndex = items.size, count = 0))
                items.add(ChatItem.DateHeaderItem(label = label, date = date))
                lastDate = date
                lastMessage = null
            }
            val showTimestamp = shouldShowTimestamp(message, lastMessage, zoneId)
            items.add(ChatItem.MessageItem(message, showTimestamp))
            if (sections.isNotEmpty()) {
                val latest = sections.last()
                sections[sections.lastIndex] = latest.copy(count = latest.count + 1)
            }
            lastMessage = message
        }

        val currentLabel = messages.lastOrNull()?.let { latest ->
            val date = Instant.ofEpochMilli(latest.timestamp).atZone(zoneId).toLocalDate()
            buildDateDisplayLabel(date, zoneId)
        } ?: buildDateDisplayLabel(LocalDate.now(zoneId), zoneId)

        return Triple(items, sections, currentLabel)
    }

    private fun updateState(transform: (ChatUiState) -> ChatUiState) {
        _uiState.update { current ->
            val updated = transform(current)
            val (items, sections, label) = buildDisplayPayload(updated.historyMessages)
            updated.copy(displayItems = items, dateSections = sections, currentDateLabel = label)
        }
    }

    init {
        observeMessages()
        refreshWelcomeState()
        updateState { it }
        viewModelScope.launch { diaryRepository.maybeGenerateTodayDiary() }
    }

    private fun observeMessages() {
        viewModelScope.launch {
            chatRepository.observeMessages().collect { messages ->
                updateState { it.copy(historyMessages = messages) }
            }
        }
    }

    fun sendMessage(content: String) {
        if (content.isBlank()) return
        if (currentSendJob?.isActive == true) return

        currentSendJob = viewModelScope.launch {
            updateState { it.copy(isLoading = true, currentStatus = AtriStatus.Thinking) }
            try {
                val todoContent = extractTodoContent(content)
                if (todoContent != null) {
                    todoRepository.addTodo(todoContent)
                }
                val todoCompletion = extractTodoCompletion(content)
                if (todoCompletion != null) {
                    todoRepository.markTodoDoneByContent(todoCompletion)
                }

                val result = chatRepository.sendMessage(
                    content = content,
                    onUserMessagePrepared = { message -> pendingUserMessageId = message.id }
                )

                if (result.isSuccess) {
                    val chatResult = result.getOrThrow()
                    val timestamp = System.currentTimeMillis()
                    val latestUser = _uiState.value.historyMessages.lastOrNull { !it.isFromAtri }?.timestamp
                    val adjustedTimestamp = latestUser?.let { maxOf(timestamp, it + 1) } ?: timestamp

                    val atriMessage = MessageEntity(
                        content = chatResult.reply,
                        isFromAtri = true,
                        timestamp = adjustedTimestamp
                    )
                    chatRepository.persistAtriMessage(atriMessage)
                    updateState { it.copy(currentStatus = AtriStatus.idle()) }
                } else {
                    val errorHint = result.exceptionOrNull()?.message?.takeIf { it.isNotBlank() } ?: "未知错误"
                    updateState { it.copy(error = "发送失败：$errorHint", currentStatus = AtriStatus.idle()) }
                }
            } catch (cancel: CancellationException) {
                cleanupCancelledSend()
                throw cancel
            } finally {
                pendingUserMessageId = null
                updateState { it.copy(isLoading = false) }
                if (isActive) {
                    refreshWelcomeState()
                    diaryRepository.maybeGenerateTodayDiary()
                }
                currentSendJob = null
            }
        }
    }

    fun cancelSending() {
        currentSendJob?.cancel()
    }

    private suspend fun cleanupCancelledSend() {
        val logId = pendingUserMessageId ?: return
        pendingUserMessageId = null
        runCatching { chatRepository.deleteMessage(logId) }
        updateState { it.copy(isLoading = false, currentStatus = AtriStatus.idle()) }
    }

    fun editMessage(message: MessageEntity, newContent: String) {
        viewModelScope.launch {
            chatRepository.editMessage(message.id, newContent)
            if (!message.isFromAtri) {
                updateState { it.copy(showRegeneratePrompt = true, editedMessageId = message.id) }
            }
        }
    }

    private suspend fun deleteMessagesAfter(messageId: String) {
        val messages = _uiState.value.historyMessages
        val index = messages.indexOfFirst { it.id == messageId }
        if (index != -1) {
            val removed = messages.drop(index + 1)
            removed.forEach { msg -> chatRepository.deleteMessage(msg.id) }
        }
    }

    fun deleteMessage(id: String) {
        viewModelScope.launch {
            chatRepository.deleteMessage(id)
        }
    }

    fun regenerateMessage(message: MessageEntity? = null) {
        if (currentSendJob?.isActive == true) return
        currentSendJob = viewModelScope.launch {
            try {
                val all = _uiState.value.historyMessages
                val target = message ?: all.lastOrNull { it.isFromAtri } ?: return@launch

                val userMessage = if (target.isFromAtri) {
                    val atriIndex = all.indexOfFirst { it.id == target.id }
                    if (atriIndex <= 0) return@launch
                    val index = (atriIndex - 1 downTo 0).firstOrNull { !all[it].isFromAtri } ?: return@launch
                    all[index]
                } else {
                    val index = all.indexOfFirst { it.id == target.id }
                    if (index == -1) return@launch
                    all[index]
                }

                updateState { it.copy(isLoading = true, currentStatus = AtriStatus.Thinking) }
                deleteMessagesAfter(userMessage.id)
                val result = chatRepository.regenerateResponse(
                    userMessageId = userMessage.id,
                    userContent = userMessage.content
                )

                if (result.isSuccess) {
                    val chatResult = result.getOrThrow()
                    val atriMessage = MessageEntity(
                        content = chatResult.reply,
                        isFromAtri = true,
                        timestamp = System.currentTimeMillis()
                    )
                    chatRepository.persistAtriMessage(atriMessage)
                    updateState { it.copy(currentStatus = AtriStatus.idle()) }
                } else {
                    val hint = result.exceptionOrNull()?.message?.takeIf { it.isNotBlank() } ?: "未知错误"
                    updateState { it.copy(error = "重新生成失败：$hint", currentStatus = AtriStatus.idle()) }
                }
            } catch (cancel: CancellationException) {
                updateState { it.copy(isLoading = false, currentStatus = AtriStatus.idle()) }
                throw cancel
            } finally {
                updateState { it.copy(isLoading = false) }
                if (isActive) refreshWelcomeState()
                currentSendJob = null
            }
        }
    }

    fun dismissRegeneratePrompt(shouldRegenerate: Boolean) {
        if (currentSendJob?.isActive == true) return
        currentSendJob = viewModelScope.launch {
            try {
                val editedId = _uiState.value.editedMessageId
                updateState { it.copy(showRegeneratePrompt = false, editedMessageId = null) }

                if (shouldRegenerate && editedId != null) {
                    val allMessages = _uiState.value.historyMessages
                    val editedIndex = allMessages.indexOfFirst { it.id == editedId }
                    val editedMessage = allMessages.getOrNull(editedIndex)

                    if (editedMessage != null && !editedMessage.isFromAtri) {
                        deleteMessagesAfter(editedId)
                        updateState { it.copy(isLoading = true, currentStatus = AtriStatus.Thinking) }
                        val result = chatRepository.regenerateResponse(
                            userMessageId = editedMessage.id,
                            userContent = editedMessage.content
                        )

                        if (result.isSuccess) {
                            val chatResult = result.getOrThrow()
                            val atriMessage = MessageEntity(
                                content = chatResult.reply,
                                isFromAtri = true,
                                timestamp = System.currentTimeMillis()
                            )
                            chatRepository.persistAtriMessage(atriMessage)
                            updateState { it.copy(currentStatus = AtriStatus.idle()) }
                        } else {
                            val hint = result.exceptionOrNull()?.message?.takeIf { it.isNotBlank() } ?: "未知错误"
                            updateState { it.copy(error = "重新生成失败：$hint", currentStatus = AtriStatus.idle()) }
                        }
                    }
                }
            } catch (cancel: CancellationException) {
                updateState { it.copy(isLoading = false, currentStatus = AtriStatus.idle()) }
                throw cancel
            } finally {
                updateState { it.copy(isLoading = false) }
                if (isActive) refreshWelcomeState()
                currentSendJob = null
            }
        }
    }

    fun clearError() {
        updateState { it.copy(error = null) }
    }

    fun switchMessageVersion(messageId: String, versionIndex: Int) {
        viewModelScope.launch {
            chatRepository.switchMessageVersion(messageId, versionIndex)
        }
    }

    fun refreshWelcomeState() {
        viewModelScope.launch {
            _welcomeUiState.update { it.copy(isLoading = true) }
            val result = chatRepository.fetchLastConversationInfo()
            val info = result.getOrNull()
            _welcomeUiState.update {
                it.copy(
                    greeting = buildTimeGreeting(),
                    subline = buildSubline(info?.daysSince),
                    daysSinceLastChat = info?.daysSince,
                    isLoading = false
                )
            }
        }
    }

    private fun buildSubline(daysSince: Int?): String {
        return when {
            daysSince == null -> "这是我们新的开始，我会一直陪着哥哥。"
            daysSince <= 0 -> "刚刚见过面呢，纱雾还记得你的声音。"
            daysSince == 1 -> "只隔了一天呀，纱雾一直在等哥哥回来。"
            daysSince in 2..6 -> "已经 ${daysSince} 天没聊天了，纱雾有点想你。"
            else -> "好久不见了，哥哥别再让纱雾等太久哦。"
        }
    }
}
