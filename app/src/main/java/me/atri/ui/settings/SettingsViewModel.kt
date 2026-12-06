package me.atri.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.atri.data.UserDataManager
import me.atri.data.api.OpenAiClient
import me.atri.data.api.buildOpenAiEndpoint
import me.atri.data.datastore.PreferencesStore

data class SettingsUiState(
    val userName: String = "",
    val apiUrl: String = "",
    val apiKey: String = "",
    val apiKeyIssue: String? = null,
    val modelName: String = "",
    val backgroundPath: String = "",
    val avatarPath: String = "",
    val backgroundOpacity: Float = 0.8f,
    val availableModels: List<String> = emptyList(),
    val modelsLoading: Boolean = false,
    val isLoading: Boolean = false,
    val isClearing: Boolean = false,
    val statusMessage: String? = null
)

class SettingsViewModel(
    private val preferencesStore: PreferencesStore,
    private val userDataManager: UserDataManager,
    private val openAiClient: OpenAiClient
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        loadSettings()
    }

    private fun loadSettings() {
        viewModelScope.launch {
            preferencesStore.userName.collect { name ->
                _uiState.update { it.copy(userName = name) }
            }
        }
        viewModelScope.launch {
            preferencesStore.modelConnection.collect { connection ->
                _uiState.update {
                    it.copy(
                        apiUrl = connection.baseUrl,
                        modelName = connection.modelName,
                        apiKey = connection.apiKey,
                        apiKeyIssue = connection.apiKeyIssue
                    )
                }
            }
        }
        viewModelScope.launch {
            preferencesStore.backgroundPath.collect { path ->
                _uiState.update { it.copy(backgroundPath = path) }
            }
        }
        viewModelScope.launch {
            preferencesStore.backgroundOpacity.collect { opacity ->
                _uiState.update { it.copy(backgroundOpacity = opacity) }
            }
        }
        viewModelScope.launch {
            preferencesStore.avatarPath.collect { path ->
                _uiState.update { it.copy(avatarPath = path) }
            }
        }
    }

    fun updateUserName(name: String) {
        viewModelScope.launch {
            preferencesStore.setUserName(name.trim())
            _uiState.update { it.copy(statusMessage = "已保存名字") }
        }
    }

    fun updateApiUrl(url: String) {
        viewModelScope.launch {
            if (buildOpenAiEndpoint(url, "chat/completions") == null) {
                _uiState.update { it.copy(statusMessage = "请输入有效的 Base URL（http:// 或 https://）") }
                return@launch
            }
            _uiState.update { it.copy(isLoading = true, statusMessage = null) }
            try {
                preferencesStore.setApiUrl(url)
                _uiState.update { it.copy(statusMessage = "已保存 Base URL") }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                _uiState.update { it.copy(statusMessage = "无法保存 Base URL，请检查已保存的 API Key。") }
            } finally {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }

    fun updateApiKey(key: String) {
        viewModelScope.launch {
            if (key.trim().any { it !in '!'..'~' }) {
                _uiState.update { it.copy(statusMessage = "API Key 中含有无效字符。") }
                return@launch
            }
            try {
                preferencesStore.setApiKey(key)
                _uiState.update { it.copy(statusMessage = if (key.isBlank()) "已清除 API Key" else "已保存 API Key") }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                _uiState.update { it.copy(statusMessage = "无法加密并保存 API Key，请重试。") }
            }
        }
    }

    fun updateModelName(model: String) {
        viewModelScope.launch {
            preferencesStore.setModelName(model.trim())
            _uiState.update { it.copy(statusMessage = "已保存模型") }
        }
    }

    fun refreshModelList() {
        if (_uiState.value.modelsLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(modelsLoading = true, availableModels = emptyList(), statusMessage = null) }
            val result = openAiClient.fetchModels()
            _uiState.update { state ->
                result.fold(
                    onSuccess = { models ->
                        state.copy(
                            availableModels = models.sorted(),
                            modelsLoading = false
                        )
                    },
                    onFailure = { error ->
                        state.copy(
                            modelsLoading = false,
                            statusMessage = "获取模型失败：${error.message ?: "未知错误"}"
                        )
                    }
                )
            }
        }
    }

    fun updateBackground(path: String) {
        viewModelScope.launch {
            preferencesStore.setBackgroundPath(path)
            _uiState.update { it.copy(statusMessage = "已保存壁纸") }
        }
    }

    fun clearBackground() {
        viewModelScope.launch {
            preferencesStore.clearBackgroundPath()
            _uiState.update { it.copy(statusMessage = "已清除壁纸") }
        }
    }

    fun updateBackgroundOpacity(opacity: Float) {
        viewModelScope.launch {
            preferencesStore.setBackgroundOpacity(opacity)
        }
    }

    fun updateAvatar(path: String) {
        viewModelScope.launch {
            preferencesStore.setAvatarPath(path)
            _uiState.update { it.copy(statusMessage = "已保存头像") }
        }
    }

    fun clearAvatar() {
        viewModelScope.launch {
            preferencesStore.clearAvatarPath()
            _uiState.update { it.copy(statusMessage = "已清除头像") }
        }
    }

    fun clearMemories() {
        if (_uiState.value.isClearing) return
        viewModelScope.launch {
            _uiState.update { it.copy(isClearing = true, statusMessage = null) }
            runCatching {
                userDataManager.clearLocalData()
            }.onSuccess {
                _uiState.update {
                    it.copy(
                        isClearing = false,
                        statusMessage = "已清空本地聊天、日记、待办和备忘录。"
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isClearing = false,
                        statusMessage = "清空失败：${error.message ?: "未知错误"}"
                    )
                }
            }
        }
    }
}
