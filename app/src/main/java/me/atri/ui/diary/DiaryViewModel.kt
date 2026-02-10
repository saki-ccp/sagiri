package me.atri.ui.diary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.atri.data.db.entity.DiaryEntity
import me.atri.data.repository.DiaryRepository

data class DiaryUiState(
    val isLoading: Boolean = true,
    val entries: List<DiaryEntity> = emptyList(),
    val error: String? = null,
    val selectedEntry: DiaryEntity? = null,
    val isRegeneratingEntry: Boolean = false
)

class DiaryViewModel(
    private val diaryRepository: DiaryRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiaryUiState())
    val uiState: StateFlow<DiaryUiState> = _uiState.asStateFlow()

    init {
        observeDiaryList()
        refreshTodayIfNeeded()
    }

    private fun observeDiaryList() {
        viewModelScope.launch {
            diaryRepository.observeAllDiaries().collect { diaries ->
                _uiState.update { it.copy(isLoading = false, entries = diaries, error = null) }
            }
        }
    }

    private fun refreshTodayIfNeeded() {
        viewModelScope.launch {
            diaryRepository.maybeGenerateTodayDiary()
        }
    }

    fun openDiary(entry: DiaryEntity) {
        _uiState.update { it.copy(selectedEntry = entry) }
    }

    fun closeDiary() {
        _uiState.update { it.copy(selectedEntry = null) }
    }

    fun regenerateEntry(date: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isRegeneratingEntry = true, error = null) }
            val result = diaryRepository.regenerateDiary(date)
            _uiState.update { state ->
                val updated = result.getOrNull()
                val list = if (updated != null) {
                    state.entries.map { if (it.date == updated.date) updated else it }
                } else {
                    state.entries
                }
                state.copy(
                    entries = list,
                    selectedEntry = updated ?: state.selectedEntry,
                    isRegeneratingEntry = false,
                    error = result.exceptionOrNull()?.message
                )
            }
        }
    }
}
