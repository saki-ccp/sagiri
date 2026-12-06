package me.atri.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

private val todoCompletionPrefix = Regex("^(?:完成|已完成|打勾|勾选|勾掉)[:：\\s]+(.+)$")
private val todoCompletionSuffix = Regex("^(.+?)(?:完成了|已完成)$")

internal fun extractTodoCompletion(content: String): String? {
    val trimmed = content.trim().trimEnd('。', '！', '!').trimEnd()
    val match = todoCompletionPrefix.matchEntire(trimmed) ?: todoCompletionSuffix.matchEntire(trimmed)
    return match?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
}

sealed interface ChatItem {
    data class MessageItem(val message: MessageEntity, val showTimestamp: Boolean) : ChatItem
    data class DateHeaderItem(val label: String, val date: LocalDate) : ChatItem
}

data class ChatDateSection(
    val date: LocalDate,
    val label: String,
    val count: Int
)

data class ChatUiState(
    val historyMessages: List<MessageEntity> = emptyList(),
    val displayItems: List<ChatItem> = emptyList(),
    val dateSections: List<ChatDateSection> = emptyList(),
    val currentDateLabel: String = "",
    val historyDate: LocalDate? = null,
    val historyNavigation: Long = 0,
    val hasOlderMessages: Boolean = false,
    val isLoadingOlder: Boolean = false,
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
    private data class HistoryRequest(
        val date: LocalDate? = null,
        val limit: Int = PAGE_SIZE,
        val navigation: Long = 0
    )

    private val historyRequest = MutableStateFlow(HistoryRequest())
    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()
    private var currentSendJob: Job? = null

    data class WelcomeUiState(
        val greeting: String = "",
        val subline: String = "",
        val daysSinceLastChat: Int? = null,
        val isLoading: Boolean = true
    )

    private val _welcomeUiState = MutableStateFlow(WelcomeUiState())
    val welcomeUiState: StateFlow<WelcomeUiState> = _welcomeUiState.asStateFlow()

    private val zoneId: ZoneId = TimeUtils.CHINA_ZONE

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

    private fun buildDisplayItems(messages: List<MessageEntity>): List<ChatItem> {
        val items = mutableListOf<ChatItem>()
        var lastDate: LocalDate? = null
        var lastMessage: MessageEntity? = null

        messages.forEach { message ->
            val date = Instant.ofEpochMilli(message.timestamp).atZone(zoneId).toLocalDate()
            if (date != lastDate) {
                val label = buildDateDisplayLabel(date, zoneId)
                items.add(ChatItem.DateHeaderItem(label = label, date = date))
                lastDate = date
                lastMessage = null
            }
            val showTimestamp = shouldShowTimestamp(message, lastMessage, zoneId)
            items.add(ChatItem.MessageItem(message, showTimestamp))
            lastMessage = message
        }

        return items
    }

    private fun updateState(transform: (ChatUiState) -> ChatUiState) {
        _uiState.update(transform)
    }

    init {
        observeMessages()
        refreshWelcomeState()
        updateState { it.copy(currentDateLabel = buildDateDisplayLabel(LocalDate.now(zoneId), zoneId)) }
        viewModelScope.launch { diaryRepository.maybeGenerateTodayDiary() }
    }

    private fun observeMessages() {
        viewModelScope.launch {
            historyRequest.collectLatest { request ->
                val before = request.date?.plusDays(1)?.atStartOfDay(zoneId)?.toInstant()?.toEpochMilli()
                    ?: Long.MAX_VALUE
                chatRepository.observeMessages(before, request.limit + 1).collect { records ->
                    if (request == historyRequest.value) {
                        val messages = records.take(request.limit).asReversed()
                        val date = messages.lastOrNull()?.let {
                            Instant.ofEpochMilli(it.timestamp).atZone(zoneId).toLocalDate()
                        } ?: LocalDate.now(zoneId)
                        updateState {
                            it.copy(
                                historyMessages = messages,
                                displayItems = buildDisplayItems(messages),
                                currentDateLabel = buildDateDisplayLabel(date, zoneId),
                                historyDate = request.date,
                                historyNavigation = request.navigation,
                                hasOlderMessages = records.size > request.limit,
                                isLoadingOlder = false
                            )
                        }
                    }
                }
            }
        }
        viewModelScope.launch {
            chatRepository.observeMessageDays().collect { days ->
                updateState {
                    it.copy(dateSections = days.map { day ->
                        val date = LocalDate.parse(day.day)
                        ChatDateSection(date, buildDateDisplayLabel(date, zoneId), day.count)
                    })
                }
            }
        }
    }

    fun loadOlderMessages() {
        val state = _uiState.value
        val request = historyRequest.value
        if (!state.hasOlderMessages || state.isLoadingOlder || state.historyNavigation != request.navigation) return
        updateState { it.copy(isLoadingOlder = true) }
        historyRequest.value = request.copy(limit = request.limit + PAGE_SIZE)
    }

    fun openHistoryDate(date: LocalDate) {
        historyRequest.value = HistoryRequest(date = date, navigation = historyRequest.value.navigation + 1)
    }

    fun returnToLatestHistory() {
        val request = historyRequest.value
        if (request.date == null) return
        historyRequest.value = HistoryRequest(navigation = request.navigation + 1)
    }

    fun sendMessage(content: String) {
        if (content.isBlank()) return
        if (currentSendJob?.isCompleted == false) return
        returnToLatestHistory()

        currentSendJob = viewModelScope.launch {
            var pendingUserMessage: MessageEntity? = null
            updateState { it.copy(isLoading = true, currentStatus = AtriStatus.Thinking, error = null) }
            try {
                val todoContent = extractTodoContent(content)
                if (todoContent != null) {
                    todoRepository.addTodo(todoContent)
                } else {
                    extractTodoCompletion(content)?.let { todoRepository.markTodoDoneByContent(it) }
                }
                val chatResult = chatRepository.sendMessage(content) { pendingUserMessage = it }.getOrThrow()
                val userMessage = checkNotNull(pendingUserMessage)
                pendingUserMessage = null
                // 回复已收到，完成短暂的本地写入，避免取消时只留下回复。
                withContext(NonCancellable) {
                    chatRepository.persistAtriMessage(
                        userMessage.id,
                        MessageEntity(
                            content = chatResult.reply,
                            isFromAtri = true,
                            timestamp = maxOf(System.currentTimeMillis(), userMessage.timestamp + 1)
                        )
                    )
                }
            } catch (cancel: CancellationException) {
                pendingUserMessage?.let { message ->
                    withContext(NonCancellable) { chatRepository.deleteMessage(message.id) }
                }
                throw cancel
            } catch (error: Exception) {
                updateState { it.copy(error = "发送失败：${error.message ?: "未知错误"}") }
            } finally {
                updateState { it.copy(isLoading = false, currentStatus = AtriStatus.idle()) }
                if (isActive) {
                    refreshWelcomeState()
                    viewModelScope.launch { diaryRepository.maybeGenerateTodayDiary() }
                }
            }
        }
    }

    fun cancelSending() {
        currentSendJob?.cancel()
    }

    fun editMessage(message: MessageEntity, newContent: String) {
        viewModelScope.launch {
            chatRepository.editMessage(message.id, newContent)
            if (!message.isFromAtri) {
                updateState { it.copy(showRegeneratePrompt = true, editedMessageId = message.id) }
            }
        }
    }

    fun deleteMessage(id: String) {
        viewModelScope.launch {
            chatRepository.deleteMessage(id)
        }
    }

    fun regenerateMessage(message: MessageEntity) {
        regenerateReply(message.id)
    }

    fun dismissRegeneratePrompt(shouldRegenerate: Boolean) {
        val editedId = _uiState.value.editedMessageId
        updateState { it.copy(showRegeneratePrompt = false, editedMessageId = null) }
        if (shouldRegenerate && editedId != null) regenerateReply(editedId)
    }

    private fun regenerateReply(messageId: String) {
        if (currentSendJob?.isCompleted == false) return
        currentSendJob = viewModelScope.launch {
            updateState { it.copy(isLoading = true, currentStatus = AtriStatus.Thinking, error = null) }
            try {
                chatRepository.regenerateResponse(messageId).getOrThrow()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                updateState { it.copy(error = "重新生成失败：" + (error.message ?: "未知错误")) }
            } finally {
                updateState { it.copy(isLoading = false, currentStatus = AtriStatus.idle()) }
                if (isActive) refreshWelcomeState()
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

    private companion object {
        const val PAGE_SIZE = 50
    }
}
