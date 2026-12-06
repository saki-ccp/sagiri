package me.atri.ui.planner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import me.atri.data.db.entity.MemoEntity
import me.atri.data.db.entity.TodoEntity
import me.atri.data.repository.MemoRepository
import me.atri.data.repository.TodoRepository
import java.time.Duration
import java.time.ZonedDateTime
import me.atri.utils.TimeUtils

data class PlannerUiState(
    val todayTodos: List<TodoEntity> = emptyList(),
    val allTodos: List<TodoEntity> = emptyList(),
    val memos: List<MemoEntity> = emptyList()
)

class PlannerViewModel(
    private val todoRepository: TodoRepository,
    private val memoRepository: MemoRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(PlannerUiState())
    val uiState: StateFlow<PlannerUiState> = _uiState.asStateFlow()

    init {
        observeTodos()
        observeMemos()
    }

    private fun observeTodos() {
        viewModelScope.launch {
            todoRepository.observeAll().collect { list ->
                val today = ZonedDateTime.now(TimeUtils.CHINA_ZONE).toLocalDate().toString()
                _uiState.update { it.copy(allTodos = list, todayTodos = list.filter { todo -> todo.date == today }) }
            }
        }
        viewModelScope.launch {
            while (isActive) {
                val now = ZonedDateTime.now(TimeUtils.CHINA_ZONE)
                val today = now.toLocalDate().toString()
                _uiState.update { it.copy(todayTodos = it.allTodos.filter { todo -> todo.date == today }) }
                val nextDay = now.toLocalDate().plusDays(1).atStartOfDay(TimeUtils.CHINA_ZONE)
                delay(Duration.between(now, nextDay).toMillis().coerceAtLeast(1))
            }
        }
    }

    private fun observeMemos() {
        viewModelScope.launch {
            memoRepository.observeAll().collect { list ->
                _uiState.update { it.copy(memos = list) }
            }
        }
    }

    fun addTodo(content: String) {
        viewModelScope.launch {
            todoRepository.addTodo(content)
        }
    }

    fun updateTodo(todo: TodoEntity, content: String) {
        viewModelScope.launch {
            todoRepository.updateTodo(todo, content)
        }
    }

    fun toggleTodo(todo: TodoEntity, isDone: Boolean) {
        viewModelScope.launch {
            todoRepository.toggleTodo(todo, isDone)
        }
    }

    fun deleteTodo(todo: TodoEntity) {
        viewModelScope.launch {
            todoRepository.deleteTodo(todo)
        }
    }

    fun addMemo(title: String, content: String) {
        viewModelScope.launch {
            memoRepository.addMemo(title, content)
        }
    }

    fun updateMemo(memo: MemoEntity, title: String, content: String) {
        viewModelScope.launch {
            memoRepository.updateMemo(memo, title, content)
        }
    }

    fun deleteMemo(memo: MemoEntity) {
        viewModelScope.launch {
            memoRepository.deleteMemo(memo)
        }
    }

    fun setPinned(memo: MemoEntity, pinned: Boolean) {
        viewModelScope.launch {
            memoRepository.setPinned(memo, pinned)
        }
    }
}
